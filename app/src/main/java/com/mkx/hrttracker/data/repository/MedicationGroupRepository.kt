package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationGroupEntity
import com.mkx.hrttracker.data.local.MedicationGroupItemEntity
import com.mkx.hrttracker.data.local.MedicationGroupScheduleTimeEntity
import com.mkx.hrttracker.data.local.MedicationGroupWeeklyDayEntity
import com.mkx.hrttracker.data.local.MedicationGroupWithItemsEntity
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGelApplicationArea
import com.mkx.hrttracker.model.medication.requireValidPatchWearHours
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.normalizeMedicationCount
import com.mkx.hrttracker.model.medication.cutoffAt
import com.mkx.hrttracker.model.medication.orRepeatedHourEnd
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleTime
import com.mkx.hrttracker.model.medication.PlanRevision
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.atStoredZone
import com.mkx.hrttracker.util.isPastMidnight
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.medicationDayStart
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
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MedicationGroupRepository @Inject constructor(
    private val databaseHolder: DatabaseHolder,
    private val homeSnapshotRepository: HomeSnapshotRepository,
    @AppScope appScope: CoroutineScope,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val groupsFlow: StateFlow<List<MedicationGroup>?> =
        databaseHolder.databaseFlow
            .flatMapLatest { database ->
                if (database == null) {
                    flowOf<List<MedicationGroup>?>(null)
                } else {
                    // resolveMedicinesForGroups is a separate point-in-time read,
                    // so a medicines-table mutation (displayName, archive, etc.)
                    // wouldn't re-trigger this map on its own. Combine with the
                    // change-only signal so any medicine edit re-resolves slots.
                    combine<List<MedicationGroupWithItemsEntity>, Int, List<MedicationGroup>?>(
                        database.medicationGroupDao().observeGroups(),
                        database.medicineDao().observeMedicineChangeVersion(),
                    ) { groups, _ ->
                        // Resolve + map can throw transiently: observeGroups() and
                        // observeMedicineChangeVersion() are independently-invalidated
                        // Room flows, so combine can pair a stale group list with an
                        // already-mutated medicines table (e.g. a restore swaps every
                        // medicine UUID in one transaction). The separate point-in-time
                        // resolveMedicinesForGroups() then can't resolve the old UUID and
                        // toMedicationGroupModel()'s checkNotNull(medicine) throws. Handle
                        // it HERE, per emission, so the failure SUPPRESSES the single
                        // (stale) emission instead of cancelling the upstream Room
                        // observation — the next, consistent emission recovers. A terminal
                        // `.catch` outside flatMapLatest would instead freeze this flow
                        // until the database (and thus the app process) is rebuilt.
                        // Suppress (null -> filterNotNull below) rather than emit a
                        // fallback: a fabricated empty list reaches the Plan combine and
                        // renders a one-frame empty/stale mixture before the consistent
                        // emission lands.
                        runCatching {
                            val medicinesByUuid = database.resolveMedicinesForGroups(groups)
                            groups.map { it.toMedicationGroupModel(medicinesByUuid) }
                        }.getOrElse { error ->
                            // resolveMedicinesForGroups() suspends, so cancellation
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
                                "groups_flow_suppressed count=${groups.size}",
                                error,
                            )
                            null
                        }
                    }
                        .filterNotNull()
                        // Per-emission runCatching above recovers from transform
                        // failures; this separately guards the Room flows themselves
                        // failing (a failed open, DB corruption, I/O error). Without it a
                        // recoverable upstream error would reach the Eagerly, app-scoped
                        // stateIn collector and crash the process — appScope is a
                        // SupervisorJob with no CoroutineExceptionHandler. Null, not an
                        // empty list, which reads as "no data", and it reads again.
                        .retryRecoverableDatabaseError(null) { error ->
                            diagnosticsLogger.warning(TAG, "groups_flow_room_error", error)
                        }
                }
            }
            .stateIn(
                scope = appScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    fun observeGroups(): Flow<List<MedicationGroup>?> = groupsFlow

    fun getCachedGroup(uuid: UUID): MedicationGroup? {
        return groupsFlow.value?.firstOrNull { group -> group.uuid == uuid }
    }

    fun getCachedGroups(): List<MedicationGroup>? = groupsFlow.value

    suspend fun getGroups(): List<MedicationGroup> {
        val database = databaseHolder.get()
        val groups = database.medicationGroupDao().getGroups()
        val medicinesByUuid = database.resolveMedicinesForGroups(groups)
        return groups.map { it.toMedicationGroupModel(medicinesByUuid) }
    }

    suspend fun getActiveGroups(): List<MedicationGroup> {
        return getGroups().filter { group -> group.archivedAt == null }
    }

    suspend fun getGroup(uuid: UUID): MedicationGroup? {
        val database = databaseHolder.get()
        val group = database.medicationGroupDao().getGroup(uuid.toString()) ?: return null
        val medicinesByUuid = database.resolveMedicinesForGroups(listOf(group))
        return group.toMedicationGroupModel(medicinesByUuid)
    }

    suspend fun deleteGroup(uuid: UUID) {
        deleteGroupInternal(uuid, deleteRelatedEntries = false)
    }

    suspend fun deleteGroupAndRelatedEntries(uuid: UUID) {
        deleteGroupInternal(uuid, deleteRelatedEntries = true)
    }

    /** Archives [uuid] and returns its cutoff, the local moment its plan ends. */
    suspend fun archiveGroup(
        uuid: UUID,
        // null archives as of `now` (the confirm-time instant, minute-granular),
        // matching the original archive behavior; a non-null date, yesterday at
        // the latest, archives through the end of that medication day (the
        // plan owns the whole day).
        archivedThroughDate: LocalDate? = null,
        now: Instant = Instant.now(),
    ): LocalDateTime {
        var cutoff: LocalDateTime? = null
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                cutoff = archiveGroupIn(database, uuid, archivedThroughDate, now)
            }
        }
        return checkNotNull(cutoff)
    }

    private suspend fun archiveGroupIn(
        database: HrtTrackerDatabase,
        uuid: UUID,
        archivedThroughDate: LocalDate?,
        now: Instant,
    ): LocalDateTime {
        val nowEpochMillis = now.toEpochMilli()
        val systemZone = ZoneId.systemDefault()
        val nowLocal = now.toLocalDateTime(systemZone)
        val groupRow = database.medicationGroupDao().getGroup(uuid.toString())
            ?: throw MedicationGroupNotFoundException(uuid)
        // Archived is final: archiving again would move its cutoff.
        if (groupRow.group.archivedAtEpochMillis != null) {
            throw MedicationGroupAlreadyArchivedException(uuid)
        }
        // On a repeated hour's second pass, that hour's end: the doses of its first pass are
        // behind the cutoff, so a logged one doesn't block the archive and a missed one stays.
        // After a skipped hour, its first dose still to come, which goes with the plan.
        val plan = groupRow.toMedicationGroupModel(database.resolveMedicinesForGroups(listOf(groupRow)))
        val cutoffNow = plan.timeline.cutoffAt(nowLocal, now, systemZone)
        // The cutoff, the latest date and the record floor follow the plan's own day ending, each
        // the one in force then.
        val archiveCutoffLocal = archivedThroughDate?.let(plan.timeline::endOf) ?: cutoffNow
        val archiveCutoffEpochMillis = if (archivedThroughDate != null) {
            archiveCutoffLocal.atZone(systemZone).toInstant().toEpochMilli()
        } else {
            nowEpochMillis
        }
        val currentOrFuturePlannedSlotCount = database.medicationLogDao()
            .getCurrentOrFuturePlannedSlotCountForGroup(
                groupUuid = uuid.toString(),
                onOrAfterScheduledForIso = cutoffNow.toString(),
            )
        if (currentOrFuturePlannedSlotCount > 0) {
            throw CurrentOrFuturePlannedSlotsBlockArchiveException(uuid)
        }
        // The min-date floor only constrains an explicitly picked
        // backdate. The "Now" default (null) archives at the confirm
        // instant — the original pre-backdating behavior — and is never
        // floored: a not-yet-started or future-dated plan stays cancelable
        // as of now, and logged history can't be truncated this way because
        // doses scheduled at/after now are already rejected by the
        // current/future planned-slot guard above.
        if (archivedThroughDate != null) {
            // Ceiling: never store a future cutoff. archivedAt is set at the
            // mutation instant, so a future cutoff would hide the group from
            // active lists/reminders now while its plan still owns the slots
            // up to that cutoff. Through yesterday at the latest, the cutoff is
            // at most the start of today's medication day; "Now" covers today.
            // The UI clamps to yesterday, but the repository is the
            // authoritative invariant enforcer for non-UI callers.
            val maxArchiveDate = plan.timeline.dayUnderWay(nowLocal).minusDays(1)
            if (archivedThroughDate.isAfter(maxArchiveDate)) {
                throw ArchiveDateAfterTodayException(
                    uuid = uuid,
                    archivedThroughDate = archivedThroughDate,
                    maxArchiveDate = maxArchiveDate,
                )
            }
            // Floor on the schedule start (plan's first owned day), not the
            // wall-clock creation time: a backdated/backfilled plan can start
            // before the group row was created, and archiving through any day
            // from the start onward yields a valid (non-empty) plan window.
            val scheduleSinceDate = plan.firstSchedule.since
            val latestRecordedDoseDate = database.medicationLogDao()
                .getEntriesForGroup(uuid.toString())
                .maxOfOrNull { entry ->
                    val at = entry.scheduledForIso?.let(LocalDateTime::parse)
                        ?: atStoredZone(Instant.ofEpochMilli(entry.appliedAtEpochMillis), entry.appliedAtTimeZoneId, systemZone)
                    medicationDay(at, plan.dayBoundaryAt(at))
                }
            val minArchiveDate =
                maxOf(scheduleSinceDate, latestRecordedDoseDate ?: scheduleSinceDate)
            if (archivedThroughDate.isBefore(minArchiveDate)) {
                throw ArchiveDateBeforeRecordedDoseException(
                    uuid = uuid,
                    archivedThroughDate = archivedThroughDate,
                    minArchiveDate = minArchiveDate,
                )
            }
        }
        database.medicationGroupDao().updateGroupArchiveState(
            uuid = uuid.toString(),
            archivedAtEpochMillis = archiveCutoffEpochMillis,
            archivedAtLocalIso = archiveCutoffLocal.toString(),
            updatedAtEpochMillis = nowEpochMillis,
        )
        return archiveCutoffLocal
    }

    /**
     * Saves a new plan when [uuid] is null, else edits the plan [uuid]. What a plan with records asked
     * for until [now] stays as it was: a change to its doses takes over from there, as its next
     * revision ([changedBy]). Refused as [saveRefusal] says.
     */
    suspend fun saveGroup(
        uuid: UUID?,
        name: String,
        colorKey: MedicationGroupColorKey,
        schedule: MedicationGroupScheduleInput,
        medications: List<MedicationGroupMedicationInput>,
        notificationsEnabled: Boolean = false,
        includePastScheduledSlots: Boolean = true,
        now: Instant = Instant.now(),
    ): UUID {
        val nowEpochMillis = now.toEpochMilli()
        // Only the slots' effectiveFrom reads it: on a repeated hour's second pass, a hidden past
        // ends with that hour, so the doses of its first pass are hidden too.
        val nowLocal = now.toLocalDateTime().orRepeatedHourEnd(now)
        val groupUuid = uuid ?: UUID.randomUUID()
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                val dao = database.medicationGroupDao()
                val existingGroup = uuid?.let { dao.getGroup(it.toString()) }
                val existingGroupRow = existingGroup?.group
                val createdAtEpochMillis = existingGroupRow?.createdAtEpochMillis ?: nowEpochMillis
                val doseTimes = if (existingGroup == null) {
                    emptyList()
                } else {
                    database.medicationLogDao().getEntriesForGroup(groupUuid.toString())
                }.map { entry -> entry.scheduledForIso?.let(LocalDateTime::parse) }
                val savedGroup = existingGroup?.toMedicationGroupModel(
                    database.resolveMedicinesForGroups(listOf(existingGroup)),
                )
                val planWithPast = savedGroup?.takeIf { plan -> plan.keepsPast(hasRecords = doseTimes.isNotEmpty()) }
                val loggedDoseTimes = doseTimes.filterNotNull()
                saveRefusal(
                    isEditing = uuid != null,
                    saved = savedGroup,
                    schedule = schedule,
                    medications = medications,
                    hasRecords = doseTimes.isNotEmpty(),
                    loggedDoseTimes = loggedDoseTimes,
                    now = nowLocal,
                )?.let { refusal -> throw MedicationGroupSaveRefusedException(groupUuid, refusal) }
                val changedPlan = planWithPast?.takeIf { plan -> plan.isChangedBy(schedule, medications) }
                    ?.changedBy(schedule, medications, loggedDoseTimes, nowLocal)
                val revisions = existingGroup?.revisions.orEmpty().let { stored ->
                    if (changedPlan == null) return@let stored
                    val earlier = stored.map { it.endedBy(nowLocal) }
                    if (changedPlan.earlierRevisions.size > earlier.size) {
                        earlier + checkNotNull(existingGroup).asRevision(until = nowLocal)
                    } else {
                        earlier
                    }
                }
                // A plan with a past keeps its past option, also one that got its first record as it was edited.
                val savedIncludePastScheduledSlots =
                    planWithPast?.includePastScheduledSlots ?: includePastScheduledSlots
                val didBackfillModeChange = existingGroupRow != null &&
                        existingGroupRow.includePastScheduledSlots != savedIncludePastScheduledSlots
                val scheduleStartLocal = schedule.startAt ?: schedule.since.atStartOfDay()
                val changedSlots = changedPlan?.schedule?.timeSlots
                val existingScheduleTimesByUuid = existingGroup
                    ?.scheduleTimes
                    ?.associateBy(MedicationGroupScheduleTimeEntity::uuid)
                    .orEmpty()
                val preparationTypesByMedicineUuid = database.resolvePreparationTypesByMedicineUuid(
                    medications = medications,
                )
                // An item unchanged as the editor shows it keeps its stored count: it shows some legacy ones as 1.
                val keptItemCounts = planWithPast?.let { plan ->
                    val kept = medications.filter(plan::keepsItem).mapTo(mutableSetOf()) { medication -> medication.uuid.toString() }
                    checkNotNull(existingGroup).items.filter { item -> item.uuid in kept }.associate { item -> item.uuid to item.count }
                }.orEmpty()

                dao.upsertGroupWithItems(
                    group = MedicationGroupEntity(
                        uuid = groupUuid.toString(),
                        name = name,
                        colorKey = colorKey.name,
                        notificationsEnabled = notificationsEnabled,
                        scheduleType = schedule.type.name,
                        scheduleInterval = schedule.interval,
                        scheduleSinceEpochDay = ((changedPlan ?: planWithPast)?.schedule?.since ?: schedule.since).toEpochDay(),
                        createdAtEpochMillis = createdAtEpochMillis,
                        updatedAtEpochMillis = nowEpochMillis,
                        archivedAtEpochMillis = existingGroupRow?.archivedAtEpochMillis,
                        archivedAtLocalIso = existingGroupRow?.archivedAtLocalIso,
                        includePastScheduledSlots = savedIncludePastScheduledSlots,
                        replacedByGroupUuid = existingGroupRow?.replacedByGroupUuid,
                        // Only carried: nothing reads it any more.
                        recreatedFromGroupUuid = existingGroupRow?.recreatedFromGroupUuid,
                        dayEndsAtFourAm = schedule.dayBoundary.endsAtFourAm,
                    ),
                    items = medications.mapIndexed { index, medication ->
                        val preparationType = medication.medicineUuid
                            ?.let(preparationTypesByMedicineUuid::get)
                        validateMedicationCompatibility(
                            fieldPrefix = "medication group item ${medication.medicineUuid}",
                            applicationType = medication.applicationType,
                            doseInstruction = medication.doseInstruction,
                            preparationType = preparationType,
                        )
                        val doseInstructionFields = medication.doseInstruction.toStorageFields()
                        MedicationGroupItemEntity(
                            uuid = (medication.uuid ?: UUID.randomUUID()).toString(),
                            groupUuid = groupUuid.toString(),
                            sortOrder = index,
                            count = keptItemCounts[medication.uuid?.toString()] ?: medication.count,
                            medicineUuid = medication.medicineUuid?.toString(),
                            applicationType = medication.applicationType.name,
                            doseInstructionKind = doseInstructionFields.doseInstructionKind,
                            tabletFractionNumerator = doseInstructionFields.tabletFractionNumerator,
                            tabletFractionDenominator = doseInstructionFields.tabletFractionDenominator,
                            doseVolumeMl = doseInstructionFields.doseVolumeMl,
                            doseWeightGrams = doseInstructionFields.doseWeightGrams,
                            gelApplicationArea = MedicationGelApplicationArea.DEFAULT.name,
                            patchWearHours = medication.patchWearHours,
                            isSubcutaneous = medication.isSubcutaneous,
                        )
                    },
                    scheduleTimes = if (planWithPast != null && changedPlan == null) {
                        checkNotNull(existingGroup).scheduleTimes
                    } else schedule.timeSlots.mapIndexed { index, scheduleTime ->
                        val time = scheduleTime.time.withSecond(0).withNano(0)
                        val changedSlot = changedSlots?.get(index)
                        val scheduleTimeUuid = changedSlot?.uuid ?: scheduleTime.uuid ?: UUID.randomUUID()
                        val existingScheduleTime =
                            existingScheduleTimesByUuid[scheduleTimeUuid.toString()]
                        val existingTime = existingScheduleTime?.let { existingTimeRow ->
                            LocalTime.of(existingTimeRow.hourOfDay, existingTimeRow.minuteOfHour)
                        }
                        val effectiveFromLocal = when {
                            changedSlot != null -> changedSlot.effectiveFrom.toString()

                            includePastScheduledSlots ->
                                scheduleStartLocal.toString()

                            didBackfillModeChange ->
                                maxOf(nowLocal, schedule.startAt ?: nowLocal).toString()

                            existingScheduleTime != null && existingTime == time ->
                                existingScheduleTime.keptEffectiveFrom(nowLocal, schedule.startAt)

                            // effectiveFrom marks when this time was added (now),
                            // not the start date. `since` already gates generation
                            // in PlanTimeline, so a future start needs nothing
                            // more here — and pinning effectiveFrom to `since`
                            // would orphan slots if the start is later edited
                            // earlier (the preserved future effectiveFrom would
                            // filter the now-valid slots). An explicit start later
                            // than now still holds, and keptEffectiveFrom lowers it
                            // again if the start later moves earlier.
                            else -> maxOf(nowLocal, schedule.startAt ?: nowLocal).toString()
                        }
                        MedicationGroupScheduleTimeEntity(
                            uuid = scheduleTimeUuid.toString(),
                            groupUuid = groupUuid.toString(),
                            sortOrder = index,
                            hourOfDay = time.hour,
                            minuteOfHour = time.minute,
                            effectiveFromLocalIso = effectiveFromLocal,
                        )
                    },
                    weeklyDays = schedule.weeklyDaysOfWeek
                        .sortedBy { it.value }
                        .map { dayOfWeek ->
                            MedicationGroupWeeklyDayEntity(
                                groupUuid = groupUuid.toString(),
                                dayOfWeek = dayOfWeek.value
                            )
                        },
                    revisions = revisions,
                )
            }
        }

        return groupUuid
    }

    private suspend fun HrtTrackerDatabase.resolvePreparationTypesByMedicineUuid(
        medications: List<MedicationGroupMedicationInput>,
    ): Map<UUID, MedicinePreparationType> {
        val medicineUuids = medications
            .mapNotNull(MedicationGroupMedicationInput::medicineUuid)
            .distinct()
        if (medicineUuids.isEmpty()) {
            return emptyMap()
        }

        val medicineEntitiesByUuid = medicineDao()
            .getByUuids(medicineUuids.map(UUID::toString))
            .associateBy { entity -> entity.uuid }
        return medicineUuids.associateWith { uuid ->
            val entity = checkNotNull(medicineEntitiesByUuid[uuid.toString()]) {
                "Medicine $uuid was not found."
            }
            enumValueOf<MedicinePreparationType>(entity.preparationType)
        }
    }

    private suspend fun deleteGroupInternal(
        uuid: UUID,
        deleteRelatedEntries: Boolean,
    ) {
        val groupUuid = uuid.toString()
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                if (deleteRelatedEntries) {
                    database.medicationLogDao().deleteEntriesForGroup(groupUuid)
                } else {
                    database.medicationLogDao().reclassifyEntriesForDeletedGroup(groupUuid)
                }
                database.medicationGroupDao().deleteGroup(groupUuid)
            }
        }
    }
}

