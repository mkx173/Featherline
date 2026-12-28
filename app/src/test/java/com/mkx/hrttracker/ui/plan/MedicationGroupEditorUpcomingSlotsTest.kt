package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.util.MedicationDayBoundary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class MedicationGroupEditorUpcomingSlotsTest {
    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_dailyUsesTimeCountPlusOne() {
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.DAILY,
            sinceDate = LocalDate.of(2026, 4, 1),
            dailyIntervalDays = "1",
            dailyTimes = listOf(
                MedicationGroupScheduleTimeUiState(time = LocalTime.of(8, 0)),
                MedicationGroupScheduleTimeUiState(time = LocalTime.of(20, 0))
            ),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )

        val occurrences = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = LocalDateTime.of(2026, 4, 18, 12, 0)
        )

        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 18, 20, 0),
                LocalDateTime.of(2026, 4, 19, 8, 0),
                LocalDateTime.of(2026, 4, 19, 20, 0)
            ),
            occurrences
        )
    }

    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_usesUpdatedReferenceTime() {
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.DAILY,
            sinceDate = LocalDate.of(2026, 4, 1),
            dailyIntervalDays = "1",
            dailyTimes = listOf(MedicationGroupScheduleTimeUiState(time = LocalTime.of(9, 0))),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )

        val beforeScheduledTime = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = LocalDateTime.of(2026, 4, 18, 8, 59)
        )
        val atScheduledTime = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = LocalDateTime.of(2026, 4, 18, 9, 0)
        )
        val afterScheduledTime = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = LocalDateTime.of(2026, 4, 18, 9, 1)
        )

        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 18, 9, 0),
                LocalDateTime.of(2026, 4, 19, 9, 0)
            ),
            beforeScheduledTime
        )
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 18, 9, 0),
                LocalDateTime.of(2026, 4, 19, 9, 0)
            ),
            atScheduledTime
        )
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 19, 9, 0),
                LocalDateTime.of(2026, 4, 20, 9, 0)
            ),
            afterScheduledTime
        )
    }

    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_weeklyUsesSelectedWeekdayCountPlusOne() {
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.WEEKLY,
            sinceDate = LocalDate.of(2026, 4, 1),
            weeklyIntervalWeeks = "1",
            weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
            hasUserCustomizedWeeklyDays = true,
            weeklyTime = LocalTime.of(9, 0),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )

        val occurrences = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = LocalDateTime.of(2026, 4, 18, 12, 0)
        )

        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 20, 9, 0),
                LocalDateTime.of(2026, 4, 23, 9, 0),
                LocalDateTime.of(2026, 4, 27, 9, 0)
            ),
            occurrences
        )
    }

    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_showsDosesMoreThan90DaysApart() {
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.DAILY,
            sinceDate = LocalDate.of(2026, 4, 1),
            dailyIntervalDays = "91",
            dailyTimes = listOf(MedicationGroupScheduleTimeUiState(time = LocalTime.of(9, 0))),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )

        val occurrences = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = LocalDateTime.of(2026, 4, 2, 9, 0),
        )

        assertEquals(
            listOf(
                LocalDateTime.of(2026, 7, 1, 9, 0),
                LocalDateTime.of(2026, 9, 30, 9, 0),
            ),
            occurrences,
        )
    }

    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_listsASkippedHourDoseUntilItsRealTime() {
        // New York, 2027-03-14: 02:30 doesn't exist, and comes at 03:30 EDT.
        val spring = LocalDate.of(2027, 3, 14)
        val newYork = ZoneId.of("America/New_York")
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.DAILY,
            sinceDate = spring,
            scheduleStart = ScheduleStart.WholeDay,
            dailyIntervalDays = "1",
            dailyTimes = listOf(MedicationGroupScheduleTimeUiState(time = LocalTime.of(2, 30))),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )
        fun firstAt(minute: Int) = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = spring.atTime(3, minute),
            zoneId = newYork,
        ).first()

        assertEquals(spring.atTime(2, 30), firstAt(10))
        assertEquals(spring.plusDays(1).atTime(2, 30), firstAt(31))
    }

    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_ordersDosesByRealTimeAroundSpringForward() {
        // New York, 2027-03-14 at 03:10: 02:20 and 02:50 come at 03:20 and 03:50 EDT.
        val spring = LocalDate.of(2027, 3, 14)
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.DAILY,
            sinceDate = spring,
            scheduleStart = ScheduleStart.WholeDay,
            dailyIntervalDays = "1",
            dailyTimes = listOf(
                MedicationGroupScheduleTimeUiState(time = LocalTime.of(2, 20)),
                MedicationGroupScheduleTimeUiState(time = LocalTime.of(2, 50)),
                MedicationGroupScheduleTimeUiState(time = LocalTime.of(3, 15)),
                MedicationGroupScheduleTimeUiState(time = LocalTime.of(3, 30)),
            ),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )

        val occurrences = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = spring.atTime(3, 10),
            zoneId = ZoneId.of("America/New_York"),
        )

        assertEquals(
            listOf(
                spring.atTime(3, 15),
                spring.atTime(2, 20),
                spring.atTime(3, 30),
                spring.atTime(2, 50),
                spring.plusDays(1).atTime(2, 20),
            ),
            occurrences,
        )
    }

    @Test
    fun buildMedicationGroupEditorUpcomingOccurrences_onFallBackSecondPass_skipsFirstPassDose() {
        // New York, 2027-11-07 at 01:10: 01:30 EDT is ahead on the first pass, past on the second.
        val fall = LocalDate.of(2027, 11, 7)
        val newYork = ZoneId.of("America/New_York")
        val uiState = MedicationGroupEditorUiState(
            scheduleType = MedicationGroupScheduleType.DAILY,
            sinceDate = fall,
            scheduleStart = ScheduleStart.WholeDay,
            dailyIntervalDays = "1",
            dailyTimes = listOf(MedicationGroupScheduleTimeUiState(time = LocalTime.of(1, 30))),
            medicationDayBoundary = MedicationDayBoundary.Midnight,
        )
        fun firstAt(clockNow: String) = buildMedicationGroupEditorUpcomingOccurrences(
            uiState = uiState,
            start = fall.atTime(1, 10),
            zoneId = newYork,
            clockNow = Instant.parse(clockNow),
        ).first()

        assertEquals(fall.atTime(1, 30), firstAt("2027-11-07T05:10:00Z"))
        assertEquals(fall.plusDays(1).atTime(1, 30), firstAt("2027-11-07T06:10:00Z"))
    }
}
