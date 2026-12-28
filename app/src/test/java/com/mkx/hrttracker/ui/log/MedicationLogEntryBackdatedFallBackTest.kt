package com.mkx.hrttracker.ui.log

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.ui.medication.sourceGroupScheduleOffset
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone
import java.util.UUID

/**
 * A plan dose in the repeated fall-back hour, logged the next day from its slot with the date and
 * time set to the slot's own. The sheet opened on standard time, so its offset puts the draft on
 * the second pass, an hour after the slot, which resolves to the first.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MedicationLogEntryBackdatedFallBackTest {
    private val medicationLogRepository: MedicationLogRepository = mockk {
        every { getCachedEntries() } returns null
    }
    private val medicationGroupRepository: MedicationGroupRepository = mockk()
    private val medicineStockRepository: MedicineStockRepository = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk()
    private val dispatcher = StandardTestDispatcher()
    private val medicine = testMedicine(
        uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000001"),
        key = MedicationKey.ESTRADIOL,
    )
    private val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
    private val savedAppliedAt = slot<Instant>()
    private lateinit var deviceZone: TimeZone

    @Before
    fun setUp() {
        deviceZone = TimeZone.getDefault()
        Dispatchers.setMain(dispatcher)
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        every { medicineStockRepository.getCachedProjections() } returns null
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns emptyList()
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = capture(savedAppliedAt),
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
            )
        } returns Unit
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(deviceZone)
        Dispatchers.resetMain()
    }

    // 01:00-02:00 on 2026-11-01 happens twice in New York; the slot is the first 01:30, 05:30Z.
    @Test
    fun newYork_aDoseLoggedTheNextDayAtItsOwnTime_isOnTime() = runTest(dispatcher) {
        assertLoggedAtItsOwnTimeIsOnTime(
            zone = ZoneId.of("America/New_York"),
            slot = LocalDateTime.of(2026, 11, 1, 1, 30),
            openedAt = Instant.parse("2026-11-02T13:00:00Z"),
        )
    }

    // Cairo's clocks go back at midnight, so 23:00-24:00 on 2026-10-29 happens twice.
    @Test
    fun cairo_aBedtimeDoseLoggedTheNextMorningAtItsOwnTime_isOnTime() = runTest(dispatcher) {
        assertLoggedAtItsOwnTimeIsOnTime(
            zone = ZoneId.of("Africa/Cairo"),
            slot = LocalDateTime.of(2026, 10, 29, 23, 0),
            openedAt = Instant.parse("2026-10-30T06:00:00Z"),
        )
    }

    private fun TestScope.assertLoggedAtItsOwnTimeIsOnTime(
        zone: ZoneId,
        slot: LocalDateTime,
        openedAt: Instant,
    ) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        every { medicationGroupRepository.getCachedGroup(groupId) } returns plan(slot)
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(openedAt, ZoneOffset.UTC),
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = slot,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            medicationCount = 1,
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(slot.toLocalDate())
        viewModel.updateAppliedTime(slot.toLocalTime())

        val state = viewModel.uiState.value
        viewModel.saveEntry()
        advanceUntilIdle()

        // Saved on the first pass, matching the slot rather than an hour later on the second pass.
        assertEquals(slot.atZone(zone).toInstant(), savedAppliedAt.captured)
        // The sheet's schedule-offset label over the same draft reads on time (no "1 h later").
        assertNull(
            sourceGroupScheduleOffset(
                slot,
                LocalDateTime.of(state.appliedDate, state.appliedTime),
                state.appliedZoneId,
                state.appliedOffset,
            ),
        )
    }

    private fun plan(slot: LocalDateTime) = MedicationGroup(
        uuid = groupId,
        name = "Nightly",
        colorKey = MedicationGroupColorKey.INDIGO,
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 10, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(slot.toLocalTime()),
        ),
        medications = emptyList(),
        createdAt = Instant.parse("2026-10-01T12:00:00Z"),
        updatedAt = Instant.parse("2026-10-01T12:00:00Z"),
    )
}