class MedicationGroupNotFoundException(
    uuid: UUID,
) : NoSuchElementException("Medication group $uuid was not found.")

class CurrentOrFuturePlannedSlotsBlockArchiveException(
    uuid: UUID,
) : IllegalStateException(
    "Medication group $uuid has current or future planned records and cannot be archived."
)

class ArchiveDateBeforeRecordedDoseException(
    uuid: UUID,
    archivedThroughDate: LocalDate,
    minArchiveDate: LocalDate,
) : IllegalArgumentException(
    "Medication group $uuid archive date $archivedThroughDate is before minimum archive date $minArchiveDate."
)

/** An archive date of today or later: a plan is archived through a past day, or as of now. */
class ArchiveDateAfterTodayException(
    uuid: UUID,
    archivedThroughDate: LocalDate,
    maxArchiveDate: LocalDate,
) : IllegalArgumentException(
    "Medication group $uuid archive date $archivedThroughDate is after maximum archive date $maxArchiveDate."
)

class MedicationGroupAlreadyArchivedException(
    uuid: UUID,
) : IllegalStateException("Medication group $uuid is already archived.")

/** Why a save is refused, as [saveRefusal] gives it, for the editor to say. */
enum class SaveRefusal {
    /** The plan was deleted while it was being edited. */
    GROUP_DELETED,

