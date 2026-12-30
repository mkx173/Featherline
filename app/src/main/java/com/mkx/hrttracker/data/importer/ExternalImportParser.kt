package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionCalculator
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.normalizeCustomMedicationName
import com.mkx.hrttracker.shared.toNfc
import com.squareup.moshi.Moshi
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject
import kotlin.math.round

class ExternalImportParser @Inject constructor() {
    private val moshi = Moshi.Builder().build()
    private val anyAdapter = moshi.adapter(Any::class.java)

    /** [source], when given, is the source picked: a file of any other shape is refused. */
    fun parse(json: String, source: ImportSource? = null): ExternalImportParseResult {
        val rootValue = try {
            anyAdapter.fromJson(json)
        } catch (exception: Exception) {
            throw ExternalImportFatalException("Invalid or unreadable external import JSON.")
        }
        val root = rootValue.asMap()
            ?: throw ExternalImportFatalException("External import JSON must be a top-level object.")
        val detected = detectSource(root)
        // The fallback shape reads as hrt.transmtf.com's.
        val detectedPick = if (detected == ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE) ExternalTrackerSourceApp.TRANSMTF else detected
        if (source != null && detectedPick != source.app) throw WrongImportSourceException(source)
        val sourceApp = detected ?: throw ExternalImportFatalException("Unknown external import JSON shape.")
        // hrt.mahiro.uk refuses a complete backup of another version too: its shape may have changed.
        if (text(root["format"]) == OYAMA_COMPLETE_BACKUP_FORMAT && text(root["formatVersion"]) != "1") {
            throw ExternalImportFatalException("Unsupported complete backup formatVersion.")
        }
        // Kira's protocol asks readers to refuse a version they do not know.
        if (sourceApp == ExternalTrackerSourceApp.KIRA &&
            ((number(root["version"]) ?: 0.0) > KIRA_MAX_VERSION ||
                (number(root["meta"].asMap()?.get("version")) ?: 0.0) > KIRA_MAX_META_VERSION)
        ) {
            throw ExternalImportFatalException("Unsupported Kira export version.")
        }
        val content = contentMapForSource(root, sourceApp)
        val warnings = mutableListOf<ExternalImportWarning>()
        if (sourceApp == ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.SOURCE_FALLBACK,
                externalId = null,
                rowIndex = null,
                messageKey = ExternalImportWarningMessageKey.SOURCE_FALLBACK,
                message = "Source was not positively identified; using Transmtf-compatible fallback semantics.",
            )
        }
        val seenMedicationExternalIds = mutableSetOf<String>()
        val seenLabExternalIds = mutableSetOf<String>()
        val seenLabPanelAnalytes = mutableSetOf<Pair<Long, BloodAnalyteKey>>()

        val rows = medicationRows(sourceApp, content)
        val parsedDoses = rows.mapNotNull { row ->
            parseMedicationDose(
                sourceApp = sourceApp,
                row = row,
                warnings = warnings,
                seenExternalIds = seenMedicationExternalIds,
            )?.let { dose ->
                recordedTimeZoneId(sourceApp, row.row)?.let { dose.copy(appliedAtTimeZoneId = it) } ?: dose
            }
        }
        val pairedRemovalIds = mutableSetOf<String>()
        val medicationDoses = parsedDoses.withPatchRemovals(sourceApp, rows, warnings, pairedRemovalIds)
        val droppedLabIds = mutableSetOf<String>()
        val labRows = labRows(sourceApp, content, warnings, droppedLabIds)
        val labResults = labRows.mapNotNull { row ->
            parseLabResult(
                sourceApp = sourceApp,
                row = row,
                warnings = warnings,
                seenExternalIds = seenLabExternalIds,
                seenPanelAnalytes = seenLabPanelAnalytes,
            )?.let { lab ->
                recordedTimeZoneId(sourceApp, row.row)?.let { lab.copy(collectedAtTimeZoneId = it) } ?: lab
            }
        }

