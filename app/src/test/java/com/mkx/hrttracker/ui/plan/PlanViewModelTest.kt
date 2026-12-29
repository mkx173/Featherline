package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleTime
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.FirstDayOfWeekOption
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.FakeAppTimeSource
import com.mkx.hrttracker.util.MedicationDayBoundary
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {
    private val medicationGroupRepository: MedicationGroupRepository = mockk()
    private val medicationLogRepository: MedicationLogRepository = mockk()
    private val settingsRepository: SettingsRepository = mockk()
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(firstDayOfWeekOption = FirstDayOfWeekOption.MONDAY)
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        // The uiState initial value seeds from the repositories' caches; a null
        // cache reproduces the pre-seeding "starts loading" state the tests assume.
        every { medicationGroupRepository.getCachedGroups() } returns null
        every { medicationLogRepository.getCachedEntries() } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun nightOwlPlanKeepsTheCalendarTodayAndReAnchorsAtFourWhileUnsubscribed() = runTest {
        val firstMinute = LocalDateTime.of(2026, 10, 2, 3, 59)
        val appTimeSource = FakeAppTimeSource(firstMinute)
        every { medicationGroupRepository.observeGroups() } returns flowOf(
            listOf(medicationGroup(times = listOf(LocalTime.of(1, 0))).nightOwl())
        )
        val viewModel = PlanViewModel(medicationGroupRepository, medicationLogRepository, settingsRepository, appTimeSource, dispatcher)
        advanceUntilIdle()
        // Today is the calendar date; the plan's dawn slot sits on its own medication day.
        assertEquals(firstMinute.toLocalDate(), viewModel.uiState.value.today)
        assertEquals(firstMinute.toLocalDate(), viewModel.uiState.value.daySchedule.date)
        val dawnRow = viewModel.uiState.value.daySchedule.scheduledEntries.single()
        assertEquals(LocalDateTime.of(2026, 10, 3, 1, 0), dawnRow.scheduledFor)
        assertEquals(MedicationDayBoundary.FourAm, dawnRow.dayBoundary)
        appTimeSource.setCurrentMinute(firstMinute.plusMinutes(1))
        advanceUntilIdle()
        assertEquals(firstMinute.plusMinutes(1), viewModel.uiState.value.now)
        appTimeSource.setCurrentMinute(firstMinute.plusMinutes(2))
        advanceUntilIdle()
        assertEquals(firstMinute.plusMinutes(1), viewModel.uiState.value.now)
    }

    @Test
    fun onARepeatedHoursSecondPass_showsTheMissedFirstPassDoseOfAnArchivedPlan() = runTest {
        val deviceZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2027, 11, 7, 0, 0))
            // 01:10 EST, after the 01:30 EDT dose.
            appTimeSource.setCurrentInstant(Instant.parse("2027-11-07T06:10:00Z"))
            every { settingsRepository.settingsState } returns MutableStateFlow(
                SettingsState(showArchivedGroupRecords = true)
            )
            // Archived at 01:05 on the second pass, so its cutoff is the hour's end.
            every { medicationGroupRepository.observeGroups() } returns flowOf(
                listOf(
                    medicationGroup(times = listOf(LocalTime.of(1, 30))).copy(
                        archivedAt = Instant.parse("2027-11-07T06:05:00Z"),
                        archivedAtLocal = LocalDateTime.of(2027, 11, 7, 2, 0),
                    )
                )
            )
            val viewModel = PlanViewModel(medicationGroupRepository, medicationLogRepository, settingsRepository, appTimeSource, dispatcher)
            startUiStateCollection(viewModel)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(1, state.daySchedule.scheduledEntries.size)
            assertTrue(state.calendarDays.getValue(LocalDate.of(2027, 11, 7)).status != PlanCalendarDayStatus.NONE)
        } finally {
            TimeZone.setDefault(deviceZone)
        }
    }

    @Test
    fun clockTickAcrossWeekBoundary_withoutSelectionMovesImplicitDisplayToToday() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 26, 23, 59))
        every { medicationGroupRepository.observeGroups() } returns flowOf(
            listOf(medicationGroup(times = listOf(LocalTime.of(8, 0))))
        )

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 4, 13), viewModel.uiState.value.calendarStartDate)
        assertEquals(LocalDate.of(2026, 5, 3), viewModel.uiState.value.calendarEndDate)
        assertEquals(null, viewModel.uiState.value.selectedDate)
        assertEquals(LocalDate.of(2026, 4, 26), viewModel.uiState.value.daySchedule.date)

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 27, 0, 0))
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 4, 20), viewModel.uiState.value.calendarStartDate)
        assertEquals(LocalDate.of(2026, 5, 10), viewModel.uiState.value.calendarEndDate)
        assertEquals(null, viewModel.uiState.value.selectedDate)
        assertEquals(LocalDate.of(2026, 4, 27), viewModel.uiState.value.daySchedule.date)
        assertEquals(1, viewModel.uiState.value.daySchedule.scheduledEntries.size)
    }

    @Test
    fun clockTickPastScheduledTime_updatesSelectedDayPastDueState() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 18, 7, 59))
        every { medicationGroupRepository.observeGroups() } returns flowOf(
            listOf(medicationGroup(times = listOf(LocalTime.of(8, 0))))
        )

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.daySchedule.scheduledEntries.single().isPastDue)

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 18, 8, 1))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.daySchedule.scheduledEntries.single().isDueSoon)
        assertFalse(viewModel.uiState.value.daySchedule.scheduledEntries.single().isPastDue)

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 18, 9, 1))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.daySchedule.scheduledEntries.single().isPastDue)
    }

    @Test
    fun clockTickAcrossWeekBoundary_keepsSelectionOutsideNewCalendarRange() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 26, 23, 59))
        every { medicationGroupRepository.observeGroups() } returns flowOf(
            listOf(medicationGroup(times = listOf(LocalTime.of(8, 0))))
        )

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val selectedDate = LocalDate.of(2026, 4, 13)
        viewModel.toggleSelectedDate(selectedDate)
        advanceUntilIdle()

        assertEquals(selectedDate, viewModel.uiState.value.selectedDate)
        assertEquals(selectedDate, viewModel.uiState.value.daySchedule.date)

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 27, 0, 0))
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 4, 20), viewModel.uiState.value.calendarStartDate)
        assertEquals(LocalDate.of(2026, 5, 10), viewModel.uiState.value.calendarEndDate)
        assertEquals(selectedDate, viewModel.uiState.value.selectedDate)
        assertEquals(selectedDate, viewModel.uiState.value.daySchedule.date)
        assertEquals(1, viewModel.uiState.value.daySchedule.scheduledEntries.size)
        assertEquals(
            PlanCalendarDayStatus.MISSED,
            viewModel.uiState.value.calendarDays[selectedDate]?.status
        )
    }

    @Test
    fun midnightClearsASelectionThatBecomesToday() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 10, 28, 23, 59))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleSelectedDate(LocalDate.of(2026, 10, 29))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 29), viewModel.uiState.value.selectedDate)

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 10, 29, 0, 0))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 29), viewModel.uiState.value.today)
        assertEquals(null, viewModel.uiState.value.selectedDate)

        viewModel.toggleSelectedDate(LocalDate.of(2026, 10, 31))
        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 10, 29, 0, 1))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 31), viewModel.uiState.value.selectedDate)
    }

    @Test
    fun nightOwlPlansDawnRecordSitsOnItsEveningWhileAManualOneKeepsItsCalendarDay() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 10, 29, 10, 0))
        val nightOwl = medicationGroup(times = listOf(LocalTime.of(1, 0))).nightOwl()
        val medication = nightOwl.medications.single()
        val dawn = LocalDateTime.of(2026, 10, 29, 1, 0)
        val planRecord = testMedicationLogEntry(
            medicine = medication.medicine,
            applicationType = medication.applicationType,
            doseInstruction = medication.doseInstruction,
            sourceGroupUuid = nightOwl.uuid,
            scheduleTimeUuid = nightOwl.schedule.timeSlots.single().uuid,
            appliedAt = testInstant(dawn),
            scheduledFor = dawn,
        )
        val manualRecord = testMedicationLogEntry(
            medicine = medication.medicine,
            sourceGroupUuid = null,
            appliedAt = testInstant(dawn),
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(nightOwl))
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(planRecord, manualRecord))
        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val today = viewModel.uiState.value
        assertEquals(LocalDate.of(2026, 10, 29), today.today)
        assertEquals(listOf(manualRecord), today.daySchedule.unplannedEntries)
        assertEquals(
            PlanCalendarDayStatus.FULFILLED,
            today.calendarDays[LocalDate.of(2026, 10, 28)]?.status,
        )

        viewModel.toggleSelectedDate(LocalDate.of(2026, 10, 28))
        advanceUntilIdle()
        val evening = viewModel.uiState.value.daySchedule
        val row = evening.scheduledEntries.single()
        assertEquals(dawn, row.scheduledFor)
        assertTrue(row.isFulfilled)
        assertEquals(MedicationDayBoundary.FourAm, row.dayBoundary)
        assertTrue(evening.unplannedEntries.isEmpty())
    }

    @Test
    fun archivedRecordsAreShownAsPlannedRowsWithoutAddingArchivedGroupToRegimen() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 18, 10, 0))
        val settingsState = MutableStateFlow(
            SettingsState(
                showArchivedGroupRecords = true,
                firstDayOfWeekOption = FirstDayOfWeekOption.MONDAY
            )
        )
        every { settingsRepository.settingsState } returns settingsState
        val archivedGroup = medicationGroup(times = listOf(LocalTime.of(8, 0))).copy(
            archivedAt = Instant.parse("2026-04-18T09:00:00Z"),
        )
        val archivedEntry = testMedicationLogEntry(
            medicine = archivedGroup.medications.single().medicine,
            applicationType = archivedGroup.medications.single().applicationType,
            doseInstruction = archivedGroup.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = archivedGroup.uuid,
            appliedAt = Instant.parse("2026-04-18T00:05:00Z"),
            scheduledFor = LocalDateTime.of(2026, 4, 18, 8, 0),
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(archivedEntry))

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val uiState = viewModel.uiState.value
        assertEquals(listOf(archivedEntry.uuid), uiState.entries.map { it.uuid })
        assertTrue(uiState.medicationGroups.isEmpty())
        assertEquals(listOf(archivedGroup.uuid), uiState.scheduleMedicationGroups.map { it.uuid })
        assertEquals(1, uiState.daySchedule.scheduledEntries.size)
        assertTrue(uiState.daySchedule.scheduledEntries.single().isFulfilled)
        assertTrue(uiState.daySchedule.unplannedEntries.isEmpty())
        assertEquals(
            PlanCalendarDayStatus.FULFILLED,
            uiState.calendarDays.getValue(LocalDate.of(2026, 4, 18)).status,
        )
    }

    @Test
    fun hideArchivedGroupRecordsSettingHidesArchivedRecordsFromPlan() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 18, 10, 0))
        val settingsState = MutableStateFlow(
            SettingsState(
                showArchivedGroupRecords = false,
                firstDayOfWeekOption = FirstDayOfWeekOption.MONDAY
            )
        )
        every { settingsRepository.settingsState } returns settingsState
        val archivedGroup = medicationGroup(times = listOf(LocalTime.of(8, 0))).copy(
            archivedAt = Instant.parse("2026-04-18T09:00:00Z"),
        )
        val archivedEntry = testMedicationLogEntry(
            medicine = archivedGroup.medications.single().medicine,
            applicationType = archivedGroup.medications.single().applicationType,
            doseInstruction = archivedGroup.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = archivedGroup.uuid,
            appliedAt = Instant.parse("2026-04-18T00:05:00Z"),
            scheduledFor = LocalDateTime.of(2026, 4, 18, 8, 0),
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(archivedEntry))

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val uiState = viewModel.uiState.value
        assertTrue(uiState.entries.isEmpty())
        assertTrue(uiState.medicationGroups.isEmpty())
        assertTrue(uiState.scheduleMedicationGroups.isEmpty())
        assertTrue(uiState.daySchedule.scheduledEntries.isEmpty())
        assertEquals(
            PlanCalendarDayStatus.NONE,
            uiState.calendarDays.getValue(LocalDate.of(2026, 4, 18)).status,
        )
    }

    @Test
    fun archivedMissedSlotsAreShownAfterTheyArePastDueButFutureArchivedSlotsAreHidden() = runTest {
        val now = LocalDateTime.of(2026, 4, 18, 10, 0)
        val appTimeSource = FakeAppTimeSource(now)
        val archivedGroup = medicationGroup(
            times = listOf(LocalTime.of(8, 0), LocalTime.of(21, 0))
        ).copy(
            archivedAt = now.atZone(ZoneId.systemDefault()).toInstant(),
            archivedAtLocal = now,
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val uiState = viewModel.uiState.value
        assertEquals(
            listOf(LocalTime.of(8, 0)),
            uiState.daySchedule.scheduledEntries.map { it.scheduledTime })
        assertTrue(uiState.daySchedule.scheduledEntries.single().isPastDue)
        assertEquals(
            PlanCalendarDayStatus.MISSED,
            uiState.calendarDays.getValue(LocalDate.of(2026, 4, 18)).status,
        )
    }

    @Test
    fun recreatedGroupCreatedBetweenSlotsDoesNotShowPastSlotFromActiveCopy() = runTest {
        val zoneId = ZoneId.systemDefault()
        val now = LocalDateTime.of(2026, 4, 18, 10, 0)
        val createdAt = now.atZone(zoneId).toInstant()
        val originalGroupUuid = UUID.fromString("71c62a73-2476-4bfc-8297-837926b3b0e4")
        val recreatedGroupUuid = UUID.fromString("b2dd4935-bfb8-4f36-8d48-0d422f8bd809")
        val appTimeSource = FakeAppTimeSource(now)
        val baseGroup = medicationGroup(times = listOf(LocalTime.of(9, 0), LocalTime.of(21, 0)))
        val archivedOriginalGroup = baseGroup.copy(
            uuid = originalGroupUuid,
            archivedAt = createdAt,
            archivedAtLocal = now,
        )
        val recreatedGroup = baseGroup.copy(
            uuid = recreatedGroupUuid,
            schedule = baseGroup.schedule.copy(
                timeSlots = listOf(
                    MedicationGroupScheduleTime(
                        uuid = UUID.randomUUID(),
                        time = LocalTime.of(9, 0),
                        effectiveFrom = now,
                    ),
                    MedicationGroupScheduleTime(
                        uuid = UUID.randomUUID(),
                        time = LocalTime.of(21, 0),
                        effectiveFrom = now,
                    ),
                ),
            ),
            createdAt = createdAt,
            updatedAt = createdAt,
            archivedAt = null,
            includePastScheduledSlots = false,
        )
        val fulfilledOriginalSlot = testMedicationLogEntry(
            medicine = archivedOriginalGroup.medications.single().medicine,
            applicationType = archivedOriginalGroup.medications.single().applicationType,
            doseInstruction = archivedOriginalGroup.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = originalGroupUuid,
            appliedAt = LocalDateTime.of(2026, 4, 18, 9, 5)
                .atZone(zoneId)
                .toInstant(),
            scheduledFor = LocalDateTime.of(2026, 4, 18, 9, 0),
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(
            listOf(archivedOriginalGroup, recreatedGroup)
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(
            listOf(
                fulfilledOriginalSlot
            )
        )

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val uiState = viewModel.uiState.value
        assertEquals(listOf(fulfilledOriginalSlot.uuid), uiState.entries.map { it.uuid })
        assertEquals(listOf(recreatedGroupUuid), uiState.medicationGroups.map { it.uuid })
        assertEquals(
            listOf(originalGroupUuid, recreatedGroupUuid),
            uiState.daySchedule.scheduledEntries.map { it.groupUuid },
        )
        assertEquals(
            listOf(LocalTime.of(9, 0), LocalTime.of(21, 0)),
            uiState.daySchedule.scheduledEntries.map { it.scheduledTime },
        )
        assertTrue(uiState.daySchedule.scheduledEntries.first().isFulfilled)
        assertFalse(uiState.daySchedule.scheduledEntries.last().isFulfilled)
        assertTrue(uiState.daySchedule.unplannedEntries.isEmpty())
    }

    private fun TestScope.startUiStateCollection(viewModel: PlanViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { }
        }
    }

    @Test
    fun uiStateKeepsUpdatingAfterSubscriberLeaves_soReturnRendersFreshData() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 6, 11, 12, 0))
        val groupsSource = MutableStateFlow<List<MedicationGroup>?>(emptyList())
        every { medicationGroupRepository.observeGroups() } returns groupsSource

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        val subscription = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { }
        }
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.medicationGroups.isEmpty())

        // Navigate away: the only subscriber leaves and stays away longer than
        // any sharing stop-timeout.
        subscription.cancel()
        advanceTimeBy(60_000)

        // A backup restore (or any mutation) commits while no screen subscribes.
        groupsSource.value = listOf(medicationGroup(times = listOf(LocalTime.of(8, 0))))
        advanceUntilIdle()

        // Returning to Plan renders uiState.value on the FIRST frame, before a
        // restarted collection can deliver anything. If the upstream combine
        // stopped while unsubscribed, that frame shows pre-restore data for one
        // frame. The retained value must therefore already reflect the change.
        assertEquals(
            "uiState must stay fresh while unsubscribed; the first frame after " +
                    "returning renders the retained value",
            1,
            viewModel.uiState.value.medicationGroups.size,
        )
    }

    @Test
    fun minuteTickWhileUiStateUnsubscribed_doesNotRebuildUiState() = runTest {
        val firstMinute = LocalDateTime.of(2026, 6, 11, 12, 0)
        val appTimeSource = FakeAppTimeSource(firstMinute)
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        val subscription = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { }
        }
        advanceUntilIdle()
        assertEquals(firstMinute, viewModel.uiState.value.now)

        // The only subscriber leaves. The ViewModel is activity-scoped, so its
        // combine stays collected for the whole activity lifetime; same-day
        // minute ticks must not keep rebuilding the ui state with nobody looking.
        subscription.cancel()
        advanceUntilIdle()
        appTimeSource.setCurrentMinute(firstMinute.plusMinutes(1))
        advanceUntilIdle()
        assertEquals(
            "minute ticks must not rebuild the ui state while unsubscribed",
            firstMinute,
            viewModel.uiState.value.now,
        )

        // The midnight re-anchor must still ride through in the background so
        // the first frame after re-entry across a date boundary shows the
        // right "today".
        appTimeSource.setCurrentMinute(firstMinute.plusDays(1))
        advanceUntilIdle()
        assertEquals(
            "date changes must re-anchor the ui state while unsubscribed",
            firstMinute.plusDays(1).toLocalDate(),
            viewModel.uiState.value.today,
        )
    }

    @Test
    fun fulfilledScheduleEntryCarriesActualDoseDeltaFromLog() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 18, 10, 0))
        val group = medicationGroup(times = listOf(LocalTime.of(8, 0)))
        val medication = group.medications.single()
        val entry = testMedicationLogEntry(
            medicine = medication.medicine,
            applicationType = medication.applicationType,
            doseInstruction = medication.doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = group.uuid,
            appliedAt = Instant.parse("2026-04-18T00:05:00Z"),
            scheduledFor = LocalDateTime.of(2026, 4, 18, 8, 0),
        ).copy(doseAmountDelta = 0.1)
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))

        val viewModel = PlanViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val scheduledEntry = viewModel.uiState.value.daySchedule.scheduledEntries.single()
        assertTrue(scheduledEntry.isFulfilled)
        // The fulfilled schedule row exposes the actual administered delta so
        // the plan/home rows can render the actual dose, not the planned one.
        assertEquals(0.1, scheduledEntry.doseAmountDelta!!, 1e-9)
    }

    private fun MedicationGroup.nightOwl(): MedicationGroup =
        copy(schedule = schedule.copy(dayBoundary = MedicationDayBoundary.FourAm))

    private fun medicationGroup(times: List<LocalTime>): MedicationGroup {
        return MedicationGroup(
            uuid = UUID.fromString("ec6ed1ff-9a50-4f40-894b-80801f6a611d"),
            name = "Estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = times,
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("3f7a3c0b-c104-45cf-a0c1-ea95fd9871a8"),
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
        )
    }
}