    /** The change is to what a plan with records keeps, its start, or the plan is archived. */
    LOCKED,

    /** The plan's doses can't change while one not due yet is logged. */
    DOSE_LOGGED_AHEAD,
}

class MedicationGroupSaveRefusedException(
    uuid: UUID,
    val refusal: SaveRefusal,
) : IllegalStateException("Medication group $uuid can't be saved: $refusal.")

data class MedicationGroupMedicationInput(
    val uuid: UUID? = null,
    val medicineUuid: UUID?,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val count: Int = 1,
    val patchWearHours: Double? = null,
    val isSubcutaneous: Boolean? = null,
) {
    init {
        require(count > 0) { "Medication count must be at least 1." }
        requireValidPatchWearHours(applicationType, patchWearHours)
        require(medicineUuid != null || applicationType == MedicationApplicationType.PATCH_OFF) {
            "Only a PATCH_OFF slot may omit its medicine."
        }
    }
}

data class MedicationGroupScheduleInput(
    val type: MedicationGroupScheduleType,
    val interval: Int,
    val since: LocalDate,
    val weeklyDaysOfWeek: Set<DayOfWeek>,
    val times: List<LocalTime>,
    val timeSlots: List<MedicationGroupScheduleTimeInput> = times.map { time ->
        MedicationGroupScheduleTimeInput(time = time)
    },
    /** The first moment a slot can fall on; null starts with the whole of [since]. */
    val startAt: LocalDateTime? = null,
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
)

