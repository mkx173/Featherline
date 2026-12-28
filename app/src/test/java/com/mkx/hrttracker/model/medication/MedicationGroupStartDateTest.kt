package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

/** The start date the plan's card and the editor show. */
class MedicationGroupStartDateTest {
    private fun schedule(since: LocalDate, startAt: LocalDateTime, boundary: MedicationDayBoundary) =
        MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = since,
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(22, 0)),
            dayBoundary = boundary,
            timeSlots = listOf(
                MedicationGroupScheduleTime(uuid = UUID.randomUUID(), time = LocalTime.of(22, 0), effectiveFrom = startAt),
            ),
        )

    @Test
    fun aNightOwlPlanStartedInTheSmallHours_startsOnTheCalendarDate() {
        // Started 01:00 on Dec 29: its first medication day is Dec 28.
        val schedule = schedule(
            since = LocalDate.of(2026, 12, 28),
            startAt = LocalDateTime.of(2026, 12, 29, 1, 0),
            boundary = MedicationDayBoundary.FourAm,
        )
        assertEquals(LocalDate.of(2026, 12, 29), schedule.startDate)
    }

    @Test
    fun aWholeDayStart_andAPlanThatHidItsPast_startOnTheirFirstDay() {
        val firstDay = LocalDate.of(2026, 12, 28)
        assertEquals(firstDay, schedule(firstDay, firstDay.atTime(4, 0), MedicationDayBoundary.FourAm).startDate)
        assertEquals(firstDay, schedule(firstDay, firstDay.plusDays(9).atTime(12, 0), MedicationDayBoundary.Midnight).startDate)
    }
}
