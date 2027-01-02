package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.medicationDayStart
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class MedicationGroup(
    val uuid: UUID,
    val name: String,
    val colorKey: MedicationGroupColorKey = MedicationGroupColorKey.ROSE,
    val schedule: MedicationGroupSchedule,
    val medications: List<MedicationGroupMedication>,
    val notificationsEnabled: Boolean = false,
    val createdAt: Instant,
    val updatedAt: Instant,
    val archivedAt: Instant? = null,
    val archivedAtLocal: LocalDateTime? = archivedAt
        ?.atZone(ZoneId.systemDefault())
        ?.toLocalDateTime(),
    val includePastScheduledSlots: Boolean = true,
    val replacedByGroupUuid: UUID? = null,
    val recreatedFromGroupUuid: UUID? = null,
    /**
     * What the plan asked for before its changes, oldest first; [schedule] and [medications] are
     * the latest. A slot keeps its ID across them. What doses follow from it, only [PlanTimeline] says.
     */
    val earlierRevisions: List<PlanRevision> = emptyList(),
) {
    /** What it asked for first. The plan's start is read from here: a change leaves it, and can end its days at another time. */
    val firstSchedule: MedicationGroupSchedule get() = earlierRevisions.firstOrNull()?.schedule ?: schedule

    /** When the plan's days ended for what was due or taken at [at]: a change can end them at another time from then on. */
    fun dayBoundaryAt(at: LocalDateTime): MedicationDayBoundary =
        (earlierRevisions.firstOrNull { earlier -> at.isBefore(earlier.until) }?.schedule ?: schedule).dayBoundary
}

/** A plan's [schedule] and [medications] as they were until a change took over at [until]. */
data class PlanRevision(
    val schedule: MedicationGroupSchedule,
    val medications: List<MedicationGroupMedication>,
    val until: LocalDateTime,
)

data class MedicationGroupMedication(
    val uuid: UUID,
    val medicine: Medicine?,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val count: Int = 1,
    // Hours each patch of a PATCH_ON slot stays on; a record logged for the slot copies it.
    val patchWearHours: Double? = null,
    // INJECTION only: null/false = intramuscular, true = subcutaneous.
    val isSubcutaneous: Boolean? = null,
) {
    init {
        require(count > 0) { "Medication count must be at least 1." }
        requireValidPatchWearHours(applicationType, patchWearHours)
        require(medicine != null || applicationType == MedicationApplicationType.PATCH_OFF) {
            "Only a PATCH_OFF slot may omit its medicine."
        }
        require(applicationType.isCompatibleWith(medicine?.preparation?.type)) {
            "applicationType=$applicationType is not compatible with preparation=${medicine?.preparation?.type}"
        }
        require(doseInstruction.isCompatibleWith(medicine?.preparation?.type)) {
            "doseInstruction=${doseInstruction.kind} is not compatible with preparation=${medicine?.preparation?.type}"
        }
    }

    val medicineUuid: UUID?
        get() = medicine?.uuid

    // PATCH_OFF slots carry no medicine; the catalog has only the estradiol patch.
    val category: MedicationCategory
        get() = medicine?.category ?: MedicationCategory.ESTRADIOL
}

fun Iterable<MedicationGroupMedication>.totalMedicationCount(): Int {
    return sumOf { medication -> medication.count }
}

enum class MedicationGroupScheduleType {
    WEEKLY,
    DAILY;

    companion object {
        fun fromStorageValue(value: String?): MedicationGroupScheduleType {
            return entries.firstOrNull { it.name == value } ?: WEEKLY
        }
    }
}

data class MedicationGroupSchedule(
    val type: MedicationGroupScheduleType,
    val interval: Int,
    val since: LocalDate,
    val weeklyDaysOfWeek: Set<DayOfWeek>,
    val times: List<LocalTime>,
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
    val timeSlots: List<MedicationGroupScheduleTime> = times.mapIndexed { index, time ->
        MedicationGroupScheduleTime(
            uuid = defaultScheduleTimeUuid(index = index, time = time),
            time = time,
            effectiveFrom = since.atStartOfDay(),
        )
    },
) {
    /**
     * The start when it is a picked moment, after the first day's own start; null for a whole day.
     * Not stored on its own: it is the earliest effectiveFrom.
     */
    val pickedStartAt: LocalDateTime?
        get() = timeSlots
            .minOfOrNull(MedicationGroupScheduleTime::effectiveFrom)
            ?.takeIf { it.isAfter(medicationDayStart(since, dayBoundary)) }

    /**
     * The first day as entered and shown: the start's own date when the start falls on its first
     * medication day ([since]), as a night-owl plan started at 01:00 has the day before as its
     * first; else (a plan that hid its past) that first day.
     */
    val startDate: LocalDate
        get() = pickedStartAt
            ?.takeIf { medicationDay(it, dayBoundary) == since }
            ?.toLocalDate()
            ?: since
}

data class MedicationGroupScheduleTime(
    val uuid: UUID,
    val time: LocalTime,
    val effectiveFrom: LocalDateTime,
)

private fun defaultScheduleTimeUuid(
    index: Int,
    time: LocalTime,
): UUID {
    return UUID.nameUUIDFromBytes(
        "schedule-time:$index:${time.withSecond(0).withNano(0)}"
            .toByteArray(StandardCharsets.UTF_8)
    )
}
