package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.dateTimeOn
import com.mkx.hrttracker.util.isPastMidnight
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
 * The doses a plan asks for: each of its [revisions]' while it is in force, each slot's from its own
 * [MedicationGroupScheduleTime.effectiveFrom], and all of them before [endsAt], the archive cutoff.
 * One dose per time, whatever the slots. Everything that needs to know when a plan has a dose asks
 * here: nothing else steps through a schedule, and what a dose asks for is its own
 * [PlannedDose.medications], never the plan's.
 *
 * A change takes effect at once, and a slot, known by its ID on both sides of it, counts once that
 * day ([dosesOnDayOfChange]). A change of when the plan's days end is a clean cut instead ([Stretch]).
 */
class PlanTimeline internal constructor(
    internal val planUuid: UUID,
    /** Oldest first, never empty. */
    revisions: List<Revision>,
    /** Whichever revision it falls in. */
    private val endsAt: LocalDateTime?,
) {
    /** A schedule and what its doses ask for, in force until [until]; the last one's is null. */
    internal class Revision(
        val schedule: MedicationGroupSchedule,
        val medications: List<MedicationGroupMedication>,
        val until: LocalDateTime?,
    ) {
        val dayBoundary: MedicationDayBoundary get() = schedule.dayBoundary
    }

    // A change made after the clock went back can read earlier than the one before it. It takes over
    // from that one then, so that no time has two revisions in force.
    private val revisions: List<Revision> = if (revisions.size == 1) revisions else {
        var latest = LocalDateTime.MIN
        revisions.map { revision ->
            if (revision.until == null || revision.until >= latest) {
                revision.also { latest = revision.until ?: latest }
            } else {
                Revision(revision.schedule, revision.medications, until = latest)
            }
        }
    }

    /**
     * The revisions between two changes of the plan's day ending, most often all of them: only within
     * one is a medication day the same day. Where two meet, each has the doses on its side of the
     * change and no other, and a slot's on one side say nothing of its on the other, as with a plan
     * archived then and its copy. By the day's number 00:30 of Dec 2, a day ending at midnight, and
     * the 00:30 of Dec 3 after night owl went on would both be Dec 2's.
     */
    private class Stretch(val revisions: List<Revision>, val from: LocalDateTime) {
        val dayBoundary: MedicationDayBoundary = revisions.last().dayBoundary

        /** When the next one takes over; null for the last. */
        val until: LocalDateTime? = revisions.last().until

        /** The medication day each change within it was made on. */
        val changeDays: List<LocalDate> = revisions.dropLast(1).map { revision ->
            medicationDay(checkNotNull(revision.until), dayBoundary)
        }
    }

    private val stretches: List<Stretch> = buildList {
        var rest = this@PlanTimeline.revisions
        var from = LocalDateTime.MIN
        while (rest.isNotEmpty()) {
            val stretch = Stretch(rest.takeWhile { revision -> revision.dayBoundary == rest.first().dayBoundary }, from)
            add(stretch)
            rest = rest.drop(stretch.revisions.size)
            from = stretch.until ?: from
        }
    }

    /** When the plan's first day begins. A later revision's own first day is only what its rhythm counts from. */
    private val startsAt: LocalDateTime =
        this.revisions.first().schedule.let { first -> medicationDayStart(first.since, first.dayBoundary) }

    private fun stretchAt(at: LocalDateTime): Stretch =
        stretches.first { stretch -> stretch.until == null || at.isBefore(stretch.until) }

    /**
     * Every dose from [from] on, in wall time order, with no horizon: it goes from one dosing day
     * straight to the next, however far apart, as for a 13-week depot or a plan that starts next
     * year. An active plan's never ends, so take what you need. The doses either side of one here
     * are its neighbors in time, across a change too: what reminders go by.
     */
    fun dosesFrom(from: LocalDateTime): Sequence<PlannedDose> = dosesFrom(from) { true }

    /**
     * [dosesFrom] of only those revisions whose medications [match]. Looking for something a change
     * dropped, it ends there, where [dosesFrom] would go on without it forever.
     */
    fun dosesAskingFor(from: LocalDateTime, match: (List<MedicationGroupMedication>) -> Boolean): Sequence<PlannedDose> =
        dosesFrom(from) { revision -> match(revision.medications) }

    private fun dosesFrom(from: LocalDateTime, of: (Revision) -> Boolean): Sequence<PlannedDose> =
        stretches.asSequence()
            .filter { stretch -> stretch.until == null || stretch.until.isAfter(from) }
            .flatMap { stretch -> stretch.dosesFrom(maxOf(from, stretch.from), of) }
            .takeWhile { dose -> isBeforeTheEnd(dose.scheduledFor) }

    private fun Stretch.dosesFrom(from: LocalDateTime, of: (Revision) -> Boolean): Sequence<PlannedDose> {
        val firstDay = medicationDay(from, dayBoundary)
        return revisions.asSequence().withIndex()
            .flatMap { (index, revision) ->
                val changedOn = changeDays.getOrNull(index - 1)
                val nextChangeOn = changeDays.getOrNull(index)
                val onDayOfChange = when {
                    changedOn == null || changedOn.isBefore(firstDay) -> emptySequence()
                    // Two changes on one day: with the later one.
                    changedOn == nextChangeOn -> emptySequence()
                    else -> dosesOnDayOfChange(changedOn).asSequence()
                        .filter { (inForce, _) -> of(inForce) }
                        .map { (_, dose) -> dose }
                }
                val onItsOwnDays = if (!of(revision)) emptySequence() else {
                    revision.dosesFromDay(changedOn?.let { day -> maxOf(firstDay, day.plusDays(1)) } ?: firstDay)
                        .takeWhile { dose -> nextChangeOn == null || dose.medicationDay.isBefore(nextChangeOn) }
                }
                onDayOfChange + onItsOwnDays
            }
            .dropWhile { dose -> dose.scheduledFor.isBefore(from) }
            .takeWhile { dose -> until == null || dose.scheduledFor.isBefore(until) }
    }

    /**
     * The doses of medication day [day], on which the plan changed but not its day ending, each with
     * the revision it is of.
     * At each change:
     * - what was due before it stays as it was, taken or not, and its slot has had its dose today;
     * - a slot whose dose was still to come has it at its new time, also when that has passed: a
     *   dose moved from tonight to this morning is overdue, not gone;
     * - any other slot, as one added, starts with its first time after the change.
     */
    private fun Stretch.dosesOnDayOfChange(day: LocalDate): List<Pair<Revision, PlannedDose>> {
        val firstChange = changeDays.indexOf(day)
        // A time before this stretch is none of its doses, and its slot hasn't had one by it.
        fun Revision.dosesToday() = dosesFromDay(day).takeWhile { dose -> dose.medicationDay == day }
            .filterNot { dose -> dose.scheduledFor.isBefore(from) }.map { dose -> this to dose }.toList()
        var doses = revisions[firstChange].dosesToday()
        for (index in firstChange..changeDays.lastIndexOf(day)) {
            val changedAt = checkNotNull(revisions[index].until)
            val (kept, toCome) = doses.partition { (_, dose) -> dose.scheduledFor.isBefore(changedAt) }
            doses = kept + revisions[index + 1].dosesToday().filter { (_, dose) ->
                kept.none { (_, had) -> had.scheduleTimeUuid == dose.scheduleTimeUuid || had.scheduledFor == dose.scheduledFor } &&
                        (!dose.scheduledFor.isBefore(changedAt) ||
                                toCome.any { (_, had) -> had.scheduleTimeUuid == dose.scheduleTimeUuid })
            }
        }
        return doses.sortedBy { (_, dose) -> dose.scheduledFor }
    }

    /** The doses from [from] on, before [until]. */
    fun dosesBetween(from: LocalDateTime, until: LocalDateTime): Sequence<PlannedDose> =
        dosesFrom(from).takeWhile { dose -> dose.scheduledFor.isBefore(until) }

    /** The doses at exactly [at]: one, or none. */
    fun dosesAt(at: LocalDateTime): Sequence<PlannedDose> = dosesBetween(at, at.plusNanos(1))

    /** The doses of medication days [from] through [through]. */
    fun dosesOn(from: LocalDate, through: LocalDate = from): List<PlannedDose> = stretches.flatMap { stretch ->
        val end = medicationDayStart(through.plusDays(1), stretch.dayBoundary)
        dosesBetween(
            from = maxOf(stretch.from, medicationDayStart(from, stretch.dayBoundary)),
            until = minOf(stretch.until ?: end, end),
        )
    }

    /** When medication day [day] is over. */
    fun endOf(day: LocalDate): LocalDateTime = stretches.maxOf { stretch ->
        val end = medicationDayStart(day.plusDays(1), stretch.dayBoundary)
        if (end.isAfter(stretch.from)) minOf(stretch.until ?: end, end) else LocalDateTime.MIN
    }

    /**
     * The medication day under way at [now]: the first one not over, by either day ending where the
     * plan changes it. The one in force alone can't say with the clock set back to before that change.
     */
    fun dayUnderWay(now: LocalDateTime): LocalDate =
        generateSequence(now.toLocalDate()) { day -> day.minusDays(1) }.first { day -> !endOf(day).isAfter(now) }.plusDays(1)

    /**
     * The first day the plan has: its start's, or the one before it, when night owl was turned on in
     * the small hours of that day and a dose still to come became the night before's.
     */
    val firstDay: LocalDate
        get() = stretches.drop(1).mapNotNull { stretch -> dosesFrom(stretch.from).firstOrNull()?.medicationDay }
            .fold(revisions.first().schedule.since, ::minOf)

    /** At least the most doses a day can have, one of a change's too. */
    val mostDosesADay: Int get() = revisions.maxOf { revision -> revision.schedule.timeSlots.size } * 2

    /** Whether any dose of this plan can ask for a medication that [matches], without going through them. */
    fun asksForAny(matches: (MedicationGroupMedication) -> Boolean): Boolean =
        revisions.any { revision -> revision.medications.any(matches) }

    /**
     * The dose a record or a reminder names, with what the plan asked for then, whether or not
     * the plan has it: a dose logged before an edit or an archive took it away is still that dose.
     */
    fun doseNamed(scheduleTimeUuid: UUID?, scheduledFor: LocalDateTime): PlannedDose =
        revisionOf(scheduledFor).let { revision ->
            PlannedDose(
                planUuid = planUuid,
                scheduleTimeUuid = scheduleTimeUuid,
                scheduledFor = scheduledFor,
                medicationDay = medicationDay(scheduledFor, revision.dayBoundary),
                medications = revision.medications,
            )
        }

    /**
     * Whether [entry] was logged for [dose]: for its slot on its medication day, as a slot counts
     * once a day, or, when either doesn't say which slot, at exactly its time.
     */
    fun isFor(entry: MedicationLogEntry, dose: PlannedDose): Boolean {
        val scheduledFor = entry.scheduledFor ?: return false
        return entry.sourceGroupUuid == planUuid && if (dose.scheduleTimeUuid != null && entry.scheduleTimeUuid != null) {
            entry.scheduleTimeUuid == dose.scheduleTimeUuid && stretchAt(scheduledFor).let { stretch ->
                medicationDay(scheduledFor, stretch.dayBoundary) == dose.medicationDay && stretch === stretchAt(dose.scheduledFor)
            }
        } else {
            scheduledFor == dose.scheduledFor
        }
    }

    /**
     * The doses this plan would have had from medication day [from] through [through] with the
     * same rhythm before its start, for batch add's records from before it. None from its [firstDay] on.
     */
    fun dosesBeforeStart(from: LocalDate, through: LocalDate): List<PlannedDose> =
        if (!from.isBefore(firstDay)) emptyList() else revisions.first().let { revision ->
            val last = minOf(through, revision.schedule.since.minusDays(1))
            revision.schedule.dosingDaysFrom(from)
                .takeWhile { day -> !day.isAfter(last) }
                .flatMap { day -> revision.dosesOnDosingDay(day) { true } }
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
        val revision = revisionOf(at)
        // Past the archive cutoff, the last dose is before that.
        val before = minOf(at, endsAt ?: at)
        // The last two days first: a daily plan's is there, and it is asked for every record shown.
        // Then two rounds of the rhythm, as the silenced dose can be all of the last one.
        return sequenceOf(2L, 2 * revision.schedule.daysInARound() + 2).firstNotNullOfOrNull { days ->
            revision.dosesFromDay(before.toLocalDate().minusDays(days))
                .map(PlannedDose::scheduledFor)
                .takeWhile { doseAt -> doseAt.isBefore(before) }
                .lastOrNull { doseAt ->
                    !(zoneId.rules.getValidOffsets(doseAt).isEmpty() &&
                        !doseAt.atZone(zoneId).toInstant().isBefore(ownMoment))
                }
        }
    }

    /** The dose time after [at], on the wall clock, as the schedule in force at [at] had it: see [previousDoseAt]. */
    fun nextDoseAt(at: LocalDateTime): LocalDateTime? =
        revisionOf(at).dosesAfter(at).firstOrNull()?.scheduledFor?.takeIf(::isBeforeTheEnd)

    /**
     * When slot [scheduleTimeUuid] has its dose again after the one at [at]: a missed dose's
     * reminder stays until then. At the latest when the schedule in force at [at] had it again, also
     * if a change took the slot away since, and sooner if a change brought it forward. Null for a
     * slot that schedule doesn't have. Without a slot, any next dose.
     */
    fun slotAgainAt(scheduleTimeUuid: UUID?, at: LocalDateTime): LocalDateTime? {
        val revision = revisionOf(at)
        val asPlanned = if (scheduleTimeUuid == null) {
            revision.dosesAfter(at).firstOrNull()
        } else {
            val time = revision.schedule.timeSlots.firstOrNull { slot -> slot.uuid == scheduleTimeUuid }?.time ?: return null
            revision.dosesAfter(at).firstOrNull { dose -> dose.scheduledFor.toLocalTime() == time }
        } ?: return null
        return dosesBetween(at.plusNanos(1), asPlanned.scheduledFor)
            .firstOrNull { dose -> scheduleTimeUuid == null || dose.scheduleTimeUuid == scheduleTimeUuid }?.scheduledFor
            ?: asPlanned.scheduledFor.takeIf(::isBeforeTheEnd)
    }

    /** What the plan asks for at [at]. */
    internal fun revisionAt(at: LocalDateTime): Revision = revisionsFrom(at).first()

    /** What it asks for at [at], then what each pending change makes of it. */
    internal fun revisionsFrom(at: LocalDateTime): List<Revision> =
        revisions.dropWhile { revision -> revision.until?.isAfter(at) == false }

    /** Whether the dose at [at] is of the latest revision, a moved one of the day it was changed on too. */
    internal fun isOfLatestRevision(at: LocalDateTime): Boolean = revisionOf(at) === revisions.last()

    /** The revision the dose at [at] is of: on the day of a change, a dose moved to before it is of the later one. */
    private fun revisionOf(at: LocalDateTime): Revision = stretchAt(at).run {
        val day = medicationDay(at, dayBoundary)
        day.takeIf { it in changeDays }
            ?.let { dosesOnDayOfChange(day).firstOrNull { (_, dose) -> dose.scheduledFor == at }?.first }
            ?: revisionAt(at)
    }

    // A change doesn't take a dose's neighbor away; archiving does.
    private fun isBeforeTheEnd(at: LocalDateTime): Boolean = endsAt == null || at.isBefore(endsAt)

    /** This revision's doses after [at], as if it were always in force. */
    private fun Revision.dosesAfter(at: LocalDateTime): Sequence<PlannedDose> =
        dosesFromDay(medicationDay(at, dayBoundary)).dropWhile { dose -> !dose.scheduledFor.isAfter(at) }

    /** This revision's doses from medication day [day] on, as if it were always in force. */
    private fun Revision.dosesFromDay(day: LocalDate): Sequence<PlannedDose> {
        val firstSlotFrom = schedule.timeSlots.minOfOrNull(MedicationGroupScheduleTime::effectiveFrom) ?: return emptySequence()
        return schedule.dosingDaysFrom(maxOf(day, medicationDay(startsAt, dayBoundary), medicationDay(firstSlotFrom, dayBoundary)))
            .flatMap { dosingDay -> dosesOnDosingDay(dosingDay) { slot -> !slot.effectiveFrom.isAfter(dayBoundary.dateTimeOn(dosingDay, slot.time)) } }
    }

    /** Dosing day [day]'s doses in order, one per time: a hand-edited backup can hold two slots at one. */
    private inline fun Revision.dosesOnDosingDay(day: LocalDate, hasDose: (MedicationGroupScheduleTime) -> Boolean): List<PlannedDose> =
        schedule.timeSlots.filter(hasDose)
            .distinctBy(MedicationGroupScheduleTime::time)
            // In the medication day's own order: with the day ending at 04:00, 01:00 is its last.
            .sortedBy { slot -> dayBoundary.timeOfDayOrder(slot.time) }
            .map { slot ->
                PlannedDose(
                    planUuid = planUuid,
                    scheduleTimeUuid = slot.uuid,
                    scheduledFor = dayBoundary.dateTimeOn(day, slot.time),
                    medicationDay = day,
                    medications = medications,
                )
            }
}

