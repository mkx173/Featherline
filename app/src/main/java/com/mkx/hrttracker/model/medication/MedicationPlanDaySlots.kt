package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.appliedAtAsLocalDateTime
import com.mkx.hrttracker.util.atStoredZone
import com.mkx.hrttracker.util.medicationDay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/** The day ending a record follows: its plan's at its dose, or midnight for a record not from a plan. */
internal fun MedicationLogEntry.dayBoundary(groupsByUuid: Map<UUID, MedicationGroup>): MedicationDayBoundary =
    sourceGroupUuid?.let(groupsByUuid::get)?.let(::dayBoundaryIn) ?: MedicationDayBoundary.Midnight

/** The day ending this record of [plan] follows. */
internal fun MedicationLogEntry.dayBoundaryIn(plan: MedicationGroup): MedicationDayBoundary =
    if (plan.earlierRevisions.isEmpty()) plan.schedule.dayBoundary else {
        plan.dayBoundaryAt(scheduledFor ?: appliedAtAsLocalDateTime(this))
    }

internal fun planCalendarDate(
    scheduledForIso: String?,
    appliedAtEpochMillis: Long,
    appliedAtTimeZoneId: String,
    boundary: MedicationDayBoundary,
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDate {
    val dateTime = scheduledForIso?.let(LocalDateTime::parse) ?: atStoredZone(
        instant = Instant.ofEpochMilli(appliedAtEpochMillis),
        storedTimeZoneId = appliedAtTimeZoneId,
        deviceZone = zoneId,
    )
    return medicationDay(dateTime, boundary)
}

internal fun MedicationLogEntry.planCalendarDate(
    boundary: MedicationDayBoundary,
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDate {
    return planCalendarDate(
        scheduledForIso = scheduledFor?.toString(),
        appliedAtEpochMillis = appliedAt.toEpochMilli(),
        appliedAtTimeZoneId = appliedAtTimeZoneId,
        boundary = boundary,
        zoneId = zoneId,
    )
}

/** A day's doses, each with its records, and the day's records that are for none of them. */
internal class PlanDayDoses(
    val doses: List<PlanDayDose>,
    val offPlanEntries: List<MedicationLogEntry>,
)

internal class PlanDayDose(val group: MedicationGroup, val status: DoseStatus)

/**
 * The doses these plans have on medication day [date], with those logged on it that a plan no
 * longer has, by plan and then time. Each of [dayEntries], the day's records of every plan and of
 * none, is in exactly one place: under the one dose it was logged for, or off the plan. That is
 * where a record of something its dose doesn't ask for is too, or of a plan that isn't here.
 */
internal fun List<MedicationGroup>.dosesForPlanDay(
    date: LocalDate,
    dayEntries: List<MedicationLogEntry>,
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
): PlanDayDoses {
    val placed = mutableSetOf<UUID>()
    val doses = flatMap { group ->
        val timeline = group.timeline
        val visibleDoses = timeline.dosesOn(date).filter { dose ->
            group.isArchivedUnloggedPlanSlotVisible(
                slotDateTime = dose.scheduledFor,
                includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
                unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
            )
        }
        val recordsByDose = visibleDoses.mapTo(mutableListOf()) { dose -> dose to mutableListOf<MedicationLogEntry>() }
        dayEntries.forEach { entry ->
            val named = timeline.doseOf(entry)?.takeIf { dose -> dose.medicationDay == date } ?: return@forEach
            val (dose, records) = recordsByDose.firstOrNull { (dose, _) -> timeline.isFor(entry, dose) }
                ?: (named to mutableListOf())
            if (!dose.asksFor(entry)) return@forEach
            if (records.isEmpty() && dose === named) recordsByDose += dose to records
            records += entry
            placed += entry.uuid
        }
        recordsByDose.sortedBy { (dose, _) -> dose.scheduledFor }
            .map { (dose, records) -> PlanDayDose(group, timeline.statusOf(dose, records, zoneId)) }
    }
    return PlanDayDoses(doses, offPlanEntries = dayEntries.filterNot { entry -> entry.uuid in placed })
}

private fun MedicationGroup.isArchivedUnloggedPlanSlotVisible(
    slotDateTime: LocalDateTime,
    includeUnloggedArchivedSlots: Boolean,
    unloggedArchivedSlotCutoff: LocalDateTime?,
): Boolean {
    return archivedAtLocal == null ||
            includeUnloggedArchivedSlots ||
            unloggedArchivedSlotCutoff?.let { cutoff -> slotDateTime.isBefore(cutoff) } == true
}
