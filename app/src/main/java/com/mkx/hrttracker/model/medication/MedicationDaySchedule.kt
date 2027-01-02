package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.appliedAtAsLocalDateTime
import com.mkx.hrttracker.util.displayZoneOf
import com.mkx.hrttracker.util.isCrossZone
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

data class PlanDayScheduleEntry(
    val groupUuid: UUID,
    val groupName: String,
    val groupColorKey: MedicationGroupColorKey,
    val groupCreatedAt: Instant = Instant.EPOCH,
    val scheduleTimeUuid: UUID? = null,
    val scheduledTime: LocalTime,
    val scheduledFor: LocalDateTime = LocalDateTime.of(LocalDate.now(), scheduledTime),
    val medication: MedicationGroupMedication,
    val medicationSortOrder: Int = 0,
    val fulfillingEntryUuids: List<UUID>,
    // Actual administered-amount delta of the last fulfilling log, so fulfilled
    // schedule rows can render the actual dose rather than the planned one.
    val doseAmountDelta: Double? = null,
    // A patch's wear time: the last fulfilling record's once logged, else the plan item's.
    val patchWearHours: Double? = medication.patchWearHours,
    val outsideScheduleWindowEntryUuids: List<UUID> = emptyList(),
    val loggedAt: LocalDateTime? = null,
    val isLastFulfillingEntryCrossZone: Boolean = false,
    val isImportedRecord: Boolean = false,
    val outsideScheduleWindowLoggedAt: LocalDateTime? = null,
    /** [scheduleOffsetMinutes] to the last fulfilling log, else the last one outside the window. */
    val loggedOffsetMinutes: Long? = null,
    val loggedCount: Int = 0,
    /** Taken on time, all of it. */
    val isFulfilled: Boolean,
    /** Not all of it is taken, at whatever time: what there is still to log. */
    val isMissing: Boolean = !isFulfilled,
    val isDueSoon: Boolean,
    val isPastDue: Boolean,
    /** The row's own plan's day ending at this dose: its moon and day label follow it. */
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
) {
    val hasOutsideScheduleWindowEntry: Boolean
        get() = outsideScheduleWindowEntryUuids.isNotEmpty()
}

data class PlanDaySchedule(
    val date: LocalDate,
    val scheduledEntries: List<PlanDayScheduleEntry>,
    val unplannedEntries: List<MedicationLogEntry>,
)