/**
 * Why saving [schedule] and [medications] over the plan [saved] is refused, or null when it may be.
 * An archived one doesn't change at all.
 * A plan with a past ([keepsPast]) keeps its start, and its doses can't change
 * while one not due yet is logged ([loggedDoseTimes]): it would be a record of a dose that the plan
 * no longer asks for as it did. Editing ([isEditing]) a plan with no [saved]
 * is editing one deleted since.
 */
internal fun saveRefusal(
    isEditing: Boolean,
    saved: MedicationGroup?,
    schedule: MedicationGroupScheduleInput,
    medications: List<MedicationGroupMedicationInput>,
    hasRecords: Boolean,
    loggedDoseTimes: List<LocalDateTime>,
    now: LocalDateTime,
): SaveRefusal? = when {
    !isEditing -> null
    saved == null -> SaveRefusal.GROUP_DELETED
    // The editor saves none, so only one archived as it was edited gets here.
    saved.archivedAt != null -> SaveRefusal.LOCKED
    !saved.keepsPast(hasRecords) -> null
    // The editor locks these, so only a record that came as it saved gets here.
    !saved.keepsStart(schedule) -> SaveRefusal.LOCKED
    !saved.isChangedBy(schedule, medications) -> null
    loggedDoseTimes.any { doseAt -> !doseAt.isBefore(now) } -> SaveRefusal.DOSE_LOGGED_AHEAD
    else -> null
}

