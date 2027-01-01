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
 * The doses a plan asks for: each of its [revisions]' until the next one takes over, each slot's
 * from its own [MedicationGroupScheduleTime.effectiveFrom], and all of them before the archive
 * cutoff. One dose per time, whatever the slots. Everything that needs to know when a plan has a
 * dose asks here: nothing else steps through a schedule, and what a dose asks for is its own
 * [PlannedDose.medications], never the plan's.
 */
class PlanTimeline internal constructor(
    internal val planUuid: UUID,
    /** Oldest first, never empty. The last one's end is the archive cutoff, or null. */
    private val revisions: List<Revision>,
) {
    /** A schedule and what its doses ask for, in force until [until]. */
    internal class Revision(
        val schedule: MedicationGroupSchedule,
        val medications: List<MedicationGroupMedication>,
        val until: LocalDateTime?,
    )

    /**
     * Every dose from [from] on, in wall time order, with no horizon: it goes from one dosing day
     * straight to the next, however far apart, as for a 13-week depot or a plan that starts next
     * year. An active plan's never ends, so take what you need. The doses either side of one here
     * are its neighbors in time, across a change too: what reminders go by.
     */
    fun dosesFrom(from: LocalDateTime): Sequence<PlannedDose> =
        revisions.asSequence().withIndex().flatMap { (index, revision) ->
            val start = revisions.getOrNull(index - 1)?.until?.let { tookOverAt -> maxOf(from, tookOverAt) } ?: from
            if (revision.until?.isAfter(start) == false) {
                emptySequence()
            } else {
                revision.dosesFrom(start)
                    .takeWhile { dose -> revision.until == null || dose.scheduledFor.isBefore(revision.until) }
            }
        }

    /** The doses from [from] on, before [until]. */
    fun dosesBetween(from: LocalDateTime, until: LocalDateTime): Sequence<PlannedDose> =
        dosesFrom(from).takeWhile { dose -> dose.scheduledFor.isBefore(until) }

    /** The doses at exactly [at]: one, or none. */
    fun dosesAt(at: LocalDateTime): Sequence<PlannedDose> = dosesBetween(at, at.plusNanos(1))

    /** The doses of medication days [from] through [through]. */
    fun dosesOn(from: LocalDate, through: LocalDate = from): List<PlannedDose> {
        // A plan with records keeps its day ending, so every revision has the same.
        val boundary = revisions.last().schedule.dayBoundary
        return dosesBetween(
            from = medicationDayStart(from, boundary),
            until = medicationDayStart(through.plusDays(1), boundary),
        ).toList()
    }

    /** The most doses a day can have. */
    val mostDosesADay: Int get() = revisions.maxOf { revision -> revision.schedule.timeSlots.size }

    /** Whether any dose of this plan can ask for a medication that [matches], without going through them. */
    fun asksForAny(matches: (MedicationGroupMedication) -> Boolean): Boolean =
        revisions.any { revision -> revision.medications.any(matches) }

    /**
     * The dose a record or a reminder names, with what the plan asked for then, whether or not
     * the plan has it: a dose logged before an edit or an archive took it away is still that dose.
     */
    fun doseNamed(scheduleTimeUuid: UUID?, scheduledFor: LocalDateTime): PlannedDose =
        revisionAt(scheduledFor).let { revision ->
            PlannedDose(
                planUuid = planUuid,
                scheduleTimeUuid = scheduleTimeUuid,
                scheduledFor = scheduledFor,
                medicationDay = medicationDay(scheduledFor, revision.schedule.dayBoundary),
                medications = revision.medications,
            )
        }

    /**
     * The doses this plan would have had from medication day [from] through [through] with the
     * same rhythm before its start, for batch add's records from before it.
     */
    fun dosesBeforeStart(from: LocalDate, through: LocalDate): List<PlannedDose> =
        revisions.first().let { revision ->
            val last = minOf(through, revision.schedule.since.minusDays(1))
            revision.schedule.dosingDaysFrom(from)
                .takeWhile { day -> !day.isAfter(last) }
                .flatMap { day -> revision.dosesOn(day) { true } }
                .toList()
        }

    /**
     * The dose time before [at], for whether a record of the dose at [at] is on time. It is as the
     * schedule in force at [at] had it, so a later change doesn't move an earlier dose's window:
     * for the dose that really comes before, across a change, read [dosesFrom]. [at] needn't be a
     * dose's time.
     *
     * It is on the wall clock, and skips a gap dose the one at [at] silences: one in the
     * spring-forward gap whose moment is at or after [at]'s, so it never rings (docs/reminders.md,
     * the clocks go back or forward) and doesn't narrow that dose's window.
     */
    fun previousDoseAt(at: LocalDateTime, zoneId: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
        // ponytail: only the silencing dose's own window ignores the silent one. A dose before it
        // (01:50 with 02:10 and 03:05) still has the silent 02:10 as its next; one night a year.
        val ownMoment = at.atZone(zoneId).toInstant()
        val revision = revisionAt(at)
        // Past the archive cutoff, the last dose is before that.
        val before = if (revision === revisions.last()) minOf(at, revision.until ?: at) else at
        // The last two days first: a daily plan's is there, and it is asked for every record shown.
        // Then two rounds of the rhythm, as the silenced dose can be all of the last one.
        return sequenceOf(2L, 2 * revision.schedule.daysInARound() + 2).firstNotNullOfOrNull { days ->
            revision.dosesFrom(maxOf(before.toLocalDate().minusDays(days), revision.schedule.since).atStartOfDay())
                .map(PlannedDose::scheduledFor)
                .takeWhile { doseAt -> doseAt.isBefore(before) }
                .lastOrNull { doseAt ->
                    !(zoneId.rules.getValidOffsets(doseAt).isEmpty() &&
                        !doseAt.atZone(zoneId).toInstant().isBefore(ownMoment))
                }
        }
    }

    /** The dose time after [at], on the wall clock, as the schedule in force at [at] had it: see [previousDoseAt]. */
    fun nextDoseAt(at: LocalDateTime): LocalDateTime? {
        val revision = revisionAt(at)
        return revision.dosesFrom(at.plusNanos(1)).firstOrNull()?.scheduledFor
            // A change doesn't take it away; archiving does.
            ?.takeIf { doseAt -> revision !== revisions.last() || revision.until == null || doseAt.isBefore(revision.until) }
    }

    private fun revisionAt(at: LocalDateTime): Revision =
        revisions.firstOrNull { revision -> revision.until == null || at.isBefore(revision.until) } ?: revisions.last()

    /** This revision's doses from [from] on, as if it were always in force. */
    private fun Revision.dosesFrom(from: LocalDateTime): Sequence<PlannedDose> {
        val firstSlotFrom = schedule.timeSlots.minOfOrNull(MedicationGroupScheduleTime::effectiveFrom) ?: return emptySequence()
        val firstDay = medicationDay(maxOf(from, firstSlotFrom), schedule.dayBoundary)
        return schedule.dosingDaysFrom(maxOf(firstDay, schedule.since))
            .flatMap { day -> dosesOn(day) { slot -> !slot.effectiveFrom.isAfter(schedule.dayBoundary.dateTimeOn(day, slot.time)) } }
            .dropWhile { dose -> dose.scheduledFor.isBefore(from) }
    }

    /** Dosing day [day]'s doses in order, one per time: a hand-edited backup can hold two slots at one. */
    private inline fun Revision.dosesOn(day: LocalDate, hasDose: (MedicationGroupScheduleTime) -> Boolean): List<PlannedDose> =
        schedule.timeSlots.filter(hasDose)
            .distinctBy(MedicationGroupScheduleTime::time)
            // In the medication day's own order: with the day ending at 04:00, 01:00 is its last.
            .sortedBy { slot -> schedule.dayBoundary.timeOfDayOrder(slot.time) }
            .map { slot ->
                PlannedDose(
                    planUuid = planUuid,
                    scheduleTimeUuid = slot.uuid,
                    scheduledFor = schedule.dayBoundary.dateTimeOn(day, slot.time),
                    medicationDay = day,
                    medications = medications,
                )
            }
}