fun buildPlanDaySchedule(
    date: LocalDate,
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime = LocalDateTime.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
    /** Every plan a record can come from, archived ones too; [groups] may be filtered. */
    groupsByUuid: Map<UUID, MedicationGroup>,
    /** The clock's instant: which pass of a fall-back hour [now] is on. */
    clockNow: Instant = Instant.now(),
): PlanDaySchedule {
    // Each record sits on the day its own plan's ending gives it; one not from a plan on its calendar day.
    val dayEntries = entries.filter { entry ->
        entry.planCalendarDate(entry.dayBoundary(groupsByUuid), zoneId) == date
    }
    val planDay = groups.dosesForPlanDay(
        date = date,
        dayEntries = dayEntries,
        zoneId = zoneId,
        includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
        unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
    )
    val scheduledEntries = planDay.doses
        .flatMap { planDayDose ->
            val group = planDayDose.group
            val status = planDayDose.status
            val dose = status.dose
            val slotDateTime = dose.scheduledFor
            val medicationsBySignature = dose.medications
                .withIndex()
                .groupBy { indexedMedication ->
                    MedicationSignature.fromGroupMedication(indexedMedication.value)
                }
            val logsBySignature = status.onTimeRecords.groupBy(MedicationSignature::fromLogEntry)
            val outsideWindowLogsBySignature = status.otherRecords.groupBy(MedicationSignature::fromLogEntry)
            val isDueSoonSlot = isDueSoon(slotDateTime, now, zoneId, clockNow)

            medicationsBySignature.map { (signature, indexedMedicationsForSignature) ->
                val requiredCount = indexedMedicationsForSignature.sumOf { indexedMedication ->
                    indexedMedication.value.count
                }
                val medicationSortOrder =
                    indexedMedicationsForSignature.minOf { indexedMedication ->
                        indexedMedication.index
                    }
                val matchingLogs = logsBySignature[signature].orEmpty()
                    .sortedBy(MedicationLogEntry::appliedAt)
                val outsideWindowLogs = outsideWindowLogsBySignature[signature].orEmpty()
                    .sortedBy(MedicationLogEntry::appliedAt)
                val loggedCount = matchingLogs.recordedCount()
                val isFulfilled = loggedCount >= requiredCount
                val lastFulfillingEntry = matchingLogs.lastOrNull()
                val lastOutsideWindowEntry = outsideWindowLogs.lastOrNull()
                PlanDayScheduleEntry(
                    groupUuid = group.uuid,
                    groupName = group.name,
                    groupColorKey = group.colorKey,
                    groupCreatedAt = group.createdAt,
                    scheduleTimeUuid = dose.scheduleTimeUuid,
                    scheduledFor = slotDateTime,
                    scheduledTime = dose.scheduledFor.toLocalTime(),
                    medication = indexedMedicationsForSignature.first().value.copy(count = requiredCount),
                    medicationSortOrder = medicationSortOrder,
                    fulfillingEntryUuids = matchingLogs.map { it.uuid },
                    doseAmountDelta = lastFulfillingEntry?.doseAmountDelta,
                    patchWearHours = if (lastFulfillingEntry != null) {
                        lastFulfillingEntry.patchWearHours
                    } else {
                        indexedMedicationsForSignature.first().value.patchWearHours
                    },
                    outsideScheduleWindowEntryUuids = outsideWindowLogs.map { it.uuid },
                    loggedAt = lastFulfillingEntry?.let {
                        appliedAtAsLocalDateTime(
                            it,
                            zoneId
                        )
                    },
                    isLastFulfillingEntryCrossZone = lastFulfillingEntry?.let {
                        isCrossZone(
                            it,
                            zoneId
                        )
                    } == true,
                    isImportedRecord = (matchingLogs + outsideWindowLogs)
                        .any { entry -> entry.importSourceApp != null },
                    outsideScheduleWindowLoggedAt = lastOutsideWindowEntry?.let {
                        appliedAtAsLocalDateTime(
                            it,
                            zoneId
                        )
                    },
                    loggedOffsetMinutes = (lastFulfillingEntry ?: lastOutsideWindowEntry)
                        ?.let { entry -> scheduleOffsetMinutes(slotDateTime, entry, zoneId) },
                    loggedCount = loggedCount,
                    isFulfilled = isFulfilled,
                    isMissing = signature in status.missing,
                    isDueSoon = !isFulfilled && isDueSoonSlot,
                    isPastDue = !isFulfilled && isPastDue(slotDateTime, now, zoneId, clockNow),
                    dayBoundary = group.dayBoundaryAt(slotDateTime),
                )
            }
        }
        .sortedWith(planDayScheduleEntryComparator)

    val unplannedEntries = planDay.offPlanEntries.sortedBy(MedicationLogEntry::appliedAt)

    return PlanDaySchedule(
        date = date,
        scheduledEntries = scheduledEntries,
        unplannedEntries = unplannedEntries
    )
}

internal val planDayScheduleEntryComparator: Comparator<PlanDayScheduleEntry> =
    compareBy<PlanDayScheduleEntry> { entry -> entry.scheduledFor }
        .thenBy { entry -> entry.groupCreatedAt }
        .thenBy { entry -> entry.medicationSortOrder }

// Between instants: in a fall-back hour the wall clock repeats, and a status
// counted on it would go back. [clockNow] tells which pass [now] is on.
internal fun isDueSoon(
    scheduledAt: LocalDateTime,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    clockNow: Instant = Instant.now(),
): Boolean {
    val elapsed = Duration.between(scheduledAt.atZone(zoneId).toInstant(), now.instantAsOf(clockNow, zoneId))
    return elapsed.abs() < planDueSoonGracePeriod
}

