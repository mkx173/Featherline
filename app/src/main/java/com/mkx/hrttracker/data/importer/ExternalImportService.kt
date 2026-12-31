package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.data.local.BloodTestDao
import com.mkx.hrttracker.data.local.BloodTestPanelEntity
import com.mkx.hrttracker.data.local.BloodTestResultEntity
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationLogDao
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.local.MedicineEntity
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.toEntity
import com.mkx.hrttracker.data.repository.toMedicineModelStrict
import com.mkx.hrttracker.data.repository.toStorageFields
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGelApplicationArea
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.medication.patchWearEndsAt
import com.mkx.hrttracker.model.medication.removalsEndingPatches
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ExternalImportService"

@Singleton
class ExternalImportService @Inject constructor(
    private val parser: ExternalImportParser,
    private val databaseHolder: DatabaseHolder,
    private val homeSnapshotRepository: HomeSnapshotRepository,
    private val diagnosticsLogger: AppDiagnosticsLogger,
) {
    suspend fun buildPreview(
        json: String,
        now: Instant = Instant.now(),
        source: ImportSource? = null,
    ): ExternalImportPreview {
        val parseResult = parser.parse(json, source)
        val database = databaseHolder.get()
        val sourceApp = parseResult.sourceApp.storageValue
        val medicationDao = database.medicationLogDao()
        val medicineDao = database.medicineDao()
        val bloodTestDao = database.bloodTestDao()

        // Bulk-load the existing imported rows once rather than querying per
        // dose and per medicine identity: a preview of N doses across K
        // medicines must not fan out into N+K round-trips on the preview path.
        val existingEntriesByExternalId = medicationDao.getImportedEntries(sourceApp)
            .mapNotNull { entry -> entry.importExternalId?.let { externalId -> externalId to entry } }
            .toMap()

        val distinctIdentities = parseResult.distinctMedicineIdentities()
        val existingMedicinesByIdentityKey = medicineDao
            .getImportedByIdentityKeys(distinctIdentities.map { identity -> identity.identityKey })
            .associateBy { medicine -> medicine.identityKey }
        val (importedMedicinesToReuse, importedMedicinesToCreate) =
            distinctIdentities.partition { identity ->
                identity.identityKey in existingMedicinesByIdentityKey
            }

        // Classify medication rows with the same pass commit uses, so the review
        // summary's created/updated/unchanged tally can never disagree with what
        // commit reports. Preview resolves only already-existing medicines, so a
        // dose that introduces a new medicine has no uuid here and is never counted
        // unchanged — which matches commit's conclusion once it assigns that
        // medicine a fresh uuid that cannot equal the stored row.
        val medicationPlan = planMedicationImport(
            doses = parseResult.medicationDoses,
            existingEntriesByExternalId = existingEntriesByExternalId,
            medicineUuidByIdentityKey = existingMedicinesByIdentityKey
                .mapValues { (_, medicine) -> medicine.uuid },
            sourceApp = sourceApp,
            pairedPatchRemovalExternalIds = parseResult.pairedPatchRemovalExternalIds,
            patchRemovalExternalIds = parseResult.patchRemovalExternalIds,
            patchRecords = medicationDao.patchRecordsFor(
                parseResult.pairedPatchRemovalExternalIds,
                existingEntriesByExternalId,
            ),
        )

        // Run the same reconciliation commit uses, as a read-only dry run that
        // writes nothing, so the review summary's lab tally can never disagree
        // with what the commit actually does (one algorithm, not two hand-synced
        // count implementations).
        val labPlan = planLabReconciliation(
            bloodTestDao = bloodTestDao,
            sourceApp = sourceApp,
            labResults = parseResult.labResults,
            droppedExternalIds = parseResult.droppedLabExternalIds,
            nowEpochMillis = now.toEpochMilli(),
        )

        logPreviewWarnings(
            sourceApp = parseResult.sourceApp,
            warnings = parseResult.warnings,
        )

        return ExternalImportPreview(
            parseResult = parseResult,
            sourceAppLabel = parseResult.sourceApp.label,
            medicationRowsToCreate = medicationPlan.created,
            medicationRowsToUpdate = medicationPlan.updated,
            medicationRowsUnchanged = medicationPlan.unchanged,
            medicationRowsToRemove = medicationPlan.entryUuidsToDelete.size,
            labRowsToCreate = labPlan.created,
            labRowsToUpdate = labPlan.updated,
            labRowsUnchanged = labPlan.unchanged,
            labRowsToRemove = labPlan.resultUuidsToDelete.size,
            importedMedicinesToCreate = importedMedicinesToCreate,
            importedMedicinesToReuse = importedMedicinesToReuse,
            warnings = parseResult.warnings,
            overlap = overlapWithSiblingSource(
                parseResult = parseResult,
                ownDoseIds = existingEntriesByExternalId.keys,
                createdLabIds = labPlan.createdExternalIds,
                database = database,
            ),
            rowsAlreadyInApp = rowsAlreadyInApp(
                parseResult = parseResult,
                ownDoseIds = existingEntriesByExternalId.keys,
                createdLabIds = labPlan.createdExternalIds,
                database = database,
            ),
        )
    }

    /**
     * New rows of a Kira file whose ids are those of records in the app. Kira reads a Featherline
     * backup and keeps each record's uuid as its id: a dose's, and a panel's for its first hormone
     * ("<uuid>-t" or "<uuid>-e2" for a second, featherlineBackup.ts, 2.6.4). Its own file then
     * brings the same records back as new ones.
     */
    private suspend fun rowsAlreadyInApp(
        parseResult: ExternalImportParseResult,
        ownDoseIds: Set<String>,
        createdLabIds: List<String>,
        database: HrtTrackerDatabase,
    ): Int {
        if (parseResult.sourceApp != ExternalTrackerSourceApp.KIRA) return 0
        val doseIds = parseResult.medicationDoses.map { it.provenance.externalId }.filter { it !in ownDoseIds }
        // Kira's id of the row, also for one of its other tests, "<id>#lh".
        val panelIds = createdLabIds.mapNotNull { kiraSourceLabId(it) ?: kiraSourceLabId(it.substringBeforeLast('#')) }
            .map { it.removeSuffix("-t").removeSuffix("-e2") }
        if (doseIds.isEmpty() && panelIds.isEmpty()) return 0
        val entryUuids = database.medicationLogDao().getEntries().mapTo(hashSetOf()) { it.uuid }
        val panelUuids = database.bloodTestDao().getPanels().mapTo(hashSetOf()) { it.panel.uuid }
        return doseIds.count { it in entryUuids } + panelIds.count { it in panelUuids }
    }

    private suspend fun overlapWithSiblingSource(
        parseResult: ExternalImportParseResult,
        ownDoseIds: Set<String>,
        createdLabIds: List<String>,
        database: HrtTrackerDatabase,
    ): ExternalImportOverlap? {
        val source = parseResult.sourceApp
        val sibling = when (source) {
            ExternalTrackerSourceApp.KIRA -> ExternalTrackerSourceApp.OYAMA
            ExternalTrackerSourceApp.OYAMA -> ExternalTrackerSourceApp.KIRA
            else -> return null
        }
        // As the trackers have them: Kira's lab ids are stored in a form of ours.
        fun List<String>.labIdsIn(app: ExternalTrackerSourceApp) =
            if (app == ExternalTrackerSourceApp.KIRA) mapNotNull(::kiraSourceLabId) else this

        val siblingDoseIds = database.medicationLogDao().getImportedEntries(sibling.storageValue)
            .mapNotNullTo(hashSetOf()) { it.importExternalId }
        val siblingLabIds = database.bloodTestDao().getImportedResults(sibling.storageValue)
            .mapNotNull { it.importExternalId }.labIdsIn(sibling).toSet()
        val rows = parseResult.medicationDoses.map { it.provenance.externalId }
            .count { it !in ownDoseIds && it in siblingDoseIds } +
            createdLabIds.labIdsIn(source).count { it in siblingLabIds }
        return if (rows > 0) ExternalImportOverlap(sibling.label, rows) else null
    }

    suspend fun commit(
        preview: ExternalImportPreview,
        now: Instant = Instant.now(),
    ): ExternalImportCommitResult {
        val result = homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                commitInTransaction(
                    preview = preview,
                    database = database,
                    now = now,
                )
            }
        }
        logImportedMedicines(preview, result)
        return result
    }

    private fun logImportedMedicines(
        preview: ExternalImportPreview,
        result: ExternalImportCommitResult,
    ) {
        diagnosticsLogger.info(
            TAG,
            "external_import_committed_medicines " +
                "created=${result.importedMedicinesCreated} " +
                "reused=${result.importedMedicinesReused} " +
                "createdKeys=${preview.importedMedicinesToCreate.joinToString { it.identityKey }} " +
                "reusedKeys=${preview.importedMedicinesToReuse.joinToString { it.identityKey }}",
        )
    }

    private suspend fun commitInTransaction(
        preview: ExternalImportPreview,
        database: HrtTrackerDatabase,
        now: Instant,
    ): ExternalImportCommitResult {
        val parseResult = preview.parseResult
        val sourceApp = parseResult.sourceApp.storageValue
        val medicineDao = database.medicineDao()
        val medicationDao = database.medicationLogDao()
        val bloodTestDao = database.bloodTestDao()
        val nowEpochMillis = now.toEpochMilli()

        // Resolve existing imported medicines and dose rows with one bulk query
        // each instead of a query per identity / per dose, mirroring the preview
        // path so the commit does not re-incur the same N+K round-trips.
        val distinctIdentities = parseResult.distinctMedicineIdentities()
        val existingMedicinesByIdentityKey = medicineDao
            .getImportedByIdentityKeys(distinctIdentities.map { identity -> identity.identityKey })
            .associateBy { medicine -> medicine.identityKey }

        var importedMedicinesCreated = 0
        var importedMedicinesReused = 0
        val importedMedicineByIdentityKey = mutableMapOf<String, MedicineEntity>()
        distinctIdentities.forEach { identity ->
            val existing = existingMedicinesByIdentityKey[identity.identityKey]
            if (existing != null) {
                check(existing.toMedicineModelStrict().isSameDrugAndForm(identity)) {
                    "Imported medicine ${existing.uuid} is not the drug its identityKey names."
                }
                importedMedicinesReused += 1
                importedMedicineByIdentityKey[identity.identityKey] = existing
            } else {
                val created = Medicine(
                    uuid = UUID.randomUUID(),
                    selection = identity.selection,
                    category = identity.category,
                    preparation = identity.preparation,
                    displayName = identity.displayName,
                    identityKey = identity.identityKey,
                    createdAt = now,
                    updatedAt = now,
                    archivedAt = null,
                    displayDoseUnit = MedicineDisplayDoseUnit.MG,
                    stock = MedicineStock(),
                    importedFromExternalTracker = true,
                ).toEntity()
                medicineDao.insert(created)
                importedMedicinesCreated += 1
                importedMedicineByIdentityKey[identity.identityKey] = created
            }
        }

        val existingEntriesByExternalId = medicationDao.getImportedEntries(sourceApp)
            .mapNotNull { entry -> entry.importExternalId?.let { externalId -> externalId to entry } }
            .toMap()

        // Every distinct medicine identity was resolved above (created or reused),
        // so this map covers every dose's medicine; the shared pass therefore sees
        // the real uuid each row will store and tallies exactly as the preview did.
        val medicationPlan = planMedicationImport(
            doses = parseResult.medicationDoses,
            existingEntriesByExternalId = existingEntriesByExternalId,
            medicineUuidByIdentityKey = importedMedicineByIdentityKey
                .mapValues { (_, medicine) -> medicine.uuid },
            sourceApp = sourceApp,
            pairedPatchRemovalExternalIds = parseResult.pairedPatchRemovalExternalIds,
            patchRemovalExternalIds = parseResult.patchRemovalExternalIds,
            patchRecords = medicationDao.patchRecordsFor(
                parseResult.pairedPatchRemovalExternalIds,
                existingEntriesByExternalId,
            ),
        )
        if (medicationPlan.entryUuidsToDelete.isNotEmpty()) {
            medicationDao.deleteEntries(medicationPlan.entryUuidsToDelete)
        }
        medicationDao.insertEntries(medicationPlan.entriesToInsert)

        val labCommitResult = reconcileLabResults(
            database = database,
            sourceApp = sourceApp,
            labResults = parseResult.labResults,
            droppedExternalIds = parseResult.droppedLabExternalIds,
            medicationRowsChanged = medicationPlan.created > 0 ||
                medicationPlan.updated > 0 ||
                medicationPlan.entryUuidsToDelete.isNotEmpty(),
            nowEpochMillis = nowEpochMillis,
        )

        return ExternalImportCommitResult(
            sourceAppLabel = preview.sourceAppLabel,
            medicationRowsCreated = medicationPlan.created,
            medicationRowsUpdated = medicationPlan.updated,
            medicationRowsUnchanged = medicationPlan.unchanged,
            medicationRowsRemoved = medicationPlan.entryUuidsToDelete.size,
            labRowsCreated = labCommitResult.created,
            labRowsUpdated = labCommitResult.updated,
            labRowsUnchanged = labCommitResult.unchanged,
            labRowsRemoved = labCommitResult.removed,
            importedMedicinesCreated = importedMedicinesCreated,
            importedMedicinesReused = importedMedicinesReused,
            warnings = parseResult.warnings,
        )
    }

    /**
     * Pure classification pass shared by [buildPreview] and [commitInTransaction]:
     * builds the dose row each candidate would store and tallies it as created (no
     * prior row for this external id), unchanged (the same as the stored row), or
     * updated (differs). Preview consumes only the counts; commit also
     * inserts [MedicationImportPlan.entriesToInsert]. One algorithm, so the review
     * summary can never disagree with the commit.
     *
     * [medicineUuidByIdentityKey] holds only medicines that already exist. A dose
     * whose medicine is absent here will mint a fresh medicine on commit, so its
     * candidate cannot match the stored row — it is classified updated/created,
     * never unchanged, identically in both passes.
     *
     * A removal row now paired with a patch, as its removal time, deletes the "Remove patch"
     * record it was imported as before: only that source's imported rows, never the user's. Not
     * while it still ends a patch the import leaves in place (the first after it, before that
     * patch's own end): that one would stay on. A patch the import writes ends as the file says.
     * [patchRecords] are every patch and "Remove patch" stored.
     *
     * A dose stored under the id of one of the file's removal rows ([patchRemovalExternalIds]) is
     * deleted: it was edited into that removal in the source, which keeps the id.
     */
    private fun planMedicationImport(
        doses: List<ExternalImportCandidate.MedicationDose>,
        existingEntriesByExternalId: Map<String, MedicationLogEntryEntity>,
        medicineUuidByIdentityKey: Map<String, String>,
        sourceApp: String,
        pairedPatchRemovalExternalIds: Set<String>,
        patchRemovalExternalIds: Set<String>,
        patchRecords: List<MedicationLogEntryEntity>,
    ): MedicationImportPlan {
        var created = 0
        var updated = 0
        var unchanged = 0
        val entriesToInsert = doses.map { dose ->
            val existing = existingEntriesByExternalId[dose.provenance.externalId]
            val identityKey = dose.medicineIdentity?.identityKey
            val resolvedMedicineUuid = identityKey?.let { medicineUuidByIdentityKey[it] }
            val referencesUnresolvedMedicine = identityKey != null && resolvedMedicineUuid == null
            val candidate = dose.toEntity(
                uuid = existing?.uuid ?: UUID.randomUUID().toString(),
                medicineUuid = resolvedMedicineUuid,
                sourceApp = sourceApp,
                timeZoneId = dose.appliedAtTimeZoneId
                    ?: existing?.appliedAtTimeZoneId?.takeIf { existing.appliedAtEpochMillis == dose.appliedAtEpochMillis }
                    ?: ZoneId.systemDefault().id,
            ).keepingEndOf(existing)
            when {
                existing == null -> created += 1
                // Learning whose end it is changes nothing the user has.
                !referencesUnresolvedMedicine &&
                    candidate.copy(patchEndImported = existing.patchEndImported) == existing -> unchanged += 1
                else -> updated += 1
            }
            candidate
        }
        val pairedRemovalUuids = pairedRemovalsOf(pairedPatchRemovalExternalIds, existingEntriesByExternalId)
            .mapTo(linkedSetOf(), MedicationLogEntryEntity::uuid)
        val turnedIntoRemovalUuids = patchRemovalExternalIds.mapNotNull(existingEntriesByExternalId::get)
            .filter { it.applicationType != MedicationApplicationType.PATCH_OFF.name }
            .mapTo(linkedSetOf(), MedicationLogEntryEntity::uuid)
        // As stored after the import: the rows written replace theirs.
        val afterImport = (patchRecords + entriesToInsert).associateBy(MedicationLogEntryEntity::uuid).values
        val writtenUuids = entriesToInsert.mapTo(hashSetOf(), MedicationLogEntryEntity::uuid)
        val stillEnding = removalsEndingPatches(
            patches = patchRecords
                .filter { it.applicationType == MedicationApplicationType.PATCH_ON.name }
                .filter { it.uuid !in writtenUuids && it.uuid !in turnedIntoRemovalUuids }
                .filter { it.patchRemovedAtEpochMillis == null }
                .map { patch -> patch.appliedAt() to patch.wearEnd() },
            removals = afterImport
                .filter { it.applicationType == MedicationApplicationType.PATCH_OFF.name }
                // The ones kept first: of two at one instant, a patch ends at a kept one.
                .sortedBy { it.uuid in pairedRemovalUuids }
                .associate { it.uuid to it.appliedAt() },
        )
        val entryUuidsToDelete = pairedRemovalUuids.filterNot { it in stillEnding } + turnedIntoRemovalUuids
        return MedicationImportPlan(
            created = created,
            updated = updated,
            unchanged = unchanged,
            entriesToInsert = entriesToInsert,
            entryUuidsToDelete = entryUuidsToDelete,
        )
    }

    /** Every patch and "Remove patch" stored, when the import has a paired removal record to delete; else none. */
    private suspend fun MedicationLogDao.patchRecordsFor(
        pairedPatchRemovalExternalIds: Set<String>,
        existingEntriesByExternalId: Map<String, MedicationLogEntryEntity>,
    ): List<MedicationLogEntryEntity> {
        if (pairedRemovalsOf(pairedPatchRemovalExternalIds, existingEntriesByExternalId).isEmpty()) return emptyList()
        val patchTypes = setOf(MedicationApplicationType.PATCH_ON.name, MedicationApplicationType.PATCH_OFF.name)
        return getEntries().filter { it.applicationType in patchTypes }
    }

    private fun pairedRemovalsOf(
        pairedPatchRemovalExternalIds: Set<String>,
        existingEntriesByExternalId: Map<String, MedicationLogEntryEntity>,
    ): List<MedicationLogEntryEntity> = pairedPatchRemovalExternalIds.mapNotNull { externalId ->
        existingEntriesByExternalId[externalId]
            ?.takeIf { it.applicationType == MedicationApplicationType.PATCH_OFF.name }
    }

    private suspend fun reconcileLabResults(
        database: HrtTrackerDatabase,
        sourceApp: String,
        labResults: List<ExternalImportCandidate.LabResult>,
        droppedExternalIds: Set<String>,
        medicationRowsChanged: Boolean,
        nowEpochMillis: Long,
    ): LabCommitResult {
        val bloodTestDao = database.bloodTestDao()
        val plan = planLabReconciliation(
            bloodTestDao = bloodTestDao,
            sourceApp = sourceApp,
            labResults = labResults,
            droppedExternalIds = droppedExternalIds,
            nowEpochMillis = nowEpochMillis,
        )
        // First: a result written below can take a deleted one's place in its panel.
        if (plan.resultUuidsToDelete.isNotEmpty()) {
            bloodTestDao.deleteResultsByUuid(plan.resultUuidsToDelete)
        }
        if (plan.retimedResultUuids.isNotEmpty()) {
            bloodTestDao.deleteReviewedCalibrationMetadataForResults(plan.retimedResultUuids)
        }
        // Compute both intervals after writing the doses, including for an edited collection time.
        plan.panelsToUpsert.forEach { panel ->
            bloodTestDao.upsertPanel(panel.withDoseIntervals(database.medicationLogDao()))
        }
        if (plan.resultsToUpsert.isNotEmpty()) {
            // A row moved across panels keeps its UUID so the same DB row relocates
            // instead of duplicating. The DAO parks conflicting unique keys and
            // updates that row in place rather than delete/reinsert via REPLACE.
            bloodTestDao.upsertResultsInPlace(plan.resultsToUpsert)
        }
        bloodTestDao.deleteEmptyImportedPanels()
        // A corrected dose can also change the interval on a panel with unchanged results.
        if (medicationRowsChanged) {
            val upsertedPanelUuids = plan.panelsToUpsert.mapTo(hashSetOf()) { it.uuid }
            bloodTestDao.getImportedPanels(sourceApp).forEach { (panel, _) ->
                if (panel.uuid in upsertedPanelUuids) return@forEach
                val refreshed = panel.withDoseIntervals(database.medicationLogDao())
                if (panel != refreshed) {
                    bloodTestDao.upsertPanel(refreshed.copy(updatedAtEpochMillis = nowEpochMillis))
                }
            }
        }

        return LabCommitResult(
            created = plan.created,
            updated = plan.updated,
            unchanged = plan.unchanged,
            removed = plan.resultUuidsToDelete.size,
        )
    }

    private suspend fun BloodTestPanelEntity.withDoseIntervals(dao: MedicationLogDao): BloodTestPanelEntity {
        suspend fun since(category: MedicationCategory) = dao.getLatestEntryByCategoryOnOrBefore(
            category = category.name,
            onOrBeforeEpochMillis = collectedAtInstantEpochMillis,
        )?.let { collectedAtInstantEpochMillis - it.appliedAtEpochMillis }
        return copy(
            timeSinceLastEstradiolDoseMillis = since(MedicationCategory.ESTRADIOL),
            timeSinceLastTestosteroneDoseMillis = since(MedicationCategory.TESTOSTERONE),
        )
    }

    /**
     * Pure planning pass shared by [buildPreview] and [reconcileLabResults]:
     * replays the imported-panel reconciliation against an in-memory copy of the
     * current imported state and returns the create/update tally and the
     * panel/result rows to upsert — writing nothing. Preview consumes only the
     * counts; commit additionally applies the upserts. One algorithm, so the
     * review summary can never disagree with the commit.
     *
     * Every row is written, matched by its id alone. A panel holds one result per analyte, so a
     * row whose panel has another record's result of its analyte, one the file no longer has or
     * another row at that time, goes to a panel of its own at the same time ([panelFor]).
     *
     * [droppedExternalIds] are tests their source record no longer holds. Results stored under
     * them go before any row is placed.
     *
     * A panel the file writes to becomes the file's: results added to it in the app are deleted,
     * as an edit of an imported result is overwritten.
     */
    private suspend fun planLabReconciliation(
        bloodTestDao: BloodTestDao,
        sourceApp: String,
        labResults: List<ExternalImportCandidate.LabResult>,
        droppedExternalIds: Set<String>,
        nowEpochMillis: Long,
    ): LabReconciliationPlan {
        if (labResults.isEmpty() && droppedExternalIds.isEmpty()) {
            return LabReconciliationPlan()
        }

        val panelStatesByUuid = linkedMapOf<String, MutableImportedPanel>()
        val panelUuidByKey = mutableMapOf<Long, String>()
        bloodTestDao.getImportedPanels(sourceApp).forEach { panelWithResults ->
            panelStatesByUuid[panelWithResults.panel.uuid] = MutableImportedPanel(
                panel = panelWithResults.panel,
                results = panelWithResults.results
                    .sortedBy(BloodTestResultEntity::displayOrder)
                    .toMutableList(),
            )
            panelWithResults.panel.importPanelKey?.let { panelKey ->
                panelUuidByKey[panelKey] = panelWithResults.panel.uuid
            }
        }
        // Index every existing imported result for this source by external id in
        // one query. Building it from the loaded panels alone would miss a result
        // whose panel is not imported-for-this-source, forcing a per-row DB
        // fallback (an N+1 on the very path the bulk panel load avoids).
        val importedResultsByExternalId = bloodTestDao.getImportedResults(sourceApp)
            .mapNotNull { result ->
                result.importExternalId?.let { externalId -> externalId to result }
            }
            .toMap()

        // Snapshot the stored panels and results before the loop below mutates
        // panel entities (panelStateFor) and result lists, so the upsert sets can
        // drop rows identical to what is already persisted. Without this, a
        // re-import of an unchanged export bumps every visited panel's updatedAt
        // and rewrites byte-identical results in place, dirtying the DB and firing
        // spurious home/widget recomputes despite "nothing changed".
        val originalPanelsByUuid = panelStatesByUuid.mapValues { (_, state) -> state.panel }
        val originalResultsByUuid = buildMap {
            panelStatesByUuid.values.forEach { state ->
                state.results.forEach { result -> put(result.uuid, result) }
            }
            importedResultsByExternalId.values.forEach { result -> put(result.uuid, result) }
        }

        val createdExternalIds = mutableListOf<String>()
        val affectedPanelUuids = linkedSetOf<String>()
        val targetPanelUuids = linkedSetOf<String>()
        val droppedResults = droppedExternalIds.mapNotNull(importedResultsByExternalId::get)
        droppedResults.forEach { dropped ->
            affectedPanelUuids += dropped.panelUuid
            panelStatesByUuid[dropped.panelUuid]?.results?.removeAll { it.uuid == dropped.uuid }
        }
        // The rows' own stored results leave their panels first, so what is left there is other
        // records'. Then the rows whose panel is still at their time go back to it, before one new
        // at that time can take their place.
        val homeByExternalId = labResults.mapNotNull { labResult ->
            val stored = importedResultsByExternalId[labResult.provenance.externalId] ?: return@mapNotNull null
            affectedPanelUuids += stored.panelUuid
            val home = panelStatesByUuid[stored.panelUuid] ?: return@mapNotNull null
            home.results.removeAll { it.uuid == stored.uuid }
            home.takeIf { it.panel.importPanelKey in labResult.panelProvenance.sameTimeKeys() }
                ?.let { labResult.provenance.externalId to it }
        }.toMap()
        val (atHome, others) = labResults.partition { it.provenance.externalId in homeByExternalId }
        (atHome + others).forEach { labResult ->
            val targetState = homeByExternalId[labResult.provenance.externalId]
                ?.takeUnless { it.holdsImported(labResult.analyteKey) }
                ?: panelFor(
                    labResult = labResult,
                    sourceApp = sourceApp,
                    panelStatesByUuid = panelStatesByUuid,
                    panelUuidByKey = panelUuidByKey,
                    nowEpochMillis = nowEpochMillis,
                )

            targetState.panel = targetState.panel.copy(
                collectedAtInstantEpochMillis = labResult.collectedAtEpochMillis,
                collectedAtTimeZoneId = labResult.collectedAtTimeZoneId
                    ?: targetState.panel.collectedAtTimeZoneId
                        .takeIf { targetState.panel.collectedAtInstantEpochMillis == labResult.collectedAtEpochMillis }
                    ?: ZoneId.systemDefault().id,
                updatedAtEpochMillis = nowEpochMillis,
            )
            targetPanelUuids += targetState.panel.uuid
            affectedPanelUuids += targetState.panel.uuid

            val existingResult = importedResultsByExternalId[labResult.provenance.externalId]
            val resultEntity = labResult.toEntity(
                uuid = existingResult?.uuid ?: UUID.randomUUID().toString(),
                panelUuid = targetState.panel.uuid,
                createdAtEpochMillis = existingResult?.createdAtEpochMillis ?: nowEpochMillis,
                sourceApp = sourceApp,
            )
            if (existingResult == null) createdExternalIds += labResult.provenance.externalId
            targetState.results += resultEntity
        }

        // Replace local additions on panels receiving file rows. When a draw moves, also clean
        // up its old panel unless it still holds imported readings outside this file.
        val addedInAppResults = affectedPanelUuids.flatMap { uuid ->
            val state = panelStatesByUuid[uuid] ?: return@flatMap emptyList()
            if (uuid !in targetPanelUuids && state.results.any { !it.isUserOwned() }) return@flatMap emptyList()
            state.results.filter { it.isUserOwned() }.also { state.results.removeAll(it) }
        }
        val panelsWithAdditions = addedInAppResults.mapTo(hashSetOf()) { it.panelUuid }

        // Recompute the desired imported-result rows for every affected panel,
        // then keep only those that differ from the stored row (new, value-changed,
        // or displayOrder-shifted). Identical rows are dropped so an unchanged
        // re-import writes nothing. The file's rows are in its order, after other records'.
        val fileOrder = labResults.withIndex().associate { (index, row) -> row.provenance.externalId to index }
        val orderedResults = affectedPanelUuids.flatMap { panelUuid ->
            val state = panelStatesByUuid[panelUuid] ?: return@flatMap emptyList<BloodTestResultEntity>()
            val userOwnedMaxDisplayOrder = state.results
                .filter { result -> result.isUserOwned() }
                .maxOfOrNull(BloodTestResultEntity::displayOrder)
            val firstImportedDisplayOrder = (userOwnedMaxDisplayOrder ?: -1) + 1
            state.results
                .filterNot { result -> result.isUserOwned() }
                .sortedBy { result -> fileOrder[result.importExternalId] ?: -1 }
                .mapIndexed { index, result ->
                    result.copy(
                        panelUuid = panelUuid,
                        displayOrder = firstImportedDisplayOrder + index,
                    )
                }
        }
        val resultsToUpsert = orderedResults.filter { originalResultsByUuid[it.uuid] != it }
        preserveDrawNotes(sourceApp, originalResultsByUuid.values, orderedResults, panelStatesByUuid)

        // Compare the finished panel, including result order and edits that affect the whole draw.
        // Count each existing file result once, even if several of its fields have changed.
        val retimedResultUuids = mutableListOf<String>()
        val unchanged = orderedResults.count { result ->
            val original = originalResultsByUuid[result.uuid] ?: return@count false
            val panel = panelStatesByUuid.getValue(result.panelUuid).panel
            val prior = originalPanelsByUuid[panel.uuid]
            if (prior != null && prior.collectedAtInstantEpochMillis != panel.collectedAtInstantEpochMillis) {
                retimedResultUuids += result.uuid
                return@count false
            }
            result.importExternalId in fileOrder && original == result && panel.uuid !in panelsWithAdditions &&
                prior?.notes == panel.notes && prior?.collectedAtTimeZoneId == panel.collectedAtTimeZoneId
        }
        val updated = labResults.size - createdExternalIds.size - unchanged

        // Upsert a panel only when it is new, one of its stored fields changed, or
        // one of its results is being written. Comparing on every field except
        // updatedAtEpochMillis lets an otherwise-identical panel keep its stored
        // timestamp instead of being bumped on a no-op re-import.
        val panelUuidsWithResultWrites =
            resultsToUpsert.mapTo(mutableSetOf(), BloodTestResultEntity::panelUuid)
        val panelsToUpsert = targetPanelUuids.mapNotNull { panelUuid ->
            val candidate = panelStatesByUuid.getValue(panelUuid).panel
            val original = originalPanelsByUuid[panelUuid]
            val changed = original == null ||
                original.copy(updatedAtEpochMillis = candidate.updatedAtEpochMillis) != candidate ||
                panelUuid in panelsWithAdditions || panelUuid in panelUuidsWithResultWrites
            candidate.takeIf { changed }
        }

        return LabReconciliationPlan(
            createdExternalIds = createdExternalIds,
            updated = updated,
            unchanged = unchanged,
            panelsToUpsert = panelsToUpsert,
            resultsToUpsert = resultsToUpsert,
            retimedResultUuids = retimedResultUuids,
            resultUuidsToDelete = (droppedResults + addedInAppResults).map(BloodTestResultEntity::uuid),
        )
    }

    // Notes belong to the local draw. If the source moves the entire draw to another
    // panel, take its notes along, even when Kira changed which tests the draw holds.
    private fun preserveDrawNotes(
        sourceApp: String,
        originalResults: Collection<BloodTestResultEntity>,
        finalResults: List<BloodTestResultEntity>,
        panels: Map<String, MutableImportedPanel>,
    ) {
        if (panels.values.none { it.panel.notes != null }) return
        fun drawId(id: String) = if (sourceApp == ExternalTrackerSourceApp.KIRA.storageValue) {
            kiraSourceLabId(id) ?: kiraSourceLabId(id.substringBeforeLast('#'))
        } else id

        val destinations = finalResults.groupBy { it.importExternalId?.let(::drawId) }
        val incoming = mutableMapOf<String, MutableList<String>>()
        // Collect moves before appending notes, since two draws can swap times.
        originalResults.groupBy { it.panelUuid }.forEach { (uuid, results) ->
            val state = panels[uuid] ?: return@forEach
            val note = state.panel.notes ?: return@forEach
            val targets = results.mapNotNull { it.importExternalId?.let(::drawId) }
                .flatMap { destinations[it].orEmpty() }.map { it.panelUuid }
            if (targets.isEmpty() || uuid in targets) return@forEach
            incoming.getOrPut(targets.first()) { mutableListOf() }.add(note)
            state.panel = state.panel.copy(notes = null)
        }
        incoming.forEach { (uuid, notes) ->
            val state = panels.getValue(uuid)
            state.panel = state.panel.copy(notes = (listOfNotNull(state.panel.notes) + notes).joinToString("\n\n"))
        }
    }

    /** The first panel at the row's time without an imported result of its analyte, a new one if need be. */
    private fun panelFor(
        labResult: ExternalImportCandidate.LabResult,
        sourceApp: String,
        panelStatesByUuid: MutableMap<String, MutableImportedPanel>,
        panelUuidByKey: MutableMap<Long, String>,
        nowEpochMillis: Long,
    ): MutableImportedPanel {
        val panelKey = labResult.panelProvenance.sameTimeKeys().first { key ->
            val state = panelUuidByKey[key]?.let(panelStatesByUuid::getValue) ?: return@first true
            if (!state.holdsImported(labResult.analyteKey)) return state
            false
        }

        val panel = BloodTestPanelEntity(
            uuid = UUID.randomUUID().toString(),
            collectedAtInstantEpochMillis = labResult.collectedAtEpochMillis,
            collectedAtTimeZoneId = labResult.collectedAtTimeZoneId ?: ZoneId.systemDefault().id,
            notes = null,
            timeSinceLastEstradiolDoseMillis = null,
            timeSinceLastTestosteroneDoseMillis = null,
            createdAtEpochMillis = nowEpochMillis,
            updatedAtEpochMillis = nowEpochMillis,
            importSourceApp = sourceApp,
            importPanelKey = panelKey,
        )
        val state = MutableImportedPanel(
            panel = panel,
            results = mutableListOf(),
        )
        panelStatesByUuid[panel.uuid] = state
        panelUuidByKey[panelKey] = panel.uuid
        return state
    }

    private fun BloodTestResultEntity.isUserOwned(): Boolean {
        return importSourceApp == null && importExternalId == null
    }

    // The schema allows one result per analyte per panel. One added in the app does not count: it
    // is deleted when the file writes to its panel.
    private fun MutableImportedPanel.holdsImported(analyteKey: BloodAnalyteKey): Boolean =
        results.any { result -> !result.isUserOwned() && result.builtinAnalyteKey == analyteKey.storageValue }

    // ponytail: panels at one time are told apart by their keys, unique per source: the time in
    // milliseconds, then the next free ones. The sources' labs are minutes apart; ones less than a
    // second apart could share a panel.
    private fun ExternalImportPanelProvenance.sameTimeKeys(): LongRange = panelKey until panelKey + 1_000

    private fun logPreviewWarnings(
        sourceApp: ExternalTrackerSourceApp,
        warnings: List<ExternalImportWarning>,
    ) {
        warnings.forEach { warning ->
            diagnosticsLogger.warning(
                TAG,
                warning.toDiagnosticMessage(sourceApp),
                null,
            )
        }
    }

    private fun ExternalImportWarning.toDiagnosticMessage(
        sourceApp: ExternalTrackerSourceApp,
    ): String {
        val cleanMessage = message.lineSequence().joinToString(separator = " ") { line -> line.trim() }
        return "external_import_skipped_row " +
                "sourceApp=${sourceApp.storageValue} " +
                "reason=$reason " +
                "messageKey=${messageKey?.name ?: "none"} " +
                "externalId=${externalId ?: "none"} " +
                "rowIndex=${rowIndex?.toString() ?: "none"} " +
                "message=$cleanMessage"
    }

    private fun ExternalImportCandidate.MedicationDose.toEntity(
        uuid: String,
        medicineUuid: String?,
        sourceApp: String,
        timeZoneId: String,
    ): MedicationLogEntryEntity {
        val doseInstructionFields = doseInstruction.toStorageFields()
        return MedicationLogEntryEntity(
            uuid = uuid,
            category = category.name,
            medicineUuid = medicineUuid,
            applicationType = applicationType.name,
            doseInstructionKind = doseInstructionFields.doseInstructionKind,
            tabletFractionNumerator = doseInstructionFields.tabletFractionNumerator,
            tabletFractionDenominator = doseInstructionFields.tabletFractionDenominator,
            doseVolumeMl = doseInstructionFields.doseVolumeMl,
            doseWeightGrams = doseInstructionFields.doseWeightGrams,
            equivalentE2Mg = equivalentE2Mg,
            sourceGroupUuid = null,
            scheduleTimeUuid = null,
            appliedAtEpochMillis = appliedAtEpochMillis,
            appliedAtTimeZoneId = timeZoneId,
            scheduledForIso = null,
            count = 1,
            gelApplicationArea = MedicationGelApplicationArea.DEFAULT.name,
            doseAmountDelta = null,
            patchWearHours = patchWearHours,
            importSourceApp = sourceApp,
            importExternalId = provenance.externalId,
            // The removal the source pairs it with, as the patch's own removal time.
            patchRemovedAtEpochMillis = patchRemovedAtEpochMillis,
            isSubcutaneous = isSubcutaneous,
        )
    }

    private fun ExternalImportCandidate.LabResult.toEntity(
        uuid: String,
        panelUuid: String,
        createdAtEpochMillis: Long,
        sourceApp: String,
    ): BloodTestResultEntity {
        return BloodTestResultEntity(
            uuid = uuid,
            panelUuid = panelUuid,
            createdAtEpochMillis = createdAtEpochMillis,
            displayOrder = 0,
            builtinAnalyteKey = analyteKey.storageValue,
            customAnalyteUuid = null,
            value = value,
            unitSnapshot = unitKey.storageValue,
            canonicalValue = BloodTestCatalog.toCanonical(
                analyteKey = analyteKey,
                value = value,
                unit = unitKey,
            ),
            importSourceApp = sourceApp,
            importExternalId = provenance.externalId,
        )
    }

    private fun ExternalImportParseResult.distinctMedicineIdentities(): List<ImportedMedicineIdentity> {
        return medicationDoses
            .mapNotNull(ExternalImportCandidate.MedicationDose::medicineIdentity)
            .distinctBy(ImportedMedicineIdentity::identityKey)
    }

    private data class MutableImportedPanel(
        var panel: BloodTestPanelEntity,
        val results: MutableList<BloodTestResultEntity>,
    )

    private data class MedicationImportPlan(
        val created: Int,
        val updated: Int,
        val unchanged: Int,
        val entriesToInsert: List<MedicationLogEntryEntity>,
        val entryUuidsToDelete: List<String>,
    )

    private data class LabCommitResult(
        val created: Int,
        val updated: Int,
        val unchanged: Int,
        val removed: Int,
    )

    private data class LabReconciliationPlan(
        val createdExternalIds: List<String> = emptyList(),
        val updated: Int = 0,
        val unchanged: Int = 0,
        val panelsToUpsert: List<BloodTestPanelEntity> = emptyList(),
        val resultsToUpsert: List<BloodTestResultEntity> = emptyList(),
        val resultUuidsToDelete: List<String> = emptyList(),
        val retimedResultUuids: List<String> = emptyList(),
    ) {
        val created: Int get() = createdExternalIds.size
    }
}

