package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.dateTimeOn
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.medicationDayStart
import com.mkx.hrttracker.util.timeOfDayOrder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/** One dose a plan asks for: when, and what. Whether it was taken is its [DoseStatus]. */
data class PlannedDose(
    val planUuid: UUID,
    /** Its slot. Null only in [PlanTimeline.doseNamed], for a record that doesn't say which. */
    val scheduleTimeUuid: UUID?,
    val scheduledFor: LocalDateTime,
    /** The day it counts toward: under a day ending at 04:00, the small hours are the night before's. */
    val medicationDay: LocalDate,
    val medications: List<MedicationGroupMedication>,
)

/**
 * The doses a plan asks for, each slot's from its own [MedicationGroupScheduleTime.effectiveFrom]
 * and all of them before [endsAt], the archive cutoff. Everything that needs to know when a plan
 * has a dose asks here: nothing else steps through a schedule.
 */
class PlanTimeline internal constructor(
    internal val planUuid: UUID,
    private val schedule: MedicationGroupSchedule,
    private val medications: List<MedicationGroupMedication>,
    private val endsAt: LocalDateTime?,
) {
    // In the medication day's own order: with the day ending at 04:00, 01:00 is its last.
    private val slots by lazy(LazyThreadSafetyMode.NONE) {
        schedule.timeSlots.sortedBy { slot -> schedule.dayBoundary.timeOfDayOrder(slot.time) }
    }

    /**
     * Every dose from [from] on, in wall time order, with no horizon: it goes from one dosing day
     * straight to the next, however far apart, as for a 13-week depot or a plan that starts next
     * year. An active plan's never ends, so take what you need.
     */
    fun dosesFrom(from: LocalDateTime): Sequence<PlannedDose> {
        if (slots.isEmpty()) return emptySequence()
        val firstDay = maxOf(
            medicationDay(from, schedule.dayBoundary),
            medicationDay(slots.minOf(MedicationGroupScheduleTime::effectiveFrom), schedule.dayBoundary),
        )
        return schedule.dosingDaysFrom(maxOf(firstDay, schedule.since))
            .flatMap(::slotsOn)
            .takeWhile { (_, dose) -> endsAt == null || dose.scheduledFor.isBefore(endsAt) }
            .filter { (slot, dose) ->
                !dose.scheduledFor.isBefore(from) && !dose.scheduledFor.isBefore(slot.effectiveFrom)
            }
            .map { (_, dose) -> dose }
    }

    /** The doses from [from] on, before [until]. */
    fun dosesBetween(from: LocalDateTime, until: LocalDateTime): Sequence<PlannedDose> =
        dosesFrom(from).takeWhile { dose -> dose.scheduledFor.isBefore(until) }

    /** The doses at exactly [at]. */
    fun dosesAt(at: LocalDateTime): Sequence<PlannedDose> = dosesBetween(at, at.plusNanos(1))

    /** The doses of medication days [from] through [through]. */
    fun dosesOn(from: LocalDate, through: LocalDate = from): List<PlannedDose> = dosesBetween(
        from = medicationDayStart(from, schedule.dayBoundary),
        until = medicationDayStart(through.plusDays(1), schedule.dayBoundary),
    ).toList()

    /** Whether any dose of this plan asks for medicine [medicineUuid], without going through them. */
    fun asksFor(medicineUuid: UUID): Boolean =
        medications.any { medication -> medication.medicineUuid == medicineUuid }

    /**
     * The dose a record or a reminder names, with what the plan asks for on its day, whether or not
     * the plan has it: a dose logged before an edit or an archive took it away is still that dose.
     */
    fun doseNamed(scheduleTimeUuid: UUID?, scheduledFor: LocalDateTime): PlannedDose = PlannedDose(
        planUuid = planUuid,
        scheduleTimeUuid = scheduleTimeUuid,
        scheduledFor = scheduledFor,
        medicationDay = medicationDay(scheduledFor, schedule.dayBoundary),
        medications = medications,
    )

    /**
     * The doses this plan would have had from medication day [from] through [through] with the
     * same rhythm before its start, for batch add's records from before it.
     */
    fun dosesBeforeStart(from: LocalDate, through: LocalDate): List<PlannedDose> {
        val last = minOf(through, schedule.since.minusDays(1))
        return schedule.dosingDaysFrom(from)
            .takeWhile { day -> !day.isAfter(last) }
            .flatMap(::slotsOn)
            .map { (_, dose) -> dose }
            .toList()
    }

    /**
     * The dose time before [at], which need not be a dose's, on the wall clock. It skips a gap
     * dose the one at [at] silences: one in the spring-forward gap whose moment is at or after
     * [at]'s, so it never rings (docs/reminders.md, the clocks go back or forward) and doesn't
     * narrow that dose's window.
     */
    fun previousDoseAt(at: LocalDateTime, zoneId: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
        // ponytail: only the silencing dose's own window ignores the silent one. A dose before it
        // (01:50 with 02:10 and 03:05) still has the silent 02:10 as its next; one night a year.
        val ownMoment = at.atZone(zoneId).toInstant()
        // The last two days first: a daily plan's is there, and it is asked for every record shown.
        return sequenceOf(2L, NeighborDoseDays).firstNotNullOfOrNull { days ->
            dosesBetween(at.toLocalDate().minusDays(days).atStartOfDay(), at)
                .map(PlannedDose::scheduledFor)
                .lastOrNull { doseAt ->
                    !(zoneId.rules.getValidOffsets(doseAt).isEmpty() &&
                        !doseAt.atZone(zoneId).toInstant().isBefore(ownMoment))
                }
        }
    }

    /** The dose time after [at], which need not be a dose's, on the wall clock. */
    fun nextDoseAt(at: LocalDateTime): LocalDateTime? =
        dosesBetween(at.plusNanos(1), at.toLocalDate().plusDays(NeighborDoseDays + 1).atStartOfDay())
            .firstOrNull()?.scheduledFor

    private fun slotsOn(day: LocalDate): Sequence<Pair<MedicationGroupScheduleTime, PlannedDose>> =
        slots.asSequence().map { slot ->
            slot to PlannedDose(
                planUuid = planUuid,
                scheduleTimeUuid = slot.uuid,
                scheduledFor = schedule.dayBoundary.dateTimeOn(day, slot.time),
                medicationDay = day,
                medications = medications,
            )
        }
}

