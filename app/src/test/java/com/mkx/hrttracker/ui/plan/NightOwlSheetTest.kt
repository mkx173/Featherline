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

/** When the next dose is once night owl is turned on or off: when the form asks, its two answers, and the timeline they are drawn on. */
class NightOwlSheetTest {
    private val monday = LocalDate.of(2026, 11, 2)
    private val tablet = testMedicationGroupMedication(uuid = UUID(2, 1), medicine = testMedicine(), count = 1)

    /**
     * With the time kept, a plan whose doses are all before 04:00 has them when it had; with the day kept, none
     * of its days move. Not asked, no dose moves at all. What it suggests is the next dose as planned.
     */
    @Test
    fun theAnswersOverGeneratedPlans() {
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

                if (!flipped.isNextDoseUnclear(now)) {
                    unasked++
                    assertEquals(case, plan.next(), checkNotNull(flipped.planOnceSaved(now)).next())
                    assertEquals(case, form, flipped.withNightOwl(ending.endsAtFourAm))
                    continue
                }
                asked++
                val readings = flipped.nightOwlReadings(now)
                assertEquals(case, listOf(false, true), readings.map { it.keepsTime }.sorted())
                assertTrue(case, readings[0].dose < readings[1].dose)
                val keepsTime = readings.single(NightOwlReading::keepsTime)
                val keepsDay = readings.single { !it.keepsTime }
                // Each row is the first dose of its own, after the ones they share, and Preview lists it once answered.
                for (reading in readings) {
                    val preview = buildMedicationGroupEditorUpcomingOccurrences(flipped.withNextDose(reading.keepsTime), now)
                    val shared = reading.plan.next().indexOf(reading.dose)
                    assertEquals(case, reading.after, reading.plan.next().getOrNull(shared - 1))
                    assertEquals(case, readings[0].plan.next().take(shared), readings[1].plan.next().take(shared))
                    assertEquals(case, reading.plan.next().take(preview.size), preview)
                }
                if (times.all { LocalTime.parse(it) < LocalTime.of(4, 0) }) {
                    assertEquals(case, plan.next(), keepsTime.plan.next())
                    assertTrue(case, readings.single(NightOwlReading::isSuggested).let { it.isPlanned && it === keepsTime })
                }
                assertEquals(case, plan.schedule.since to plan.schedule.weeklyDaysOfWeek, keepsDay.plan.schedule.let { it.since to it.weeklyDaysOfWeek })
                // Either answer is the end of it, and turned back the form is as it was.
                for (answer in listOf(true, false)) {
                    val answered = flipped.withNextDose(answer)
                    assertFalse(case, answered.isNextDoseUnclear(now))
                    assertEquals(case, form, answered.withNightOwl(ending.endsAtFourAm))
                }

                val days = readings.timelineDays(now)
                for (reading in readings) {
                    val timeline = reading.timelineOf(days, now)
                    assertTrue(case, timeline.size in 3..5 && timeline.all { it.from < it.to })
                    assertTrue(case, timeline.zipWithNext().all { (one, next) -> one.to <= next.from })
                    assertEquals(case, 1, timeline.count { now >= it.from && now < it.to })
                    assertEquals(case, listOfNotNull(reading.after, reading.dose), timeline.flatMap { it.ahead }.filter { it == reading.after || it == reading.dose })
                    assertTrue(case, timeline.all { day -> day.passed.all { it < now } && day.ahead.all { it >= now } })
                }
                // Both are drawn on the same days, each as long, and never look the same.
                val (one, other) = readings.map { it.timelineOf(days, now) }
                assertEquals(case, one.map { it.from to it.to }, other.map { it.from to it.to })
                assertFalse(case, one == other)
            }
        }
        assertTrue("$asked asked, $unasked not", asked > 3_000 && unasked > 2_000)
    }

    /** Every 2 days at 00:30 and 22:00, neither answer keeps both: the one that keeps the evening comes first. */
    @Test
    fun withAnEveningDoseTooItSuggestsTheEveningAsPlanned() {
        val now = monday.plusDays(15).atTime(12, 0)
        val readings = form(plan(Midnight, listOf("00:30", "22:00"), emptySet(), 2)).withNightOwl(true).nightOwlReadings(now)
        assertEquals(listOf(now.withHour(22), now.plusDays(1).withHour(22)), readings.map { it.dose })
        assertEquals(listOf(false, true), readings.map { it.isSuggested && it.isPlanned })
    }

    /** Today runs to 04:00 once night owl is on, and Wednesday 00:30 is in it. */
    @Test
    fun theDayUnderWayEndsAsItWillThen() {
        val now = monday.plusDays(15).atTime(12, 0)
        val readings = form(plan(Midnight, listOf("00:30"), emptySet(), 2)).withNightOwl(true).nightOwlReadings(now)
        val days = readings.timelineDays(now)
        assertEquals((14L..17L).map(monday::plusDays), days)
        val tonight = monday.plusDays(16)
        assertEquals(
            NightOwlDay(monday.plusDays(15), monday.plusDays(15).atStartOfDay(), tonight.atTime(4, 0), passed = emptyList(), ahead = listOf(tonight.atTime(0, 30))),
            readings.first().timelineOf(days, now)[1],
        )
        // Turned off it ends at midnight, and the same dose is tomorrow's.
        val off = form(plan(FourAm, listOf("00:30"), emptySet(), 2, since = monday.minusDays(1))).withNightOwl(false).nightOwlReadings(now)
        assertEquals(listOf(tonight.atTime(0, 30), tonight.plusDays(1).atTime(0, 30)), off.map { it.dose })
        assertEquals(tonight.atStartOfDay(), off.first().timelineOf(off.timelineDays(now), now).first().to)
    }

    /** Monday to Wednesday at 00:30, on Monday at noon: tonight and tomorrow night either way, so it asks for the one after. */
    @Test
    fun onDaysInARowItAsksForTheFirstDoseThatDiffers() {
        val now = monday.plusDays(14).atTime(12, 0)
        val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)
        val readings = form(plan(Midnight, listOf("00:30"), weekdays, 1)).withNightOwl(true).nightOwlReadings(now)
        val thursday = monday.plusDays(17).atTime(0, 30)
        assertEquals(listOf(thursday, thursday.plusDays(4)), readings.map { it.dose })
        assertEquals(List(2) { thursday.minusDays(1) }, readings.map { it.after })
        assertEquals(listOf(false, true), readings.map { it.isSuggested && it.isPlanned })
        // Monday, today; Tuesday, the last they share; Wednesday; then Sunday and the day after.
        assertEquals(listOf(14L, 15, 16, 20, 21).map(monday::plusDays), readings.timelineDays(now))
    }

    /** The clocks go back at 02:00 on Sunday Nov 1: on the second 01:15 the 01:30 dose has been, and the sheet is on next week's, as Preview. */
    @Test
    fun onTheSecondPassOfARepeatedHourItGoesByTheInstant() {
        val zone = ZoneId.of("America/New_York")
        val sunday = LocalDate.of(2026, 11, 1)
        val now = sunday.atTime(1, 15)
        val form = form(plan(Midnight, listOf("01:30"), setOf(DayOfWeek.SUNDAY), 1, since = sunday.minusDays(14))).withNightOwl(true)
        fun doses(clockNow: String) = form.nightOwlReadings(now, zone, Instant.parse(clockNow)).onEach { reading ->
            val preview = buildMedicationGroupEditorUpcomingOccurrences(form.withNextDose(reading.keepsTime), now, zone, Instant.parse(clockNow))
            assertEquals(reading.dose, preview.first())
        }.map { it.dose }
        assertEquals(listOf(sunday.atTime(1, 30), sunday.plusDays(1).atTime(1, 30)), doses("2026-11-01T05:15:00Z"))
        assertEquals(listOf(sunday.plusDays(1).atTime(1, 30), sunday.plusDays(7).atTime(1, 30)), doses("2026-11-01T06:15:00Z"))
        // And the timeline draws it as one that has been.
        val readings = form.nightOwlReadings(now, zone, Instant.parse("2026-11-01T06:15:00Z"))
        val drawn = readings.last().timelineOf(listOf(sunday.minusDays(1), sunday), now, zone, Instant.parse("2026-11-01T06:15:00Z"))
        assertTrue(drawn.none { sunday.atTime(1, 30) in it.ahead })
    }

    /** Turned back, only the weekdays the answer moved go back. */
    @Test
    fun turnedBackTheWeekdaysTheUserPickedStay() {
        val now = monday.plusDays(15).atTime(12, 0)
        val thursday = setOf(DayOfWeek.THURSDAY)
        // Answered on Daily, which has none to move, then Weekly on Thursday.
        val daily = form(plan(Midnight, listOf("00:30"), emptySet(), 2)).withNightOwl(true).withNextDose(keepsTime = true)
        val weekly = editorStateWithUpdatedScheduleType(daily, MedicationGroupScheduleType.WEEKLY).copy(weeklyDaysOfWeek = thursday, hasUserCustomizedWeeklyDays = true)
        assertEquals(thursday, weekly.withNightOwl(false).weeklyDaysOfWeek)
        // Monday moved to Sunday, and Thursday picked beside it.
        val moved = form(plan(Midnight, listOf("00:30"), setOf(DayOfWeek.MONDAY), 1)).withNightOwl(true).withNextDose(keepsTime = true)
        assertEquals(setOf(DayOfWeek.SUNDAY), moved.weeklyDaysOfWeek)
        val picked = moved.copy(weeklyDaysOfWeek = moved.weeklyDaysOfWeek + thursday)
        assertEquals(thursday + DayOfWeek.MONDAY, picked.withNightOwl(false).weeklyDaysOfWeek)
        // Reset to the start after the answer, nothing it moved is left.
        val reset = editorStateWithResetWeeklyDaysOfWeek(moved)
        assertEquals(setOf(DayOfWeek.MONDAY), reset.withNightOwl(false).scheduleWeekdays(now))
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
