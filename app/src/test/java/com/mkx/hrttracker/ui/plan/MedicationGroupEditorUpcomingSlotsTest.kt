package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.util.MedicationDayBoundary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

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
}