private val ExternalTrackerSourceApp.label: String
    get() = when (this) {
        ExternalTrackerSourceApp.TRANSMTF -> "hrt.transmtf.com"
        ExternalTrackerSourceApp.OYAMA -> "hrt.mahiro.uk"
        ExternalTrackerSourceApp.KIRA -> "Kira HRT Tracker"
        ExternalTrackerSourceApp.NOMTF -> "HRT Recorder"
        ExternalTrackerSourceApp.TRANSMTF_COMPATIBLE -> "hrt.transmtf.com"
    }

private fun MedicationLogEntryEntity.appliedAt(): Instant = Instant.ofEpochMilli(appliedAtEpochMillis)

/**
 * This imported patch, keeping the end that was set in the app on [existing], the record it
 * replaces (Remove now, Remove automatically, Still wearing it), unless the file gives it a
 * removal time: a wear time planned in the file is no removal. An end an earlier import gave it is
 * the file's to change or take away. Where it is not known which it was, an end is kept.
 */
private fun MedicationLogEntryEntity.keepingEndOf(existing: MedicationLogEntryEntity?): MedicationLogEntryEntity {
    if (applicationType != MedicationApplicationType.PATCH_ON.name) return this
    val asInFile = copy(patchEndImported = true)
    if (existing == null || patchRemovedAtEpochMillis != null || existing.patchEndImported == true) return asInFile
    val storedRemoval = existing.patchRemovedAtEpochMillis
    // The file now puts the patch on after it was removed.
    if (storedRemoval != null && storedRemoval < appliedAtEpochMillis) return asInFile
    if (existing.patchEndImported == null && storedRemoval == null &&
        (existing.patchWearHours == null || existing.patchWearHours == patchWearHours)
    ) {
        return asInFile
    }
    return copy(
        patchRemovedAtEpochMillis = storedRemoval,
        patchWearHours = existing.patchWearHours,
        patchEndImported = existing.patchEndImported,
    )
}

/** When a patch's wear time runs out, as patchEnd has it; null without one. */
private fun MedicationLogEntryEntity.wearEnd(): Instant? =
    patchWearHours?.takeIf { it.isFinite() && it > 0.0 }?.let { hours -> patchWearEndsAt(appliedAt(), hours) }

// The key's compound segment is not read back from the row, so a row can hold another drug than its
// key names. The dose segment is checked by toMedicineModelStrict.
private fun Medicine.isSameDrugAndForm(identity: ImportedMedicineIdentity): Boolean =
    selection.isSameNameAs(identity.selection) &&
        category == identity.category &&
        preparation.type == identity.preparation.type &&
        (preparation as? MedicinePreparation.ImportedInjection)?.ester ==
        (identity.preparation as? MedicinePreparation.ImportedInjection)?.ester

// A custom name is one name in any case, as its key has it.
private fun MedicineSelection.isSameNameAs(other: MedicineSelection): Boolean =
    if (this is MedicineSelection.Custom && other is MedicineSelection.Custom) {
        normalizedMedicationName == other.normalizedMedicationName
    } else {
        this == other
    }
