package com.mkx.hrttracker.ui.main

import androidx.lifecycle.Lifecycle
import com.mkx.hrttracker.data.repository.CalibrationEstimate
import com.mkx.hrttracker.data.repository.E2EstimateRepository
import com.mkx.hrttracker.data.repository.E2State
import com.mkx.hrttracker.data.repository.HomeE2Estimate
import com.mkx.hrttracker.data.repository.HomeInputSource
import com.mkx.hrttracker.data.repository.HomeInputs
import com.mkx.hrttracker.data.repository.HomeRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkProjectionResult
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.FakeAppTimeSource
import com.mkx.hrttracker.util.TimeZoneChangeNoticeController
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/** The level and the chart's now line in the repeated hour of 2027-11-07, New York. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelFallBackHourTest {
    private val deviceZone = TimeZone.getDefault()
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(deviceZone)
    }

    @Test
    fun onTheSecondPass_theLevelAndTheNowLineAreAtTheClocksInstant() = runTest {
        // 01:30 EST, the second pass. The chart starts at 2027-11-04 00:00 EDT, 74.5 hours before.
        val clockNow = Instant.parse("2027-11-07T06:30:00Z")
        val appTimeSource = FakeAppTimeSource(LocalDateTime.of(2027, 11, 7, 0, 0))
        appTimeSource.setCurrentInstant(clockNow)
        val windowStart = LocalDateTime.of(2027, 11, 4, 0, 0).atZone(ZoneId.systemDefault()).toInstant()
        val windowHours = 17 * 24.0
        // The level equals the hours since the window start.
        val estimate = HomeE2Estimate(
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            projection = PkProjectionResult(
                windowStartEpochMillis = windowStart.toEpochMilli(),
                windowEndEpochMillis = windowStart.toEpochMilli() + (windowHours * 3_600_000).toLong(),
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
                timeH = listOf(0.0, windowHours),
                concentrations = listOf(0.0, windowHours),
                doseMarkers = emptyList(),
            ),
            bandKnots = emptyList(),
            calibration = null,
        )
        val e2EstimateRepository = mockk<E2EstimateRepository> {
            every { observeHome(any()) } returns MutableStateFlow(E2State(estimate))
            every { observeCalibration(any()) } returns MutableStateFlow(E2State<CalibrationEstimate>(null))
        }
        val homeRepository = mockk<HomeRepository> {
            every { observeHomeInputs(any(), any(), any()) } returns flowOf(
                HomeInputs(
                    activeGroups = emptyList(),
                    scheduleEntries = emptyList(),
                    antiandrogenHistoryEntries = emptyList(),
                    settings = SettingsState(),
                    latestEstradiolEntry = null,
                    latestTestosteroneEntry = null,
                    stockWarnings = emptyList(),
                    homeAnchor = null,
                    source = HomeInputSource.SNAPSHOT,
                    now = LocalDateTime.of(2027, 11, 7, 1, 30),
                )
            )
        }
        val settingsRepository = mockk<SettingsRepository> {
            every { homeLowStockSectionExpandedFlow } returns MutableStateFlow(true)
            every { homeLowStockAcknowledgedWarningStatesFlow } returns MutableStateFlow(emptyMap())
            every { homeCardLayoutFlow } returns MutableStateFlow(HomeCardLayout())
            every { settingsState } returns MutableStateFlow(SettingsState())
            coEvery { clearHomeLowStockAcknowledgedWarningStates() } returns Unit
        }
        val timeZoneChangeNoticeController = mockk<TimeZoneChangeNoticeController> {
            every { notice } returns MutableStateFlow(null)
        }

        val viewModel = MainViewModel(
            homeRepository = homeRepository,
            settingsRepository = settingsRepository,
            timeZoneChangeNoticeController = timeZoneChangeNoticeController,
            e2EstimateRepository = e2EstimateRepository,
            processLifecycleState = MutableStateFlow(Lifecycle.State.STARTED),
            appTimeSource = appTimeSource,
            defaultDispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { }
        }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(clockNow, state.clockNow)
        // `now` alone would resolve to the first pass (01:30 EDT, 73.5 h); `clockNow` puts it on EST.
        assertEquals(74.5, state.e2Chart.predictionStartXHours, 1e-3)
        assertEquals(74.5, state.e2Hero.currentValue, 1e-3)
    }
}
