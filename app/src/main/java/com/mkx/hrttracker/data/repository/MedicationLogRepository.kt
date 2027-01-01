package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationLogDao
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.patchWearEndsAt
import com.mkx.hrttracker.model.medication.DoseInstructionCalculator
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGelApplicationArea
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.requireValidPatchWearHours
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.isCompatibleWith
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.DoseRecordIndex
import com.mkx.hrttracker.model.medication.recordsFrom
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import com.mkx.hrttracker.reminder.hasReminderOccurrence
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MedicationLogRepository @Inject internal constructor(
    private val databaseHolder: DatabaseHolder,
    private val homeSnapshotRepository: HomeSnapshotRepository,
    private val stockMutator: MedicineStockMutator,
    @AppScope appScope: CoroutineScope,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val entriesFlow: StateFlow<List<MedicationLogEntry>?> =
        databaseHolder.databaseFlow
            .flatMapLatest { database ->
                if (database == null) {
                    flowOf<List<MedicationLogEntry>?>(null)
                } else {
                    // resolveMedicinesForEntries is a separate point-in-time read,
                    // so a medicines-table mutation (displayName, archive, etc.)
                    // wouldn't re-trigger this map on its own. Combine with the
                    // change-only signal so any medicine edit re-resolves logs.
                    combine<List<MedicationLogEntryEntity>, Int, List<MedicationLogEntry>?>(
                        database.medicationLogDao().observeEntries(),
                        database.medicineDao().observeMedicineChangeVersion(),
                    ) { entries, _ ->
                        // Resolve + map can throw transiently: observeEntries() and
                        // observeMedicineChangeVersion() are independently-invalidated
                        // Room flows, so combine can pair a stale entry list with an
                        // already-mutated medicines table (e.g. a restore swaps every
                        // medicine UUID in one transaction). The separate point-in-time
                        // resolveMedicinesForEntries() then can't resolve the old UUID and
                        // toMedicationLogEntryModel()'s checkNotNull(medicine) throws.
                        // Handle it HERE, per emission, so the failure SUPPRESSES the
                        // single (stale) emission instead of cancelling the upstream Room
                        // observation — the next, consistent emission recovers. A terminal
                        // `.catch` outside flatMapLatest would instead freeze this flow
                        // until the database (and thus the app process) is rebuilt.
                        // Suppress (null -> filterNotNull below) rather than emit a
                        // fallback: a fabricated empty list reaches the Plan combine and
                        // renders a one-frame empty/stale mixture before the consistent
                        // emission lands.
                        runCatching {
                            val medicinesByUuid = database.resolveMedicinesForEntries(entries)
                            entries.map { it.toMedicationLogEntryModel(medicinesByUuid) }
                        }.getOrElse { error ->
                            // resolveMedicinesForEntries() suspends, so cancellation
                            // surfaces here as a CancellationException. runCatching would
                            // swallow it (unlike the Flow .catch this replaced); rethrow so
                            // flatMapLatest/scope cancellation is honoured. Rethrow
                            // non-Exception Throwables (Errors) too: only genuine
                            // recoverable failures may be suppressed; an Error must keep
                            // failing loud.
                            if (error is CancellationException) throw error
                            if (error !is Exception) throw error
                            diagnosticsLogger.warning(
                                TAG,
                                "entries_flow_suppressed count=${entries.size}",
                                error,
                            )
                            null
                        }
                    }
                        .filterNotNull()
                        // Per-emission runCatching above recovers from transform
                        // failures; this terminal catch separately guards the Room
                        // flows themselves failing (DB corruption / I/O error). Without
                        // it a recoverable upstream error would reach the Eagerly,
                        // app-scoped stateIn collector and crash the process — appScope
                        // is a SupervisorJob with no CoroutineExceptionHandler.
                        // Exception transform throws are caught above and never reach
                        // here, so the transient-restore freeze does not return; rethrow
                        // CancellationException and non-Exception Throwables (Errors) so
                        // only genuine recoverable failures degrade to an empty list.
                        .catch { error ->
                            if (error is CancellationException) throw error
                            if (error !is Exception) throw error
                            diagnosticsLogger.warning(TAG, "entries_flow_room_error", error)
                            emit(emptyList())
                        }
                }
            }
            .stateIn(
                scope = appScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    private val estradiolEntriesFlow: StateFlow<List<MedicationLogEntry>?> =
        entriesFlow
            .map { entries ->
                entries?.filter { entry ->
                    entry.category == MedicationCategory.ESTRADIOL &&
                        entry.applicationType != MedicationApplicationType.PATCH_OFF
                }
            }
            .stateIn(
                scope = appScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    fun observeEntries(): Flow<List<MedicationLogEntry>?> = entriesFlow

    fun getCachedEntries(): List<MedicationLogEntry>? = entriesFlow.value

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeScheduledEntriesInWindow(
        scheduledStartIso: String,
        scheduledEndIso: String,
    ): Flow<List<MedicationLogEntry>> {
        return databaseHolder.databaseFlow.flatMapLatest { database ->
            database?.let {
                it.medicationLogDao()
                    .observeScheduledEntriesInWindow(
                        scheduledStartIso = scheduledStartIso,
                        scheduledEndIso = scheduledEndIso,
                    )
                    .mapNotNull { entities ->
                        // Same restore race as entriesFlow: a backup restore swaps every
                        // medicine UUID in one transaction, so this point-in-time
                        // resolveMedicinesForEntries() can pair a still-stale entry list
                        // with the already-mutated medicines table and
                        // toMedicationLogEntryModel()'s checkNotNull(medicine) throws.
                        // This flow feeds Home's stock inputs as an UPSTREAM source of
                        // observeHomeRoomInputs' combine, so the throw bypasses that
                        // combine's per-emission guard and would hit Home's terminal
                        // `.catch`, completing the observation and freezing Home until an
                        // app restart. Suppress the single stale emission here (null ->
                        // mapNotNull) so the next, consistent Room invalidation recovers;
                        // a fabricated empty list would render a one-frame wrong stock
                        // state on Home before the consistent emission lands.
                        runCatching {
                            val medicinesByUuid = it.resolveMedicinesForEntries(entities)
                            entities.map { entity ->
                                entity.toMedicationLogEntryModel(
                                    medicinesByUuid
                                )
                            }
                        }.getOrElse { error ->
                            // Rethrow cancellation (resolveMedicinesForEntries suspends)
                            // and non-Exception Throwables (Errors): only genuine
                            // recoverable failures may be suppressed; an Error must keep
                            // failing loud.
                            if (error is CancellationException) throw error
                            if (error !is Exception) throw error
                            diagnosticsLogger.warning(
                                TAG,
                                "scheduled_window_suppressed count=${entities.size}",
                                error,
                            )
                            null
                        }
                    }
                    // Guards the Room flow itself failing (DB corruption / I/O);
                    // Exception transform throws are caught per-emission above and never
                    // reach here. Rethrow CancellationException and non-Exception
                    // Throwables (Errors) so only genuine recoverable failures degrade
                    // to an empty list.
                    .catch { error ->
                        if (error is CancellationException) throw error
                        if (error !is Exception) throw error
                        emit(emptyList())
                    }
            } ?: flowOf(emptyList())
        }
    }

    fun getObservedLatestEstradiolEntryOnOrBefore(
        onOrBefore: Instant,
    ): ObservedEstradiolEntryLookup {
        val entries = estradiolEntriesFlow.value ?: return ObservedEstradiolEntryLookup.NotLoaded
        return ObservedEstradiolEntryLookup.Loaded(
            entry = entries.firstOrNull { entry ->
                !entry.appliedAt.isAfter(onOrBefore)
            }
        )
    }

    fun getObservedLatestTestosteroneEntryOnOrBefore(
        onOrBefore: Instant,
    ): ObservedEstradiolEntryLookup {
        val entries = entriesFlow.value ?: return ObservedEstradiolEntryLookup.NotLoaded
        return ObservedEstradiolEntryLookup.Loaded(
            entry = entries
                .filter { entry ->
                    entry.category == MedicationCategory.TESTOSTERONE &&
                        entry.applicationType != MedicationApplicationType.PATCH_OFF &&
                        !entry.appliedAt.isAfter(onOrBefore)
                }
                .maxWithOrNull(compareBy({ it.appliedAt }, { it.uuid.toString() }))
        )
    }

    suspend fun getEntries(): List<MedicationLogEntry> {
        val database = databaseHolder.get()
        val entities = database.medicationLogDao().getEntries()
        val medicinesByUuid = database.resolveMedicinesForEntries(entities)
        return entities.map { it.toMedicationLogEntryModel(medicinesByUuid) }
    }

    suspend fun getLatestEstradiolEntryOnOrBefore(onOrBefore: Instant): MedicationLogEntry? {
        val database = databaseHolder.get()
        val entity = database.medicationLogDao()
            .getLatestEntryByCategoryOnOrBefore(
                category = MedicationCategory.ESTRADIOL.name,
                onOrBeforeEpochMillis = onOrBefore.toEpochMilli(),
            )
            ?: return null
        val medicinesByUuid = database.resolveMedicinesForEntries(listOf(entity))
        return entity.toMedicationLogEntryModel(medicinesByUuid)
    }

    suspend fun getLatestTestosteroneEntryOnOrBefore(onOrBefore: Instant): MedicationLogEntry? {
        val database = databaseHolder.get()
        val entity = database.medicationLogDao()
            .getLatestEntryByCategoryOnOrBefore(
                category = MedicationCategory.TESTOSTERONE.name,
                onOrBeforeEpochMillis = onOrBefore.toEpochMilli(),
            )
            ?: return null
        val medicinesByUuid = database.resolveMedicinesForEntries(listOf(entity))
        return entity.toMedicationLogEntryModel(medicinesByUuid)
    }

    suspend fun getEntries(uuids: Collection<UUID>): List<MedicationLogEntry> {
        if (uuids.isEmpty()) {
            return emptyList()
        }

        val database = databaseHolder.get()
        val orderedUuids = uuids.distinct().map(UUID::toString)
        val entities = database.medicationLogDao().getEntriesByIds(orderedUuids)
        val medicinesByUuid = database.resolveMedicinesForEntries(entities)
        val entriesByUuid = entities.associateBy(MedicationLogEntryEntity::uuid)

        return orderedUuids.mapNotNull { uuid ->
            entriesByUuid[uuid]?.toMedicationLogEntryModel(medicinesByUuid)
        }
    }

    /** Every record that can be for a dose at [doseAt] or later, which takes in some from before it ([recordsFrom]). */
    suspend fun getScheduledGroupEntriesSince(doseAt: LocalDateTime): List<MedicationLogEntry> {
        val database = databaseHolder.get()
        val entities = database.medicationLogDao()
            .getScheduledGroupEntriesSince(recordsFrom(doseAt).toString())
        val medicinesByUuid = database.resolveMedicinesForEntries(entities)
        return entities.map { it.toMedicationLogEntryModel(medicinesByUuid) }
    }

    /** The patches a removal reminder can be for (see MedicationLogDao.getPatchesWithWearTime). */
    suspend fun getPatchesWithWearTime(): List<MedicationLogEntry> {
        val database = databaseHolder.get()
        val entities = database.medicationLogDao().getPatchesWithWearTime()
        val medicinesByUuid = database.resolveMedicinesForEntries(entities)
        return entities.map { it.toMedicationLogEntryModel(medicinesByUuid) }
    }

    suspend fun getEntry(uuid: UUID): MedicationLogEntry? {
        val database = databaseHolder.get()
        val entity = database.medicationLogDao().getEntry(uuid.toString()) ?: return null
        val medicinesByUuid = database.resolveMedicinesForEntries(listOf(entity))
        return entity.toMedicationLogEntryModel(medicinesByUuid)
    }

    suspend fun deleteEntries(uuids: Collection<UUID>) {
        if (uuids.isEmpty()) {
            return
        }

        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                val uuidStrings = uuids.map(UUID::toString)
                database.medicationLogDao().deleteEntries(uuidStrings)
            }
        }
    }

    suspend fun deleteAllEntries() {
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                database.medicationLogDao().deleteAllEntries()
            }
        }
    }

    suspend fun deleteEntriesForGroup(groupUuid: UUID) {
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                val groupUuidString = groupUuid.toString()
                database.medicationLogDao().deleteEntriesForGroup(groupUuidString)
            }
        }
    }

    suspend fun saveEntry(
        uuid: UUID?,
        medicineUuid: UUID?,
        applicationType: MedicationApplicationType,
        doseInstruction: DoseInstruction,
        sourceGroupUuid: UUID?,
        scheduleTimeUuid: UUID? = null,
        appliedAt: Instant,
        scheduledFor: LocalDateTime? = null,
        count: Int = 1,
        appliedAtTimeZoneId: String = ZoneId.systemDefault().id,
        doseAmountDelta: Double? = null,
        patchWearHours: Double? = null,
        // An edit on the patch sheet: when it was taken off by hand, written with the rest.
        patchRemovedAt: Instant? = null,
        isSubcutaneous: Boolean? = null,
    ) {
        requireValidPatchWearHours(applicationType, patchWearHours)
        if (uuid != null) {
            // Editing an existing log: medication identity is immutable; only
            // the date/time and a patch's wear time may change. The sheet has no count editor, and its
            // count is 1 for a vial or gel container, so the stored count stays.
            homeSnapshotRepository.runHomeDataMutation {
                databaseHolder.withTransaction { database ->
                    val dao = database.medicationLogDao()
                    val updated = if (patchRemovedAt != null) {
                        dao.savePatchWithRemoval(
                            uuid = uuid.toString(),
                            appliedAtEpochMillis = appliedAt.toEpochMilli(),
                            appliedAtTimeZoneId = appliedAtTimeZoneId,
                            removedAtEpochMillis = patchRemovedAt.toEpochMilli(),
                        )
                    } else {
                        dao.updateEditableLogFields(
                            uuid = uuid.toString(),
                            appliedAtEpochMillis = appliedAt.toEpochMilli(),
                            appliedAtTimeZoneId = appliedAtTimeZoneId,
                            scheduledForIso = scheduledFor?.toString(),
                            patchWearHours = patchWearHours,
                            isSubcutaneous = isSubcutaneous,
                        )
                    }
                    // A record deleted meanwhile stays deleted, as before.
                    if (updated == 0 && dao.getEntry(uuid.toString()) != null) {
                        throw PatchWriteRefusedException(PatchWriteRefusal.REMOVED_BEFORE_APPLIED)
                    }
                }
            }
            return
        }

        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                // A sheet opened on a plan slot carries the count it read then; log only
                // what the slot still misses now. The sheet shows the live plan, including
                // a slot that only its records keep, so the occurrence isn't checked.
                val writeCount = if (sourceGroupUuid != null && scheduledFor != null) {
                    database.clampToMissingSlotCounts(
                        listOf(
                            MedicationLogEntryInput(
                                medicineUuid = medicineUuid,
                                applicationType = applicationType,
                                doseInstruction = doseInstruction,
                                sourceGroupUuid = sourceGroupUuid,
                                scheduleTimeUuid = scheduleTimeUuid,
                                appliedAt = appliedAt,
                                scheduledFor = scheduledFor,
                                count = count,
                            )
                        ),
                        requirePlannedOccurrence = false,
                    ).singleOrNull()?.count ?: throw ScheduledDoseAlreadyLoggedException()
                } else {
                    count
                }
                val medicine = medicineUuid?.let { mu ->
                    checkNotNull(database.medicineDao().getByUuid(mu.toString())) {
                        "Medicine $mu was not found."
                    }.toMedicineModel()
                }
                validateMedicationCompatibility(
                    fieldPrefix = "medication log",
                    applicationType = applicationType,
                    doseInstruction = doseInstruction,
                    preparationType = medicine?.preparation?.type,
                )
                medicine?.let { trackedMedicine ->
                    val requested = resolveRequestedDoseForStock(
                        preparation = trackedMedicine.preparation,
                        doseInstruction = doseInstruction,
                        count = writeCount.coerceAtLeast(1),
                        doseAmountDelta = doseAmountDelta,
                    )
                    requested?.let { requestedDose ->
                        stockMutator.resolveDeductionForInsert(
                            database = database,
                            medicineUuid = trackedMedicine.uuid,
                            requestedDose = requestedDose,
                        )
                    }
                }

                database.medicationLogDao().insertEntry(
                    buildEntryEntity(
                        uuid = UUID.randomUUID(),
                        medicine = medicine,
                        applicationType = applicationType,
                        doseInstruction = doseInstruction,
                        sourceGroupUuid = sourceGroupUuid,
                        scheduleTimeUuid = scheduleTimeUuid,
                        appliedAt = appliedAt,
                        scheduledFor = scheduledFor,
                        count = writeCount.coerceAtLeast(1),
                        appliedAtTimeZoneId = appliedAtTimeZoneId,
                        doseAmountDelta = doseAmountDelta,
                        patchWearHours = patchWearHours,
                        isSubcutaneous = isSubcutaneous,
                    )
                )
            }
        }
    }

    suspend fun saveEntries(
        uuids: Collection<UUID>,
        medicineUuid: UUID?,
        applicationType: MedicationApplicationType,
        doseInstruction: DoseInstruction,
        sourceGroupUuid: UUID?,
        scheduleTimeUuid: UUID? = null,
        appliedAt: Instant,
        scheduledFor: LocalDateTime? = null,
        count: Int = 1,
        appliedAtTimeZoneId: String = ZoneId.systemDefault().id,
        isSubcutaneous: Boolean? = null,
    ) {
        val targetUuids = uuids.distinct()
        if (targetUuids.isEmpty()) {
            saveEntry(
                uuid = null,
                medicineUuid = medicineUuid,
                applicationType = applicationType,
                doseInstruction = doseInstruction,
                sourceGroupUuid = sourceGroupUuid,
                scheduleTimeUuid = scheduleTimeUuid,
                appliedAt = appliedAt,
                scheduledFor = scheduledFor,
                count = count,
                appliedAtTimeZoneId = appliedAtTimeZoneId,
                isSubcutaneous = isSubcutaneous,
            )
            return
        }

        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                // Each record keeps its own count, as in a single edit.
                val dao = database.medicationLogDao()
                val updated = dao.updateEditableLogFieldsForUuids(
                    uuids = targetUuids.map(UUID::toString),
                    appliedAtEpochMillis = appliedAt.toEpochMilli(),
                    appliedAtTimeZoneId = appliedAtTimeZoneId,
                    scheduledForIso = scheduledFor?.toString(),
                    isSubcutaneous = isSubcutaneous,
                )
                // All or none: the throw rolls the others back.
                if (updated < dao.getEntriesByIds(targetUuids.map(UUID::toString)).size) {
                    throw PatchWriteRefusedException(PatchWriteRefusal.REMOVED_BEFORE_APPLIED)
                }
            }
        }
    }

    /**
     * "Remove now" on the patch [recordUuid]: removed at [now], and no longer removed
     * automatically. It ends that patch alone: a "Remove patch" record would end every patch on
     * then, the one just put on included.
     * [appliedAt], an application time edited on the sheet, is saved with it. Refused as
     * [PatchWriteRefusal] says.
     *
     * The removal is stored at the start of its minute, as the screens read the clock (Plan's
     * minute), so the patch is not still on for the rest of that minute; never before it went on.
     */
    suspend fun removePatchNow(recordUuid: UUID, now: Instant, appliedAt: ZonedDateTime? = null) =
        updatePatch(recordUuid) { patch ->
            val after = patch.withAppliedAt(appliedAt)
            val nowMillis = now.toEpochMilli()
            // A patch put on after now stays refused: its removal stays now, before it.
            val removedAt = maxOf(
                now.truncatedTo(ChronoUnit.MINUTES).toEpochMilli(),
                minOf(after.appliedAtEpochMillis, nowMillis),
            )
            after.copy(patchWearHours = null, patchRemovedAtEpochMillis = removedAt)
        }

    /**
     * "Confirm" on the patch [recordUuid], after it came off by its wear time: removed by hand at
     * [removedAt], that automatic instant, so it is no longer removed automatically. [appliedAt]
     * as in [removePatchNow]. With [unlessChanged], the reminder's Confirm, a patch that no longer
     * comes off at [removedAt] by its wear time (removed by hand since, or its wear time or
     * application time changed) is refused as [PatchWriteRefusal.CHANGED_SINCE], decided in the
     * write's transaction.
     */
    suspend fun confirmPatchRemoval(
        recordUuid: UUID,
        removedAt: Instant,
        appliedAt: ZonedDateTime? = null,
        unlessChanged: Boolean = false,
    ) =
        updatePatch(recordUuid) { patch ->
            val automaticAt = patch.patchWearHours?.takeIf { patch.patchRemovedAtEpochMillis == null }
                ?.let { hours -> patchWearEndsAt(Instant.ofEpochMilli(patch.appliedAtEpochMillis), hours) }
            if (unlessChanged && automaticAt != removedAt) {
                throw PatchWriteRefusedException(PatchWriteRefusal.CHANGED_SINCE)
            }
            patch.withAppliedAt(appliedAt).copy(patchWearHours = null, patchRemovedAtEpochMillis = removedAt.toEpochMilli())
        }

    /**
     * "Still wearing it": the patch [recordUuid] loses its wear time and removal time, so it is
     * worn until removed, or until the next "Remove patch". [appliedAt] as in [removePatchNow].
     * [wearHours] is a wear time given since on the sheet: it is on until then instead.
     */
    suspend fun keepWearingPatch(recordUuid: UUID, appliedAt: ZonedDateTime? = null, wearHours: Double? = null) {
        requireValidPatchWearHours(MedicationApplicationType.PATCH_ON, wearHours)
        updatePatch(recordUuid) { patch ->
            patch.withAppliedAt(appliedAt).copy(patchWearHours = wearHours, patchRemovedAtEpochMillis = null)
        }
    }

    /** Writes [write]'s change to the patch [recordUuid]'s own times, in one statement. */
    private suspend fun updatePatch(
        recordUuid: UUID,
        write: (MedicationLogEntryEntity) -> MedicationLogEntryEntity,
    ) {
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                val dao = database.medicationLogDao()
                val patch = dao.getEntry(recordUuid.toString())
                    ?.takeIf { entry -> entry.applicationType == MedicationApplicationType.PATCH_ON.name }
                    ?: throw PatchWriteRefusedException(PatchWriteRefusal.RECORD_DELETED)
                val after = write(patch)
                val updated = dao.updatePatch(
                    uuid = after.uuid,
                    appliedAtEpochMillis = after.appliedAtEpochMillis,
                    appliedAtTimeZoneId = after.appliedAtTimeZoneId,
                    patchWearHours = after.patchWearHours,
                    patchRemovedAtEpochMillis = after.patchRemovedAtEpochMillis,
                )
                if (updated == 0) throw PatchWriteRefusedException(PatchWriteRefusal.REMOVED_BEFORE_APPLIED)
            }
        }
    }

    private fun MedicationLogEntryEntity.withAppliedAt(appliedAt: ZonedDateTime?) = appliedAt?.let {
        copy(appliedAtEpochMillis = it.toInstant().toEpochMilli(), appliedAtTimeZoneId = it.zone.id)
    } ?: this

    /**
     * The patch sheet's Save with a removal time: [removedAtEpochMillis] as the patch's own, with
     * the application time and with no wear time, as Remove now and Confirm leave it: it was
     * taken off by hand. A "Remove patch" record never moves: the sheet does not edit the removal
     * of a patch such a record ended, that record does. 0 when the patch is gone, or it would come
     * off before it went on.
     */
    private suspend fun MedicationLogDao.savePatchWithRemoval(
        uuid: String,
        appliedAtEpochMillis: Long,
        appliedAtTimeZoneId: String,
        removedAtEpochMillis: Long,
    ): Int {
        getEntry(uuid)?.takeIf { entry -> entry.applicationType == MedicationApplicationType.PATCH_ON.name }
            ?: return 0
        return updatePatch(uuid, appliedAtEpochMillis, appliedAtTimeZoneId, patchWearHours = null, removedAtEpochMillis)
    }

    /**
     * Logs [entries] and deducts their stock. An entry for a plan slot is trimmed to what
     * the slot still misses, decided under the write lock: the caller read the slot before
     * it, so another writer may have logged it since, or a restore replaced the plan.
     * Returns what was written; empty when nothing was left to log.
     */
    suspend fun saveNewEntries(
        entries: Collection<MedicationLogEntryInput>,
    ): List<MedicationLogEntryInput> {
        // A widget or notification acts on a snapshot that can predate a plan edit or a
        // restore, so the dated slot must still be planned too.
        return insertNewEntries(entries, deductStock = true, requirePlannedOccurrence = true)
    }

    /**
     * Bulk insert used by retrospective backfill flows (Batch Add, the plan editor's past
     * records). Most backfill callers preserve current stock because the user is reconstructing
     * history they already lived through; Batch Add can opt into deducting it now. Trimmed as
     * [saveNewEntries] is, so a dose logged after the caller read the slots isn't logged twice;
     * the caller built them from past occurrences, so they aren't checked against the plan.
     * Returns what was written.
     */
    suspend fun saveBackfillEntries(
        entries: Collection<MedicationLogEntryInput>,
        deductStock: Boolean = false,
    ): List<MedicationLogEntryInput> {
        return insertNewEntries(entries, deductStock = deductStock, requirePlannedOccurrence = false)
    }

    private suspend fun insertNewEntries(
        entries: Collection<MedicationLogEntryInput>,
        deductStock: Boolean,
        requirePlannedOccurrence: Boolean,
    ): List<MedicationLogEntryInput> {
        if (entries.isEmpty()) {
            return emptyList()
        }

        return homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                val written = database.clampToMissingSlotCounts(entries, requirePlannedOccurrence)
                val medicineDao = database.medicineDao()
                val medicineByUuid = mutableMapOf<UUID, Medicine>()
                val entities = written.map { entry ->
                    val medicine = entry.medicineUuid?.let { mu ->
                        medicineByUuid.getOrPut(mu) {
                            checkNotNull(medicineDao.getByUuid(mu.toString())) {
                                "Medicine $mu was not found."
                            }.toMedicineModel()
                        }
                    }
                    validateMedicationCompatibility(
                        fieldPrefix = "medication log",
                        applicationType = entry.applicationType,
                        doseInstruction = entry.doseInstruction,
                        preparationType = medicine?.preparation?.type,
                    )
                    if (deductStock) {
                        medicine?.let { trackedMedicine ->
                            val requested = resolveRequestedDoseForStock(
                                preparation = trackedMedicine.preparation,
                                doseInstruction = entry.doseInstruction,
                                count = entry.count.coerceAtLeast(1),
                            )
                            requested?.let { requestedDose ->
                                stockMutator.resolveDeductionForInsert(
                                    database = database,
                                    medicineUuid = trackedMedicine.uuid,
                                    requestedDose = requestedDose,
                                )
                            }
                        }
                    }

                    buildEntryEntity(
                        uuid = UUID.randomUUID(),
                        medicine = medicine,
                        applicationType = entry.applicationType,
                        doseInstruction = entry.doseInstruction,
                        sourceGroupUuid = entry.sourceGroupUuid,
                        scheduleTimeUuid = entry.scheduleTimeUuid,
                        appliedAt = entry.appliedAt,
                        scheduledFor = entry.scheduledFor,
                        count = entry.count.coerceAtLeast(1),
                        appliedAtTimeZoneId = entry.appliedAtTimeZoneId,
                        patchWearHours = entry.patchWearHours,
                        isSubcutaneous = entry.isSubcutaneous,
                    )
                }
                database.medicationLogDao().insertEntries(entities)
                written
            }
        }
    }

    /**
     * Trims [entries] for a plan slot to what the live plan still misses there, per
     * medication signature, counting every record attached to the slot as
     * [buildMissingScheduledLogEntries] does. Run inside the insert's transaction. Drops an
     * entry whose plan or dose no longer exists, or, with [requirePlannedOccurrence], whose
     * dated slot the plan no longer schedules. Keeps an entry with no slot as it is.
     */
    private suspend fun HrtTrackerDatabase.clampToMissingSlotCounts(
        entries: Collection<MedicationLogEntryInput>,
        requirePlannedOccurrence: Boolean,
    ): List<MedicationLogEntryInput> {
        val doseTimes = entries
            .filter { entry -> entry.sourceGroupUuid != null }
            .mapNotNull { entry -> entry.scheduledFor }
        if (doseTimes.isEmpty()) return entries.toList()
        // A backfill covers many slots of one plan: read the plan, and the records over the
        // batch's medication days, once.
        val recordEntities = medicationLogDao().getScheduledEntriesInWindow(
            scheduledStartIso = recordsFrom(doseTimes.min()).toString(),
            scheduledEndIso = doseTimes.max().toLocalDate().plusDays(2).atStartOfDay().toString(),
        )
        val recordMedicines = resolveMedicinesForEntries(recordEntities)
        val recordIndex = DoseRecordIndex(recordEntities.map { entity -> entity.toMedicationLogEntryModel(recordMedicines) })
        val missingBySlot = mutableMapOf<MedicationReminderSlot, MutableMap<MedicationSignature, Int>>()
        val groups = mutableMapOf<UUID, MedicationGroup?>()
        return entries.mapNotNull { entry ->
            val slot = MedicationReminderSlot(
                groupUuid = entry.sourceGroupUuid ?: return@mapNotNull entry,
                scheduledAt = entry.scheduledFor ?: return@mapNotNull entry,
                scheduleTimeUuid = entry.scheduleTimeUuid,
            )
            val missing = missingBySlot.getOrPut(slot) {
                val group = groups.getOrPut(slot.groupUuid) {
                    medicationGroupDao().getGroup(slot.groupUuid.toString())?.let { groupEntity ->
                        groupEntity.toMedicationGroupModel(resolveMedicinesForGroups(listOf(groupEntity)))
                    }
                }
                missingCountsAt(
                    group = group,
                    slot = slot,
                    recordIndex = recordIndex,
                    requirePlannedOccurrence = requirePlannedOccurrence,
                )
            }
            val signature = entry.signature()
            val count = minOf(entry.count.coerceAtLeast(1), missing[signature] ?: 0)
            if (count <= 0) {
                return@mapNotNull null
            }
            missing[signature] = missing.getValue(signature) - count
            // A patch logged for a plan slot comes off when the plan says, unless the caller set it.
            val planWearHours = groups[slot.groupUuid]?.timeline
                ?.doseNamed(slot.scheduleTimeUuid, slot.scheduledAt)?.medications
                ?.firstOrNull { medication -> MedicationSignature.fromGroupMedication(medication) == signature }
                ?.patchWearHours
            entry.copy(count = count, patchWearHours = entry.patchWearHours ?: planWearHours)
        }
    }

    /** What [slot] misses, from the records in [recordIndex]. */
    private fun missingCountsAt(
        group: MedicationGroup?,
        slot: MedicationReminderSlot,
        recordIndex: DoseRecordIndex,
        requirePlannedOccurrence: Boolean,
    ): MutableMap<MedicationSignature, Int> {
        if (group == null) return mutableMapOf()
        if (requirePlannedOccurrence && !group.hasReminderOccurrence(slot)) {
            return mutableMapOf()
        }
        return buildMissingScheduledLogEntries(
            group = group,
            slot = slot,
            entries = recordIndex.near(group.timeline.doseNamed(slot.scheduleTimeUuid, slot.scheduledAt)),
            appliedAt = slot.scheduledAt.atZone(ZoneId.systemDefault()).toInstant(),
        ).associateTo(mutableMapOf()) { missing -> missing.signature() to missing.count }
    }

    private fun buildEntryEntity(
        uuid: UUID,
        medicine: Medicine?,
        applicationType: MedicationApplicationType,
        doseInstruction: DoseInstruction,
        sourceGroupUuid: UUID?,
        scheduleTimeUuid: UUID?,
        appliedAt: Instant,
        scheduledFor: LocalDateTime?,
        count: Int,
        appliedAtTimeZoneId: String,
        doseAmountDelta: Double? = null,
        patchWearHours: Double? = null,
        isSubcutaneous: Boolean? = null,
    ): MedicationLogEntryEntity {
        validateMedicationCompatibility(
            fieldPrefix = "medication log",
            applicationType = applicationType,
            doseInstruction = doseInstruction,
            preparationType = medicine?.preparation?.type,
        )
        val category = medicine?.category ?: MedicationCategory.ESTRADIOL
        val equivalentE2Mg = medicine?.let {
            DoseInstructionCalculator.perUnitEquivalentE2Mg(
                medicine = it,
                doseInstruction = doseInstruction,
                doseAmountDelta = doseAmountDelta,
            )
        }
        val doseInstructionFields = doseInstruction.toStorageFields()
        return MedicationLogEntryEntity(
            uuid = uuid.toString(),
            category = category.name,
            medicineUuid = medicine?.uuid?.toString(),
            applicationType = applicationType.name,
            doseInstructionKind = doseInstructionFields.doseInstructionKind,
            tabletFractionNumerator = doseInstructionFields.tabletFractionNumerator,
            tabletFractionDenominator = doseInstructionFields.tabletFractionDenominator,
            doseVolumeMl = doseInstructionFields.doseVolumeMl,
            doseWeightGrams = doseInstructionFields.doseWeightGrams,
            equivalentE2Mg = equivalentE2Mg,
            sourceGroupUuid = sourceGroupUuid?.toString(),
            scheduleTimeUuid = scheduleTimeUuid?.toString(),
            appliedAtEpochMillis = appliedAt.toEpochMilli(),
            appliedAtTimeZoneId = appliedAtTimeZoneId,
            scheduledForIso = scheduledFor?.toString(),
            count = count.coerceAtLeast(1),
            gelApplicationArea = MedicationGelApplicationArea.DEFAULT.name,
            doseAmountDelta = doseAmountDelta,
            patchWearHours = patchWearHours,
            isSubcutaneous = isSubcutaneous,
        )
    }
}

