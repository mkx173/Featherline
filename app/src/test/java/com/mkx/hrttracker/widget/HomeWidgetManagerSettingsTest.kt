package com.mkx.hrttracker.widget

import android.content.Context
import androidx.work.WorkManager
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.observeUses24HourTimeFormat
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeWidgetManagerSettingsTest {
    @Before
    fun setUp() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        mockkStatic("com.mkx.hrttracker.widget.WidgetMidnightRefreshSchedulerKt")
        every { scheduleNextWidgetDateRefresh(any(), any(), any(), any()) } just Runs
        mockkStatic("com.mkx.hrttracker.util.AppDateTimeFormattersKt")
        every { any<Context>().observeUses24HourTimeFormat() } returns emptyFlow()
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun changingHomeTDisplayUnitOrHrtMode_refreshesWidgetSnapshot() = runTest {
        val settingsFlow = MutableStateFlow(
            SettingsState(
                hrtMode = HrtMode.MASCULINIZING,
                homeTDisplayUnit = BloodUnitKey.NG_DL,
            )
        )
        val widgetSnapshotRepository = mockk<WidgetSnapshotRepository> {
            coEvery { refreshWidgetSnapshot() } returns Unit
            coEvery { writeWidgetSnapshot(any()) } returns true
        }
        val manager = HomeWidgetManager(
            context = mockk<Context>(relaxed = true),
            homeSnapshotRepository = mockk<HomeSnapshotRepository>(relaxed = true) {
                every { currentCache } returns emptyFlow()
            },
            settingsRepository = mockk<SettingsRepository> {
                every { settingsState } returns settingsFlow
            },
            widgetSnapshotRepository = widgetSnapshotRepository,
            widgetAppearanceRepository = mockk<WidgetAppearanceRepository>(relaxed = true) {
                every { observeChanges() } returns emptyFlow()
                coEvery { migrateFromLegacySettingsIfNeeded() } returns false
            },
            appScope = backgroundScope,
            diagnosticsLogger = mockk(relaxed = true),
        )

        manager.start()
        testScheduler.runCurrent()
        coVerify(exactly = 0) { widgetSnapshotRepository.refreshWidgetSnapshot() }

        settingsFlow.value = settingsFlow.value.copy(homeTDisplayUnit = BloodUnitKey.NMOL_L)
        testScheduler.runCurrent()
        coVerify(exactly = 1) { widgetSnapshotRepository.refreshWidgetSnapshot() }

        settingsFlow.value = settingsFlow.value.copy(hrtMode = HrtMode.FEMINIZING)
        testScheduler.runCurrent()
        coVerify(exactly = 2) { widgetSnapshotRepository.refreshWidgetSnapshot() }

        settingsFlow.value = settingsFlow.value.copy(hideReferenceRanges = true)
        testScheduler.runCurrent()
        coVerify(exactly = 3) { widgetSnapshotRepository.refreshWidgetSnapshot() }
    }
}