/** Whether a change leaves this plan's doses until now as they are: it has records, or was changed before. */
internal fun MedicationGroup.keepsPast(hasRecords: Boolean): Boolean = hasRecords || earlierRevisions.isNotEmpty()

/** Whether saving these changes what the plan asks for, and not just its name, color or reminders. */
internal fun MedicationGroup.isChangedBy(
    schedule: MedicationGroupScheduleInput,
    medications: List<MedicationGroupMedicationInput>,
): Boolean = !keepsItems(medications) || !this.schedule.isKeptBy(schedule)

/**
 * This plan, one with a past, once [schedule] and [medications] are saved at [now]: when it has
 * doses. What they ask for from then on is still the saved plan's here, as only the save reads the
 * medicines. For the editor's preview.
 *
 * [now] is a wall time, so just after the clocks go forward a dose in the skipped hour stays as it
 * was though it is still to come, as one at 02:30, due at 03:30, does at 03:05 (docs/reminders.md).
 *
 * A change dated after [now] was made with the clock ahead of it. It is over too: this one would
 * otherwise wait for that date.
 */
internal fun MedicationGroup.changedBy(
    schedule: MedicationGroupScheduleInput,
    medications: List<MedicationGroupMedicationInput>,
    loggedDoseTimes: List<LocalDateTime>,
    now: LocalDateTime,
): MedicationGroup {
    if (!isChangedBy(schedule, medications)) return this
    val plan = copy(earlierRevisions = earlierRevisions.map { earlier -> earlier.copy(until = minOf(earlier.until, now)) })
    val changed = plan.copy(schedule = this.schedule.changedBy(schedule, firstSchedule))
    return if (changed.replacesTheLastChangeOf(plan, loggedDoseTimes, now)) {
        changed
    } else {
        changed.copy(earlierRevisions = plan.earlierRevisions + PlanRevision(this.schedule, this.medications, until = now))
    }
}

