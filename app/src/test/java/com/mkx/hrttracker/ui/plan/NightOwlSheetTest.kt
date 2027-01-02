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
                assertTrue(case, readings[0].nextDose <= readings[1].nextDose)
                val keepsTime = readings.single(NightOwlReading::keepsTime)
                val keepsDay = readings.single { !it.keepsTime }
                assertFalse(case, keepsTime.plan.next() == keepsDay.plan.next())
                if (times.all { LocalTime.parse(it) < LocalTime.of(4, 0) }) {
                    assertEquals(case, plan.next(), keepsTime.plan.next())
                    assertTrue(case, readings.single(NightOwlReading::isSuggested).let { it.isPlanned && it.nextDose == plan.next().first() })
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
                    val timeline = reading.timelineOf(days)
                    assertTrue(case, timeline.size in 3..5 && timeline.all { it.from < it.to })
                    assertTrue(case, timeline.zipWithNext().all { (one, next) -> one.to <= next.from })
                    assertEquals(case, 1, timeline.count { now >= it.from && now < it.to })
                    assertEquals(case, 1, timeline.count { reading.nextDose in it.doses })
                }
                // Both are drawn on the same days, each as long.
                assertEquals(case, readings[0].timelineOf(days).map { it.from to it.to }, readings[1].timelineOf(days).map { it.from to it.to })
            }
        }
        assertTrue("$asked asked, $unasked not", asked > 2_000 && unasked > 2_000)
    }

    /** Every 2 days at 00:30 and 22:00, neither answer keeps both: the one that keeps the evening comes first. */
    @Test
    fun withAnEveningDoseTooItSuggestsTheEveningAsPlanned() {
        val now = monday.plusDays(15).atTime(12, 0)
        val readings = form(plan(Midnight, listOf("00:30", "22:00"), emptySet(), 2)).withNightOwl(true).nightOwlReadings(now)
        assertEquals(listOf(now.withHour(22), now.plusDays(1).withHour(22)), readings.map { it.nextDose })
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
            NightOwlDay(monday.plusDays(15), monday.plusDays(15).atStartOfDay(), tonight.atTime(4, 0), listOf(tonight.atTime(0, 30))),
            readings.first().timelineOf(days)[1],
        )
        // Turned off it ends at midnight, and the same dose is tomorrow's.
        val off = form(plan(FourAm, listOf("00:30"), emptySet(), 2, since = monday.minusDays(1))).withNightOwl(false).nightOwlReadings(now)
        assertEquals(listOf(tonight.atTime(0, 30), tonight.plusDays(1).atTime(0, 30)), off.map { it.nextDose })
        assertEquals(tonight.atStartOfDay(), off.first().timelineOf(off.timelineDays(now)).first().to)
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
        val WEEKDAYS = listOf(emptySet(), setOf(DayOfWeek.MONDAY), setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY), DayOfWeek.entries.toSet())
    }
}