internal fun validateMedicationCompatibility(
    fieldPrefix: String,
    applicationType: MedicationApplicationType,
    doseInstruction: DoseInstruction,
    preparationType: MedicinePreparationType?,
) {
    require(applicationType.isCompatibleWith(preparationType)) {
        "$fieldPrefix applicationType=$applicationType is not compatible with preparation=$preparationType."
    }
    require(doseInstruction.isCompatibleWith(preparationType)) {
        "$fieldPrefix doseInstruction=${doseInstruction.kind} is not compatible with preparation=$preparationType."
    }
}

internal fun resolveRequestedDoseForStock(
    preparation: MedicinePreparation,
    doseInstruction: DoseInstruction,
    count: Int,
    doseAmountDelta: Double? = null,
): Double? {
    val perAdministration = when (val dose = doseInstruction) {
        is DoseInstruction.TabletFraction -> {
            if (preparation is MedicinePreparation.Pill) {
                dose.numerator.toDouble() / dose.denominator.toDouble()
            } else {
                return null
            }
        }

        DoseInstruction.WholeUnit -> when (preparation) {
            is MedicinePreparation.Capsule,
            is MedicinePreparation.InjectionSingleUseVial,
            is MedicinePreparation.GelSachet,
            is MedicinePreparation.Patch -> 1.0

            else -> return null
        }

        is DoseInstruction.VolumeMl -> {
            if (preparation is MedicinePreparation.InjectionMultiUseVial) {
                DoseInstructionCalculator.effectivePerAdministrationStockAmount(
                    preparation = preparation,
                    doseInstruction = dose,
                    doseAmountDelta = doseAmountDelta,
                ) ?: dose.valueMl
            } else {
                return null
            }
        }

        is DoseInstruction.WeightGrams -> {
            if (preparation is MedicinePreparation.GelContainer) {
                DoseInstructionCalculator.effectivePerAdministrationStockAmount(
                    preparation = preparation,
                    doseInstruction = dose,
                    doseAmountDelta = doseAmountDelta,
                ) ?: dose.valueGrams
            } else {
                return null
            }
        }

        DoseInstruction.Noop -> return null
    }
    return perAdministration * count.toDouble()
}

