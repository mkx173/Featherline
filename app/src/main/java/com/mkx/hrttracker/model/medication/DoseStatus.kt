package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.displayZoneOf
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * A dose and the records logged for it, from [PlanTimeline.statusOf]. It is judged by what the dose
 * itself asks for, never by what its plan asks for now.
 *
 * A dose taken outside its window ([otherRecords]) was taken, so [missing] doesn't ask for it
 * again, but it doesn't count toward adherence ([isFulfilled]).
 */
internal class DoseStatus(
    val dose: PlannedDose,
    /** Every record logged for it, whenever it was taken. */
    val records: List<MedicationLogEntry>,
    isOnTime: (MedicationLogEntry) -> Boolean,
) {
    // Lazy: the windows cost the most, and reminders and stock only need what is missing.
    private val recordsByWindow by lazy(LazyThreadSafetyMode.NONE) { records.partition(isOnTime) }

    /** The records taken nearer this dose than its neighbors. */
    val onTimeRecords: List<MedicationLogEntry> get() = recordsByWindow.first

    /** The records taken too early or too late for this dose. */
    val otherRecords: List<MedicationLogEntry> get() = recordsByWindow.second

    /**
     * What it still misses per medication signature: the count it asks for less every record, on
     * time or not. Logging, reminders and stock demand go by it. Leaves out a signature with
     * nothing missing.
     */
    val missing: Map<MedicationSignature, Int> by lazy(LazyThreadSafetyMode.NONE) { missingAfter(records) }

    /** Whether records taken on time cover everything it asks for. */
    val isFulfilled: Boolean get() = dose.medications.isNotEmpty() && missingAfter(onTimeRecords).isEmpty()

    /** Whether any record taken on time is of something it asks for. */
    val hasOnTimeRecord: Boolean get() = onTimeRecords.any(dose::asksFor)

    private fun missingAfter(records: List<MedicationLogEntry>): Map<MedicationSignature, Int> {
        val loggedCounts = records.groupBy(MedicationSignature::fromLogEntry)
            .mapValues { (_, logs) -> logs.recordedCount() }
        return dose.medications
            .groupBy(MedicationSignature::fromGroupMedication)
            .mapValues { (signature, medications) ->
                medications.sumOf(MedicationGroupMedication::count) - loggedCounts.getOrDefault(signature, 0)
            }
            .filterValues { missingCount -> missingCount > 0 }
    }
}

/** [dose] with those of [entries] logged for it. Its windows are this timeline's. */
internal fun PlanTimeline.statusOf(
    dose: PlannedDose,
    entries: List<MedicationLogEntry>,
    zoneId: ZoneId = ZoneId.systemDefault(),
): DoseStatus = DoseStatus(
    dose = dose,
    records = entries.filter(dose::isNamedBy),
    isOnTime = { entry -> isOnTime(entry, zoneId) },
)

/** The dose [entry] was logged for, or null for a record not from this plan. */
internal fun PlanTimeline.doseOf(entry: MedicationLogEntry): PlannedDose? =
    entry.scheduledFor?.takeIf { entry.sourceGroupUuid == planUuid }
        ?.let { scheduledFor -> doseNamed(entry.scheduleTimeUuid, scheduledFor) }

/** Whether [entry], a record of one of this plan's doses, was taken nearer that dose than its neighbors. */
internal fun PlanTimeline.isOnTime(
    entry: MedicationLogEntry,
    zoneId: ZoneId = ZoneId.systemDefault(),
): Boolean {
    val scheduledFor = entry.scheduledFor ?: return false
    val appliedAtZoneId = displayZoneOf(entry.appliedAtTimeZoneId, zoneId)
    return isWithinScheduleFulfillmentWindow(
        scheduledFor = scheduledFor,
        appliedAt = entry.appliedAt.atZone(appliedAtZoneId),
        previousScheduledFor = previousDoseAt(scheduledFor, zoneId = appliedAtZoneId),
        nextScheduledFor = nextDoseAt(scheduledFor),
    )
}

/**
 * Whether [entry] was logged for this dose: for its slot on its date, or, when either doesn't say
 * which slot, at exactly its time.
 */
internal fun PlannedDose.isNamedBy(entry: MedicationLogEntry): Boolean {
    val entryScheduledFor = entry.scheduledFor ?: return false
    if (entry.sourceGroupUuid != planUuid) {
        return false
    }
    return if (scheduleTimeUuid != null && entry.scheduleTimeUuid != null) {
        entry.scheduleTimeUuid == scheduleTimeUuid &&
                entryScheduledFor.toLocalDate() == scheduledFor.toLocalDate()
    } else {
        entryScheduledFor == scheduledFor
    }
}

/** Whether [entry] is of a medication and amount this dose asks for. */
internal fun PlannedDose.asksFor(entry: MedicationLogEntry): Boolean {
    val signature = MedicationSignature.fromLogEntry(entry)
    return medications.any { medication -> MedicationSignature.fromGroupMedication(medication) == signature }
}

/**
 * Records by plan and date, for a reader that goes over many doses: [near] is every record that
 * [isNamedBy] can match, which are all on the dose's date.
 */
internal class DoseRecordIndex(entries: Iterable<MedicationLogEntry>) {
    private val byPlanAndDate: Map<Pair<UUID, LocalDate>, List<MedicationLogEntry>> = entries
        .filter { entry -> entry.sourceGroupUuid != null && entry.scheduledFor != null }
        .groupBy { entry -> entry.sourceGroupUuid!! to entry.scheduledFor!!.toLocalDate() }

    fun near(dose: PlannedDose): List<MedicationLogEntry> =
        byPlanAndDate[dose.planUuid to dose.scheduledFor.toLocalDate()].orEmpty()
}

/**
 * The records' counts added up, at most Int.MAX_VALUE. Restore checks only that each count is
 * above 0, so a hand-edited backup can hold records whose Int sum wraps; a plan's count is an Int,
 * so the cap changes no comparison with it.
 */
internal fun List<MedicationLogEntry>.recordedCount(): Int =
    sumOf { entry -> entry.count.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
