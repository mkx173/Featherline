package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleTime
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.MedicationDayBoundary.FourAm
import com.mkx.hrttracker.util.MedicationDayBoundary.Midnight
import com.mkx.hrttracker.util.medicationDayStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** Night owl turned on or off on a plan with a past: every dose at its time where all can keep it, and the sheet where not. */
class NightOwlSheetTest {
    private val monday = LocalDate.of(2026, 11, 2)
    private val tablet = testMedicationGroupMedication(uuid = UUID(2, 1), medicine = testMedicine(), count = 1)

    /** It asks only on every 2 or more days with doses on both sides of 04:00. On any other plan no dose moves. */
    @Test
    fun noDoseMovesUnlessItAsks() {
        var asked = 0
        var unasked = 0
        for (ending in MedicationDayBoundary.entries) for (times in TIMES) for (weekdays in WEEKDAYS) for (interval in 1..4) {
            if (weekdays.isNotEmpty() && times.size > 1) continue
            for (day in 15L..29L) for (clock in listOf("00:10", "03:00", "12:00", "23:00")) {
                val now = monday.plusDays(day).atTime(LocalTime.parse(clock))
                val plan = plan(ending, times, weekdays, interval)
                val case = "$ending $times $weekdays every $interval at $now"
                val form = form(plan)
                val flipped = form.withNightOwl(!ending.endsAtFourAm)
                fun MedicationGroup.next() = timeline.dosesFrom(now).take(8).map { it.scheduledFor }.toList()
                assertEquals(case, form, flipped.withNightOwl(ending.endsAtFourAm))

                val asks = weekdays.isEmpty() && interval > 1 && times == listOf("00:30", "22:00")
                assertEquals(case, asks, flipped.isNextDoseUnclear(now))
                if (!asks) {
                    unasked++
                    assertEquals(case, plan.next(), checkNotNull(flipped.planOnceSaved(now)).next())
                    continue
                }
                asked++
                val readings = flipped.nightOwlReadings(now)
                assertEquals(case, listOf(false, true), readings.map { it.keepsTime }.sorted())
                // Never the same next dose, nor both as planned.
                assertTrue(case, readings[0].nextDose < readings[1].nextDose)
                assertFalse(case, readings.any { it.plan.next() == plan.next() })
                assertEquals(case, 1, readings.count(NightOwlReading::isSuggested))
                for (reading in readings) {
                    val answered = flipped.withNextDose(reading.keepsTime)
                    assertFalse(case, answered.isNextDoseUnclear(now))
                    assertEquals(case, form, answered.withNightOwl(ending.endsAtFourAm))
                    // Preview lists what the row says.
                    assertEquals(case, reading.nextDose, buildMedicationGroupEditorUpcomingOccurrences(answered, now).first())
                }

                val days = readings.timelineDays(now)
                for (reading in readings) {
                    val timeline = reading.timelineOf(days, now)
                    assertTrue(case, timeline.size in 3..5 && timeline.all { it.from < it.to })
                    assertTrue(case, timeline.zipWithNext().all { (one, next) -> one.to <= next.from })
                    assertEquals(case, 1, timeline.count { now >= it.from && now < it.to })
                    assertEquals(case, 1, timeline.count { reading.nextDose in it.ahead })
                    assertTrue(case, timeline.all { day -> day.passed.all { it < now } && day.ahead.all { it >= now } })
                }
                // Both are drawn on the same days, each as long, and never look the same.
                val (one, other) = readings.map { it.timelineOf(days, now) }
                assertEquals(case, one.map { it.from to it.to }, other.map { it.from to it.to })
                assertFalse(case, one == other)
            }
        }
        assertTrue("$asked asked, $unasked not", asked > 300 && unasked > 5_000)
    }

    /** Every 2 days at 00:30 and 22:00, neither answer keeps both: the one that keeps the evening comes first. */
    @Test
    fun itSuggestsTheEveningAsPlanned() {
        val now = monday.plusDays(15).atTime(12, 0)
        val readings = form(plan(Midnight, listOf("00:30", "22:00"), emptySet(), 2)).withNightOwl(true).nightOwlReadings(now)
        assertEquals(listOf(now.withHour(22), now.plusDays(1).withHour(22)), readings.map { it.nextDose })
        assertEquals(listOf(false, true), readings.map { it.isSuggested && it.isPlanned })
    }