/**
 * Whether this, [plan] with a change made at [now], takes the place of the change before it instead
 * of coming after it, as a correction does. Only on the same day, when none of that one's doses has
 * come since or was logged ([loggedDoseTimes]), and none of this one's would have: then no day
 * before [now] reads as anything it wasn't.
 */
private fun MedicationGroup.replacesTheLastChangeOf(
    plan: MedicationGroup,
    loggedDoseTimes: List<LocalDateTime>,
    now: LocalDateTime,
): Boolean {
    val changedAt = plan.earlierRevisions.lastOrNull()?.until ?: return false
    val before = plan.timeline
    // By the day ending before this change too: at 00:30 a day that ended at midnight is over.
    return listOf(plan.schedule.dayBoundary, schedule.dayBoundary).all { medicationDay(changedAt, it) == medicationDay(now, it) } &&
            before.dosesBetween(changedAt, now).none() &&
            timeline.dosesBetween(changedAt, now).none() &&
            loggedDoseTimes.none(before::isOfLatestRevision)
}

/**
 * This schedule with [input]'s days and times, of a plan that began as [first]. A slot keeps its ID, by which it counts once on the
 * day of a change (PlanTimeline), and each starts with the plan, whose start is the earliest of
 * theirs but never before its first day: the change itself says from when they have doses. Between daily and weekly, which have
 * their times apart in the editor, the only slot is the only slot.
 */
