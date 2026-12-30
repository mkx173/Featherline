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
            patchRecords = medicationDao.patchRecordsFor(
                parseResult.pairedPatchRemovalExternalIds,
                existingEntriesByExternalId,
            ),
        )

        // Run the same reconciliation commit uses, as a read-only dry run that
        // writes nothing, so the review summary's lab tally and skip warnings can
        // never disagree with what the commit actually does (one algorithm, not
        // two hand-synced count implementations).
        val labPlan = planLabReconciliation(
            bloodTestDao = bloodTestDao,
            sourceApp = sourceApp,
            labResults = parseResult.labResults,
            droppedExternalIds = parseResult.droppedLabExternalIds,
            nowEpochMillis = now.toEpochMilli(),
        )

        val warnings = parseResult.warnings + labPlan.warnings
        logPreviewWarnings(
            sourceApp = parseResult.sourceApp,
            warnings = warnings,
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
            warnings = warnings,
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
            warnings = parseResult.warnings + labCommitResult.warnings,
        )
    }

    /**
     * Pure classification pass shared by [buildPreview] and [commitInTransaction]:
     * builds the dose row each candidate would store and tallies it as created (no
     * prior row for this external id), unchanged (byte-identical to the stored
     * row), or updated (differs). Preview consumes only the counts; commit also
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
     */
    private fun planMedicationImport(
        doses: List<ExternalImportCandidate.MedicationDose>,
        existingEntriesByExternalId: Map<String, MedicationLogEntryEntity>,
        medicineUuidByIdentityKey: Map<String, String>,
        sourceApp: String,
        pairedPatchRemovalExternalIds: Set<String>,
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
            ).keepingEndOf(existing)
            when {
                existing == null -> created += 1
                !referencesUnresolvedMedicine && candidate == existing -> unchanged += 1
                else -> updated += 1
            }
            candidate
        }
        val pairedRemovalUuids = pairedRemovalsOf(pairedPatchRemovalExternalIds, existingEntriesByExternalId)
            .mapTo(linkedSetOf(), MedicationLogEntryEntity::uuid)
        // As stored after the import: the rows written replace theirs.
        val afterImport = (patchRecords + entriesToInsert).associateBy(MedicationLogEntryEntity::uuid).values
        val writtenUuids = entriesToInsert.mapTo(hashSetOf(), MedicationLogEntryEntity::uuid)
        val stillEnding = removalsEndingPatches(
            patches = patchRecords
                .filter { it.applicationType == MedicationApplicationType.PATCH_ON.name && it.uuid !in writtenUuids }
                .map { patch -> patch.appliedAt() to patch.ownEnd() },
            removals = afterImport
                .filter { it.applicationType == MedicationApplicationType.PATCH_OFF.name }
                // The ones kept first: of two at one instant, a patch ends at a kept one.
                .sortedBy { it.uuid in pairedRemovalUuids }
                .associate { it.uuid to it.appliedAt() },
        )
        val entryUuidsToDelete = pairedRemovalUuids.filterNot { it in stillEnding }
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
        // First: a result written below can take a deleted one's analyte or place in its panel.
        if (plan.resultUuidsToDelete.isNotEmpty()) {
            bloodTestDao.deleteResultsByUuid(plan.resultUuidsToDelete)
        }
        val upsertedPanelUuids = mutableSetOf<String>()
        // Upsert (not REPLACE) existing panels: an INSERT OR REPLACE on a panel
        // cascade-deletes its results (blood_test_results ON DELETE CASCADE),
        // those of rows the file skips too. upsertPanel updates in place and
        // leaves child results untouched.
        plan.panelsToUpsert.forEach { panel ->
            val resolvedDelta = resolveTimeSinceLastTestosteroneDoseMillis(
                database = database,
                collectedAtEpochMillis = panel.collectedAtInstantEpochMillis,
            )
            bloodTestDao.upsertPanel(
                panel.copy(timeSinceLastTestosteroneDoseMillis = resolvedDelta),
            )
            upsertedPanelUuids += panel.uuid
        }
        if (plan.resultsToUpsert.isNotEmpty()) {
            // A row moved across panels keeps its UUID so the same DB row relocates
            // instead of duplicating. The DAO parks conflicting unique keys and
            // updates that row in place rather than delete/reinsert via REPLACE.
            bloodTestDao.upsertResultsInPlace(plan.resultsToUpsert)
        }
        bloodTestDao.deleteEmptyImportedPanels()
        // Re-importing doses with corrected timestamps can shift the latest T dose
        // before an already-imported panel whose lab rows did not themselves change.
        if (medicationRowsChanged) {
            bloodTestDao.getImportedPanels(sourceApp).forEach { panelWithResults ->
                val panel = panelWithResults.panel
                if (panel.uuid in upsertedPanelUuids) return@forEach
                val resolvedDelta = resolveTimeSinceLastTestosteroneDoseMillis(
                    database = database,
                    collectedAtEpochMillis = panel.collectedAtInstantEpochMillis,
                )
                if (panel.timeSinceLastTestosteroneDoseMillis != resolvedDelta) {
                    bloodTestDao.upsertPanel(
                        panel.copy(
                            timeSinceLastTestosteroneDoseMillis = resolvedDelta,
                            updatedAtEpochMillis = nowEpochMillis,
                        ),
                    )
                }
            }
        }

        return LabCommitResult(
            created = plan.created,
            updated = plan.updated,
            unchanged = plan.unchanged,
            removed = plan.resultUuidsToDelete.size,
            warnings = plan.warnings,
        )
    }

    private suspend fun resolveTimeSinceLastTestosteroneDoseMillis(
        database: HrtTrackerDatabase,
        collectedAtEpochMillis: Long,
    ): Long? {
        val lastTestosterone = database.medicationLogDao().getLatestEntryByCategoryOnOrBefore(
            category = MedicationCategory.TESTOSTERONE.name,
            onOrBeforeEpochMillis = collectedAtEpochMillis,
        )
        return lastTestosterone?.let { entry ->
            (collectedAtEpochMillis - entry.appliedAtEpochMillis).coerceAtLeast(0L)
        }
    }

    /**
     * Pure planning pass shared by [buildPreview] and [reconcileLabResults]:
     * replays the imported-panel reconciliation against an in-memory copy of the
     * current imported state and returns the create/update tally, skip warnings,
     * and the panel/result rows to upsert — writing nothing. Preview consumes only
     * the counts and warnings; commit additionally applies the upserts. One
     * algorithm, so the review summary can never disagree with the commit.
     *
     * [droppedExternalIds] are tests their source record no longer holds. Results stored under
     * them go before any row is placed, so a dropped one is never a conflict.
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
        var updated = 0
        // The panel of each result that is itself unchanged.
        val unchangedPanelUuids = mutableListOf<String>()
        val warnings = mutableListOf<ExternalImportWarning>()
        val affectedPanelUuids = linkedSetOf<String>()
        val targetPanelUuids = linkedSetOf<String>()
        val droppedResults = droppedExternalIds.mapNotNull(importedResultsByExternalId::get)
        val addedInAppResults = mutableListOf<BloodTestResultEntity>()
        droppedResults.forEach { dropped ->
            affectedPanelUuids += dropped.panelUuid
            panelStatesByUuid[dropped.panelUuid]?.results?.removeAll { it.uuid == dropped.uuid }
        }
        labResults.forEach { labResult ->
            val targetState = panelStateFor(
                labResult = labResult,
                sourceApp = sourceApp,
                panelStatesByUuid = panelStatesByUuid,
                panelUuidByKey = panelUuidByKey,
                nowEpochMillis = nowEpochMillis,
            )

            // The schema holds one result per analyte per panel. If the target
            // panel already holds a *different* imported reading (different
            // external id) for this analyte, reject the incoming row rather than
            // silently clobbering the existing reading — the user sees the skip
            // in the review summary and can resolve it. A row updating its own
            // prior reading (same external id) is not a conflict and proceeds.
            if (targetState.conflictsWithDifferentImportedResult(labResult)) {
                warnings += labResult.analyteConflictWarning()
                return@forEach
            }

            // Only now: a skipped row changes nothing of the panel.
            val addedInApp = targetState.results.filter { it.isUserOwned() }
            addedInAppResults += addedInApp
            targetState.results.removeAll(addedInApp)
            targetState.panel = targetState.panel.copy(
                collectedAtInstantEpochMillis = labResult.collectedAtEpochMillis,
                collectedAtTimeZoneId = labResult.collectedAtTimeZoneId,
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
            if (existingResult != null) {
                // displayOrder is assigned by the reconciliation pass below, not
                // carried in the export, so a reading whose value/unit/analyte and
                // target panel all match the stored row counts as unchanged even if
                // its position within the panel shifts.
                if (existingResult.copy(displayOrder = resultEntity.displayOrder) == resultEntity) {
                    unchangedPanelUuids += targetState.panel.uuid
                } else {
                    updated += 1
                }
                affectedPanelUuids += existingResult.panelUuid
                panelStatesByUuid[existingResult.panelUuid]
                    ?.results
                    ?.removeAll { result -> result.uuid == existingResult.uuid }
            } else {
                createdExternalIds += labResult.provenance.externalId
            }
            targetState.results.removeAll { result -> result.uuid == resultEntity.uuid }
            targetState.results += resultEntity
        }

        // The collection time and its zone are the panel's, so a change of them alone updates each
        // of the file's results there. Judged once all are placed: a panel's last row sets the zone.
        val (sameTime, newTime) = unchangedPanelUuids.partition { panelUuid ->
            val panel = panelStatesByUuid.getValue(panelUuid).panel
            val original = originalPanelsByUuid[panelUuid]
            panel.collectedAtInstantEpochMillis == original?.collectedAtInstantEpochMillis &&
                panel.collectedAtTimeZoneId == original.collectedAtTimeZoneId
        }
        val unchanged = sameTime.size
        updated += newTime.size

        // Recompute the desired imported-result rows for every affected panel,
        // then keep only those that differ from the stored row (new, value-changed,
        // or displayOrder-shifted). Identical rows are dropped so an unchanged
        // re-import writes nothing.
        val resultsToUpsert = affectedPanelUuids.flatMap { panelUuid ->
            val state = panelStatesByUuid[panelUuid] ?: return@flatMap emptyList<BloodTestResultEntity>()
            val userOwnedMaxDisplayOrder = state.results
                .filter { result -> result.isUserOwned() }
                .maxOfOrNull(BloodTestResultEntity::displayOrder)
            val firstImportedDisplayOrder = (userOwnedMaxDisplayOrder ?: -1) + 1
            state.results
                .filterNot { result -> result.isUserOwned() }
                .distinctBy(BloodTestResultEntity::uuid)
                .mapIndexed { index, result ->
                    result.copy(
                        panelUuid = panelUuid,
                        displayOrder = firstImportedDisplayOrder + index,
                    )
                }
        }.filter { result -> originalResultsByUuid[result.uuid] != result }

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
                panelUuid in panelUuidsWithResultWrites
            candidate.takeIf { changed }
        }

        return LabReconciliationPlan(
            createdExternalIds = createdExternalIds,
            updated = updated,
            unchanged = unchanged,
            warnings = warnings,
            panelsToUpsert = panelsToUpsert,
            resultsToUpsert = resultsToUpsert,
            resultUuidsToDelete = (droppedResults + addedInAppResults).map(BloodTestResultEntity::uuid),
        )
    }

    private fun panelStateFor(
        labResult: ExternalImportCandidate.LabResult,
        sourceApp: String,
        panelStatesByUuid: MutableMap<String, MutableImportedPanel>,
        panelUuidByKey: MutableMap<Long, String>,
        nowEpochMillis: Long,
    ): MutableImportedPanel {
        val panelKey = labResult.panelProvenance.panelKey
        val existingUuid = panelUuidByKey[panelKey]
        if (existingUuid != null) {
            return panelStatesByUuid.getValue(existingUuid)
        }

        val panel = BloodTestPanelEntity(
            uuid = UUID.randomUUID().toString(),
            collectedAtInstantEpochMillis = labResult.collectedAtEpochMillis,
            collectedAtTimeZoneId = labResult.collectedAtTimeZoneId,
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

    // True when this panel already holds a *different* imported reading (a
    // non-user-owned result with a different external id) for the same analyte.
    // The schema allows one result per analyte per panel, so the incoming row
    // would overwrite that reading — instead it is rejected to preserve it. A
    // result with the same external id is the row's own prior reading, not a
    // conflict.
    private fun MutableImportedPanel.conflictsWithDifferentImportedResult(
        labResult: ExternalImportCandidate.LabResult,
    ): Boolean {
        return results.any { result ->
            !result.isUserOwned() &&
                    result.builtinAnalyteKey == labResult.analyteKey.storageValue &&
                    result.importExternalId != labResult.provenance.externalId
        }
    }

    private fun ExternalImportCandidate.LabResult.analyteConflictWarning(): ExternalImportWarning {
        return ExternalImportWarning(
            reason = ExternalImportWarningReason.LAB_ANALYTE_CONFLICT,
            externalId = provenance.externalId,
            rowIndex = null,
            message = "Skipped imported lab result because the target imported panel already holds a different imported result for the same analyte.",
            messageKey = ExternalImportWarningMessageKey.LAB_ANALYTE_CONFLICT,
        )
    }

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
            appliedAtTimeZoneId = appliedAtTimeZoneId,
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
        val warnings: List<ExternalImportWarning>,
    )

    private data class LabReconciliationPlan(
        val createdExternalIds: List<String> = emptyList(),
        val updated: Int = 0,
        val unchanged: Int = 0,
        val warnings: List<ExternalImportWarning> = emptyList(),
        val panelsToUpsert: List<BloodTestPanelEntity> = emptyList(),
        val resultsToUpsert: List<BloodTestResultEntity> = emptyList(),
        val resultUuidsToDelete: List<String> = emptyList(),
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
 * This imported patch with the end [existing], the record it replaces, holds, where the file
 * gives it none: a removal time or a wear time set in the app (Remove now, Remove automatically)
 * is not wiped by importing the file again. A removal time the file names wins, and so does its
 * wear time; a stored removal goes when the file now puts the patch on after it.
 */
private fun MedicationLogEntryEntity.keepingEndOf(existing: MedicationLogEntryEntity?): MedicationLogEntryEntity {
    if (existing == null || patchRemovedAtEpochMillis != null ||
        applicationType != MedicationApplicationType.PATCH_ON.name
    ) {
        return this
    }
    return copy(
        patchRemovedAtEpochMillis = existing.patchRemovedAtEpochMillis?.takeIf { it >= appliedAtEpochMillis },
        patchWearHours = patchWearHours ?: existing.patchWearHours,
    )
}

/** A patch's own end, as patchEnd has it: its removal time, else its wear time's end; null with neither. */
private fun MedicationLogEntryEntity.ownEnd(): Instant? = patchRemovedAtEpochMillis?.let(Instant::ofEpochMilli)
    ?: patchWearHours?.takeIf { it.isFinite() && it > 0.0 }?.let { hours -> patchWearEndsAt(appliedAt(), hours) }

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