sealed interface ObservedEstradiolEntryLookup {
    data object NotLoaded : ObservedEstradiolEntryLookup

    data class Loaded(
        val entry: MedicationLogEntry?,
    ) : ObservedEstradiolEntryLookup
}

data class MedicationLogEntryInput(
    val medicineUuid: UUID?,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val sourceGroupUuid: UUID?,
    val scheduleTimeUuid: UUID? = null,
    val appliedAt: Instant,
    val scheduledFor: LocalDateTime? = null,
    val count: Int = 1,
    val appliedAtTimeZoneId: String = ZoneId.systemDefault().id,
    // Null on a plan slot's record takes the plan item's wear time.
    val patchWearHours: Double? = null,
    val isSubcutaneous: Boolean? = null,
) {
    init {
        require(medicineUuid != null || applicationType == MedicationApplicationType.PATCH_OFF) {
            "Only a PATCH_OFF log may omit its medicine."
        }
        requireValidPatchWearHours(applicationType, patchWearHours)
    }
}

private fun MedicationLogEntryInput.signature(): MedicationSignature =
    MedicationSignature.fromValues(medicineUuid, applicationType, doseInstruction)

/** Why a patch write is refused, for the sheet to say. */
enum class PatchWriteRefusal {
    /** The record was deleted meanwhile. */
    RECORD_DELETED,

    /** The patch would be taken off before it went on. */
    REMOVED_BEFORE_APPLIED,

    /** The patch no longer comes off by its wear time at the time a reminder was for. */
    CHANGED_SINCE,
}

class PatchWriteRefusedException(val refusal: PatchWriteRefusal) :
    IllegalStateException("The patch write is refused: $refusal.")

/** A new record for a plan slot found nothing of its dose still missing there. */
class ScheduledDoseAlreadyLoggedException : IllegalStateException(
    "The slot already has every record of this dose.",
)

private const val TAG = "MedicationLogRepository"