val MedicationGroup.timeline: PlanTimeline
    get() = PlanTimeline(
        planUuid = uuid,
        revisions = earlierRevisions.map { earlier -> PlanTimeline.Revision(earlier.schedule, earlier.medications, earlier.until) } +
            PlanTimeline.Revision(schedule, medications, until = null),
        endsAt = archivedAtLocal,
    )

/** The doses of a schedule being edited, which has no plan yet: only their times mean anything. */
internal fun MedicationGroupSchedule.draftTimeline(): PlanTimeline =
    PlanTimeline(
        planUuid = UUID(0, 0),
        revisions = listOf(PlanTimeline.Revision(this, medications = emptyList(), until = null)),
        endsAt = null,
    )

/**
 * Whether medication day [day] is one of this schedule's, on or after its start. Its doses, one
 * by one, are [PlanTimeline]'s.
 */
internal fun MedicationGroupSchedule.isDosingDay(day: LocalDate): Boolean =
    !day.isBefore(since) && dosingDaysFrom(day).firstOrNull() == day

/**
 * How many days later this schedule's days are called once days end at [ending]: Monday 00:30 is
 * Sunday's night to a night owl, so -1. 0 with a dose outside the small hours, whose days keep their
 * names. The plan editor moves the weekdays by it and a save the first day, and both only ever ask
 * the saved schedule: what else was edited, or in what order, can't make them disagree.
 */
internal fun MedicationGroupSchedule.daysMovedBy(ending: MedicationDayBoundary): Long = when {
    ending == dayBoundary || !timeSlots.all { slot -> MedicationDayBoundary.FourAm.isPastMidnight(slot.time) } -> 0
    ending.endsAtFourAm -> -1
    else -> 1
}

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
