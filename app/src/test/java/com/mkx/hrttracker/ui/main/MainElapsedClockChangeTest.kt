package com.mkx.hrttracker.ui.main

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/**
 * "Last dose N h ago" across a clock change. If the fix passes instants in place of local times,
 * change the calls to match; the expected minutes stay.
 */
class MainElapsedClockChangeTest {
    private val deviceZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(deviceZone)
    }

    private fun instant(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant()

    @Test
    fun theSkippedHour_isNotCounted() {
        // 20:00 EST to 09:00 EDT is 12 real hours.
        assertEquals(
            12 * 60L,
            mainCompactElapsedTotalMinutes(
                from = instant(LocalDateTime.of(2027, 3, 13, 20, 0)),
                to = instant(LocalDateTime.of(2027, 3, 14, 9, 0)),
            ),
        )
    }

    @Test
    fun theRepeatedHour_isCounted() {
        // 20:00 EDT to 09:00 EST is 14 real hours.
        assertEquals(
            14 * 60L,
            mainCompactElapsedTotalMinutes(
                from = instant(LocalDateTime.of(2027, 11, 6, 20, 0)),
                to = instant(LocalDateTime.of(2027, 11, 7, 9, 0)),
            ),
        )
    }
}
