package com.mkx.hrttracker.ui.history

import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.util.MedicationDayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

/** History lists its days newest first, also when a day's last record is older than the day before's. */
class HistoryDayOrderTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 28)
    private val yesterday = today.minusDays(1)
    private val medicine = testMedicine()

    /** Two plans: a midnight one at 00:00 and a night-owl one at 01:00, both logged on time tonight. */
    @Test
    fun nightOwlDoseLoggedAfterTodaysFirstRecord_keepsTodayAboveYesterday() {
        val midnightPlan = plan(LocalTime.of(0, 0), MedicationDayBoundary.Midnight)
        val nightOwlPlan = plan(LocalTime.of(1, 0), MedicationDayBoundary.FourAm)

        assertEquals(
            listOf(today, yesterday),
            historyDays(
                plans = listOf(midnightPlan, nightOwlPlan),
                entries = listOf(
                    record(midnightPlan, scheduledFor = today.atTime(0, 0), appliedAt = today.atTime(0, 0)),
                    record(nightOwlPlan, scheduledFor = today.atTime(1, 0), appliedAt = today.atTime(1, 0)),
                ),
            ),
        )
    }

    /** A night-owl 02:00 dose is logged from Home's Last night after this morning's 08:00. */
    @Test
    fun lastNightsDoseLoggedLate_keepsTodayAboveYesterday() {
        val nightOwlPlan = plan(LocalTime.of(2, 0), MedicationDayBoundary.FourAm)
        val morningPlan = plan(LocalTime.of(8, 0), MedicationDayBoundary.Midnight)

        assertEquals(
            listOf(today, yesterday),
            historyDays(
                plans = listOf(nightOwlPlan, morningPlan),
                entries = listOf(
                    record(morningPlan, scheduledFor = today.atTime(8, 0), appliedAt = today.atTime(8, 0)),
                    record(nightOwlPlan, scheduledFor = today.atTime(2, 0), appliedAt = today.atTime(8, 5)),
                ),
            ),
        )
    }

    /** The day headers in list order, built as HistoryScreen builds them. */
    private fun historyDays(plans: List<MedicationGroup>, entries: List<MedicationLogEntry>): List<LocalDate> {
        val groupsByUuid = plans.associateBy(MedicationGroup::uuid)
        val visible = buildHistoryVisibleEntries(
            entries = entries,
            displayedMonth = YearMonth.from(today),
            selectedDate = null,
            zoneId = zone,
            groupsByUuid = groupsByUuid,
        )
        return groupHistoryEntriesByDate(visible, zone, groupsByUuid).keys.toList()
    }

    private fun plan(time: LocalTime, dayBoundary: MedicationDayBoundary) = MedicationGroup(
        uuid = UUID.randomUUID(),
        name = "Plan $time",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = today.minusDays(10),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(time),
            dayBoundary = dayBoundary,
        ),
        medications = listOf(testMedicationGroupMedication(medicine = medicine)),
    )

    private fun record(plan: MedicationGroup, scheduledFor: LocalDateTime, appliedAt: LocalDateTime) =
        testMedicationLogEntry(
            medicine = medicine,
            sourceGroupUuid = plan.uuid,
            appliedAt = appliedAt.atZone(zone).toInstant(),
            appliedAtTimeZoneId = zone.id,
            scheduledFor = scheduledFor,
            scheduleTimeUuid = plan.schedule.timeSlots.single().uuid,
        )
}