private fun MedicationGroupSchedule.changedBy(
    input: MedicationGroupScheduleInput,
    first: MedicationGroupSchedule,
): MedicationGroupSchedule {
    val startsAt = maxOf(timeSlots.minOf(MedicationGroupScheduleTime::effectiveFrom), medicationDayStart(first.since, first.dayBoundary))
    // Every day or week, nothing counted from this one's own first day: a rhythm that does goes by the plan's.
    val counted = if (interval <= 1) first else this
    val onlySlot = timeSlots.singleOrNull()?.takeIf { input.type != type && input.timeSlots.size == 1 }
    val slots = input.timeSlots.map { slot ->
        val saved = onlySlot ?: timeSlots.firstOrNull { it.uuid == slot.uuid }
        MedicationGroupScheduleTime(
            uuid = saved?.uuid ?: slot.uuid ?: UUID.randomUUID(),
            time = slot.time.withSecond(0).withNano(0),
            effectiveFrom = startsAt,
        )
    }
    return copy(
        type = input.type,
        interval = input.interval,
        since = counted.since.plusDays(daysCountedOnBy(input, counted.dayBoundary)),
        weeklyDaysOfWeek = input.weeklyDaysOfWeek,
        times = slots.map(MedicationGroupScheduleTime::time),
        dayBoundary = input.dayBoundary,
        timeSlots = slots,
    )
}

/**
 * How many days later [input]'s rhythm counts from than one with days that ended at [ending], when its
 * own end at the other time.
 *
 * With a dose every day or week nothing counts from the first day, and it only has to let in the
 * small hours of the plan's first night, which are the day before's to a night owl.
 *
 * Any other rhythm moves along when the ending alone would put every dose on another day. 00:30 of Dec 3 is the night of Dec 2 to a night owl: every
 * 2 days from Dec 1 it would come next on Dec 4, a day after the last, and nobody can move a locked
 * start to set that right. Only when the days ending at midnight have no dose but in the small
 * hours: with one in the evening too, its days stay. A weekly plan's weekdays are the user's own, so
 * its weeks move only along with them.
 */