        return ExternalImportParseResult(
            sourceApp = sourceApp,
            exportVersion = text(root["exportVersion"]) ?: text(root["version"])
                ?: text(root["formatVersion"])
                ?: metadataValue(root, "version") ?: text(content["exportVersion"])
                ?: text(content["version"]) ?: metadataValue(content, "version"),
            exportedAt = text(root["exportedAt"]) ?: metadataValue(root, "exportedAt")
                ?: text(root["createdAt"])
                ?: text(content["exportedAt"]) ?: metadataValue(content, "exportedAt"),
            medicationDoses = medicationDoses,
            labResults = labResults,
            warnings = warnings,
            pairedPatchRemovalExternalIds = pairedRemovalIds,
            // Two rows of one id can hold a test each; neither drops the other's.
            droppedLabExternalIds = droppedLabIds - labRows.mapNotNull { it.row?.let(::rowId) }.toSet(),
        )
    }

    // Kira keeps the time zone a record was made in; null where it has none this device knows.
    private fun recordedTimeZoneId(sourceApp: ExternalTrackerSourceApp, fields: Map<String, Any?>?): String? {
        if (sourceApp != ExternalTrackerSourceApp.KIRA) return null
        val name = fields?.get("recorded_tz") as? String ?: return null
        return try {
            ZoneId.of(name).id
        } catch (_: DateTimeException) {
            null
        }
    }

    // Null for a shape none of the sources has.
    private fun detectSource(root: Map<String, Any?>): ExternalTrackerSourceApp? {
        // Reject the export unless the encrypted flag is explicitly a recognized
        // "not encrypted" value (boolean false or the string "false"). A truthy
        // or non-boolean flag — number 1, "yes" — is treated as encrypted, so an
        // encrypted payload can never slip past as plaintext and surface a
        // confusing downstream error instead of this one.
        val encrypted = root["encrypted"]
        if (encrypted != null && !encrypted.isNotEncryptedFlag()) {
            throw ExternalImportFatalException("Encrypted Oyama exports are not supported.")
        }

        // Kira is a fork of Oyama with the same mode/modes keys. Its files name themselves since
        // 2026-09-24; appState, which Oyama has none of, tells the ones just before that.
        if (text(root["format"]) == KIRA_FORMAT || (isOyamaShape(root) && root.containsKey("appState"))) {
            return ExternalTrackerSourceApp.KIRA
        }

        val data = root["data"].asMap()
        if (root.containsKey("hrtRecorder") || data?.containsKey("hrtRecorder") == true) {
            return ExternalTrackerSourceApp.NOMTF
        }
        if (eventRowsForDetection(root).any { row -> row.hasAny("category", "compound", "recordOnlyMedication") }) {
            return ExternalTrackerSourceApp.NOMTF
        }
        if (isOyamaShape(root)) {
            return ExternalTrackerSourceApp.OYAMA
        }
        if (root.containsKey("gelProducts") || isTransmtfRepairedCopy(root)) {
            return ExternalTrackerSourceApp.TRANSMTF
        }
        if (root["events"].asList().orEmpty().any { row -> row.asMap()?.containsKey("ester") == true }) {
            return ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE
        }
        return null
    }

    // Transmtf's repaired download contains only sections with surviving rows.
    // It can lack both gelProducts and events, leaving just the labs.
    private fun isTransmtfRepairedCopy(root: Map<String, Any?>): Boolean {
        val meta = root["meta"].asMap() ?: return false
        return meta["repaired"] == true && meta["version"] == 2.0 &&
            (!root["events"].asList().isNullOrEmpty() || !root["labResults"].asList().isNullOrEmpty())
    }

    private fun isOyamaShape(root: Map<String, Any?>): Boolean {
        if (root.containsKey("doseTemplates") && !root.containsKey("gelProducts")) {
            return true
        }
        if (root.containsKey("mode")) {
            return true
        }
        if (root.containsKey("modes")) {
            return true
        }
        return false
    }

    private fun contentMapForSource(
        root: Map<String, Any?>,
        sourceApp: ExternalTrackerSourceApp,
    ): Map<String, Any?> {
        val data = root["data"].asMap()
        if (
            sourceApp == ExternalTrackerSourceApp.NOMTF &&
            data != null &&
            (
                    data.containsKey("hrtRecorder") ||
                            eventRowsForDetection(data).any { row ->
                                row.hasAny("category", "compound", "recordOnlyMedication")
                            }
                    )
        ) {
            return data
        }
        return root
    }

    private fun eventRowsForDetection(root: Map<String, Any?>): List<Map<String, Any?>> {
        val rootEvents = root["events"].asList().orEmpty().mapNotNull { row -> row.asMap() }
        val dataEvents = root["data"].asMap()
            ?.get("events")
            .asList()
            .orEmpty()
            .mapNotNull { row -> row.asMap() }
        return rootEvents + dataEvents
    }

    private fun medicationRows(
        sourceApp: ExternalTrackerSourceApp,
        content: Map<String, Any?>,
    ): List<MedicationRow> {
        if (sourceApp.hasModes) {
            val modes = content["modes"].asMap()
            if (modes != null) {
                return listOf("transfem", "transmasc").flatMap { modeName ->
                    modes.valueByKey(modeName)
                        .asMap()
                        ?.get("events")
                        .asList()
                        .orEmpty()
                        .mapIndexed { index, rawRow ->
                            MedicationRow(row = rawRow.asMap(), rowIndex = index, mode = modeName)
                        }
                }
            }
        }
        return content["events"].asList()
            .orEmpty()
            .mapIndexed { index, rawRow ->
                MedicationRow(row = rawRow.asMap(), rowIndex = index)
            }
    }

    private fun labRows(
        sourceApp: ExternalTrackerSourceApp,
        content: Map<String, Any?>,
        warnings: MutableList<ExternalImportWarning>,
        droppedIds: MutableSet<String>,
    ): List<LabRow> {
        val modes = content["modes"].asMap().takeIf { sourceApp.hasModes }
        val lists = if (modes != null) {
            listOf("transfem", "transmasc").map { modeName -> modes.valueByKey(modeName).asMap()?.get("labResults") }
        } else {
            listOf(content["labResults"])
        }
        return lists.flatMap { list ->
            list.asList().orEmpty().mapIndexed { index, rawRow -> LabRow(row = rawRow.asMap(), rowIndex = index) }
        }.flatMap { row ->
            if (sourceApp == ExternalTrackerSourceApp.KIRA) kiraLabRows(row, warnings, droppedIds) else listOf(row)
        }
    }

    // One Kira row holds a blood draw: a hormone, unless monitoringOnly (its value is then a
    // placeholder 0), and other tests in their own fields. Each test the app has becomes a row,
    // "<id>#lh". A # in an id of Kira's own is doubled, so no id of the file can equal one of these.
    // Kira keeps the id when an edit turns one test into another, so the ids of the tests the row
    // does not hold go in [droppedIds]; not those of a row whose time cannot be read.
    private fun kiraLabRows(
        row: LabRow,
        warnings: MutableList<ExternalImportWarning>,
        droppedIds: MutableSet<String>,
    ): List<LabRow> {
        val fields = row.row ?: return listOf(row)
        val id = rowId(fields)?.let(::kiraLabId)
        val monitoringOnly = fields["monitoringOnly"] == true
        if (id != null && number(fields["timeH"])?.isImportableTimeH() == true) {
            KIRA_TESTS.forEach { (key, _) -> if (fields[key] == null) droppedIds += "$id#$key" }
            if (monitoringOnly) droppedIds += id
        }
        if (KIRA_UNSUPPORTED_TESTS.any { number(fields[it]) != null }) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.UNSUPPORTED_LAB_TEST,
                externalId = id,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_UNSUPPORTED_TEST,
                message = "Skipped ALT, AST or potassium in a lab row.",
            )
        }
        val tests = KIRA_TESTS.mapNotNull { (key, unit) ->
            val value = number(fields[key]) ?: return@mapNotNull null
            LabRow(
                row = mapOf(
                    "id" to id?.let { "$it#$key" },
                    "timeH" to fields["timeH"],
                    "recorded_tz" to fields["recorded_tz"],
                    "concValue" to value,
                    "unit" to unit,
                    "analyte" to key,
                ),
                rowIndex = row.rowIndex,
            )
        }
        return if (monitoringOnly) tests else listOf(row.copy(row = fields + ("id" to id))) + tests
    }

    private fun parseMedicationDose(
        sourceApp: ExternalTrackerSourceApp,
        row: MedicationRow,
        warnings: MutableList<ExternalImportWarning>,
        seenExternalIds: MutableSet<String>,
    ): ExternalImportCandidate.MedicationDose? {
        val fields = row.row
        if (fields == null) {
            warnings.addMalformed(
                externalId = null,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_NON_OBJECT_ROW,
                message = "Skipped non-object medication row.",
            )
            return null
        }
        val externalId = text(fields["id"]) ?: text(fields["uuid"]) ?: text(fields["key"])
        if (externalId.isNullOrBlank()) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.MISSING_EXTERNAL_ID,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_MISSING_ID,
                message = "Skipped medication row without an external id.",
            )
            return null
        }
        if (!seenExternalIds.add(externalId)) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.DUPLICATE_EXTERNAL_ID,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_DUPLICATE_ID,
                message = "Skipped duplicate medication row external id.",
            )
            return null
        }

        val timeH = number(fields["timeH"])
        if (timeH == null || !timeH.isImportableTimeH()) {
            warnings.addMalformed(
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_INVALID_TIME,
                message = "Skipped medication row with invalid timeH.",
            )
            return null
        }
        val route = routeFrom(text(fields["route"]) ?: text(fields["type"]) ?: text(fields["applicationType"]))
        if (route == null) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.UNSUPPORTED_ROUTE,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_UNSUPPORTED_ROUTE,
                message = "Skipped medication row with unsupported route.",
            )
            return null
        }

        if (sourceApp == ExternalTrackerSourceApp.NOMTF) {
            when (val noMtfResult = parseNoMtfAntiandrogenOrRecordOnly(
                sourceApp = sourceApp,
                row = row,
                fields = fields,
                externalId = externalId,
                timeH = timeH,
                route = route,
                warnings = warnings,
            )) {
                NoMtfSpecialResult.Continue -> Unit
                NoMtfSpecialResult.Skip -> return null
                is NoMtfSpecialResult.Dose -> return noMtfResult.dose
            }
        }

        if (route == ExternalRoute.PATCH_REMOVE) {
            return patchRemoveCandidate(sourceApp, externalId, timeH)
        }

        val compoundText = compoundTextFor(sourceApp, fields)
        if (sourceApp.hasModes) {
            otherDrug(compoundText, fields)?.let { drug ->
                return parseOtherDrugDose(sourceApp, externalId, timeH, route, drug, row, fields, warnings)
            }
        }
        if (sourceApp != ExternalTrackerSourceApp.NOMTF) {
            val antiandrogenKey = antiandrogenKey(compoundText)
            if (antiandrogenKey != null) {
                return parseAntiandrogenDose(
                    sourceApp = sourceApp,
                    externalId = externalId,
                    timeH = timeH,
                    route = route,
                    medicationKey = antiandrogenKey,
                    row = row,
                    fields = fields,
                    warnings = warnings,
                )
            }
            if (compoundText.isFinasterideOrDutasteride()) {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.UNSUPPORTED_ANTIANDROGEN,
                    message = "Skipped unsupported antiandrogen.",
                )
                return null
            }
        }
        val compound = estrogenCompound(compoundText)
        when (compound) {
            // Another drug altogether: Kira's GNRH, which names no drug and no dose, or a code a
            // source adds later.
            CompoundMapping.UnsupportedOther -> {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.UNSUPPORTED_MEDICATION,
                    message = "Skipped medication row with an unsupported medication.",
                )
                return null
            }

            CompoundMapping.UnsupportedEstrogen,
            null,
            -> {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_COMPOUND,
                    message = "Skipped medication row with unsupported estrogen compound.",
                )
                return null
            }

            is CompoundMapping.Testosterone -> {
                return parseTestosteroneDose(
                    sourceApp = sourceApp,
                    externalId = externalId,
                    timeH = timeH,
                    route = route,
                    compoundKey = compound.key,
                    row = row,
                    fields = fields,
                    warnings = warnings,
                )
            }

            is CompoundMapping.Estrogen -> {
                return parseEstrogenDose(
                    sourceApp = sourceApp,
                    externalId = externalId,
                    timeH = timeH,
                    route = route,
                    compoundKey = compound.key,
                    row = row,
                    fields = fields,
                    warnings = warnings,
                )
            }
        }
    }

    /**
     * Each patch gets, as its removal time, the removal row its source pairs with it
     * (PatchRemovalPairing.kt); removal rows become no records. One that ends no imported patch
     * is skipped. The ids of those that end one go to [pairedRemovalIds].
     */
    private fun List<ExternalImportCandidate.MedicationDose>.withPatchRemovals(
        sourceApp: ExternalTrackerSourceApp,
        rows: List<MedicationRow>,
        warnings: MutableList<ExternalImportWarning>,
        pairedRemovalIds: MutableSet<String>,
    ): List<ExternalImportCandidate.MedicationDose> {
        val (removals, doses) = partition { it.applicationType == MedicationApplicationType.PATCH_OFF }
        if (removals.isEmpty()) return doses
        // Every patch row of the file, skipped ones too (the source pairs them all), but the first
        // of each id only, as the rows were parsed: a skipped duplicate takes no removal from it.
        val seenIds = HashSet<String>()
        val kira = sourceApp == ExternalTrackerSourceApp.KIRA
        val namesPatches = kira || sourceApp == ExternalTrackerSourceApp.TRANSMTF ||
                sourceApp == ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE
        val events = rows.mapNotNull { row ->
            val fields = row.row ?: return@mapNotNull null
            val id = rowId(fields)?.takeIf(seenIds::add) ?: return@mapNotNull null
            val route = routeFrom(text(fields["route"]) ?: text(fields["type"]) ?: text(fields["applicationType"]))
            if (route != ExternalRoute.PATCH_APPLY && route != ExternalRoute.PATCH_REMOVE) return@mapNotNull null
            val timeH = number(fields["timeH"])?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val extras = fields["extras"].asMap().orEmpty()
            // Only an absent target is a legacy removal. An invalid target must never
            // end every overlapping patch. Leave it unpaired for the warning below. Kira takes an
            // empty one as absent.
            val target = extras["patchRemovalFor"]
            val noTarget = "patchRemovalFor" !in extras || (kira && (target == null || target == ""))
            val removalFor = if (namesPatches && route == ExternalRoute.PATCH_REMOVE && !noTarget) {
                patchInstanceKey(extras["patchRemovalFor"]) ?: return@mapNotNull null
            } else null
            ImportPatchEvent(
                id = id,
                timeH = timeH,
                isRemoval = route == ExternalRoute.PATCH_REMOVE,
                hormone = patchHormone(sourceApp, fields),
                plannedWearH = plannedPatchWearHours(sourceApp, timeH, extras),
                doseMg = number(fields["doseMG"])?.takeIf { it.isFinite() } ?: 0.0,
                releaseRate = extras.numberByKey("releaseRateUGPerDay")?.takeIf { it.isFinite() } ?: 0.0,
                ester = text(fields["ester"]).orEmpty(),
                instanceId = patchInstanceKey(extras["patchInstanceId"] ?: fields["id"]),
                removalFor = removalFor,
                mode = row.mode,
            )
        }
        val pairs = when (sourceApp) {
            ExternalTrackerSourceApp.OYAMA -> oyamaPatchRemovals(events)
            ExternalTrackerSourceApp.KIRA -> kiraPatchRemovals(events)
            ExternalTrackerSourceApp.TRANSMTF,
            ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE,
            -> transmtfPatchRemovals(events)
            ExternalTrackerSourceApp.NOMTF -> noMtfPatchRemovals(events)
        }
        // Only a removal row that parsed (a valid time, the first of its id) gives a time.
        val removalById = removals.associateBy { it.provenance.externalId }
        val paired = doses.map { dose ->
            val removal = pairs[dose.provenance.externalId]?.let { removalById[it.id] }
                ?.takeIf { dose.applicationType == MedicationApplicationType.PATCH_ON }
                ?.takeIf { it.appliedAtEpochMillis >= dose.appliedAtEpochMillis }
                ?: return@map dose
            pairedRemovalIds += removal.provenance.externalId
            dose.copy(patchRemovedAtEpochMillis = removal.appliedAtEpochMillis)
        }
        removals.filter { it.provenance.externalId !in pairedRemovalIds }.forEach { removal ->
            val externalId = removal.provenance.externalId
            warnings.addWarning(
                reason = ExternalImportWarningReason.MALFORMED_ROW,
                externalId = externalId,
                rowIndex = rows.firstOrNull { row -> row.row?.let(::rowId) == externalId }?.rowIndex,
                messageKey = ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED,
                message = "Skipped patch removal row that ends no imported patch.",
            )
        }
        return paired
    }

    // Transmtf compares instance ids as exact strings, including any whitespace.
    private fun patchInstanceKey(raw: Any?): String? = when (raw) {
        is String -> raw
        is Number -> raw.plainText()
        else -> null
    }

    // Only Oyama and Kira use patchWearH. Other sources can retain it in extras after an import. One that
    // ends past the dates the app keeps is none: no reminder can be stored for its end.
    private fun plannedPatchWearHours(
        sourceApp: ExternalTrackerSourceApp,
        timeH: Double,
        extras: Map<String, Any?>,
    ): Double? {
        if (!sourceApp.hasModes) return null
        return (extras["patchWearH"] as? Number)?.toDouble()?.takeIf { it > 0.0 && (timeH + it).isImportableTimeH() }
    }

    private fun patchHormone(sourceApp: ExternalTrackerSourceApp, fields: Map<String, Any?>): PatchHormone? {
        val compound = compoundTextFor(sourceApp, fields)
        if (sourceApp == ExternalTrackerSourceApp.NOMTF) {
            // HRT Recorder's eventAnalyte: its category, else that of its compound.
            when (text(fields["category"]).normalizedToken()) {
                "estradiol" -> return PatchHormone.E2
                "testosterone" -> return PatchHormone.T
                null, "" -> Unit
                else -> return null
            }
            if (!text(fields["recordOnlyMedication"]).isNullOrBlank() || antiandrogenKey(compound) != null) return null
            return if (estrogenCompound(compound) is CompoundMapping.Testosterone) PatchHormone.T else PatchHormone.E2
        }
        return when (estrogenCompound(compound)) {
            is CompoundMapping.Estrogen -> PatchHormone.E2
            is CompoundMapping.Testosterone -> PatchHormone.T
            else -> null
        }
    }

    private fun rowId(fields: Map<String, Any?>): String? =
        text(fields["id"]) ?: text(fields["uuid"]) ?: text(fields["key"])

    private fun parseNoMtfAntiandrogenOrRecordOnly(
        sourceApp: ExternalTrackerSourceApp,
        row: MedicationRow,
        fields: Map<String, Any?>,
        externalId: String,
        timeH: Double,
        route: ExternalRoute,
        warnings: MutableList<ExternalImportWarning>,
    ): NoMtfSpecialResult {
        val recordOnlyMedication = text(fields["recordOnlyMedication"])
        if (!recordOnlyMedication.isNullOrBlank()) {
            if (recordOnlyMedication.isFinasterideOrDutasteride()) {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.RECORD_ONLY_ANTIANDROGEN_UNSUPPORTED,
                    message = "Skipped unsupported record-only antiandrogen.",
                )
                return NoMtfSpecialResult.Skip
            }
            val medicationKey = antiandrogenKey(recordOnlyMedication)
            if (medicationKey == null) {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.NOMTF_RECORD_ONLY_UNSUPPORTED,
                    message = "Skipped unsupported record-only medication from NoMTF.",
                )
                return NoMtfSpecialResult.Skip
            }
            return parseAntiandrogenDose(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                route = route,
                medicationKey = medicationKey,
                row = row,
                fields = fields,
                warnings = warnings,
            ).toNoMtfResult()
        }

        val category = text(fields["category"]).normalizedToken()
        when (category) {
            null,
            "",
            "estradiol",
            -> return NoMtfSpecialResult.Continue

            "cpa" -> {
                return parseAntiandrogenDose(
                    sourceApp = sourceApp,
                    externalId = externalId,
                    timeH = timeH,
                    route = route,
                    medicationKey = MedicationKey.CYPROTERONE_ACETATE,
                    row = row,
                    fields = fields,
                    warnings = warnings,
                ).toNoMtfResult()
            }

            "antiandrogen" -> {
                val compound = compoundTextFor(sourceApp, fields)
                if (compound.isFinasterideOrDutasteride()) {
                    warnings.addWarning(
                        reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                        externalId = externalId,
                        rowIndex = row.rowIndex,
                        messageKey = ExternalImportWarningMessageKey.UNSUPPORTED_ANTIANDROGEN,
                        message = "Skipped unsupported antiandrogen.",
                    )
                    return NoMtfSpecialResult.Skip
                }
                val medicationKey = antiandrogenKey(compound)
                if (medicationKey == null) {
                    warnings.addWarning(
                        reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                        externalId = externalId,
                        rowIndex = row.rowIndex,
                        messageKey = ExternalImportWarningMessageKey.UNSUPPORTED_ANTIANDROGEN,
                        message = "Skipped unsupported antiandrogen.",
                    )
                    return NoMtfSpecialResult.Skip
                }
                return parseAntiandrogenDose(
                    sourceApp = sourceApp,
                    externalId = externalId,
                    timeH = timeH,
                    route = route,
                    medicationKey = medicationKey,
                    row = row,
                    fields = fields,
                    warnings = warnings,
                ).toNoMtfResult()
            }

            "testosterone" -> {
                val tCompound = estrogenCompound(compoundTextFor(sourceApp, fields))
                if (tCompound is CompoundMapping.Testosterone) {
                    return parseTestosteroneDose(
                        sourceApp = sourceApp,
                        externalId = externalId,
                        timeH = timeH,
                        route = route,
                        compoundKey = tCompound.key,
                        row = row,
                        fields = fields,
                        warnings = warnings,
                    ).toNoMtfResult()
                }
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_CATEGORY,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.TESTOSTERONE_MEDICATION_ROW,
                    message = "Skipped testosterone medication row.",
                )
                return NoMtfSpecialResult.Skip
            }

            else -> {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_CATEGORY,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.NOMTF_CATEGORY_UNSUPPORTED,
                    message = "Skipped medication row with unsupported NoMTF category.",
                )
                return NoMtfSpecialResult.Skip
            }
        }
    }

    private fun parseAntiandrogenDose(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        route: ExternalRoute,
        medicationKey: MedicationKey,
        row: MedicationRow,
        fields: Map<String, Any?>,
        warnings: MutableList<ExternalImportWarning>,
    ): ExternalImportCandidate.MedicationDose? {
        val applicationType = when (route) {
            ExternalRoute.ORAL -> MedicationApplicationType.ORAL
            ExternalRoute.SUBLINGUAL -> MedicationApplicationType.SUBLINGUAL
            else -> {
                warnings.addWarning(
                    reason = ExternalImportWarningReason.UNSUPPORTED_ROUTE,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    messageKey = ExternalImportWarningMessageKey.ANTIANDROGEN_UNSUPPORTED_ROUTE,
                    message = "Skipped antiandrogen row with unsupported route.",
                )
                return null
            }
        }
        val doseMg = positiveDoseMg(fields["doseMG"])
            ?: positiveDoseMg(fields["doseMg"])
            ?: positiveDoseMg(fields["dose"])
        if (doseMg == null) {
            warnings.addMalformed(
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.ANTIANDROGEN_INVALID_DOSE,
                message = "Skipped antiandrogen row with invalid dose.",
            )
            return null
        }

        val selection = MedicineSelection.Catalog(medicationKey)
        val preparation = MedicinePreparation.Pill(doseMg)
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        val compoundIdentity = medicationKey.name
        val identity = ImportedMedicineIdentity(
            identityKey = MedicineIdentityKey.external(
                sourceApp = sourceApp.storageValue,
                applicationType = applicationType,
                compound = compoundIdentity,
                doseKey = MedicineIdentityKey.importedDoseKey(preparation),
            ),
            displayName = medicationKey.displayName(),
            category = MedicationCategory.ANTIANDROGEN,
            selection = selection,
            preparation = preparation,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
        )
        return ExternalImportCandidate.MedicationDose(
            provenance = ExternalImportProvenance(sourceApp, externalId),
            appliedAtEpochMillis = epochMillisFromTimeH(timeH),
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            category = MedicationCategory.ANTIANDROGEN,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
            medicineIdentity = identity,
            equivalentE2Mg = null,
        )
    }

    // The drugs of Oyama and Kira with no hormone and no antiandrogen model of ours. One the app's
    // catalog has not got is a custom medication under its own name.
    private fun otherDrug(compoundText: String?, fields: Map<String, Any?>): MedicineSelection? {
        return when (compoundText.normalizedToken()) {
            "fin" -> MedicineSelection.Catalog(MedicationKey.FINASTERIDE)
            "dut" -> MedicineSelection.Catalog(MedicationKey.DUTASTERIDE)
            "rlx", "ralox" -> MedicineSelection.Catalog(MedicationKey.RALOXIFENE)
            "leup" -> MedicineSelection.Catalog(MedicationKey.LEUPRORELIN)
            "trip" -> MedicineSelection.Catalog(MedicationKey.TRIPTORELIN)
            "p4" -> MedicineSelection.Custom("Progesterone")
            "mpa" -> MedicineSelection.Custom("Medroxyprogesterone acetate")
            "net" -> MedicineSelection.Custom("Norethisterone")
            "ana" -> MedicineSelection.Custom("Anastrozole")
            "let" -> MedicineSelection.Custom("Letrozole")
            "exe" -> MedicineSelection.Custom("Exemestane")
            "custom" -> customName(fields["customName"])?.let(MedicineSelection::Custom)
            else -> null
        }
    }

    // As Oyama cleans it (sanitizeCustomName), in the form the app stores names in.
    private fun customName(value: Any?): String? = (value as? String)
        ?.replace(CONTROL_OR_SPACE_REGEX, " ")
        ?.trim()
        ?.take(CUSTOM_NAME_MAX)
        ?.trim()
        ?.toNfc()
        ?.takeIf(String::isNotBlank)

    private fun parseOtherDrugDose(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        route: ExternalRoute,
        selection: MedicineSelection,
        row: MedicationRow,
        fields: Map<String, Any?>,
        warnings: MutableList<ExternalImportWarning>,
    ): ExternalImportCandidate.MedicationDose? {
        val key = (selection as? MedicineSelection.Catalog)?.medicationKey
        val category = key?.category ?: MedicationCategory.CUSTOM
        val isDepot = category == MedicationCategory.GNRH_AGONIST
        // The app has no injected custom medication.
        if (route != if (isDepot) ExternalRoute.INJECTION else ExternalRoute.ORAL) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.UNSUPPORTED_ROUTE,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_UNSUPPORTED_ROUTE,
                message = "Skipped medication row with unsupported route.",
            )
            return null
        }
        val doseMg = positiveDoseMg(fields["doseMG"])
        if (doseMg == null) {
            warnings.addMalformed(
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.MEDICATION_INVALID_DOSE,
                message = "Skipped medication row with invalid dose.",
            )
            return null
        }
        val preparation = when {
            isDepot -> MedicinePreparation.InjectionSingleUseVial(doseMg)
            key == MedicationKey.DUTASTERIDE -> MedicinePreparation.Capsule(doseMg)
            else -> MedicinePreparation.Pill(doseMg)
        }
        val applicationType =
            if (isDepot) MedicationApplicationType.INJECTION else MedicationApplicationType.ORAL
        val doseInstruction = if (preparation is MedicinePreparation.Pill) {
            DoseInstruction.TabletFraction(1, 1)
        } else {
            DoseInstruction.WholeUnit
        }
        val name = (selection as? MedicineSelection.Custom)?.medicationName
        return ExternalImportCandidate.MedicationDose(
            provenance = ExternalImportProvenance(sourceApp, externalId),
            appliedAtEpochMillis = epochMillisFromTimeH(timeH),
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            category = category,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
            medicineIdentity = ImportedMedicineIdentity(
                identityKey = MedicineIdentityKey.external(
                    sourceApp = sourceApp.storageValue,
                    applicationType = applicationType,
                    compound = key?.name ?: "CUSTOM:${normalizeCustomMedicationName(name.orEmpty())}",
                    doseKey = MedicineIdentityKey.importedDoseKey(preparation),
                ),
                displayName = key?.displayName() ?: name.orEmpty(),
                category = category,
                selection = selection,
                preparation = preparation,
                applicationType = applicationType,
                doseInstruction = doseInstruction,
            ),
            equivalentE2Mg = null,
        )
    }

    private fun parseEstrogenDose(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        route: ExternalRoute,
        compoundKey: MedicationKey,
        row: MedicationRow,
        fields: Map<String, Any?>,
        warnings: MutableList<ExternalImportWarning>,
    ): ExternalImportCandidate.MedicationDose? {
        val extras = fields["extras"].asMap().orEmpty()
        val releaseRateMcgPerDay = extras.numberByKey("releaseRateUGPerDay")
            ?: extras.numberByKey("releaseRateMcgPerDay")
            ?: extras.numberByKey("releaseRate")
        val patchWearHours = plannedPatchWearHours(sourceApp, timeH, extras)
        val doseMg = number(fields["doseMG"])
            ?: number(fields["doseMg"])
            ?: number(fields["dose"])
            ?: number(fields["amountMg"])

        if (!isEstrogenCompatibleWithRoute(route, compoundKey)) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
                message = "Skipped estrogen row with a compound unsupported for its route.",
            )
            return null
        }

        if (route == ExternalRoute.PATCH_APPLY && releaseRateMcgPerDay != null && releaseRateMcgPerDay > 0.0) {
            return patchApplyCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                specification = MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(
                    releaseRateMcgPerDay,
                ),
                patchWearHours = patchWearHours,
            )
        }

        if (doseMg == null || !doseMg.isFinite() || doseMg <= 0.0) {
            warnings.addMalformed(
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.ESTROGEN_INVALID_DOSE,
                message = "Skipped estrogen row with invalid dose.",
            )
            return null
        }

        val equivalentE2Mg = equivalentE2Mg(
            sourceApp = sourceApp,
            route = route,
            compoundKey = compoundKey,
            doseMg = doseMg,
        )
        val administeredDoseMg = administeredDoseMg(
            sourceApp = sourceApp,
            route = route,
            compoundKey = compoundKey,
            doseMg = doseMg,
        )

        return when (route) {
            ExternalRoute.ORAL,
            ExternalRoute.SUBLINGUAL,
            -> pillCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                route = route,
                compoundKey = compoundKey,
                administeredDoseMg = administeredDoseMg,
                equivalentE2Mg = equivalentE2Mg,
            )

            ExternalRoute.INJECTION -> injectionCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                compoundKey = compoundKey,
                administeredDoseMg = administeredDoseMg,
                equivalentE2Mg = equivalentE2Mg,
            )

            ExternalRoute.GEL -> {
                warnIfGelSitePresent(
                    fields = fields,
                    extras = extras,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    warnings = warnings,
                )
                gelCandidate(
                    sourceApp = sourceApp,
                    externalId = externalId,
                    timeH = timeH,
                    appliedEstradiolMg = doseMg,
                )
            }

            ExternalRoute.PATCH_APPLY -> patchApplyCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                specification = MedicinePreparation.PatchSpecification.TotalMg(doseMg),
                patchWearHours = patchWearHours,
            )

            ExternalRoute.PATCH_REMOVE -> patchRemoveCandidate(sourceApp, externalId, timeH)
        }
    }

    private fun pillCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        route: ExternalRoute,
        compoundKey: MedicationKey,
        administeredDoseMg: Double,
        equivalentE2Mg: Double?,
    ): ExternalImportCandidate.MedicationDose {
        val applicationType = when (route) {
            ExternalRoute.ORAL -> MedicationApplicationType.ORAL
            ExternalRoute.SUBLINGUAL -> MedicationApplicationType.SUBLINGUAL
            else -> error("Unsupported pill route $route")
        }
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        val preparation = MedicinePreparation.Pill(administeredDoseMg)
        val identity = ImportedMedicineIdentity(
            identityKey = MedicineIdentityKey.external(
                sourceApp = sourceApp.storageValue,
                applicationType = applicationType,
                compound = compoundKey.name,
                doseKey = MedicineIdentityKey.importedDoseKey(preparation),
            ),
            displayName = compoundKey.displayName(),
            category = MedicationCategory.ESTRADIOL,
            selection = MedicineSelection.Catalog(compoundKey),
            preparation = preparation,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
        )
        return medicationCandidate(
            sourceApp = sourceApp,
            externalId = externalId,
            timeH = timeH,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
            medicineIdentity = identity,
            equivalentE2Mg = equivalentE2Mg,
        )
    }

    private fun injectionCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        compoundKey: MedicationKey,
        administeredDoseMg: Double,
        equivalentE2Mg: Double?,
    ): ExternalImportCandidate.MedicationDose {
        val doseInstruction = DoseInstruction.WholeUnit
        val preparation = MedicinePreparation.ImportedInjection(
            administeredMg = administeredDoseMg,
            ester = compoundKey,
        )
        val identity = ImportedMedicineIdentity(
            identityKey = MedicineIdentityKey.external(
                sourceApp = sourceApp.storageValue,
                applicationType = MedicationApplicationType.INJECTION,
                compound = compoundKey.name,
                doseKey = MedicineIdentityKey.importedDoseKey(preparation),
            ),
            displayName = EXTERNAL_TRACKER_DISPLAY_NAME,
            category = MedicationCategory.ESTRADIOL,
            selection = MedicineSelection.Custom(EXTERNAL_TRACKER_DISPLAY_NAME),
            preparation = preparation,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = doseInstruction,
        )
        return medicationCandidate(
            sourceApp = sourceApp,
            externalId = externalId,
            timeH = timeH,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = doseInstruction,
            medicineIdentity = identity,
            equivalentE2Mg = equivalentE2Mg,
        )
    }

    private fun gelCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        appliedEstradiolMg: Double,
    ): ExternalImportCandidate.MedicationDose {
        val doseInstruction = DoseInstruction.WholeUnit
        val preparation = MedicinePreparation.ImportedGel(appliedEstradiolMg)
        val identity = ImportedMedicineIdentity(
            identityKey = MedicineIdentityKey.external(
                sourceApp = sourceApp.storageValue,
                applicationType = MedicationApplicationType.GEL,
                compound = MedicationKey.ESTRADIOL.name,
                doseKey = MedicineIdentityKey.importedDoseKey(preparation),
            ),
            displayName = EXTERNAL_TRACKER_DISPLAY_NAME,
            category = MedicationCategory.ESTRADIOL,
            selection = MedicineSelection.Custom(EXTERNAL_TRACKER_DISPLAY_NAME),
            preparation = preparation,
            applicationType = MedicationApplicationType.GEL,
            doseInstruction = doseInstruction,
        )
        return medicationCandidate(
            sourceApp = sourceApp,
            externalId = externalId,
            timeH = timeH,
            applicationType = MedicationApplicationType.GEL,
            doseInstruction = doseInstruction,
            medicineIdentity = identity,
            equivalentE2Mg = appliedEstradiolMg,
        )
    }

    private fun patchApplyCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        specification: MedicinePreparation.PatchSpecification,
        patchWearHours: Double?,
    ): ExternalImportCandidate.MedicationDose {
        val doseInstruction = DoseInstruction.WholeUnit
        val preparation = MedicinePreparation.Patch(specification)
        val identity = ImportedMedicineIdentity(
            identityKey = MedicineIdentityKey.external(
                sourceApp = sourceApp.storageValue,
                applicationType = MedicationApplicationType.PATCH_ON,
                compound = MedicationKey.ESTRADIOL_PATCH.name,
                doseKey = MedicineIdentityKey.importedDoseKey(preparation),
            ),
            displayName = MedicationKey.ESTRADIOL_PATCH.displayName(),
            category = MedicationCategory.ESTRADIOL,
            selection = MedicineSelection.Catalog(MedicationKey.ESTRADIOL_PATCH),
            preparation = preparation,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = doseInstruction,
        )
        return medicationCandidate(
            sourceApp = sourceApp,
            externalId = externalId,
            timeH = timeH,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = doseInstruction,
            medicineIdentity = identity,
            equivalentE2Mg = null,
        ).copy(patchWearHours = patchWearHours)
    }

    private fun parseTestosteroneDose(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        route: ExternalRoute,
        compoundKey: MedicationKey,
        row: MedicationRow,
        fields: Map<String, Any?>,
        warnings: MutableList<ExternalImportWarning>,
    ): ExternalImportCandidate.MedicationDose? {
        val extras = fields["extras"].asMap().orEmpty()
        val releaseRateMcgPerDay = extras.numberByKey("releaseRateUGPerDay")
            ?: extras.numberByKey("releaseRateMcgPerDay")
            ?: extras.numberByKey("releaseRate")
        val patchWearHours = plannedPatchWearHours(sourceApp, timeH, extras)
        val doseMg = number(fields["doseMG"])
            ?: number(fields["doseMg"])
            ?: number(fields["dose"])
            ?: number(fields["amountMg"])
        val isSubcutaneous = subcutaneousFromRoute(fields)

        if (!isTestosteroneCompatibleWithRoute(route, compoundKey)) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.TESTOSTERONE_MEDICATION_ROW,
                message = "Skipped testosterone row with a compound unsupported for its route.",
            )
            return null
        }

        if (route == ExternalRoute.PATCH_REMOVE) {
            return patchRemoveCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                category = MedicationCategory.TESTOSTERONE,
            )
        }

        if (route == ExternalRoute.PATCH_APPLY && releaseRateMcgPerDay != null && releaseRateMcgPerDay > 0.0) {
            return testosteronePatchApplyCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                specification = MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(
                    releaseRateMcgPerDay,
                ),
                patchWearHours = patchWearHours,
            )
        }

        if (doseMg == null || !doseMg.isFinite() || doseMg <= 0.0) {
            warnings.addMalformed(
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.TESTOSTERONE_MEDICATION_ROW,
                message = "Skipped testosterone row with invalid dose.",
            )
            return null
        }

        val resolvedCompound = when (route) {
            ExternalRoute.GEL -> MedicationKey.TESTOSTERONE_GEL
            ExternalRoute.PATCH_APPLY -> MedicationKey.TESTOSTERONE_PATCH
            else -> compoundKey
        }
        val activeMg = equivalentE2Mg(
            sourceApp = sourceApp,
            route = route,
            compoundKey = resolvedCompound,
            doseMg = doseMg,
        )
        val administeredDoseMg = administeredDoseMg(
            sourceApp = sourceApp,
            route = route,
            compoundKey = resolvedCompound,
            doseMg = doseMg,
        )

        return when (route) {
            ExternalRoute.ORAL -> {
                val doseInstruction = DoseInstruction.WholeUnit
                val preparation = MedicinePreparation.Capsule(administeredDoseMg)
                val identity = ImportedMedicineIdentity(
                    identityKey = MedicineIdentityKey.external(
                        sourceApp = sourceApp.storageValue,
                        applicationType = MedicationApplicationType.ORAL,
                        compound = resolvedCompound.name,
                        doseKey = MedicineIdentityKey.importedDoseKey(preparation),
                    ),
                    displayName = resolvedCompound.displayName(),
                    category = MedicationCategory.TESTOSTERONE,
                    selection = MedicineSelection.Catalog(resolvedCompound),
                    preparation = preparation,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                )
                ExternalImportCandidate.MedicationDose(
                    provenance = ExternalImportProvenance(sourceApp, externalId),
                    appliedAtEpochMillis = epochMillisFromTimeH(timeH),
                    appliedAtTimeZoneId = ZoneId.systemDefault().id,
                    category = MedicationCategory.TESTOSTERONE,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    medicineIdentity = identity,
                    equivalentE2Mg = activeMg,
                )
            }

            ExternalRoute.INJECTION -> {
                val doseInstruction = DoseInstruction.WholeUnit
                val preparation = MedicinePreparation.ImportedInjection(
                    administeredMg = administeredDoseMg,
                    ester = resolvedCompound,
                )
                val identity = ImportedMedicineIdentity(
                    identityKey = MedicineIdentityKey.external(
                        sourceApp = sourceApp.storageValue,
                        applicationType = MedicationApplicationType.INJECTION,
                        compound = resolvedCompound.name,
                        doseKey = MedicineIdentityKey.importedDoseKey(preparation),
                    ),
                    displayName = EXTERNAL_TRACKER_DISPLAY_NAME,
                    category = MedicationCategory.TESTOSTERONE,
                    selection = MedicineSelection.Custom(EXTERNAL_TRACKER_DISPLAY_NAME),
                    preparation = preparation,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = doseInstruction,
                )
                ExternalImportCandidate.MedicationDose(
                    provenance = ExternalImportProvenance(sourceApp, externalId),
                    appliedAtEpochMillis = epochMillisFromTimeH(timeH),
                    appliedAtTimeZoneId = ZoneId.systemDefault().id,
                    category = MedicationCategory.TESTOSTERONE,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = doseInstruction,
                    medicineIdentity = identity,
                    equivalentE2Mg = activeMg,
                    isSubcutaneous = isSubcutaneous,
                )
            }

            ExternalRoute.GEL -> {
                warnIfGelSitePresent(
                    fields = fields,
                    extras = extras,
                    externalId = externalId,
                    rowIndex = row.rowIndex,
                    warnings = warnings,
                )
                val doseInstruction = DoseInstruction.WholeUnit
                val preparation = MedicinePreparation.ImportedGel(doseMg)
                val identity = ImportedMedicineIdentity(
                    identityKey = MedicineIdentityKey.external(
                        sourceApp = sourceApp.storageValue,
                        applicationType = MedicationApplicationType.GEL,
                        compound = MedicationKey.TESTOSTERONE_GEL.name,
                        doseKey = MedicineIdentityKey.importedDoseKey(preparation),
                    ),
                    displayName = EXTERNAL_TRACKER_DISPLAY_NAME,
                    category = MedicationCategory.TESTOSTERONE,
                    selection = MedicineSelection.Custom(EXTERNAL_TRACKER_DISPLAY_NAME),
                    preparation = preparation,
                    applicationType = MedicationApplicationType.GEL,
                    doseInstruction = doseInstruction,
                )
                ExternalImportCandidate.MedicationDose(
                    provenance = ExternalImportProvenance(sourceApp, externalId),
                    appliedAtEpochMillis = epochMillisFromTimeH(timeH),
                    appliedAtTimeZoneId = ZoneId.systemDefault().id,
                    category = MedicationCategory.TESTOSTERONE,
                    applicationType = MedicationApplicationType.GEL,
                    doseInstruction = doseInstruction,
                    medicineIdentity = identity,
                    equivalentE2Mg = doseMg,
                )
            }

            ExternalRoute.PATCH_APPLY -> testosteronePatchApplyCandidate(
                sourceApp = sourceApp,
                externalId = externalId,
                timeH = timeH,
                specification = MedicinePreparation.PatchSpecification.TotalMg(doseMg),
                patchWearHours = patchWearHours,
            )

            ExternalRoute.PATCH_REMOVE,
            ExternalRoute.SUBLINGUAL,
            -> null
        }
    }

    private fun testosteronePatchApplyCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        specification: MedicinePreparation.PatchSpecification,
        patchWearHours: Double?,
    ): ExternalImportCandidate.MedicationDose {
        val doseInstruction = DoseInstruction.WholeUnit
        val preparation = MedicinePreparation.Patch(specification)
        val identity = ImportedMedicineIdentity(
            identityKey = MedicineIdentityKey.external(
                sourceApp = sourceApp.storageValue,
                applicationType = MedicationApplicationType.PATCH_ON,
                compound = MedicationKey.TESTOSTERONE_PATCH.name,
                doseKey = MedicineIdentityKey.importedDoseKey(preparation),
            ),
            displayName = MedicationKey.TESTOSTERONE_PATCH.displayName(),
            category = MedicationCategory.TESTOSTERONE,
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_PATCH),
            preparation = preparation,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = doseInstruction,
        )
        return ExternalImportCandidate.MedicationDose(
            provenance = ExternalImportProvenance(sourceApp, externalId),
            appliedAtEpochMillis = epochMillisFromTimeH(timeH),
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            category = MedicationCategory.TESTOSTERONE,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = doseInstruction,
            medicineIdentity = identity,
            equivalentE2Mg = null,
            patchWearHours = patchWearHours,
        )
    }

    /**
     * Whether an imported injection was subcutaneous, from the route alone.
     * Oyama exports SC as its own `sc` route (`src/domain/transmasc/t-sc.ts`),
     * and its `extras` is a closed map of numeric keys with no route detail,
     * so `injection` means intramuscular.
     */
    private fun subcutaneousFromRoute(fields: Map<String, Any?>): Boolean? {
        return when (routeToken(fields)) {
            "sc", "subq", "subcutaneous", "subcut" -> true
            "injection", "inject", "injected" -> false
            else -> null
        }
    }

    private fun isTestosteroneCompatibleWithRoute(
        route: ExternalRoute,
        compoundKey: MedicationKey,
    ): Boolean {
        return when (route) {
            ExternalRoute.ORAL -> compoundKey == MedicationKey.TESTOSTERONE_UNDECYLATE
            ExternalRoute.SUBLINGUAL -> false
            ExternalRoute.INJECTION -> compoundKey in setOf(
                MedicationKey.TESTOSTERONE_CYPIONATE,
                MedicationKey.TESTOSTERONE_ENANTHATE,
                MedicationKey.TESTOSTERONE_UNDECYLATE,
            )
            ExternalRoute.GEL,
            ExternalRoute.PATCH_APPLY,
            -> compoundKey == MedicationKey.TESTOSTERONE_GEL || compoundKey == MedicationKey.TESTOSTERONE_PATCH
            ExternalRoute.PATCH_REMOVE -> true
        }
    }

    private fun patchRemoveCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        category: MedicationCategory = MedicationCategory.ESTRADIOL,
    ): ExternalImportCandidate.MedicationDose {
        return ExternalImportCandidate.MedicationDose(
            provenance = ExternalImportProvenance(sourceApp, externalId),
            appliedAtEpochMillis = epochMillisFromTimeH(timeH),
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            category = category,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            medicineIdentity = null,
            equivalentE2Mg = null,
        )
    }

    private fun medicationCandidate(
        sourceApp: ExternalTrackerSourceApp,
        externalId: String,
        timeH: Double,
        applicationType: MedicationApplicationType,
        doseInstruction: DoseInstruction,
        medicineIdentity: ImportedMedicineIdentity?,
        equivalentE2Mg: Double?,
    ): ExternalImportCandidate.MedicationDose {
        return ExternalImportCandidate.MedicationDose(
            provenance = ExternalImportProvenance(sourceApp, externalId),
            appliedAtEpochMillis = epochMillisFromTimeH(timeH),
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            category = MedicationCategory.ESTRADIOL,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
            medicineIdentity = medicineIdentity,
            equivalentE2Mg = equivalentE2Mg,
        )
    }

    private fun parseLabResult(
        sourceApp: ExternalTrackerSourceApp,
        row: LabRow,
        warnings: MutableList<ExternalImportWarning>,
        seenExternalIds: MutableSet<String>,
        seenPanelAnalytes: MutableSet<Pair<Long, BloodAnalyteKey>>,
    ): ExternalImportCandidate.LabResult? {
        val fields = row.row
        if (fields == null) {
            warnings.addMalformed(
                externalId = null,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_NON_OBJECT_ROW,
                message = "Skipped non-object lab row.",
            )
            return null
        }
        val externalId = text(fields["id"]) ?: text(fields["uuid"]) ?: text(fields["key"])
        if (externalId.isNullOrBlank()) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.MISSING_EXTERNAL_ID,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_MISSING_ID,
                message = "Skipped lab row without an external id.",
            )
            return null
        }
        if (!seenExternalIds.add(externalId)) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.DUPLICATE_EXTERNAL_ID,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_DUPLICATE_ID,
                message = "Skipped duplicate lab row external id.",
            )
            return null
        }

        val timeH = number(fields["timeH"])
        val value = number(fields["concValue"]) ?: number(fields["value"])
        val unit = unitFrom(text(fields["unit"]) ?: text(fields["units"]))
        if (timeH == null || !timeH.isImportableTimeH() || value == null || !value.isFinite() || unit == null) {
            warnings.addMalformed(
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_MALFORMED,
                message = "Skipped malformed lab row.",
            )
            return null
        }

        val analyte = if (sourceApp == ExternalTrackerSourceApp.KIRA) {
            kiraAnalyte(text(fields["analyte"]), unit)
        } else {
            analyteForLab(sourceApp, unit)
        }
        if (analyte == null) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_AMBIGUOUS_ANALYTE_UNIT,
                message = "Skipped lab row with ambiguous analyte unit.",
            )
            return null
        }

        val panelKey = epochMillisFromTimeH(timeH)
        if (!seenPanelAnalytes.add(panelKey to analyte)) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.DUPLICATE_LAB_RESULT,
                externalId = externalId,
                rowIndex = row.rowIndex,
                messageKey = ExternalImportWarningMessageKey.LAB_DUPLICATE_ANALYTE_PANEL,
                message = "Skipped duplicate analyte result in the same panel.",
            )
            return null
        }

        return ExternalImportCandidate.LabResult(
            provenance = ExternalImportProvenance(sourceApp, externalId),
            panelProvenance = ExternalImportPanelProvenance(sourceApp, panelKey),
            collectedAtEpochMillis = panelKey,
            collectedAtTimeZoneId = ZoneId.systemDefault().id,
            analyteKey = analyte,
            unitKey = unit,
            value = value,
        )
    }

    // Kira names the hormone, and goes by the name where the unit is of the other one. The value
    // then has no unit to trust, so the row is skipped, as one named "unknown" is. A file from
    // before the name was added goes by the unit, as Kira's own import offers.
    private fun kiraAnalyte(name: String?, unit: BloodUnitKey): BloodAnalyteKey? {
        val byUnit = analyteForLab(ExternalTrackerSourceApp.OYAMA, unit)
        return when (name) {
            null -> byUnit
            "E2" -> BloodAnalyteKey.E2.takeIf { it == byUnit }
            "T" -> BloodAnalyteKey.T.takeIf { it == byUnit }
            "prolactin" -> BloodAnalyteKey.PRL
            "lh" -> BloodAnalyteKey.LH
            "fsh" -> BloodAnalyteKey.FSH
            else -> null
        }?.takeIf { BloodTestCatalog.isUnitAllowed(it, unit) }
    }

    private fun analyteForLab(
        sourceApp: ExternalTrackerSourceApp,
        unit: BloodUnitKey,
    ): BloodAnalyteKey? {
        if (
            sourceApp == ExternalTrackerSourceApp.NOMTF ||
            sourceApp == ExternalTrackerSourceApp.TRANSMTF ||
            sourceApp == ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE
        ) {
            return when (unit) {
                BloodUnitKey.PG_ML,
                BloodUnitKey.PMOL_L,
                -> BloodAnalyteKey.E2

                else -> null
            }
        }
        if (sourceApp == ExternalTrackerSourceApp.OYAMA) {
            // Its lab form saves an estradiol and a testosterone value in either mode
            // (LabResultForm.tsx), so the unit names the hormone, not the mode the row sits in.
            return when (unit) {
                BloodUnitKey.PG_ML,
                BloodUnitKey.PMOL_L,
                -> BloodAnalyteKey.E2

                BloodUnitKey.NG_DL,
                BloodUnitKey.NG_ML,
                BloodUnitKey.NMOL_L,
                -> BloodAnalyteKey.T

                else -> null
            }
        }
        return BloodAnalyteKey.E2
    }

    private fun equivalentE2Mg(
        sourceApp: ExternalTrackerSourceApp,
        route: ExternalRoute,
        compoundKey: MedicationKey,
        doseMg: Double,
    ): Double? {
        return when (route) {
            ExternalRoute.ORAL,
            ExternalRoute.SUBLINGUAL,
            ExternalRoute.INJECTION,
            -> if (sourceApp == ExternalTrackerSourceApp.NOMTF) {
                doseMg
            } else {
                doseMg * requireNotNull(DoseInstructionCalculator.e2EquivalenceRatio(compoundKey))
            }

            ExternalRoute.GEL -> doseMg
            ExternalRoute.PATCH_APPLY,
            ExternalRoute.PATCH_REMOVE,
            -> null
        }
    }

    private fun administeredDoseMg(
        sourceApp: ExternalTrackerSourceApp,
        route: ExternalRoute,
        compoundKey: MedicationKey,
        doseMg: Double,
    ): Double {
        if (
            sourceApp == ExternalTrackerSourceApp.NOMTF &&
            route in setOf(ExternalRoute.ORAL, ExternalRoute.SUBLINGUAL, ExternalRoute.INJECTION)
        ) {
            val ratio = requireNotNull(DoseInstructionCalculator.e2EquivalenceRatio(compoundKey))
            return doseMg / ratio
        }
        return doseMg
    }

    private fun compoundTextFor(
        sourceApp: ExternalTrackerSourceApp,
        row: Map<String, Any?>,
    ): String? {
        return if (sourceApp == ExternalTrackerSourceApp.NOMTF) {
            text(row["compound"]) ?: text(row["ester"]) ?: text(row["medicationKey"])
        } else {
            text(row["ester"]) ?: text(row["compound"]) ?: text(row["medicationKey"])
        }
    }

    private fun warnIfGelSitePresent(
        fields: Map<String, Any?>,
        extras: Map<String, Any?>,
        externalId: String,
        rowIndex: Int,
        warnings: MutableList<ExternalImportWarning>,
    ) {
        // Oyama and Kira write gelSite on every gel row, as an index: 0 arm, 1 thigh, 2 scrotal, and
        // in Kira 3 abdomen. The level differs only for scrotal, so the others lose nothing here.
        val siteIndex = number(extras.valueByKey("gelSite")) ?: number(fields.valueByKey("gelSite"))
        if (siteIndex != null && (siteIndex < 1.5 || siteIndex >= 2.5)) return
        val siteValue = text(extras.valueByKey("gelSite"))
            ?: text(extras.valueByKey("site"))
            ?: text(extras.valueByKey("applicationSite"))
            ?: text(extras.valueByKey("gelApplicationSite"))
            ?: text(fields.valueByKey("gelSite"))
            ?: text(fields.valueByKey("site"))
            ?: text(fields.valueByKey("applicationSite"))
            ?: text(fields.valueByKey("gelApplicationSite"))
        if (siteValue != null) {
            warnings.addWarning(
                reason = ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED,
                externalId = externalId,
                rowIndex = rowIndex,
                messageKey = ExternalImportWarningMessageKey.GEL_APPLICATION_SITE_IGNORED,
                message = "Gel application site was not imported.",
            )
        }
    }

    private fun routeToken(fields: Map<String, Any?>): String? =
        (text(fields["route"]) ?: text(fields["type"]) ?: text(fields["applicationType"]))
            .normalizedToken()

    private fun routeFrom(value: String?): ExternalRoute? {
        return when (value.normalizedToken()) {
            "oral" -> ExternalRoute.ORAL
            "sublingual" -> ExternalRoute.SUBLINGUAL
            "injection",
            "inject",
            "injected",
            -> ExternalRoute.INJECTION

            // Oyama's own route for a subcutaneous injection. Estradiol has no
            // SC model here, so an E2 row maps to the IM path either way; a
            // testosterone row carries the flag from subcutaneousFromRoute.
            "sc",
            "subq",
            "subcutaneous",
            "subcut",
            -> ExternalRoute.INJECTION

            "gel" -> ExternalRoute.GEL
            "patchapply",
            "patchon",
            -> ExternalRoute.PATCH_APPLY

            "patchremove",
            "patchoff",
            -> ExternalRoute.PATCH_REMOVE

            else -> null
        }
    }

    private fun estrogenCompound(value: String?): CompoundMapping? {
        return when (value.normalizedToken()) {
            "e2",
            "estradiol",
            -> CompoundMapping.Estrogen(MedicationKey.ESTRADIOL)

            "ev",
            "estradiolvalerate",
            -> CompoundMapping.Estrogen(MedicationKey.ESTRADIOL_VALERATE)

            "eb",
            "estradiolbenzoate",
            -> CompoundMapping.Estrogen(MedicationKey.ESTRADIOL_BENZOATE)

            "ec",
            "estradiolcypionate",
            -> CompoundMapping.Estrogen(MedicationKey.ESTRADIOL_CYPIONATE)

            "en",
            "estradiolenanthate",
            -> CompoundMapping.Estrogen(MedicationKey.ESTRADIOL_ENANTHATE)

            "eu",
            "estradiolundecylate",
            "estradiolundecanoate",
            -> CompoundMapping.Estrogen(MedicationKey.ESTRADIOL_UNDECYLATE)

            "epp" -> CompoundMapping.UnsupportedEstrogen

            "t",
            "testosterone",
            -> CompoundMapping.Testosterone(MedicationKey.TESTOSTERONE_GEL)

            "tc",
            "testosteronecypionate",
            -> CompoundMapping.Testosterone(MedicationKey.TESTOSTERONE_CYPIONATE)

            "te",
            "testosteroneenanthate",
            -> CompoundMapping.Testosterone(MedicationKey.TESTOSTERONE_ENANTHATE)

            "tu",
            "testosteroneundecanoate",
            -> CompoundMapping.Testosterone(MedicationKey.TESTOSTERONE_UNDECYLATE)

            null,
            "",
            -> null

            else -> CompoundMapping.UnsupportedOther
        }
    }

    private fun antiandrogenKey(value: String?): MedicationKey? {
        return when (value.normalizedToken()) {
            "cpa",
            "cyproterone",
            "cyproteroneacetate",
            -> MedicationKey.CYPROTERONE_ACETATE

            "spiro",
            "spironolactone",
            -> MedicationKey.SPIRONOLACTONE

            "bica",
            "bical",
            "bicalutamide",
            -> MedicationKey.BICALUTAMIDE

            else -> null
        }
    }

    private fun isEstrogenCompatibleWithRoute(
        route: ExternalRoute,
        compoundKey: MedicationKey,
    ): Boolean {
        return when (route) {
            ExternalRoute.ORAL,
            ExternalRoute.SUBLINGUAL,
            -> compoundKey == MedicationKey.ESTRADIOL ||
                    compoundKey == MedicationKey.ESTRADIOL_VALERATE

            ExternalRoute.INJECTION -> compoundKey in setOf(
                MedicationKey.ESTRADIOL,
                MedicationKey.ESTRADIOL_VALERATE,
                MedicationKey.ESTRADIOL_BENZOATE,
                MedicationKey.ESTRADIOL_CYPIONATE,
                MedicationKey.ESTRADIOL_ENANTHATE,
                MedicationKey.ESTRADIOL_UNDECYLATE,
            )

            ExternalRoute.GEL,
            ExternalRoute.PATCH_APPLY,
            -> compoundKey == MedicationKey.ESTRADIOL

            ExternalRoute.PATCH_REMOVE -> true
        }
    }

    private fun unitFrom(value: String?): BloodUnitKey? {
        return when (value.normalizedToken()) {
            "pgml" -> BloodUnitKey.PG_ML
            "ngml" -> BloodUnitKey.NG_ML
            "ngdl" -> BloodUnitKey.NG_DL
            "pmoll" -> BloodUnitKey.PMOL_L
            "nmoll" -> BloodUnitKey.NMOL_L
            "miul" -> BloodUnitKey.MIU_L
            "miuml" -> BloodUnitKey.MIU_ML
            "iul" -> BloodUnitKey.IU_L
            else -> null
        }
    }

    private fun positiveDoseMg(value: Any?): Double? {
        val dose = number(value) ?: return null
        return dose.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun epochMillisFromTimeH(value: Double): Long =
        round(value * 3_600_000.0).toLong()

    // A time in seconds or milliseconds read as hours lands in the year 200,000 or later; the
    // app keeps dates in years 0001 to 9999.
    private fun Double.isImportableTimeH(): Boolean =
        isFinite() && this >= IMPORTABLE_TIME_H_MIN && this <= IMPORTABLE_TIME_H_MAX

    private fun MutableList<ExternalImportWarning>.addMalformed(
        externalId: String?,
        rowIndex: Int?,
        messageKey: ExternalImportWarningMessageKey,
        message: String,
    ) {
        addWarning(
            reason = ExternalImportWarningReason.MALFORMED_ROW,
            externalId = externalId,
            rowIndex = rowIndex,
            messageKey = messageKey,
            message = message,
        )
    }

    private fun MutableList<ExternalImportWarning>.addWarning(
        reason: ExternalImportWarningReason,
        externalId: String?,
        rowIndex: Int?,
        messageKey: ExternalImportWarningMessageKey,
        message: String,
    ) {
        add(
            ExternalImportWarning(
                reason = reason,
                externalId = externalId?.takeIf { id -> id.isNotBlank() },
                rowIndex = rowIndex,
                message = message,
                messageKey = messageKey,
            )
        )
    }

    private fun MedicationKey.displayName(): String {
        return name.lowercase(Locale.ROOT)
            .split("_")
            .joinToString(" ") { part -> part.replaceFirstChar { char -> char.titlecase(Locale.ROOT) } }
    }

    private fun String?.isFinasterideOrDutasteride(): Boolean {
        return when (normalizedToken()) {
            "finasteride",
            "dutasteride",
            -> true

            else -> false
        }
    }

    private fun Map<String, Any?>.hasAny(vararg keys: String): Boolean {
        return keys.any { key -> containsKey(key) }
    }

    private fun Map<String, Any?>.numberByKey(key: String): Double? {
        return number(valueByKey(key))
    }

    private fun Map<String, Any?>.valueByKey(key: String): Any? {
        return entries.firstOrNull { (entryKey, _) -> entryKey.equals(key, ignoreCase = true) }?.value
    }

    private fun metadataValue(
        root: Map<String, Any?>,
        key: String,
    ): String? {
        return text(root["meta"].asMap()?.valueByKey(key))
    }

    // Moshi decodes every JSON object as a Map with String keys, so a checked
    // cast suffices; rebuilding a filtered copy on each call (asMap runs many
    // times over the same nodes during detection and per-row field access) only
    // adds allocations and GC pressure.
    @Suppress("UNCHECKED_CAST")
    private fun Any?.asMap(): Map<String, Any?>? = this as? Map<String, Any?>

    private fun Any?.asList(): List<Any?>? = this as? List<Any?>

    private fun text(value: Any?): String? {
        return when (value) {
            is String -> value.trim()
            // Moshi decodes every JSON number as Double, so a numeric id like
            // {"id": 1042} would otherwise stringify as "1042.0" and a numeric
            // token as "0.0". Render an integral value without the trailing ".0"
            // so external-id dedup keys stay stable. (Values beyond 2^53 already
            // lost precision when Moshi parsed them, which no formatting recovers.)
            is Number -> value.plainText()
            // A JSON boolean is never a valid id or text field. Stringifying it to
            // "true"/"false" would mint a meaningless provenance id and collide in
            // the external-id dedup set with a row legitimately keyed "true"/"false",
            // silently dropping it. Treat it as absent.
            else -> null
        }?.takeIf { text -> text.isNotBlank() }
    }

    private fun Number.plainText(): String {
        val asDouble = toDouble()
        return if (asDouble.isFinite() && asDouble == asDouble.toLong().toDouble()) {
            asDouble.toLong().toString()
        } else {
            toString()
        }
    }

    private fun number(value: Any?): Double? {
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
    }

    private fun Any?.isNotEncryptedFlag(): Boolean {
        return when (this) {
            is Boolean -> !this
            is String -> equals("false", ignoreCase = true)
            else -> false
        }
    }

    private fun String?.normalizedToken(): String? {
        return this?.lowercase(Locale.ROOT)?.replace(NON_ALPHANUMERIC_REGEX, "")
    }

    private data class MedicationRow(
        val row: Map<String, Any?>?,
        val rowIndex: Int,
        val mode: String? = null,
    )

    private data class LabRow(
        val row: Map<String, Any?>?,
        val rowIndex: Int,
    )

    private enum class ExternalRoute {
        ORAL,
        SUBLINGUAL,
        INJECTION,
        GEL,
        PATCH_APPLY,
        PATCH_REMOVE,
    }

    private sealed interface CompoundMapping {
        data class Estrogen(val key: MedicationKey) : CompoundMapping
        data class Testosterone(val key: MedicationKey) : CompoundMapping
        data object UnsupportedEstrogen : CompoundMapping
        data object UnsupportedOther : CompoundMapping
    }

    private sealed interface NoMtfSpecialResult {
        data object Continue : NoMtfSpecialResult
        data object Skip : NoMtfSpecialResult
        data class Dose(val dose: ExternalImportCandidate.MedicationDose) : NoMtfSpecialResult
    }

    private fun ExternalImportCandidate.MedicationDose?.toNoMtfResult(): NoMtfSpecialResult {
        return if (this == null) {
            NoMtfSpecialResult.Skip
        } else {
            NoMtfSpecialResult.Dose(this)
        }
    }

    private companion object {
        private const val EXTERNAL_TRACKER_DISPLAY_NAME = "External tracker"

        // Compiled once and reused: normalizedToken() runs for many fields on
        // every medication and lab row, so recompiling this per call would
        // rebuild the same immutable pattern thousands of times per import.
        private val NON_ALPHANUMERIC_REGEX = Regex("[^a-z0-9]")
        private val CONTROL_OR_SPACE_REGEX = Regex("[\\u0000-\\u001f\\u007f\\s]+")
    }
}