internal fun isPastDue(
    scheduledAt: LocalDateTime,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    clockNow: Instant = Instant.now(),
): Boolean {
    val pastDueAt = scheduledAt.atZone(zoneId).toInstant().plus(planDueSoonGracePeriod)
    return !now.instantAsOf(clockNow, zoneId).isBefore(pastDueAt)
}

/**
 * Real minutes from the slot at [scheduledFor] to a dose at [appliedAt], the slot placed in
 * [zoneId], the zone the dose was logged in, as fulfilment places it. Home's "N h late", the
 * Plan screen's and the log editor's offsets all count with it, so they agree across a clock change.
 */
fun scheduleOffsetMinutes(scheduledFor: LocalDateTime, appliedAt: Instant, zoneId: ZoneId): Long =
    Duration.between(scheduledFor.atZone(zoneId).toInstant(), appliedAt).toMinutes()

/** [scheduleOffsetMinutes] for a logged [entry], in the zone it was logged in. */
fun scheduleOffsetMinutes(scheduledFor: LocalDateTime, entry: MedicationLogEntry, deviceZone: ZoneId): Long =
    scheduleOffsetMinutes(scheduledFor, entry.appliedAt, displayZoneOf(entry, deviceZone))

/** This wall-clock time's instant: in a fall-back hour, on the pass [clockNow] is on. */
internal fun LocalDateTime.instantAsOf(clockNow: Instant, zoneId: ZoneId): Instant =
    ZonedDateTime.ofLocal(this, zoneId, zoneId.rules.getOffset(clockNow)).toInstant()

/**
 * The wall-clock time from which a plan's doses are still ahead at this one, read at [clockNow]:
 * itself, but on the second pass of a repeated fall-back hour that hour's end. A slot's time in
 * such an hour means its first pass, which is over, and a wall time can't say "the second 01:10".
 */
internal fun LocalDateTime.orRepeatedHourEnd(clockNow: Instant, zoneId: ZoneId = ZoneId.systemDefault()): LocalDateTime {
    val transition = zoneId.rules.getTransition(this) ?: return this
    val onSecondPass = transition.isOverlap && zoneId.rules.getOffset(clockNow) == transition.offsetAfter
    return if (onSecondPass) transition.dateTimeBefore else this
}

/**
 * The wall-clock time this plan ends at when it is archived at [now]: the doses from it on are still
 * ahead. [orRepeatedHourEnd], but just after the clocks went forward the time of the first dose in
 * the skipped hour that is still to come: at 03:05 a 02:30 dose is, at 03:30. Not if a later dose
 * has come since: no wall time has that one behind it and the 02:30 one ahead, and it silences the
 * 02:30 one, which never rings (docs/reminders.md).
 */
internal fun PlanTimeline.cutoffAt(
    now: LocalDateTime,
    clockNow: Instant,
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDateTime {
    val wallNow = now.orRepeatedHourEnd(clockNow, zoneId)
    val moment = now.instantAsOf(clockNow, zoneId)
    return dosesBetween(wallNow.minusDays(1), wallNow).toList()
        .takeLastWhile { dose -> !dose.scheduledFor.atZone(zoneId).toInstant().isBefore(moment) }
        .firstOrNull()?.scheduledFor ?: wallNow
}

/**
 * The next [count] doses still to come at [now], read at [clockNow], in the order they come. Between
 * instants: one the clocks skipped comes after its wall time, and one on a repeated hour's first
 * pass has passed on its second.
 */
internal fun PlanTimeline.dosesAhead(
    count: Int,
    now: LocalDateTime,
    clockNow: Instant,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<PlannedDose> {
    val moment = now.instantAsOf(clockNow, zoneId)
    fun PlannedDose.instant() = scheduledFor.atZone(zoneId).toInstant()
    return dosesFrom(now.minusDays(1))
        .filterNot { dose -> dose.instant().isBefore(moment) }
        // By instant, not wall time: at most a day's times are out of place across a spring-forward gap.
        .take(count + mostDosesADay)
        .sortedBy { dose -> dose.instant() }
        .take(count)
        .toList()
}

private val planDueSoonGracePeriod: Duration = Duration.ofHours(1)
