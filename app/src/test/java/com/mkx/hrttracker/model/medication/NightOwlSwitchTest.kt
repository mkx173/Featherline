package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.changedBy
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.nextReminderAlert
import com.mkx.hrttracker.ui.main.MainUpcomingSectionTitle
import com.mkx.hrttracker.ui.main.buildMainUpcomingSection
import com.mkx.hrttracker.ui.plan.batchAddToday
import com.mkx.hrttracker.ui.plan.buildPlanBatchAddEntryPlan
import com.mkx.hrttracker.ui.plan.buildPlanCalendarDayUiState
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.MedicationDayBoundary.FourAm
import com.mkx.hrttracker.util.MedicationDayBoundary.Midnight
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.medicationDayStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random

/**
 * Night owl turned on or off on a plan with records does what archiving the plan and making a copy
 * with the other setting did, in one plan.
 */
class NightOwlSwitchTest {
    private val zone = ZoneId.systemDefault()
    private val monday = LocalDate.of(2026, 11, 2)
    private val tablet = testMedicationGroupMedication(uuid = UUID(2, 1), medicine = testMedicine(), count = 1)

    /** Every dose, each day's list, the calendar, Home's three sections and its next list, at every hour around the switch. */
    @Test
    fun aSwitchedPlanReadsAsTheArchivedOneAndItsCopy() {
        var cases = 0
        for (before in MedicationDayBoundary.entries) for (times in TIMES) for (weekdays in listOf(emptySet(), setOf(DayOfWeek.WEDNESDAY), setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)))
            for (day in listOf(0L, 1L, 9L)) for (clock in listOf("00:00", "00:30", "01:00", "03:59", "04:00", "12:00", "22:00", "23:30")) {
                val now = monday.plusDays(day).atTime(LocalTime.parse(clock))
                // Before its start, a plan has nothing to switch.
                if (now < medicationDayStart(monday, before)) continue
                val plan = plan(before, times, weekdays)
                val switched = plan.switchedAt(now)
                val archived = plan.copy(archivedAt = testInstant(now), archivedAtLocal = now)
                val copy = plan.copy(
                    uuid = UUID(7, 7),
                    schedule = plan.schedule.copy(
                        since = medicationDay(now, before.other), dayBoundary = before.other,
                        timeSlots = plan.schedule.timeSlots.map { slot -> MedicationGroupScheduleTime(UUID(7, slot.uuid.leastSignificantBits), slot.time, effectiveFrom = now) },
                    ),
                )
                val case = "$before $times $weekdays at $now"
                cases++

                val until = now.plusDays(16)
                fun MedicationGroup.doses() = timeline.dosesBetween(monday.atStartOfDay(), until).toList()
                val doses = switched.doses()
                assertEquals(case, (archived.doses() + copy.doses()).map { it.scheduledFor to it.medicationDay }, doses.map { it.scheduledFor to it.medicationDay })

                // A record of every second dose, each of it alone.
                val taken = doses.filterIndexed { index, _ -> index % 2 == 0 }
                val records = taken.map { dose -> record(switched.uuid, dose.scheduleTimeUuid, dose.scheduledFor) }
                records.zip(taken).forEach { (record, dose) ->
                    assertEquals(case, listOf(dose), doses.filter { switched.timeline.isFor(record, it) })
                    assertEquals(case, dose.medicationDay, switched.timeline.doseOf(record)?.medicationDay)
                }
                val splitRecords = records.map { record ->
                    if (record.scheduledFor!!.isBefore(now)) record else record.copy(
                        sourceGroupUuid = copy.uuid, scheduleTimeUuid = UUID(7, record.scheduleTimeUuid!!.leastSignificantBits),
                    )
                }

                val one = listOf(switched)
                val two = listOf(archived, copy)
                fun calendar(plans: List<MedicationGroup>, records: List<MedicationLogEntry>) = buildPlanCalendarDayUiState(
                    groups = plans, entries = records, startDate = monday, endDate = until.toLocalDate().minusDays(2), now = now, zoneId = zone,
                    groupsByUuid = plans.associateBy { it.uuid },
                )
                assertEquals(case, calendar(two, splitRecords), calendar(one, records))

                fun PlanDaySchedule?.rows() = this?.let { day ->
                    day.scheduledEntries.map { row -> listOf(row.scheduledFor, row.dayBoundary, row.isFulfilled, row.isPastDue, row.fulfillingEntryUuids) } to day.unplannedEntries.size
                }?.takeIf { it != (emptyList<Any>() to 0) }
                // Batch add's own range has every dose come and not logged, and nothing not of the plan, with
                // the clock set back too.
                for (hoursLater in listOf(-30L, -3, 0, 1, 3, 5, 24)) {
                    val later = now.plusHours(hoursLater)
                    val added = buildPlanBatchAddEntryPlan(
                        switched, records, startDate = switched.timeline.firstDay, endDate = batchAddToday(later, switched), now = later, zoneId = zone,
                    ).entries.map { it.scheduledFor to it.sourceGroupUuid }
                    assertEquals("$case, batch add at $later", (doses - taken.toSet()).filter { it.scheduledFor <= later }.map { it.scheduledFor to switched.uuid }, added)
                }
                for (hoursLater in listOf(0L, 1, 3, 5, 9, 13, 16, 20, 24, 28, 40)) {
                    val later = now.plusHours(hoursLater)
                    fun home(plans: List<MedicationGroup>, records: List<MedicationLogEntry>) =
                        buildMedicationDaySections(MedicationDaySectionSource(plans, records), later, zone, clockNow = testInstant(later))
                            .let { home -> listOf(home.today, home.lastNight.rows(), home.todaySchedule.rows(), home.comingUp.rows(), home.comingUp.rows()?.let { _ -> home.comingUpDayBoundary }) }
                    assertEquals("$case, Home at $later", home(two, splitRecords), home(one, records))
                    fun next(plans: List<MedicationGroup>, records: List<MedicationLogEntry>) =
                        buildMainUpcomingSection(plans, records, later, zone).let { next -> Triple(next.title, next.anchorDate, next.rows.map { it.scheduledAt to it.dayBoundary }) }
                    assertEquals("$case, next at $later", next(listOf(copy), splitRecords), next(one, records))
                }
            }
        assertEquals(TIMES.size * 3 * (2 * 3 * 8 - 4), cases)
    }

    /** And so does it edited further on that day and after, whatever its slots had before the switch. */
    @Test
    fun aSwitchedPlanEditedFurtherReadsAsTheCopyEdited() {
        val hours = listOf("00:30", "03:00", "08:00", "10:00", "14:00", "18:00", "22:00")
        repeat(4_000) { case ->
            val random = Random(case)
            fun times(count: Int) = hours.shuffled(random).take(count).map(LocalTime::parse)
            val before = MedicationDayBoundary.entries.random(random)
            val plan = plan(before, times(2).map(LocalTime::toString))
            var now = monday.plusDays(9).atTime(random.nextInt(24), 0)
            var switched = plan.switchedAt(now)
            // The copy, from the switch on. Each dose is logged as it comes, and the first edit is after
            // one: a copy with no record yet is edited back to its start, where a switched plan has its past.
            var copy = plan.copy(schedule = plan.schedule.copy(
                since = medicationDay(now, before.other), dayBoundary = before.other, timeSlots = plan.schedule.timeSlots.map { it.copy(effectiveFrom = now) },
            ))
            val cut = now
            val history = mutableListOf("$case: $before ${plan.schedule.times}, switched at $now")
            now = copy.timeline.dosesFrom(cut).first().scheduledFor
            repeat(3) {
                now = now.plusMinutes(random.nextLong(1, 900))
                val kept = switched.schedule.timeSlots.map { it.uuid }.shuffled(random).take(random.nextInt(1, 3))
                val slots = (kept + UUID(5, now.minute.toLong())).zip(times(kept.size + random.nextInt(2)))
                val count = random.nextInt(1, 4)
                val logged = copy.timeline.dosesBetween(cut, now).map { it.scheduledFor }.toList()
                fun MedicationGroup.edited() = changedBy(
                    MedicationGroupScheduleInput(
                        schedule.type, 1, firstSchedule.since, emptySet(), slots.map { it.second }, slots.map { (slot, time) -> MedicationGroupScheduleTimeInput(slot, time) },
                        dayBoundary = schedule.dayBoundary,
                    ),
                    listOf(MedicationGroupMedicationInput(tablet.uuid, tablet.medicineUuid, tablet.applicationType, tablet.doseInstruction, count)), logged, now,
                ).let { it.copy(medications = listOf(tablet.copy(count = count))) }
                switched = switched.edited()
                copy = copy.edited()
                history += "$now to ${slots.map { (slot, time) -> "${slot.leastSignificantBits}@$time" }} x$count"
                fun MedicationGroup.doses() = timeline.dosesBetween(cut, now.plusDays(4)).toList()
                assertEquals(history.joinToString("\n"), copy.doses().joinToString("\n") { it.read() }, switched.doses().joinToString("\n") { it.read() })
            }
        }
    }

    private fun PlannedDose.read() = "$scheduledFor of $medicationDay, slot ${scheduleTimeUuid?.leastSignificantBits} x${medications.single().count}"

    /** 08:00 and 14:00, switched at noon, 14:00 taken, then 08:00 moved to 18:00: that slot starts anew at the switch, so it is due tonight. */
    @Test
    fun aDoseBeforeTheSwitchDoesntTakeItsSlotsDoseAfterIt() {
        val day = monday.plusDays(9)
        for (before in MedicationDayBoundary.entries) {
            val switched = plan(before, listOf("08:00", "14:00")).switchedAt(day.atTime(12, 0))
            val (morning, afternoon) = switched.schedule.timeSlots.map { it.uuid }
            val moved = switched.changedBy(
                MedicationGroupScheduleInput(
                    MedicationGroupScheduleType.DAILY, 1, monday, emptySet(), listOf(LocalTime.of(18, 0), LocalTime.of(14, 0)),
                    listOf(MedicationGroupScheduleTimeInput(morning, LocalTime.of(18, 0)), MedicationGroupScheduleTimeInput(afternoon, LocalTime.of(14, 0))),
                    dayBoundary = switched.schedule.dayBoundary,
                ),
                listOf(MedicationGroupMedicationInput(tablet.uuid, tablet.medicineUuid, tablet.applicationType, tablet.doseInstruction, tablet.count)),
                loggedDoseTimes = listOf(day.atTime(14, 0)), now = day.atTime(15, 0),
            )
            assertEquals(listOf(8, 14, 18), moved.timeline.dosesOn(day).map { it.scheduledFor.hour })
        }
    }

    /** The clock set back to before the switch: what is next is still the old ending's, and Home finds it. */
    @Test(timeout = 10_000)
    fun withTheSwitchStillAheadHomeListsWhatIsNext() {
        for (before in MedicationDayBoundary.entries) for (times in TIMES) for (clock in listOf("00:10", "01:00", "12:00", "23:00")) {
            val at = monday.plusDays(9).atTime(LocalTime.parse(clock))
            val plan = plan(before, times)
            val switched = plan.switchedAt(at)
            for (hoursBack in listOf(1L, 6, 20, 30, 47, 49, 60, 72, 120)) {
                val now = at.minusHours(hoursBack)
                fun next(plan: MedicationGroup) = buildMainUpcomingSection(listOf(plan), emptyList(), now, zone)
                    .let { next -> Triple(next.title, next.anchorDate, next.rows.map { it.scheduledAt to it.dayBoundary }) }
                // A tomorrow over before the switch has its doses, as if there were none.
                val tomorrowEnds = medicationDayStart(medicationDay(now, before).plusDays(2), before)
                val asBefore = next(plan)
                if (!tomorrowEnds.isAfter(at) && asBefore.first == MainUpcomingSectionTitle.TOMORROW) {
                    assertTrue("$before $times $clock, $hoursBack h back", next(switched).third.containsAll(asBefore.third))
                }
                val rows = next(switched).third
                assertTrue("$before $times $clock, $hoursBack h back: $rows", rows.isNotEmpty() && rows.all { (doseAt, ending) -> doseAt.isAfter(now) && ending == switched.dayBoundaryAt(doseAt) })
            }
        }
    }

    /** 00:30 every day: taken or not, no night is skipped or doubled, and the next reminder is tonight's. */
    @Test
    fun aDoseEveryNightComesAtItsTimeThroughTheSwitch() {
        for (before in MedicationDayBoundary.entries) {
            val now = monday.plusDays(9).atTime(12, 0)
            val plan = plan(before, listOf("00:30")).switchedAt(now)
            assertEquals(
                List(14) { day -> monday.plusDays(4L + day).atTime(0, 30) },
                plan.timeline.dosesBetween(monday.plusDays(4).atStartOfDay(), monday.plusDays(18).atStartOfDay()).map { it.scheduledFor }.toList(),
            )
            val lastNights = record(plan.uuid, plan.schedule.timeSlots.single().uuid, now.toLocalDate().atTime(0, 30))
            val alert = plan.nextReminderAlert(testInstant(now), listOf(lastNights), ReminderRepeats(count = 0), null, zone)
            assertEquals(now.toLocalDate().plusDays(1).atTime(0, 30), alert?.doseAt)
            // Its window is the one it has in any week, on both sides of the switch.
            for (day in listOf(0L, 1L)) {
                val doseAt = now.toLocalDate().plusDays(day).atTime(0, 30)
                assertEquals(doseAt.minusDays(1) to doseAt.plusDays(1), plan.timeline.previousDoseAt(doseAt, zone) to plan.timeline.nextDoseAt(doseAt))
            }
        }
    }

    /** A copy starts where the user says, and so does a switched plan: with the next dose at its time, so are all. */
    @Test
    fun aRhythmOfSmallHoursGoesOnAtTheSameTimes() {
        for (before in MedicationDayBoundary.entries) for (interval in 2..5) for (day in 9L..14L) {
            val now = monday.plusDays(day).atTime(12, 0)
            val plan = plan(before, listOf("00:30", "03:00"), interval = interval)
            fun MedicationGroup.times() = timeline.dosesBetween(monday.atStartOfDay(), monday.plusDays(40).atStartOfDay()).map { it.scheduledFor }.toList()
            val switched = plan.switchedAt(now, keepsTime = true)
            assertEquals("$before $interval $day", plan.times(), switched.times())
            assertEquals(plan.schedule.startDate to plan.schedule.pickedStartAt, switched.firstSchedule.startDate to switched.firstSchedule.pickedStartAt)
            // And back, it is the plan it was.
            val back = switched.switchedAt(now.plusHours(2), keepsTime = true)
            assertEquals(plan.schedule, back.schedule)
            assertEquals(plan.times(), back.times())
        }
    }

    /** Every 2 days from Monday, chosen after the switch: counted from the plan's own start, whichever came first. */
    @Test
    fun aRhythmChosenAfterTheSwitchCountsFromThePlansStart() {
        val now = monday.plusDays(9).atTime(12, 0)
        fun MedicationGroup.everyTwoDays(at: LocalDateTime) = changedBy(
            MedicationGroupScheduleInput(
                MedicationGroupScheduleType.DAILY, 2, monday, emptySet(), schedule.times,
                schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeInput(slot.uuid, slot.time) }, dayBoundary = schedule.dayBoundary,
            ),
            listOf(MedicationGroupMedicationInput(tablet.uuid, tablet.medicineUuid, tablet.applicationType, tablet.doseInstruction, tablet.count)), emptyList(), at,
        )
        fun MedicationGroup.next() = timeline.dosesFrom(now.plusDays(1)).take(4).map { it.scheduledFor }.toList()
        for (before in MedicationDayBoundary.entries) for (times in listOf(listOf("00:30"), listOf("22:00"), listOf("00:30", "22:00"))) {
            val plan = plan(before, times)
            val rhythmFirst = plan.everyTwoDays(now).switchedAt(now.plusHours(1)).next()
            assertEquals("$before $times", rhythmFirst, plan.switchedAt(now).everyTwoDays(now.plusHours(1)).next())
            // Also through a day on which it was switched and back.
            assertEquals("$before $times", plan.everyTwoDays(now).next(), plan.switchedAt(now.minusDays(2)).switchedAt(now.minusDays(1)).everyTwoDays(now).next())
        }
    }

    /** With an evening dose too, the evenings keep their days and the small hours are of those nights. */
    @Test
    fun aRhythmWithAnEveningKeepsItsDays() {
        val now = monday.plusDays(8).atTime(12, 0)
        val plan = plan(Midnight, listOf("00:30", "22:00"), interval = 2).switchedAt(now)
        assertEquals(monday, plan.schedule.since)
        assertEquals(
            listOf(8L to "22:00", 9L to "00:30", 10L to "22:00", 11L to "00:30"),
            plan.timeline.dosesFrom(now).take(4).map { it.scheduledFor.let { at -> at.toLocalDate().toEpochDay() - monday.toEpochDay() to at.toLocalTime().toString() } }.toList(),
        )
    }

    /** Every 2 weeks on Monday at 00:30: at the time it has, or on the Monday, a night later. */
    @Test
    fun aWeeklyPlanGoesOnFromTheNextDoseTheUserSaid() {
        val now = monday.plusDays(1).atTime(12, 0)
        fun times(plan: MedicationGroup) = plan.timeline.dosesFrom(now).take(3).map { it.scheduledFor }.toList()
        val plan = plan(Midnight, listOf("00:30"), setOf(DayOfWeek.MONDAY), interval = 2)
        val fortnights = listOf(14L, 28L, 42L).map { monday.plusDays(it).atTime(0, 30) }
        assertEquals(fortnights, times(plan))
        assertEquals(fortnights, times(plan.switchedAt(now, keepsTime = true)))
        assertEquals(fortnights.map { it.plusDays(1) }, times(plan.switchedAt(now)))
        // And the other way.
        val nights = plan(FourAm, listOf("00:30"), setOf(DayOfWeek.MONDAY), interval = 2)
        assertEquals(times(nights), times(nights.switchedAt(now, keepsTime = true)))
    }

    /** Turned on by mistake and off again before a dose: one change, which changes nothing. */
    @Test
    fun turnedOnAndOffAgainThePlanIsAsItWas() {
        val now = monday.plusDays(9).atTime(12, 0)
        val plan = plan(Midnight, listOf("00:30", "22:00"))
        val back = plan.switchedAt(now).switchedAt(now.plusMinutes(5))
        assertEquals(1, back.earlierRevisions.size)
        fun MedicationGroup.doses() = timeline.dosesBetween(monday.atStartOfDay(), now.plusDays(9)).toList()
        assertEquals(plan.doses(), back.doses())
        // Once 22:00 has come, the change stays.
        assertEquals(2, plan.switchedAt(now).switchedAt(now.withHour(23)).earlierRevisions.size)
    }

    /** Tonight's dose moved to this morning is overdue today. Past midnight that day is over, also if night owl, then turned on, would go on with it. */
    @Test
    fun turnedOnPastMidnightItTakesNoDoseFromTheDayThatEnded() {
        val afternoon = monday.plusDays(9).atTime(16, 0)
        val plan = plan(Midnight, listOf("20:00"))
        val moved = plan.copy(
            schedule = plan.schedule.copy(times = listOf(LocalTime.of(3, 0)), timeSlots = plan.schedule.timeSlots.map { it.copy(time = LocalTime.of(3, 0)) }),
            earlierRevisions = listOf(PlanRevision(plan.schedule, plan.medications, until = afternoon)),
        )
        fun today(plan: MedicationGroup) = plan.timeline.dosesBetween(afternoon.toLocalDate().atStartOfDay(), afternoon).map { it.scheduledFor.toLocalTime() }.toList()
        assertEquals(listOf(LocalTime.of(3, 0)), today(moved))
        assertEquals(listOf(LocalTime.of(3, 0)), today(moved.switchedAt(afternoon.toLocalDate().plusDays(1).atTime(0, 30))))
        // The same day, it corrects the move, and none was due this morning.
        assertEquals(emptyList<LocalTime>(), today(moved.switchedAt(afternoon.plusHours(2))))
    }

    /** A day before the switch ends as it did then, for an archive through it. */
    @Test
    fun aDayEndsAsItDidThen() {
        fun end(before: MedicationDayBoundary, switchedAt: String, day: Long) =
            plan(before, listOf("00:30")).switchedAt(monday.plusDays(9).atTime(LocalTime.parse(switchedAt))).timeline.endOf(monday.plusDays(day))
        for (before in MedicationDayBoundary.entries) {
            assertEquals(medicationDayStart(monday.plusDays(7), before), end(before, "12:00", 6))
            assertEquals(medicationDayStart(monday.plusDays(9), before), end(before, "12:00", 8))
            assertEquals(medicationDayStart(monday.plusDays(10), before.other), end(before, "12:00", 9))
        }
        // Switched in the small hours: never before a dose of that day.
        assertEquals(monday.plusDays(9).atTime(4, 0), end(Midnight, "00:10", 8))
        assertEquals(monday.plusDays(9).atTime(2, 0), end(FourAm, "02:00", 8))
        for (before in MedicationDayBoundary.entries) for (clock in listOf("00:10", "01:00", "04:00", "12:00", "22:00")) {
            val plan = plan(before, listOf("00:30", "22:00")).switchedAt(monday.plusDays(9).atTime(LocalTime.parse(clock)))
            plan.timeline.dosesBetween(monday.atStartOfDay(), monday.plusDays(14).atStartOfDay()).forEach { dose ->
                assertTrue("$before $clock $dose", dose.scheduledFor.isBefore(plan.timeline.endOf(dose.medicationDay)))
            }
        }
    }

    private val MedicationDayBoundary.other get() = if (this == FourAm) Midnight else FourAm

    private fun plan(
        boundary: MedicationDayBoundary,
        times: List<String>,
        weekdays: Set<DayOfWeek> = emptySet(),
        interval: Int = 1,
    ) = MedicationGroup(
        uuid = UUID(1, 1), name = "Plan", medications = listOf(tablet), notificationsEnabled = true,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        schedule = MedicationGroupSchedule(
            type = if (weekdays.isEmpty()) MedicationGroupScheduleType.DAILY else MedicationGroupScheduleType.WEEKLY,
            interval = interval, since = monday, weeklyDaysOfWeek = weekdays, times = times.map(LocalTime::parse), dayBoundary = boundary,
            timeSlots = times.mapIndexed { index, time ->
                MedicationGroupScheduleTime(UUID(3, index.toLong()), LocalTime.parse(time), medicationDayStart(monday, boundary))
            },
        ),
    )

    /**
     * As the editor saves it with night owl turned the other way and nothing else. Where it asks when the
     * next dose is, the day stays, or with [keepsTime] the days move for the time to.
     */
    private fun MedicationGroup.switchedAt(now: LocalDateTime, keepsTime: Boolean = false): MedicationGroup {
        val days = if (!keepsTime) 0L else if (schedule.dayBoundary == FourAm) 1L else -1L
        return changedBy(
            schedule = MedicationGroupScheduleInput(
                type = schedule.type, interval = schedule.interval, since = firstSchedule.since,
                weeklyDaysOfWeek = schedule.weeklyDaysOfWeek.mapTo(mutableSetOf()) { it.plus(days) }, times = schedule.times,
                timeSlots = schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeInput(slot.uuid, slot.time) },
                dayBoundary = schedule.dayBoundary.other, countsFrom = schedule.since.plusDays(days),
            ),
            medications = listOf(
                MedicationGroupMedicationInput(tablet.uuid, tablet.medicineUuid, tablet.applicationType, tablet.doseInstruction, tablet.count),
            ),
            loggedDoseTimes = emptyList(),
            now = now,
        )
    }

    private fun record(plan: UUID, slot: UUID?, at: LocalDateTime) = testMedicationLogEntry(
        uuid = UUID(4, at.atZone(zone).toEpochSecond()), medicine = tablet.medicine, doseInstruction = tablet.doseInstruction, count = tablet.count,
        sourceGroupUuid = plan, scheduleTimeUuid = slot, scheduledFor = at, appliedAt = testInstant(at),
    )

    private companion object {
        val TIMES = listOf(
            listOf("00:30"), listOf("22:00"), listOf("03:59"), listOf("04:00"), listOf("00:30", "22:00"), listOf("08:00", "20:00"), listOf("00:00", "12:00", "23:30"),
        )
    }
}
