package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The wall time a save hides the past up to, and a "Now" start means, around a fall-back hour. */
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
}
