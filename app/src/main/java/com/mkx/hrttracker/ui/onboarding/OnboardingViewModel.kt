package com.mkx.hrttracker.ui.onboarding

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.repository.HomeRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.UserProfileRepository
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityReconciler
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityState
import com.mkx.hrttracker.healthconnect.ReadingProblem
import com.mkx.hrttracker.healthconnect.WeightSyncCoordinator
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.personalization.WeightUnit
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val homeRepository: HomeRepository,
    private val userProfileRepository: UserProfileRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    medicationGroupRepository: MedicationGroupRepository,
    medicineRepository: MedicineRepository,
    private val weightSyncCoordinator: WeightSyncCoordinator,
    private val healthConnectCapabilityReconciler: HealthConnectCapabilityReconciler,
) : ViewModel() {

    private val mutationEvents = MutableSharedFlow<OnboardingMutationEvent>(
        replay = 1,
        extraBufferCapacity = 4,
    )

    val uiState: StateFlow<OnboardingUiState> = combine(
        settingsRepository.onboardingCompleted,
        userProfileRepository.observeProfile(),
        medicationGroupRepository.observeGroups(),
        medicineRepository.observeAllActiveOrNull(),
        settingsRepository.settingsState,
    ) { completed, profile, groups, medicines, settings ->
        OnboardingUiState(
            isLoaded = true,
            isCompleted = completed,
            userProfile = profile ?: UserProfile(),
            activeGroupCount = groups.orEmpty().count { it.archivedAt == null },
            trackedMedicineCount = medicines.orEmpty().count { it.stock.trackingEnabled },
            // Persisted reminder master state, so onboarding reflects changes made
            // elsewhere during the flow (e.g. enabling reminders in the step-4
            // group editor) instead of tracking a stale local choice.
            remindersEnabled = settings.remindersEnabled,
            healthConnectWeightSyncEnabled = settings.healthConnectWeightSyncEnabled,
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = OnboardingUiState()
        )

    val onboardingMutationEvents: SharedFlow<OnboardingMutationEvent> =
        mutationEvents.asSharedFlow()

    val healthConnectState: StateFlow<HealthConnectCapabilityState> =
        healthConnectCapabilityReconciler.state
    val isWeightSyncing: StateFlow<Boolean> = weightSyncCoordinator.isSyncing
    val healthConnectReadingProblem: StateFlow<ReadingProblem?> = weightSyncCoordinator.readingProblem

    fun completeWithRemindersEnabled(onFailure: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                settingsRepository.setRemindersEnabled(true)
                settingsRepository.setOnboardingCompleted(true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutationEvents.tryEmit(OnboardingMutationEvent.Failure(error))
                onFailure()
                return@launch
            }
            rescheduleRemindersBestEffort()
        }
    }

    suspend fun setRemindersEnabledDuringOnboarding(enabled: Boolean): Boolean {
        try {
            settingsRepository.setRemindersEnabled(enabled)
            settingsRepository.settingsState.first { settingsState ->
                settingsState.remindersEnabled == enabled
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            mutationEvents.tryEmit(OnboardingMutationEvent.Failure(error))
            return false
        }
        if (enabled) {
            rescheduleRemindersBestEffort()
        }
        return true
    }

    fun completeWithRemindersDeclined(onFailure: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                settingsRepository.setRemindersEnabled(false)
                settingsRepository.setOnboardingCompleted(true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutationEvents.tryEmit(OnboardingMutationEvent.Failure(error))
                onFailure()
            }
        }
    }

    fun setWeight(value: Double, unit: WeightUnit) = updateWeight {
        userProfileRepository.setWeight(value, unit)
    }

    /** Returns once the app shows [mode], so the next step's plan editor opens in it. */
    suspend fun setHrtModeDuringOnboarding(mode: HrtMode): Boolean {
        try {
            homeRepository.setHrtMode(mode)
            settingsRepository.settingsState.first { it.hrtMode == mode }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            mutationEvents.tryEmit(OnboardingMutationEvent.Failure(error))
            return false
        }
        return true
    }

    /** The unit switch with sync on; the sync rewrites it from Health Connect's value. */
    fun setWeightUnit(unit: WeightUnit) = updateWeight {
        userProfileRepository.setWeightUnit(unit)
        healthConnectCapabilityReconciler.requestReconcile("weight_unit_changed", sync = true)
    }

    fun clearWeight() = updateWeight { userProfileRepository.clearWeight() }

    private fun updateWeight(block: suspend () -> Unit): Deferred<Boolean> = viewModelScope.async {
        try {
            block()
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            mutationEvents.tryEmit(
                OnboardingMutationEvent.Failure(error, R.string.personalization_weight_update_failed)
            )
            false
        }
    }

    /** Called once READ weight is granted. */
    fun enableHealthConnectWeightSync() = setHealthConnectWeightSyncEnabled(true)

    fun disableHealthConnectWeightSync() = setHealthConnectWeightSyncEnabled(false)

    fun syncWeightNow() {
        healthConnectCapabilityReconciler.requestReconcile("weight_sync_now", sync = true)
    }

    private fun setHealthConnectWeightSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                if (enabled) {
                    if (!healthConnectCapabilityReconciler.enableSync()) {
                        mutationEvents.tryEmit(OnboardingMutationEvent.SyncNotTurnedOn)
                    }
                } else {
                    healthConnectCapabilityReconciler.disableSync()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutationEvents.tryEmit(
                    OnboardingMutationEvent.Failure(error, R.string.settings_update_failed)
                )
                return@launch
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeOnboardingMutationEvent() {
        mutationEvents.resetReplayCache()
    }

    private suspend fun rescheduleRemindersBestEffort() {
        try {
            medicationReminderScheduler.rescheduleAll()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Reminder alarms are reconciled again by the app lifecycle; the
            // DataStore write above is the user-visible state change.
        }
    }
}

data class OnboardingUiState(
    val isLoaded: Boolean = false,
    val isCompleted: Boolean = false,
    val userProfile: UserProfile = UserProfile(),
    val activeGroupCount: Int = 0,
    val trackedMedicineCount: Int = 0,
    val remindersEnabled: Boolean = false,
    val healthConnectWeightSyncEnabled: Boolean = false,
    val isDebugBuild: Boolean = BuildConfig.DEBUG,
) {
    val shouldShowOnboarding: Boolean
        get() = isLoaded && !isCompleted && !isDebugBuild
}

sealed class OnboardingMutationEvent {
    data class Failure(
        val error: Throwable,
        /** Shown as a toast; the weight and sync paths name what failed, like Settings. */
        @param:StringRes val messageRes: Int = R.string.onboarding_update_failed,
    ) : OnboardingMutationEvent()

    /** Turning weight sync on didn't go through, and it stays off. */
    data object SyncNotTurnedOn : OnboardingMutationEvent()
}