    /** Today runs to 04:00 once night owl is on, and Wednesday 00:30 is in it. Turned off it ends at midnight. */
    @Test
    fun theDayUnderWayEndsAsItWillThen() {
        val now = monday.plusDays(15).atTime(12, 0)
        val today = monday.plusDays(15)
        val on = form(plan(Midnight, listOf("00:30", "22:00"), emptySet(), 2)).withNightOwl(true).nightOwlReadings(now)
        val days = on.timelineDays(now)
        assertEquals((14L..17L).map(monday::plusDays), days)
        assertEquals(
            NightOwlDay(today, today.atStartOfDay(), today.plusDays(1).atTime(4, 0), passed = emptyList(), ahead = listOf(today.atTime(22, 0), today.plusDays(1).atTime(0, 30))),
            on.first().timelineOf(days, now)[1],
        )
        val off = form(plan(FourAm, listOf("00:30", "22:00"), emptySet(), 2)).withNightOwl(false).nightOwlReadings(now)
        assertEquals(today.plusDays(1).atStartOfDay(), off.first().timelineOf(off.timelineDays(now), now).single { it.day == today }.to)
    }

    /** The clocks go back at 02:00 on Sunday Nov 1: on the second 01:15 the 01:30 dose has been, for the sheet as for Preview. */
    @Test
    fun onTheSecondPassOfARepeatedHourItGoesByTheInstant() {
        val zone = ZoneId.of("America/New_York")
        val sunday = LocalDate.of(2026, 11, 1)
        val now = sunday.atTime(1, 15)
        val form = form(plan(Midnight, listOf("01:30", "22:00"), emptySet(), 2, since = sunday.minusDays(14))).withNightOwl(true)
        fun doses(clockNow: String) = form.nightOwlReadings(now, zone, Instant.parse(clockNow)).onEach { reading ->
            val preview = buildMedicationGroupEditorUpcomingOccurrences(form.withNextDose(reading.keepsTime), now, zone, Instant.parse(clockNow))
            assertEquals(reading.nextDose, preview.first())
        }.map { it.nextDose }
        // 01:15 is still Saturday's night to a night owl, who has Sunday's 01:30 then or not.
        assertTrue(sunday.atTime(1, 30) in doses("2026-11-01T05:15:00Z"))
        assertFalse(sunday.atTime(1, 30) in doses("2026-11-01T06:15:00Z"))
        // And the timeline draws it as one that has been.
        val second = Instant.parse("2026-11-01T06:15:00Z")
        val drawn = form.nightOwlReadings(now, zone, second).single(NightOwlReading::keepsTime).timelineOf(listOf(sunday.minusDays(1), sunday), now, zone, second)
        assertTrue(drawn.none { sunday.atTime(1, 30) in it.ahead })
    }

    /** Each schedule is settled as it first shows after the switch, and what the user picks from then on is theirs. */
    @Test
    fun dailyAndWeeklyAreSettledOnceEach() {
        val sunday = setOf(DayOfWeek.SUNDAY)
        val weekly = form(plan(Midnight, listOf("00:30"), sunday, 1))
        fun MedicationGroupEditorUiState.shows(type: MedicationGroupScheduleType) = editorStateWithUpdatedScheduleType(this, type).withNextDoseKept()
        // Turned on while it shows Daily, Sunday moves once Weekly is back, and only then.
        val onDaily = weekly.shows(MedicationGroupScheduleType.DAILY).withNightOwl(true)
        assertEquals(sunday, onDaily.weeklyDaysOfWeek)
        val back = onDaily.shows(MedicationGroupScheduleType.WEEKLY)
        assertEquals(setOf(DayOfWeek.SATURDAY), back.weeklyDaysOfWeek)
        val picked = back.copy(weeklyDaysOfWeek = back.weeklyDaysOfWeek + DayOfWeek.THURSDAY)
        assertEquals(picked, picked.shows(MedicationGroupScheduleType.DAILY).shows(MedicationGroupScheduleType.WEEKLY))
        // Turned back, Saturday goes back to Sunday and the Thursday picked stays.
        assertEquals(sunday + DayOfWeek.THURSDAY, picked.withNightOwl(false).weeklyDaysOfWeek)
        // Reset to the start since, there is nothing of it to go back.
        val reset = editorStateWithResetWeeklyDaysOfWeek(back)
        assertEquals(reset.scheduleWeekdays(LocalDateTime.MIN), reset.withNightOwl(false).scheduleWeekdays(LocalDateTime.MIN))
    }

