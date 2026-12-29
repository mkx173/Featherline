package com.mkx.hrttracker.ui.onboarding

import com.mkx.hrttracker.data.repository.HomeRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.UserProfileRepository
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.personalization.WeightUnit
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityReconciler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
    private val settingsRepository: SettingsRepository = mockk()
    private val homeRepository: HomeRepository = mockk(relaxed = true)
    private val userProfileRepository: UserProfileRepository = mockk()
    private val medicationGroupRepository: MedicationGroupRepository = mockk()
    private val medicineRepository: MedicineRepository = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk()
    private val dispatcher = StandardTestDispatcher()
    private val settingsState = MutableStateFlow(SettingsState(remindersEnabled = false))
    private var autoPublishSettingsState = true

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settingsState.value = SettingsState(remindersEnabled = false)
        autoPublishSettingsState = true
        every { settingsRepository.settingsState } returns settingsState
        every { settingsRepository.onboardingCompleted } returns flowOf(false)
        every { userProfileRepository.observeProfile() } returns flowOf(null)
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        every { medicineRepository.observeAllActiveOrNull() } returns flowOf(emptyList())
        coEvery { settingsRepository.setRemindersEnabled(any()) } coAnswers {
            if (autoPublishSettingsState) {
                settingsState.value = settingsState.value.copy(remindersEnabled = firstArg())
            }
        }
        coEvery { settingsRepository.setOnboardingCompleted(any()) } just Runs
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } just Runs
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Onboarding has left by then: only the callback brings it back.
    @Test
    fun complete_callsOnFailure_onlyWhenTheWriteFails() = runTest {
        val viewModel = createViewModel()
        val failures = mutableListOf<String>()
        viewModel.completeWithRemindersEnabled { failures += "enabled" }
        viewModel.completeWithRemindersDeclined { failures += "declined" }
        advanceUntilIdle()
        assertEquals(emptyList<String>(), failures)

        coEvery { settingsRepository.setOnboardingCompleted(any()) } throws java.io.IOException("disk")
        viewModel.completeWithRemindersEnabled { failures += "enabled" }
        viewModel.completeWithRemindersDeclined { failures += "declined" }
        advanceUntilIdle()
        assertEquals(listOf("enabled", "declined"), failures)
    }

    @Test
    fun setRemindersEnabledDuringOnboarding_enablesMasterSwitchWithoutCompletingOnboarding() =
        runTest {
            val viewModel = createViewModel()

            viewModel.setRemindersEnabledDuringOnboarding(true)
            advanceUntilIdle()

            coVerify(exactly = 1) { settingsRepository.setRemindersEnabled(true) }
            coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
            coVerify(exactly = 0) { settingsRepository.setOnboardingCompleted(any()) }
        }

    @Test
    fun setRemindersEnabledDuringOnboarding_disablesMasterSwitchWithoutRescheduling() = runTest {
        val viewModel = createViewModel()

        viewModel.setRemindersEnabledDuringOnboarding(false)
        advanceUntilIdle()

        coVerify(exactly = 1) { settingsRepository.setRemindersEnabled(false) }
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
        coVerify(exactly = 0) { settingsRepository.setOnboardingCompleted(any()) }
    }

    @Test
    fun setRemindersEnabledDuringOnboarding_waitsForSharedStateBeforeReturning() = runTest {
        val viewModel = createViewModel()
        autoPublishSettingsState = false
        var returned = false

        launch {
            viewModel.setRemindersEnabledDuringOnboarding(true)
            returned = true
        }
        advanceUntilIdle()

        assertFalse(returned)

        settingsState.value = settingsState.value.copy(remindersEnabled = true)
        advanceUntilIdle()

        assertTrue(returned)
    }

    @Test
    fun setRemindersEnabledDuringOnboardingFailureEmitsMutationEventAndReturnsFalse() = runTest {
        val viewModel = createViewModel()
        val failure = IllegalStateException("settings write failed")
        coEvery { settingsRepository.setRemindersEnabled(true) } throws failure
        val event = backgroundScope.async { viewModel.onboardingMutationEvents.first() }

        val result = viewModel.setRemindersEnabledDuringOnboarding(true)
        advanceUntilIdle()

        assertFalse(result)
        val failureEvent = event.await() as OnboardingMutationEvent.Failure
        assertSame(failure, failureEvent.error)
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun setRemindersEnabledDuringOnboardingRethrowsSchedulerCancellation() = runTest {
        val viewModel = createViewModel()
        val cancellation = CancellationException("scheduler cancelled")
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } throws cancellation

        try {
            viewModel.setRemindersEnabledDuringOnboarding(true)
            fail("Expected scheduler cancellation to be rethrown.")
        } catch (error: CancellationException) {
            assertSame(cancellation, error)
        }
    }

    @Test
    fun setWeightFailureEmitsMutationEvent() = runTest {
        val viewModel = createViewModel()
        val failure = IllegalStateException("weight write failed")
        coEvery {
            userProfileRepository.setWeight(72.0, WeightUnit.KILOGRAMS, any())
        } throws failure
        val event = backgroundScope.async { viewModel.onboardingMutationEvents.first() }

        viewModel.setWeight(72.0, WeightUnit.KILOGRAMS)
        advanceUntilIdle()

        val failureEvent = event.await() as OnboardingMutationEvent.Failure
        assertSame(failure, failureEvent.error)
    }

    @Test
    fun weightSyncThatDoesNotTurnOn_saysSo() = runTest {
        val viewModel = createViewModel()
        coEvery { healthConnectCapabilityReconciler.enableSync() } returns false
        val event = backgroundScope.async { viewModel.onboardingMutationEvents.first() }

        viewModel.enableHealthConnectWeightSync()
        advanceUntilIdle()

        assertEquals(OnboardingMutationEvent.SyncNotTurnedOn, event.await())
    }

    @Test
    fun setWeightUnit_convertsTheStoredWeight_thenForcesASync() = runTest {
        val viewModel = createViewModel()
        coEvery { userProfileRepository.setWeightUnit(WeightUnit.POUNDS, any()) } just Runs

        viewModel.setWeightUnit(WeightUnit.POUNDS)
        advanceUntilIdle()

        coVerify(exactly = 1) { userProfileRepository.setWeightUnit(WeightUnit.POUNDS, any()) }
        verify(exactly = 1) { healthConnectCapabilityReconciler.requestReconcile("weight_unit_changed", true) }
    }

    @Test
    fun setWeightUnit_reportsAFailure_andDoesNotSync() = runTest {
        val viewModel = createViewModel()
        val failure = IllegalStateException("weight write failed")
        coEvery { userProfileRepository.setWeightUnit(WeightUnit.POUNDS, any()) } throws failure
        val event = backgroundScope.async { viewModel.onboardingMutationEvents.first() }

        viewModel.setWeightUnit(WeightUnit.POUNDS)
        advanceUntilIdle()

        assertSame(failure, (event.await() as OnboardingMutationEvent.Failure).error)
        verify(exactly = 0) { healthConnectCapabilityReconciler.requestReconcile(any(), any()) }
    }

    @Test
    fun uiState_countsMedicinesWithStockTrackingEnabled() = runTest {
        every { medicineRepository.observeAllActiveOrNull() } returns flowOf(
            listOf(
                medicine(trackingEnabled = true),
                medicine(trackingEnabled = false),
            )
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.trackedMedicineCount)
    }

    @Test
    fun uiState_loadsBeforeMedicineRepositoryEmitsActiveMedicines() = runTest {
        every { medicineRepository.observeAllActiveOrNull() } returns flowOf(null)

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isLoaded)
        assertEquals(0, viewModel.uiState.value.trackedMedicineCount)
    }

    @Test
    fun uiState_showsOnboardingWhenLoadedAndIncompleteInNonDebugBuild() {
        val state = OnboardingUiState(
            isLoaded = true,
            isCompleted = false,
            isDebugBuild = false,
        )

        assertTrue(state.shouldShowOnboarding)
    }

    @Test
    fun uiState_hidesOnboardingWhenLoadedAndIncompleteInDebugBuild() {
        val state = OnboardingUiState(
            isLoaded = true,
            isCompleted = false,
            isDebugBuild = true,
        )

        assertFalse(state.shouldShowOnboarding)
    }

    @Test
    fun setHrtModeDuringOnboarding_writesThroughHome_andWaitsForTheSharedState() = runTest {
        val viewModel = createViewModel()
        var result: Boolean? = null

        launch { result = viewModel.setHrtModeDuringOnboarding(HrtMode.MASCULINIZING) }
        advanceUntilIdle()

        coVerify(exactly = 1) { homeRepository.setHrtMode(HrtMode.MASCULINIZING) }
        coVerify(exactly = 0) { settingsRepository.setHrtMode(any()) }
        assertNull(result)

        settingsState.value = settingsState.value.copy(hrtMode = HrtMode.MASCULINIZING)
        advanceUntilIdle()

        assertEquals(true, result)
    }

    @Test
    fun setHrtModeDuringOnboardingFailureEmitsMutationEventAndReturnsFalse() = runTest {
        val viewModel = createViewModel()
        val failure = IllegalStateException("settings write failed")
        coEvery { homeRepository.setHrtMode(any()) } throws failure
        val event = backgroundScope.async { viewModel.onboardingMutationEvents.first() }

        val result = viewModel.setHrtModeDuringOnboarding(HrtMode.MASCULINIZING)
        advanceUntilIdle()

        assertFalse(result)
        assertSame(failure, (event.await() as OnboardingMutationEvent.Failure).error)
    }

    private fun createViewModel(): OnboardingViewModel {
        return OnboardingViewModel(
            settingsRepository = settingsRepository,
            homeRepository = homeRepository,
            userProfileRepository = userProfileRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicationGroupRepository = medicationGroupRepository,
            medicineRepository = medicineRepository,
            weightSyncCoordinator = mockk(relaxed = true),
            healthConnectCapabilityReconciler = healthConnectCapabilityReconciler,
        )
    }

    private val healthConnectCapabilityReconciler: HealthConnectCapabilityReconciler = mockk(relaxed = true)

    private fun medicine(trackingEnabled: Boolean): Medicine {
        val uuid = UUID.randomUUID()
        val preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0)
        return Medicine(
            uuid = uuid,
            selection = MedicineSelection.Catalog(MedicationKey.ESTRADIOL),
            category = MedicationCategory.ESTRADIOL,
            preparation = preparation,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.ESTRADIOL, preparation),
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
            archivedAt = null,
            displayDoseUnit = MedicineDisplayDoseUnit.MG,
            stock = MedicineStock(trackingEnabled = trackingEnabled),
        )
    }
}
