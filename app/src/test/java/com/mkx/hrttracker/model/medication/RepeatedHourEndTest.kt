package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The wall time a save hides the past up to, a "Now" start means and an archive ends a plan at, around a clock change. */
class RepeatedHourEndTest {
    private val newYork = ZoneId.of("America/New_York")
    // Nov 7, 2027: 02:00 EDT goes back to 01:00 EST.
    private val tenPastOne = LocalDateTime.of(2027, 11, 7, 1, 10)
    private val firstPass = tenPastOne.toInstant(ZoneOffset.ofHours(-4))
    private val secondPass = tenPastOne.toInstant(ZoneOffset.ofHours(-5))

    @Test
    fun onTheSecondPass_itIsTheHoursEnd_soAFirstPassDoseIsBehindIt() {
        val from = tenPastOne.orRepeatedHourEnd(secondPass, newYork)
        assertEquals(LocalDateTime.of(2027, 11, 7, 2, 0), from)
        // A slot at 01:30 means the first pass, 40 minutes ago.
        assertEquals(true, LocalDateTime.of(2027, 11, 7, 1, 30).isBefore(from))
    }

    @Test
    fun onTheFirstPass_andOutsideTheHour_itIsTheWallTime() {
        assertEquals(tenPastOne, tenPastOne.orRepeatedHourEnd(firstPass, newYork))
        val noon = LocalDateTime.of(2027, 11, 7, 12, 0)
        assertEquals(noon, noon.orRepeatedHourEnd(noon.atZone(newYork).toInstant(), newYork))
        // In the hour the clocks skip in spring, too.
        val skipped = LocalDateTime.of(2027, 3, 14, 2, 30)
        assertEquals(skipped, skipped.orRepeatedHourEnd(skipped.atZone(newYork).toInstant(), newYork))
    }

    /** Mar 14, 2027 goes from 02:00 EST to 03:00 EDT, so a dose in between is due an hour later. */
    @Test
    fun afterASkippedHour_anArchiveEndsThePlanAtItsFirstDoseStillToCome() {
        fun cutoff(now: String, vararg doses: String): String {
            val at = LocalDate.of(2027, 3, 14).atTime(LocalTime.parse(now))
            val schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2027, 3, 1),
                weeklyDaysOfWeek = emptySet(),
                times = doses.map(LocalTime::parse),
            )
            return schedule.draftTimeline().cutoffAt(at, at.atZone(newYork).toInstant(), newYork).toLocalTime().toString()
        }
        assertEquals("02:30", cutoff("03:05", "02:30"))
        // Due this very minute is still to come, as on any day.
        assertEquals("02:30", cutoff("03:30", "02:30"))
        assertEquals("03:31", cutoff("03:31", "02:30"))
        // Of several, the first one still to come.
        assertEquals("02:30", cutoff("03:05", "02:00", "02:30", "02:50", "08:00"))
        // A dose at 03:00 has come, and silenced the 02:30 one; one at 03:20 is to come as well.
        assertEquals("03:05", cutoff("03:05", "02:30", "03:00"))
        assertEquals("02:30", cutoff("03:05", "02:30", "03:20"))
        assertEquals("01:30", cutoff("01:30", "02:30"))
        assertEquals("12:00", cutoff("12:00", "02:30", "08:00"))
    }

    @Test
    fun onARepeatedHour_anArchiveEndsThePlanAtItsEnd() {
        val timeline = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2027, 11, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(1, 30)),
        ).draftTimeline()
        assertEquals(tenPastOne, timeline.cutoffAt(tenPastOne, firstPass, newYork))
        assertEquals(LocalDateTime.of(2027, 11, 7, 2, 0), timeline.cutoffAt(tenPastOne, secondPass, newYork))
    }
}
