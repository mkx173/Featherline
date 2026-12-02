package com.mkx.hrttracker.ui.history

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.FirstDayOfWeekOption
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.ui.plan.PlanCalendarDayStatus
import com.mkx.hrttracker.util.FakeAppTimeSource
import com.mkx.hrttracker.util.MedicationDayBoundary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val medicationLogRepository: MedicationLogRepository = mockk()
    private val medicationGroupRepository: MedicationGroupRepository = mockk()
    private val settingsRepository: SettingsRepository = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk()
    private val dispatcher = StandardTestDispatcher()
    private val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 26, 10, 0))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        // A cold cache: the ViewModel starts loading, then each test's flows fill it.
        every { medicationLogRepository.getCachedEntries() } returns null
        every { medicationGroupRepository.getCachedGroups() } returns null
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(firstDayOfWeekOption = FirstDayOfWeekOption.MONDAY)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun withTheRecordsAlreadyRead_thePageOpensLoaded() = runTest {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        every { medicationLogRepository.getCachedEntries() } returns listOf(entry)
        every { medicationGroupRepository.getCachedGroups() } returns emptyList()
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )

        // Its first value, before anything has run.
        val first = viewModel.uiState.value
        assertFalse(first.isLoading)
        assertEquals(listOf(entry.uuid), first.entries.map { it.uuid })
    }

    @Test
    fun deleteAllEntries_updatesUiStateWithSuccessResult() = runTest {
        every { medicationLogRepository.observeEntries() } returns flowOf(
            listOf(
                testMedicationLogEntry(
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                    sourceGroupUuid = null,
                    appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
                )
            )
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteAllEntries() } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.deleteAllEntries()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeletingAllEntries)
        assertEquals(
            HistoryDeleteAllEntriesResult.SUCCESS,
            viewModel.uiState.value.deleteAllEntriesResult,
        )

        viewModel.consumeDeleteAllEntriesResult()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.deleteAllEntriesResult)
        coVerify(exactly = 1) { medicationLogRepository.deleteAllEntries() }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun deleteAllEntries_whenSchedulerFails_stillReportsSuccess() = runTest {
        every { medicationLogRepository.observeEntries() } returns flowOf(
            listOf(
                testMedicationLogEntry(
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                    sourceGroupUuid = null,
                    appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
                )
            )
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteAllEntries() } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } throws RuntimeException("schedule failed")

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.deleteAllEntries()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeletingAllEntries)
        assertEquals(
            HistoryDeleteAllEntriesResult.SUCCESS,
            viewModel.uiState.value.deleteAllEntriesResult,
        )
        coVerify(exactly = 1) { medicationLogRepository.deleteAllEntries() }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun deleteSelectedEntries_updatesUiStateWithSuccessResult() = runTest {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteEntries(setOf(entry.uuid)) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleEntrySelection(entry.uuid)
        viewModel.showDeleteConfirmation()
        viewModel.deleteSelectedEntries()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeletingSelectedEntries)
        assertFalse(viewModel.uiState.value.isSelectionMode)
        assertEquals(
            HistoryDeleteSelectedEntriesResult.Success(deletedEntryCount = 1),
            viewModel.uiState.value.deleteSelectedEntriesResult,
        )

        viewModel.consumeDeleteSelectedEntriesResult()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.deleteSelectedEntriesResult)
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(setOf(entry.uuid)) }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun deleteSelectedEntries_successResultIncludesDeletedEntryCount() = runTest {
        val firstEntry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        val secondEntry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T01:00:00Z"),
        )
        val entryIds = setOf(firstEntry.uuid, secondEntry.uuid)
        every { medicationLogRepository.observeEntries() } returns flowOf(
            listOf(
                firstEntry,
                secondEntry
            )
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteEntries(entryIds) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.selectEntries(entryIds)
        viewModel.showDeleteConfirmation()
        viewModel.deleteSelectedEntries()
        advanceUntilIdle()

        assertEquals(
            HistoryDeleteSelectedEntriesResult.Success(deletedEntryCount = 2),
            viewModel.uiState.value.deleteSelectedEntriesResult,
        )
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(entryIds) }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun deleteSelectedEntries_usesReconciledVisibleSelection() = runTest {
        val visibleEntry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        val vanishedEntry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T01:00:00Z"),
        )
        val entries = MutableStateFlow(listOf(visibleEntry, vanishedEntry))
        val visibleEntryIds = setOf(visibleEntry.uuid)
        val rawEntryIds = setOf(visibleEntry.uuid, vanishedEntry.uuid)
        every { medicationLogRepository.observeEntries() } returns entries
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteEntries(any()) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.selectEntries(rawEntryIds)
        advanceUntilIdle()
        entries.value = listOf(visibleEntry)
        advanceUntilIdle()
        assertEquals(visibleEntryIds, viewModel.uiState.value.selectedEntryIds)

        viewModel.deleteSelectedEntries()
        advanceUntilIdle()

        assertEquals(
            HistoryDeleteSelectedEntriesResult.Success(deletedEntryCount = 1),
            viewModel.uiState.value.deleteSelectedEntriesResult,
        )
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(visibleEntryIds) }
        coVerify(exactly = 0) { medicationLogRepository.deleteEntries(rawEntryIds) }
    }

    @Test
    fun deleteSelectedEntries_whenSchedulerFails_stillReportsSuccessAndClearsSelection() = runTest {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteEntries(setOf(entry.uuid)) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } throws RuntimeException("schedule failed")

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleEntrySelection(entry.uuid)
        viewModel.showDeleteConfirmation()
        viewModel.deleteSelectedEntries()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeletingSelectedEntries)
        assertFalse(viewModel.uiState.value.isSelectionMode)
        assertEquals(
            HistoryDeleteSelectedEntriesResult.Success(deletedEntryCount = 1),
            viewModel.uiState.value.deleteSelectedEntriesResult,
        )
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(setOf(entry.uuid)) }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun deleteSelectedEntries_whenRepositoryFails_updatesUiStateWithFailureResult() = runTest {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { medicationLogRepository.deleteEntries(setOf(entry.uuid)) } throws RuntimeException(
            "delete failed"
        )

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleEntrySelection(entry.uuid)
        viewModel.showDeleteConfirmation()
        viewModel.deleteSelectedEntries()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeletingSelectedEntries)
        assertTrue(viewModel.uiState.value.isSelectionMode)
        assertFalse(viewModel.uiState.value.isDeleteConfirmationVisible)
        assertEquals(
            HistoryDeleteSelectedEntriesResult.Failure,
            viewModel.uiState.value.deleteSelectedEntriesResult,
        )

        viewModel.consumeDeleteSelectedEntriesResult()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.deleteSelectedEntriesResult)
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(setOf(entry.uuid)) }
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun setDisplayedMonth_withSameMonthAndClearSelection_clearsSelectedDate() = runTest {
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        val today = appTimeSource.currentMinute.value.toLocalDate()

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleSelectedDate(today)
        advanceUntilIdle()

        assertEquals(today, viewModel.uiState.value.selectedDate)

        viewModel.setDisplayedMonth(YearMonth.from(today), clearSelection = true)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.selectedDate)
    }

    @Test
    fun resetCalendarViewport_returnsToCurrentMonthAndClearsSelectedDate() = runTest {
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        val today = appTimeSource.currentMinute.value.toLocalDate()

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.setDisplayedMonth(YearMonth.of(2026, 3), clearSelection = false)
        viewModel.toggleSelectedDate(LocalDate.of(2026, 3, 20))
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 3), viewModel.uiState.value.displayedMonth)
        assertEquals(LocalDate.of(2026, 3, 20), viewModel.uiState.value.selectedDate)

        viewModel.resetCalendarViewport()
        advanceUntilIdle()

        assertEquals(YearMonth.from(today), viewModel.uiState.value.displayedMonth)
        assertNull(viewModel.uiState.value.selectedDate)
    }

    @Test
    fun resetCalendarViewport_clearsEntrySelectionOnCurrentMonth() = runTest {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleEntrySelection(entry.uuid)
        advanceUntilIdle()

        assertEquals(setOf(entry.uuid), viewModel.uiState.value.selectedEntryIds)

        viewModel.resetCalendarViewport()
        advanceUntilIdle()

        assertEquals(emptySet<UUID>(), viewModel.uiState.value.selectedEntryIds)
        assertFalse(viewModel.uiState.value.isSelectionMode)
    }

    @Test
    fun clockMovingBackClearsASelectionThatBecomesTheFuture() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 10, 28, 2, 0))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.toggleSelectedDate(LocalDate.of(2026, 10, 28))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.selectedDate)

        // Moving to a zone behind puts the clock back on yesterday.
        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 10, 27, 20, 0))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 27), viewModel.uiState.value.today)
        assertNull(viewModel.uiState.value.selectedDate)

        viewModel.toggleSelectedDate(LocalDate.of(2026, 10, 26))
        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 10, 28, 2, 0))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 26), viewModel.uiState.value.selectedDate)
    }

    @Test
    fun todayTurnsMissedOnTheMinuteItsDoseIsPastDueWithoutReopening() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 10, 29, 9, 59))
        val group = testGroup(
            uuid = UUID.fromString("9b2d4c6e-8f0a-4b1c-9d2e-3f4a5b6c7d8e"),
            since = LocalDate.of(2026, 10, 29),
            archivedAt = null,
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        fun todayHasMissedDose(): Boolean {
            val state = viewModel.uiState.value
            return buildHistoryCalendarDayUiState(
                groups = state.calendarMedicationGroups,
                entries = state.entries,
                startDate = state.today,
                endDate = state.today,
                now = state.now,
                groupsByUuid = state.groupsByUuid,
            ).getValue(state.today).hasMissedDose
        }

        // The 09:00 dose is past due an hour after its time.
        assertFalse(todayHasMissedDose())
        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 10, 29, 10, 0))
        advanceUntilIdle()
        assertEquals(LocalDateTime.of(2026, 10, 29, 10, 0), viewModel.uiState.value.now)
        assertTrue(todayHasMissedDose())
    }

    @Test
    fun nightOwlPlansDawnRecordShowsOnItsEveningWhileAManualOneKeepsItsCalendarDay() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 10, 29, 1, 30))
        val nightOwl = testGroup(
            uuid = UUID.fromString("5f3f0e44-4a49-4bb4-8d0f-6a1c9e3d7b21"),
            since = LocalDate.of(2026, 10, 1),
            archivedAt = null,
            time = LocalTime.of(1, 0),
            dayBoundary = MedicationDayBoundary.FourAm,
        )
        val dawn = LocalDateTime.of(2026, 10, 29, 1, 0)
        val medication = nightOwl.medications.single()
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
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            sourceGroupUuid = null,
            appliedAt = testInstant(dawn),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(planRecord, manualRecord))
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(nightOwl))
        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // Today and its highlight are the calendar date, whatever the plans' endings.
        assertEquals(LocalDate.of(2026, 10, 29), state.today)
        assertEquals(
            mapOf(
                LocalDate.of(2026, 10, 28) to listOf(planRecord),
                LocalDate.of(2026, 10, 29) to listOf(manualRecord),
            ),
            groupHistoryEntriesByDate(state.entries, groupsByUuid = state.groupsByUuid),
        )
        assertEquals(
            listOf(planRecord),
            buildHistoryVisibleEntries(
                entries = state.entries,
                displayedMonth = state.displayedMonth,
                selectedDate = LocalDate.of(2026, 10, 28),
                groupsByUuid = state.groupsByUuid,
            ),
        )
        val dayStates = buildHistoryCalendarDayUiState(
            groups = state.calendarMedicationGroups,
            entries = state.entries,
            startDate = LocalDate.of(2026, 10, 28),
            endDate = LocalDate.of(2026, 10, 29),
            now = state.now,
            groupsByUuid = state.groupsByUuid,
        )
        assertEquals(PlanCalendarDayStatus.FULFILLED, dayStates.getValue(LocalDate.of(2026, 10, 28)).status)
        assertFalse(dayStates.getValue(LocalDate.of(2026, 10, 28)).hasOffPlanRecord)
        assertTrue(dayStates.getValue(LocalDate.of(2026, 10, 29)).hasOffPlanRecord)
    }

    @Test
    fun recordFromAZoneAheadKeepsItsFutureDayReachable() = runTest {
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 30, 18, 0))
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            sourceGroupUuid = null,
            appliedAt = LocalDateTime.of(2026, 5, 1, 10, 0)
                .atZone(ZoneId.of("Asia/Tokyo"))
                .toInstant(),
            appliedAtTimeZoneId = "Asia/Tokyo",
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(entry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 4, 30), viewModel.uiState.value.today)
        assertEquals(YearMonth.of(2026, 5), viewModel.uiState.value.calendarEndMonth)

        viewModel.toggleSelectedDate(LocalDate.of(2026, 5, 1))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 5, 1), viewModel.uiState.value.selectedDate)

        viewModel.toggleSelectedDate(LocalDate.of(2026, 5, 2))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 5, 1), viewModel.uiState.value.selectedDate)
    }

    @Test
    fun hiddenArchivedGroupRecords_areCountedForDeleteAllWarning() = runTest {
        val settingsState = MutableStateFlow(
            SettingsState(
                showArchivedGroupRecords = false,
                firstDayOfWeekOption = FirstDayOfWeekOption.MONDAY
            )
        )
        every { settingsRepository.settingsState } returns settingsState
        val archivedGroup = testGroup(
            uuid = UUID.fromString("5130b7b7-50dd-4a62-bd08-15f35b7863de"),
            since = LocalDate.of(2026, 3, 1),
            archivedAt = Instant.parse("2026-04-20T00:00:00Z"),
        )
        val visibleEntry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-26T00:00:00Z"),
        )
        val hiddenEntry = testMedicationLogEntry(
            medicine = archivedGroup.medications.single().medicine,
            applicationType = archivedGroup.medications.single().applicationType,
            doseInstruction = archivedGroup.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = archivedGroup.uuid,
            appliedAt = Instant.parse("2026-04-19T00:00:00Z"),
            scheduledFor = LocalDateTime.of(2026, 4, 19, 9, 0),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(
            listOf(
                visibleEntry,
                hiddenEntry
            )
        )
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(listOf(visibleEntry), viewModel.uiState.value.entries)
        assertEquals(2, viewModel.uiState.value.allEntryCount)
        assertEquals(1, viewModel.uiState.value.hiddenArchivedGroupRecordCount)
        assertFalse(viewModel.uiState.value.showArchivedGroupRecords)
    }

    @Test
    fun deleteAllEntries_deletesHiddenArchivedOnlyRecords() = runTest {
        val settingsState = MutableStateFlow(
            SettingsState(
                showArchivedGroupRecords = false,
                firstDayOfWeekOption = FirstDayOfWeekOption.MONDAY
            )
        )
        every { settingsRepository.settingsState } returns settingsState
        val archivedGroup = testGroup(
            uuid = UUID.fromString("0e26438c-d4b6-4ee0-a4e9-91f9affebf11"),
            since = LocalDate.of(2026, 3, 1),
            archivedAt = Instant.parse("2026-04-20T00:00:00Z"),
        )
        val hiddenEntry = testMedicationLogEntry(
            medicine = archivedGroup.medications.single().medicine,
            applicationType = archivedGroup.medications.single().applicationType,
            doseInstruction = archivedGroup.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = archivedGroup.uuid,
            appliedAt = Instant.parse("2026-04-19T00:00:00Z"),
            scheduledFor = LocalDateTime.of(2026, 4, 19, 9, 0),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(hiddenEntry))
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))
        coEvery { medicationLogRepository.deleteAllEntries() } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.entries.isEmpty())
        assertEquals(1, viewModel.uiState.value.allEntryCount)
        assertEquals(1, viewModel.uiState.value.hiddenArchivedGroupRecordCount)

        viewModel.deleteAllEntries()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeletingAllEntries)
        assertEquals(
            HistoryDeleteAllEntriesResult.SUCCESS,
            viewModel.uiState.value.deleteAllEntriesResult,
        )
        coVerify(exactly = 1) { medicationLogRepository.deleteAllEntries() }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun setShowArchivedGroupRecords_persistsHistoryMenuOption() = runTest {
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery { settingsRepository.setShowArchivedGroupRecords(false) } returns Unit

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        viewModel.setShowArchivedGroupRecords(false)
        advanceUntilIdle()

        coVerify(exactly = 1) { settingsRepository.setShowArchivedGroupRecords(false) }
    }

    @Test
    fun calendarRange_startsAtANightOwlPlansOwnStartMonth() = runTest {
        // Its first 01:00 dose is on medication day Nov 1, so History has no October page.
        val nightOwl = testGroup(
            uuid = UUID.fromString("7c1e9a3b-2d4f-4e6a-8b0c-1d2e3f4a5b6c"),
            since = LocalDate.of(2026, 11, 1),
            archivedAt = null,
            time = LocalTime.of(1, 0),
            dayBoundary = MedicationDayBoundary.FourAm,
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(nightOwl))

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 11, 20, 10, 0)),
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 11), viewModel.uiState.value.calendarNavigationStartMonth)
        assertEquals(YearMonth.of(2026, 11), viewModel.uiState.value.calendarStartMonth)
    }

    @Test
    fun calendarRange_includesArchivedGroupStartWhenArchivedRecordsAreShown() = runTest {
        val archivedGroup = testGroup(
            uuid = UUID.fromString("38685781-560d-4a70-b53d-b50e939df536"),
            since = LocalDate.of(2026, 3, 1),
            archivedAt = Instant.parse("2026-04-20T00:00:00Z"),
        )
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 3), viewModel.uiState.value.calendarStartMonth)
    }

    @Test
    fun deletingLastRecordOfDisplayedMonth_keepsPagerMonthButNotNavigationMonth() = runTest {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(key = MedicationKey.ESTRADIOL),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-03-10T00:00:00Z"),
        )
        val entries = MutableStateFlow(listOf(entry))
        every { medicationLogRepository.observeEntries() } returns entries
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        viewModel.setDisplayedMonth(YearMonth.of(2026, 3))
        advanceUntilIdle()

        entries.value = emptyList()
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 3), viewModel.uiState.value.calendarStartMonth)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.calendarNavigationStartMonth)
    }

    @Test
    fun clockTickAcrossMonth_updatesRangeWithoutMovingDisplayedMonthOrSelection() = runTest {
        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 30, 23, 59))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 4, 30), viewModel.uiState.value.today)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.calendarEndMonth)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.displayedMonth)

        viewModel.toggleSelectedDate(LocalDate.of(2026, 4, 30))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 4, 30), viewModel.uiState.value.selectedDate)

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 5, 1, 0, 0))
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 5, 1), viewModel.uiState.value.today)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.calendarStartMonth)
        assertEquals(YearMonth.of(2026, 5), viewModel.uiState.value.calendarEndMonth)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.displayedMonth)
        assertEquals(LocalDate.of(2026, 4, 30), viewModel.uiState.value.selectedDate)
    }

    @Test
    fun clockTickAcrossMonthWithoutUiCollector_updatesRangeWithoutMovingDisplayedMonth() = runTest {
        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 30, 23, 59))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel = HistoryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            appTimeSource = appTimeSource,
        )
        val collectionJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.displayedMonth)

        collectionJob.cancel()
        advanceTimeBy(5_000)
        advanceUntilIdle()

        appTimeSource.setCurrentMinute(LocalDateTime.of(2026, 5, 1, 0, 0))
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 5, 1), viewModel.uiState.value.today)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.calendarStartMonth)
        assertEquals(YearMonth.of(2026, 5), viewModel.uiState.value.calendarEndMonth)
        assertEquals(YearMonth.of(2026, 4), viewModel.uiState.value.displayedMonth)
    }

    private fun TestScope.startUiStateCollection(viewModel: HistoryViewModel): Job {
        return backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { }
        }
    }

    private fun testGroup(
        uuid: UUID,
        since: LocalDate,
        archivedAt: Instant?,
        time: LocalTime = LocalTime.of(9, 0),
        dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
    ): MedicationGroup {
        return MedicationGroup(
            uuid = uuid,
            name = "Archived group",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = since,
                weeklyDaysOfWeek = emptySet(),
                times = listOf(time),
                dayBoundary = dayBoundary,
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                )
            ),
            createdAt = testInstant(since.atStartOfDay()),
            updatedAt = testInstant(since.atStartOfDay()),
            archivedAt = archivedAt,
        )
    }
}
