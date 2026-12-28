package com.mkx.hrttracker.ui.main

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/**
 * The chart's x is real hours since the window start's instant, so the marker's date and time must
 * go through the zone's rules: across a clock change they are not the window start plus x hours.
 */
class MainE2ChartClockChangeTest {
    private val deviceZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(deviceZone)
    }

    /** The marker's reading at the x the chart draws [at] on, in a window from [windowStart]. */
    private fun readingAt(windowStart: LocalDateTime, at: LocalDateTime, windowHours: Int): LocalDateTime {
        val zone = ZoneId.systemDefault()
        val xHours = Duration.between(windowStart.atZone(zone), at.atZone(zone)).toMillis() / 3_600_000.0
        return mainE2ChartDisplayDateTimeForXHours(
            chartWindowStart = windowStart,
            xHours = xHours,
            chartWindowHours = windowHours,
        )
    }

    @Test
    fun afterTheClocksGoForward_theMarkerReadsTheDosesOwnTime() {
        // Seven-day chart on Tuesday 2027-03-16; the clocks changed on the 14th.
        val windowStart = LocalDateTime.of(2027, 3, 13, 0, 0)
        val dose = LocalDateTime.of(2027, 3, 16, 8, 0)

        assertEquals(dose, readingAt(windowStart, dose, windowHours = 168))
    }

    @Test
    fun afterTheClocksGoBack_theMarkerReadsTheRightDate() {
        // Seven-day chart on Tuesday 2027-11-09; the clocks changed on the 7th.
        val windowStart = LocalDateTime.of(2027, 11, 6, 0, 0)
        val dose = LocalDateTime.of(2027, 11, 8, 23, 30)

        assertEquals(dose, readingAt(windowStart, dose, windowHours = 168))
    }

    @Test
    fun theMinimapsDates_areTheMarkersOwn() {
        // Zoomed to Nov 8 00:00 - Nov 10 00:00 EST, 49 to 97 real hours into the window.
        val fall = LocalDateTime.of(2027, 11, 6, 0, 0)
        assertEquals(LocalDateTime.of(2027, 11, 8, 0, 0), mainE2ChartDisplayDateTimeForXHours(fall, 49.0, 168))
        assertEquals(LocalDate.of(2027, 11, 9), minimapEnd(fall, 49.0, 97.0))
        assertEquals(LocalDate.of(2027, 11, 12), minimapEnd(fall, 0.0, 168.0))

        // Over a spring-forward 168 hours end at 01:00 on the 20th. The whole window's last day is
        // still the 19th; zoomed to that hour, the label names the marker's day.
        val spring = LocalDateTime.of(2027, 3, 13, 0, 0)
        assertEquals(LocalDate.of(2027, 3, 19), minimapEnd(spring, 0.0, 168.0))
        assertEquals(LocalDate.of(2027, 3, 20), minimapEnd(spring, 100.0, 167.5))
        assertEquals(LocalDateTime.of(2027, 3, 20, 0, 29), mainE2ChartDisplayEndDateTimeForXHours(spring, 167.5, 168))
    }

    private fun minimapEnd(windowStart: LocalDateTime, fromX: Double, toX: Double): LocalDate =
        mainE2ChartMinimapEndDate(windowStart, MainE2ChartVisibleXRange(fromX, toX), 168)

    @Test
    fun theThirtyDayChart_readsTheRightTimeTwoWeeksAfterTheChange() {
        val windowStart = LocalDateTime.of(2027, 3, 12, 0, 0)
        val dose = LocalDateTime.of(2027, 3, 28, 8, 0)

        assertEquals(dose, readingAt(windowStart, dose, windowHours = 720))
    }
}