    /** Every day at 00:30 and 22:00 all keep their times. Made every 2 days after the switch they can't, and it asks, once. */
    @Test
    fun anEditAfterTheSwitchCanMakeItAsk() {
        val now = monday.plusDays(15).atTime(12, 0)
        val form = form(plan(Midnight, listOf("00:30", "22:00"), emptySet(), 2))
        val flipped = form.copy(dailyIntervalDays = "1").withNightOwl(true)
        assertFalse(flipped.isNextDoseUnclear(now))
        val everyTwo = flipped.copy(dailyIntervalDays = "2")
        assertTrue(everyTwo.isNextDoseUnclear(now))
        assertEquals(form.withNightOwl(true).nightOwlReadings(now).map { it.nextDose }, everyTwo.nightOwlReadings(now).map { it.nextDose })
        // Answered, it holds through any other interval.
        val answered = everyTwo.withNextDose(keepsTime = true)
        assertFalse(answered.copy(dailyIntervalDays = "1").copy(dailyIntervalDays = "3").isNextDoseUnclear(now))
        // With 22:00 taken off there is nothing to ask: 00:30 keeps its time.
        val night = flipped.copy(dailyTimes = flipped.dailyTimes.take(1)).withNextDoseKept().copy(dailyIntervalDays = "2")
        assertFalse(night.isNextDoseUnclear(now))
        val asPlanned = form(plan(Midnight, listOf("00:30"), emptySet(), 2)).withNightOwl(true)
        assertEquals(buildMedicationGroupEditorUpcomingOccurrences(asPlanned, now), buildMedicationGroupEditorUpcomingOccurrences(night, now))
    }

    /** The clocks go forward at 02:00 on Mar 8: at 03:05 the 02:30 dose is still to come, at 03:30, and is the same either way. */
    @Test
    fun aDoseTheClocksSkippedIsNoAnswer() {
        val zone = ZoneId.of("America/New_York")
        val sunday = LocalDate.of(2026, 3, 8)
        val now = sunday.atTime(3, 5)
        for (since in listOf(sunday.minusDays(14), sunday.minusDays(13))) {
            val form = form(plan(Midnight, listOf("02:30", "22:00"), emptySet(), 2, since = since)).withNightOwl(true)
            val readings = form.nightOwlReadings(now, zone, now.atZone(zone).toInstant())
            assertEquals(2, readings.map { it.nextDose }.toSet().size)
            assertTrue(readings.none { it.nextDose < now })
            val (one, other) = readings.map { it.timelineOf(readings.timelineDays(now), now, zone) }
            assertFalse(one == other)
        }
    }

    /** Something changed, night owl turned on or off, and that changed back: as if it had never been changed. */
    @Test
    fun anythingChangedAndChangedBackAroundTheSwitchLeavesNoTrace() {
        var compared = 0
        fun MedicationGroupEditorUiState.times(vararg times: String) = copy(
            dailyTimes = times.mapIndexed { index, time -> MedicationGroupScheduleTimeUiState(localId = dailyTimes.getOrNull(index)?.localId ?: "new", time = LocalTime.parse(time)) },
            weeklyTime = LocalTime.parse(times.first()),
        ).withNextDoseKept()
        fun MedicationGroupEditorUiState.type(type: MedicationGroupScheduleType) = editorStateWithUpdatedScheduleType(this, type).withNextDoseKept()
        for (ending in MedicationDayBoundary.entries) for (times in TIMES) for (weekdays in WEEKDAYS) for (interval in 1..3) {
            if (weekdays.isNotEmpty() && times.size > 1) continue
            val now = monday.plusDays(15).atTime(12, 0)
            val form = form(plan(ending, times, weekdays, interval))
            val saved = times.toTypedArray()
            val other = if (form.scheduleType == MedicationGroupScheduleType.DAILY) MedicationGroupScheduleType.WEEKLY else MedicationGroupScheduleType.DAILY
            // All of what a save has but the slots' IDs: a time taken off and added again is a new one.
            fun MedicationGroupEditorUiState.saves() = toScheduleInput(now).copy(timeSlots = emptyList())
            val straight = form.withNightOwl(!ending.endsAtFourAm)
            val changes = mapOf<String, (MedicationGroupEditorUiState) -> MedicationGroupEditorUiState>(
                "04:30" to { it.times("04:30", *saved.drop(1).toTypedArray()) }, "02:00" to { it.times("02:00", *saved.drop(1).toTypedArray()) },
                "one time" to { it.times(saved.first()) }, "a time more" to { it.times(*saved, "01:15") }, "an evening more" to { it.times(*saved, "21:00") },
                "every day" to { it.copy(dailyIntervalDays = "1").withNextDoseKept() }, "every 5" to { it.copy(dailyIntervalDays = "5").withNextDoseKept() },
                "the other type" to { it.type(other) },
            )
            for ((name, change) in changes) {
                val back = change(form).withNightOwl(!ending.endsAtFourAm).type(form.scheduleType)
                    .copy(dailyIntervalDays = form.dailyIntervalDays).times(*saved)
                val case = "$ending $times $weekdays every $interval, $name"
                assertEquals(case, straight.isNextDoseUnclear(now), back.isNextDoseUnclear(now))
                assertEquals(case, straight.saves(), back.saves())
                // Turned back too there is nothing left of it.
                assertEquals(case, form.saves(), back.withNightOwl(ending.endsAtFourAm).saves())
                compared++
            }
        }
        assertTrue("$compared", compared > 300)
    }

