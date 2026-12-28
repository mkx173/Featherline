package com.mkx.hrttracker.ui.main

import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.util.MedicationDayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

/** A dated Tomorrow header lists every plan's doses on that date, also between 00:00 and 04:00. */
class UpcomingTomorrowMixedEndingsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 29)
    private val tomorrow = today.plusDays(1)

    @Test
    fun datedTomorrowBeforeFour_keepsTheNightOwlDoseOnThatDate() {
        val morning = plan(LocalTime.of(8, 0), interval = 1, MedicationDayBoundary.Midnight)
        // Doses on Dec 28 and Dec 30; at 00:30 on Dec 29 its own tomorrow, Dec 29, has none.
        val nightOwl = plan(LocalTime.of(22, 0), interval = 2, MedicationDayBoundary.FourAm)

        val upcoming = buildMainUpcomingSection(
            groups = listOf(morning, nightOwl),
            entries = emptyList(),
            now = today.atTime(0, 30),
            zoneId = zone,
        )

        assertEquals(MainUpcomingSectionTitle.TOMORROW, upcoming.title)
        assertEquals(tomorrow, upcoming.anchorDate)
        assertEquals(
            listOf(tomorrow.atTime(8, 0), tomorrow.atTime(22, 0)),
            upcoming.rows.map { row -> row.scheduledAt },
        )
    }

    private fun plan(time: LocalTime, interval: Int, dayBoundary: MedicationDayBoundary) = MedicationGroup(
        uuid = UUID.randomUUID(),
        name = "Plan $time",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = interval,
            since = LocalDate.of(2026, 12, 28),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(time),
            dayBoundary = dayBoundary,
        ),
        medications = listOf(testMedicationGroupMedication()),
    )
}