val MedicationGroup.timeline: PlanTimeline
    get() = PlanTimeline(
        planUuid = uuid,
        revisions = earlierRevisions.map { earlier -> PlanTimeline.Revision(earlier.schedule, earlier.medications, earlier.until) } +
            PlanTimeline.Revision(schedule, medications, until = archivedAtLocal),
    )

/** The doses of a schedule being edited, which has no plan yet: only their times mean anything. */
internal fun MedicationGroupSchedule.draftTimeline(): PlanTimeline =
    PlanTimeline(planUuid = UUID(0, 0), revisions = listOf(PlanTimeline.Revision(this, medications = emptyList(), until = null)))

/**
 * Whether medication day [day] is one of this schedule's, on or after its start. Its doses, one
 * by one, are [PlanTimeline]'s.
 */
internal fun MedicationGroupSchedule.isDosingDay(day: LocalDate): Boolean =
    !day.isBefore(since) && dosingDaysFrom(day).firstOrNull() == day

/** The days after which the rhythm repeats. */
private fun MedicationGroupSchedule.daysInARound(): Long =
    interval.coerceAtLeast(1) * if (type == MedicationGroupScheduleType.WEEKLY) 7L else 1L

/**
 * The medication days from [date] on that this schedule doses on, stepped to by its rhythm,
 * which is counted from [MedicationGroupSchedule.since] both ways.
 */
private fun MedicationGroupSchedule.dosingDaysFrom(date: LocalDate): Sequence<LocalDate> {
    val period = daysInARound()
    val elapsed = ChronoUnit.DAYS.between(since, date)
    return when (type) {
        MedicationGroupScheduleType.DAILY ->
            generateSequence(Math.floorDiv(elapsed + period - 1, period)) { cycle -> cycle + 1 }
                .map { cycle -> since.plusDays(cycle * period) }

        // Each dosing week holds every weekday, so a plan with any day finds one in each.
        MedicationGroupScheduleType.WEEKLY -> if (weeklyDaysOfWeek.isEmpty()) {
            emptySequence()
        } else {
            generateSequence(Math.floorDiv(elapsed, period)) { cycle -> cycle + 1 }
                .flatMap { cycle ->
                    (0L until 7L).asSequence().map { offset -> since.plusDays(cycle * period + offset) }
                }
                .filter { day -> !day.isBefore(date) && day.dayOfWeek in weeklyDaysOfWeek }
        }
    }
}