    /** An answer stands, also when the schedule is changed and changed back after it. */
    @Test
    fun anAnswerIsAskedForOnce() {
        val now = monday.plusDays(15).atTime(12, 0)
        for (keepsTime in listOf(true, false)) {
            val answered = form(plan(Midnight, listOf("00:30", "22:00"), emptySet(), 2)).withNightOwl(true).withNextDose(keepsTime).copy(isNextDoseAnswered = true)
            val back = answered.copy(dailyIntervalDays = "3").withNextDoseKept().copy(dailyIntervalDays = "2").withNextDoseKept()
            assertEquals(answered, back)
            assertFalse(back.isNextDoseUnclear(now))
        }
    }

    /** A new time after the switch is of the day the form shows: 22:00 to 00:30 is that night. */
    @Test
    fun aTimeChangedAfterTheSwitchStaysOnItsDay() {
        val now = monday.plusDays(15).atTime(12, 0)
        val form = form(plan(Midnight, listOf("22:00"), emptySet(), 2)).withNightOwl(true)
        fun MedicationGroupEditorUiState.next() = buildMedicationGroupEditorUpcomingOccurrences(this, now).first()
        assertEquals(now.plusDays(1).withHour(22), form.next())
        val later = form.copy(dailyTimes = form.dailyTimes.map { it.copy(time = LocalTime.of(0, 30)) })
        assertFalse(later.isNextDoseUnclear(now))
        assertEquals(monday.plusDays(17).atTime(0, 30), later.next())
    }

    private fun plan(ending: MedicationDayBoundary, times: List<String>, weekdays: Set<DayOfWeek>, interval: Int, since: LocalDate = monday) = MedicationGroup(
        uuid = UUID(1, 1), name = "Plan", medications = listOf(tablet), createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        schedule = MedicationGroupSchedule(
            type = if (weekdays.isEmpty()) MedicationGroupScheduleType.DAILY else MedicationGroupScheduleType.WEEKLY,
            interval = interval, since = since, weeklyDaysOfWeek = weekdays, times = times.map(LocalTime::parse), dayBoundary = ending,
            timeSlots = times.mapIndexed { index, time -> MedicationGroupScheduleTime(UUID(3, index.toLong()), LocalTime.parse(time), medicationDayStart(since, ending)) },
        ),
    )

    /** The editor's form of [plan], which has a record. */
    private fun form(plan: MedicationGroup) = plan.schedule.let { schedule ->
        val weekly = schedule.type == MedicationGroupScheduleType.WEEKLY
        MedicationGroupEditorUiState(
            editingGroupId = plan.uuid.toString(), savedPlan = plan, relatedEntryCount = 1, areEntriesLoaded = true,
            scheduleType = schedule.type, originalScheduleType = schedule.type, sinceDate = schedule.since, medicationDayBoundary = schedule.dayBoundary,
            weeklyIntervalWeeks = if (weekly) "${schedule.interval}" else "1", dailyIntervalDays = if (weekly) "1" else "${schedule.interval}",
            weeklyDaysOfWeek = schedule.weeklyDaysOfWeek, hasUserCustomizedWeeklyDays = weekly,
            weeklyTime = schedule.times.first(), weeklyTimeLocalId = schedule.timeSlots.first().uuid.toString(),
            dailyTimes = schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeUiState(localId = slot.uuid.toString(), time = slot.time) },
            medications = plan.medications.map { it.toItemUiState() },
        )
    }

    private companion object {
        val TIMES = listOf(listOf("00:30"), listOf("22:00"), listOf("00:30", "03:00"), listOf("00:30", "22:00"))
        val WEEKDAYS = listOf(emptySet(), setOf(DayOfWeek.MONDAY), setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY), setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY),
            DayOfWeek.entries.toSet() - DayOfWeek.SUNDAY, DayOfWeek.entries.toSet())
    }
}
