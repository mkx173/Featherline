package com.mkx.hrttracker.widget

import com.mkx.hrttracker.data.repository.JournalRepository
import com.mkx.hrttracker.model.journal.AnchorIcon
import com.mkx.hrttracker.model.journal.TrackedDate
import com.mkx.hrttracker.model.settings.DarkModeOption
import com.mkx.hrttracker.ui.components.UnsavedChangesState
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetStyleViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleDate(id: String) = TrackedDate(
        id = id,
        name = "Date $id",
        icon = AnchorIcon.entries.first(),
        date = LocalDate.of(2026, 6, 1),
        palette = null,
        pinnedOrder = null,
    )

    @Test
    fun loaded_emitsAppearanceImmediatelyWithoutWaitingForTrackedDates() = runTest(testDispatcher) {
        val stored = WidgetAppearance.Default.copy(backgroundAlpha = 0.75f, darkMode = DarkModeOption.DARK)
        val appearanceRepo = mockk<WidgetAppearanceRepository> {
            coEvery { migrateFromLegacySettingsIfNeeded() } returns false
            coEvery { currentEffective(null) } returns stored
        }
        val snapshotStore = mockk<WidgetSnapshotStore> {
            coEvery { readSnapshot() } returns null
        }
        val datesGate = CompletableDeferred<List<TrackedDate>>()
        val liveDates = MutableSharedFlow<List<TrackedDate>>()
        val journalRepo = mockk<JournalRepository> {
            coEvery { awaitTrackedDatesOrSnapshot(any()) } coAnswers { datesGate.await() }
            every { observeLoadedTrackedDates() } returns liveDates
        }

        val viewModel = WidgetStyleViewModel(
            widgetAppearanceRepository = appearanceRepo,
            widgetSnapshotStore = snapshotStore,
            journalRepository = journalRepo,
            diagnosticsLogger = AppDiagnosticsLogger(),
            unsavedChanges = UnsavedChangesState(),
        )

        runCurrent()
        val initial = viewModel.loaded.value
        assertNotNull(initial)
        assertEquals(stored, initial!!.appearance)
        assertEquals(emptyList<TrackedDate>(), initial.anchors)

        val firstDate = sampleDate("d1")
        datesGate.complete(listOf(firstDate))
        runCurrent()
        assertEquals(listOf(firstDate), viewModel.loaded.value?.anchors)

        val secondDate = sampleDate("d2")
        liveDates.emit(listOf(firstDate, secondDate))
        runCurrent()
        assertEquals(listOf(firstDate, secondDate), viewModel.loaded.value?.anchors)
    }

    @Test
    fun save_runsMigrationThenPersistsAndClearsUnsavedChanges() = runTest(testDispatcher) {
        val updated = WidgetAppearance.Default.copy(seedHue = 210f, contentScale = 1.2f)
        val appearanceRepo = mockk<WidgetAppearanceRepository> {
            coEvery { migrateFromLegacySettingsIfNeeded() } returns false
            coEvery { currentEffective(null) } returns WidgetAppearance.Default
            coEvery { setDefault(updated) } just Runs
        }
        val snapshotStore = mockk<WidgetSnapshotStore> {
            coEvery { readSnapshot() } returns null
        }
        val journalRepo = mockk<JournalRepository> {
            coEvery { awaitTrackedDatesOrSnapshot(any()) } returns emptyList()
            every { observeLoadedTrackedDates() } returns MutableSharedFlow()
        }
        val unsavedChanges = UnsavedChangesState()
        val viewModel = WidgetStyleViewModel(
            widgetAppearanceRepository = appearanceRepo,
            widgetSnapshotStore = snapshotStore,
            journalRepository = journalRepo,
            diagnosticsLogger = AppDiagnosticsLogger(),
            unsavedChanges = unsavedChanges,
        )
        advanceUntilIdle()

        viewModel.setHasUnsavedChanges(true)
        advanceUntilIdle()
        assertTrue(unsavedChanges.hasUnsavedChanges)

        viewModel.save(updated)
        advanceUntilIdle()

        coVerifyOrder {
            appearanceRepo.migrateFromLegacySettingsIfNeeded()
            appearanceRepo.setDefault(updated)
        }
        assertTrue(viewModel.saveState.value.pendingPopAfterSave)
        assertTrue(viewModel.saveState.value.hasSaved)
        assertFalse(viewModel.saveState.value.isSaving)
        assertFalse(viewModel.saveState.value.saveFailed)
        assertFalse(unsavedChanges.hasUnsavedChanges)

        // Consuming the pop event does not re-enable unsaved changes during exit transition.
        viewModel.consumeSavedPop()
        advanceUntilIdle()
        assertFalse(viewModel.saveState.value.pendingPopAfterSave)
        assertFalse(unsavedChanges.hasUnsavedChanges)
    }

    @Test
    fun save_surfacesFailureAndRetainsDirtyDraftWhenPersistenceFails() = runTest(testDispatcher) {
        val updated = WidgetAppearance.Default.copy(backgroundAlpha = 0.6f)
        var attempts = 0
        val appearanceRepo = mockk<WidgetAppearanceRepository> {
            coEvery { migrateFromLegacySettingsIfNeeded() } returns false
            coEvery { currentEffective(null) } returns WidgetAppearance.Default
            coEvery { setDefault(updated) } coAnswers {
                attempts++
                if (attempts == 1) throw IOException("disk full")
            }
        }
        val snapshotStore = mockk<WidgetSnapshotStore> {
            coEvery { readSnapshot() } returns null
        }
        val journalRepo = mockk<JournalRepository> {
            coEvery { awaitTrackedDatesOrSnapshot(any()) } returns emptyList()
            every { observeLoadedTrackedDates() } returns MutableSharedFlow()
        }
        val unsavedChanges = UnsavedChangesState()
        val viewModel = WidgetStyleViewModel(
            widgetAppearanceRepository = appearanceRepo,
            widgetSnapshotStore = snapshotStore,
            journalRepository = journalRepo,
            diagnosticsLogger = AppDiagnosticsLogger(),
            unsavedChanges = unsavedChanges,
        )
        advanceUntilIdle()

        viewModel.setHasUnsavedChanges(true)
        advanceUntilIdle()

        viewModel.save(updated)
        advanceUntilIdle()

        assertTrue(viewModel.saveState.value.saveFailed)
        assertFalse(viewModel.saveState.value.pendingPopAfterSave)
        assertFalse(viewModel.saveState.value.isSaving)
        assertTrue(unsavedChanges.hasUnsavedChanges)

        viewModel.consumeSaveFailure()
        assertFalse(viewModel.saveState.value.saveFailed)

        // Retry succeeds and pops.
        viewModel.save(updated)
        advanceUntilIdle()
        assertTrue(viewModel.saveState.value.pendingPopAfterSave)
        assertFalse(unsavedChanges.hasUnsavedChanges)
    }

    @Test
    fun save_failsWithoutClobberingWhenLegacyMigrationFails() = runTest(testDispatcher) {
        val appearanceRepo = mockk<WidgetAppearanceRepository> {
            coEvery { migrateFromLegacySettingsIfNeeded() } throws IOException("migration read failed")
            coEvery { currentEffective(null) } returns WidgetAppearance.Default
            coEvery { setDefault(any()) } just Runs
        }
        val snapshotStore = mockk<WidgetSnapshotStore> {
            coEvery { readSnapshot() } returns null
        }
        val journalRepo = mockk<JournalRepository> {
            coEvery { awaitTrackedDatesOrSnapshot(any()) } returns emptyList()
            every { observeLoadedTrackedDates() } returns MutableSharedFlow()
        }
        val viewModel = WidgetStyleViewModel(
            widgetAppearanceRepository = appearanceRepo,
            widgetSnapshotStore = snapshotStore,
            journalRepository = journalRepo,
            diagnosticsLogger = AppDiagnosticsLogger(),
            unsavedChanges = UnsavedChangesState(),
        )
        advanceUntilIdle()

        viewModel.save(WidgetAppearance.Default.copy(contentScale = 0.8f))
        advanceUntilIdle()

        assertTrue(viewModel.saveState.value.saveFailed)
        assertFalse(viewModel.saveState.value.pendingPopAfterSave)
        coVerify(exactly = 0) { appearanceRepo.setDefault(any()) }
    }

    @Test
    fun save_ignoresConcurrentSecondSaveWhileInFlight() = runTest(testDispatcher) {
        val writeGate = CompletableDeferred<Unit>()
        val appearanceRepo = mockk<WidgetAppearanceRepository> {
            coEvery { migrateFromLegacySettingsIfNeeded() } returns false
            coEvery { currentEffective(null) } returns WidgetAppearance.Default
            coEvery { setDefault(any()) } coAnswers { writeGate.await() }
        }
        val snapshotStore = mockk<WidgetSnapshotStore> {
            coEvery { readSnapshot() } returns null
        }
        val journalRepo = mockk<JournalRepository> {
            coEvery { awaitTrackedDatesOrSnapshot(any()) } returns emptyList()
            every { observeLoadedTrackedDates() } returns MutableSharedFlow()
        }
        val viewModel = WidgetStyleViewModel(
            widgetAppearanceRepository = appearanceRepo,
            widgetSnapshotStore = snapshotStore,
            journalRepository = journalRepo,
            diagnosticsLogger = AppDiagnosticsLogger(),
            unsavedChanges = UnsavedChangesState(),
        )
        advanceUntilIdle()

        val updated = WidgetAppearance.Default.copy(saturation = 0.8f)
        viewModel.save(updated)
        runCurrent()
        assertTrue(viewModel.saveState.value.isSaving)

        viewModel.save(updated)
        writeGate.complete(Unit)
        advanceUntilIdle()

        coVerify(exactly = 1) { appearanceRepo.setDefault(updated) }
        assertTrue(viewModel.saveState.value.pendingPopAfterSave)
    }
}