private fun MedicationGroupSchedule.daysCountedOnBy(input: MedicationGroupScheduleInput, ending: MedicationDayBoundary): Long {
    if (input.dayBoundary == ending) return 0
    if (input.interval <= 1) return if (input.dayBoundary.endsAtFourAm) -1 else 0
    if (input.type != type) return 0
    val endsAtMidnight = if (ending.endsAtFourAm) input.timeSlots.map { it.time } else timeSlots.map { it.time }
    if (!endsAtMidnight.all(MedicationDayBoundary.FourAm::isPastMidnight)) return 0
    val days = if (input.dayBoundary.endsAtFourAm) -1L else 1L
    val movesWeekdays = input.weeklyDaysOfWeek == weeklyDaysOfWeek.mapTo(mutableSetOf()) { day -> day.plus(days) }
    return if (type == MedicationGroupScheduleType.DAILY || movesWeekdays) days else 0
}

/** Whether a save of [medications] leaves the plan's own as they are. */
internal fun MedicationGroup.keepsItems(medications: List<MedicationGroupMedicationInput>): Boolean =
    medications.size == this.medications.size && medications.all(::keepsItem)

/** Whether a save of [medication] leaves the item it is of as it is. */
private fun MedicationGroup.keepsItem(medication: MedicationGroupMedicationInput): Boolean {
    val saved = medications.firstOrNull { item -> item.uuid == medication.uuid } ?: return false
    return saved.medicineUuid == medication.medicineUuid &&
            saved.applicationType == medication.applicationType &&
            saved.doseInstruction == medication.doseInstruction &&
            saved.patchWearHours == medication.patchWearHours &&
            (saved.isSubcutaneous == true) == (medication.isSubcutaneous == true) &&
            // As the editor shows it: a count it can't edit shows as 1.
            medication.count == normalizeMedicationCount(
                applicationType = saved.applicationType,
                count = saved.count,
                preparationType = saved.medicine?.preparation?.type,
            )
}

/** Whether a save of [input] leaves the plan's doses where they are; its start can't change. */
internal fun MedicationGroupSchedule.isKeptBy(input: MedicationGroupScheduleInput): Boolean =
    input.type == type &&
            input.dayBoundary == dayBoundary &&
            input.interval.coerceAtLeast(1) == interval.coerceAtLeast(1) &&
            input.timeSlots.map { slot -> slot.time.withSecond(0).withNano(0) }.sorted() ==
            timeSlots.map(MedicationGroupScheduleTime::time).sorted() &&
            // A weekly plan stored with no weekday has no doses, and the editor shows it with one.
            (type != MedicationGroupScheduleType.WEEKLY ||
                    weeklyDaysOfWeek.isEmpty() ||
                    input.weeklyDaysOfWeek == weeklyDaysOfWeek)

/** Whether [input] starts when the plan does, whichever day ending either has: a whole first day is one under both. */
private fun MedicationGroup.keepsStart(input: MedicationGroupScheduleInput): Boolean {
    val start = firstSchedule
    val firstDayStart = medicationDayStart(start.since, maxOf(start.dayBoundary, input.dayBoundary))
    fun startOf(startAt: LocalDateTime?) = maxOf(startAt ?: firstDayStart, firstDayStart)
    return input.since == start.since && startOf(input.startAt) == startOf(start.pickedStartAt)
}

/**
 * Keeps an unchanged time's effectiveFrom, clamped to [startAt]. One still ahead
 * of now was pinned by an earlier startAt, so it drops back to now before the
 * clamp and an earlier start can reopen its slots.
 */
private fun MedicationGroupScheduleTimeEntity.keptEffectiveFrom(
    nowLocal: LocalDateTime,
    startAt: LocalDateTime?,
): String {
    val kept = minOf(LocalDateTime.parse(effectiveFromLocalIso), nowLocal)
    return (startAt?.let { maxOf(kept, it) } ?: kept).toString()
}

data class MedicationGroupScheduleTimeInput(
    val uuid: UUID? = null,
    val time: LocalTime,
)

private fun Instant.toLocalDateTime(
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDateTime = atZone(zoneId).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)

private const val TAG = "MedicationGroupRepository"