private val IMPORTABLE_TIME_H_MIN =
    LocalDate.of(1, 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC) / 3_600.0
private val IMPORTABLE_TIME_H_MAX =
    LocalDate.of(9999, 12, 31).atStartOfDay().toEpochSecond(ZoneOffset.UTC) / 3_600.0

private const val OYAMA_COMPLETE_BACKUP_FORMAT = "oyama-hrt-complete-backup"

// Kira's docs/hrt-import-export-protocol.md: `version` of a flat transfer, `meta.version` of its own export.
private const val KIRA_FORMAT = "kira-hrt"
private const val KIRA_MAX_VERSION = 1.0
private const val KIRA_MAX_META_VERSION = 3.0

// The tests a Kira lab row can hold beside its hormone, with the unit Kira keeps each in.
private val KIRA_TESTS = listOf("prolactin" to "ng/ml", "lh" to "iu/l", "fsh" to "iu/l")
private val KIRA_UNSUPPORTED_TESTS = listOf("alt", "ast", "potassium")

private fun kiraLabId(sourceId: String): String = sourceId.replace("#", "##")

/** The id Kira gave the lab row [labId] was made from; null for one of the draw's other tests, "<id>#lh". */
internal fun kiraSourceLabId(labId: String): String? =
    if (labId.count { it == '#' } % 2 == 0) labId.replace("##", "#") else null

private const val CUSTOM_NAME_MAX = 80

// Oyama and its fork keep feminizing and masculinizing records apart, under `modes`.
private val ExternalTrackerSourceApp.hasModes: Boolean
    get() = this == ExternalTrackerSourceApp.OYAMA || this == ExternalTrackerSourceApp.KIRA
