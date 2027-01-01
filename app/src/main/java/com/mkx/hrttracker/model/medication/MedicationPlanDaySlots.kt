package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.atStoredZone
import com.mkx.hrttracker.util.medicationDay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/** The day ending a record follows: its plan's, or midnight for a record not from a plan. */
internal fun MedicationLogEntry.dayBoundary(groupsByUuid: Map<UUID, MedicationGroup>): MedicationDayBoundary =
    sourceGroupUuid?.let(groupsByUuid::get)?.schedule?.dayBoundary ?: MedicationDayBoundary.Midnight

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

internal fun List<MedicationGroup>.scheduledGroupsForPlanDay(
    date: LocalDate,
    entries: List<MedicationLogEntry>,
): List<MedicationGroup> {
    return filter { group ->
        val timeline = group.timeline
        timeline.dosesOn(date).isNotEmpty() || entries.any { entry ->
            timeline.doseOf(entry)?.let { dose -> dose.medicationDay == date && dose.asksFor(entry) } == true
        }
    }
}

internal fun isPlanOffPlanEntry(
    entry: MedicationLogEntry,
    scheduledGroups: List<MedicationGroup>,
    date: LocalDate,
): Boolean {
    val dose = scheduledGroups.firstOrNull { scheduledGroup -> scheduledGroup.uuid == entry.sourceGroupUuid }
        ?.timeline?.doseOf(entry)
        ?: return true
    return dose.medicationDay != date || !dose.asksFor(entry)
}

/** The plan's doses on medication day [date], and those logged on it that the plan no longer has. */
internal fun MedicationGroup.dosesForPlanDay(
    date: LocalDate,
    entries: List<MedicationLogEntry>,
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
): List<PlannedDose> {
    val timeline = timeline
    val visibleDoses = timeline.dosesOn(date).filter { dose ->
        isArchivedUnloggedPlanSlotVisible(
            slotDateTime = dose.scheduledFor,
            includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
            unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
        )
    }
    val loggedDoses = entries.mapNotNull { entry ->
        timeline.doseOf(entry)?.takeIf { dose ->
            dose.medicationDay == date && dose.asksFor(entry) &&
                    (entry.scheduleTimeUuid == null || visibleDoses.none { visible -> timeline.isFor(entry, visible) })
        }
    }

    return (visibleDoses + loggedDoses)
        .distinctBy(PlannedDose::scheduledFor)
        .sortedBy(PlannedDose::scheduledFor)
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