val MedicationGroup.timeline: PlanTimeline
    get() = PlanTimeline(planUuid = uuid, schedule = schedule, medications = medications, endsAt = archivedAtLocal)

/** The doses of a schedule being edited, which has no plan yet: only their times mean anything. */
internal fun MedicationGroupSchedule.draftTimeline(): PlanTimeline =
    PlanTimeline(planUuid = UUID(0, 0), schedule = this, medications = emptyList(), endsAt = null)

/**
 * Whether medication day [day] is one of this schedule's, on or after its start. Its doses, one
 * by one, are [PlanTimeline]'s.
 */
internal fun MedicationGroupSchedule.isDosingDay(day: LocalDate): Boolean =
    !day.isBefore(since) && dosingDaysFrom(day).firstOrNull() == day

/**
 * The medication days from [date] on that this schedule doses on, stepped to by its rhythm,
 * which is counted from [MedicationGroupSchedule.since] both ways.
 */
private fun MedicationGroupSchedule.dosingDaysFrom(date: LocalDate): Sequence<LocalDate> {
    val period = interval.coerceAtLeast(1).toLong()
    val elapsed = ChronoUnit.DAYS.between(since, date)
    return when (type) {
        MedicationGroupScheduleType.DAILY ->
            generateSequence(Math.floorDiv(elapsed + period - 1, period)) { cycle -> cycle + 1 }
                .map { cycle -> since.plusDays(cycle * period) }

        // Each dosing week holds every weekday, so a plan with any day finds one in each.
        MedicationGroupScheduleType.WEEKLY -> if (weeklyDaysOfWeek.isEmpty()) {
            emptySequence()
        } else {
            generateSequence(Math.floorDiv(elapsed, 7 * period)) { cycle -> cycle + 1 }
                .flatMap { cycle ->
                    (0L until 7L).asSequence().map { offset -> since.plusDays(cycle * 7 * period + offset) }
                }
                .filter { day -> !day.isBefore(date) && day.dayOfWeek in weeklyDaysOfWeek }
        }
    }
}

private const val NeighborDoseDays = 90L
