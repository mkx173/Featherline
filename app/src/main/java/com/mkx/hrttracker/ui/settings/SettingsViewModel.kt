package com.mkx.hrttracker.ui.settings

import java.time.Instant
import java.io.IOException
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.AutoBackupRepository
import com.mkx.hrttracker.data.backup.BackupKeyStore
import com.mkx.hrttracker.data.backup.ScheduledBackupState
import com.mkx.hrttracker.data.backup.ScheduledBackupStore
import com.mkx.hrttracker.data.repository.BloodTestRepository
import com.mkx.hrttracker.data.repository.E2EstimateRepository
import com.mkx.hrttracker.data.repository.HomeRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.UserProfileRepository
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityReconciler
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityState
import com.mkx.hrttracker.healthconnect.ReadingProblem
import com.mkx.hrttracker.healthconnect.WeightSyncCoordinator
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.personalization.WeightUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.settings.AppLanguageOption
import com.mkx.hrttracker.model.settings.AppLockGracePeriodOption
import com.mkx.hrttracker.model.settings.DarkModeOption
import com.mkx.hrttracker.model.settings.FirstDayOfWeekOption
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.ui.security.AuthenticationPromptRequest
import com.mkx.hrttracker.util.AppDiagnosticsExportService
import com.mkx.hrttracker.util.AppDiagnosticsExportedFile
import com.mkx.hrttracker.util.AppLockSecurityManager
import com.mkx.hrttracker.util.AppTimeSnapshot
import com.mkx.hrttracker.util.AppTimeSource
import com.mkx.hrttracker.util.UPDATING_MIN_HOLD_MILLIS
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val homeRepository: HomeRepository,
    private val userProfileRepository: UserProfileRepository,
    private val bloodTestRepository: BloodTestRepository,
    private val appLockSecurityManager: AppLockSecurityManager,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    private val diagnosticsExportService: AppDiagnosticsExportService,
    private val e2EstimateRepository: E2EstimateRepository,
    private val weightSyncCoordinator: WeightSyncCoordinator,
    private val healthConnectCapabilityReconciler: HealthConnectCapabilityReconciler,
    private val scheduledBackupStore: ScheduledBackupStore,
    appTimeSource: AppTimeSource,
    private val backupKeyStore: BackupKeyStore,
    private val autoBackupRepository: AutoBackupRepository,
) : ViewModel() {
    // The app's clock, for the Backup & restore row's "Last backed up …".
    val timeSnapshot: StateFlow<AppTimeSnapshot> = appTimeSource.currentSnapshot

    // The Backup & restore row says how automatic backup is doing.
    val scheduledBackup: StateFlow<ScheduledBackupState> = scheduledBackupStore.state.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScheduledBackupState(),
    )

    private val pendingPrompt = MutableStateFlow<AuthenticationPromptRequest?>(null)

    // Tracks the intent of pendingPrompt so the success handler knows whether the
    // user authenticated to enable or to disable screen-lock protection.
    private var pendingScreenLockIntent: ScreenLockPromptIntent? = null
    private val securityErrorMessageRes = MutableStateFlow<Int?>(null)
    private val isWeightMutationInProgress = MutableStateFlow(false)

    // What the HRT mode and calibration rows keep showing while a switch of
    // the mode settles: the state before it. Null otherwise.
    private val modeBeforeSwitch = MutableStateFlow<HeldMode?>(null)
    private val weightEvents = MutableSharedFlow<WeightMutationEvent>(
        replay = 1,
        extraBufferCapacity = 4,
    )
    private val settingsEvents = MutableSharedFlow<SettingsMutationEvent>(
        replay = 1,
        extraBufferCapacity = 4,
    )
    private var nextPromptId = 0L

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsState,
        userProfileRepository.observeProfile(),
        pendingPrompt,
        securityErrorMessageRes,
        isWeightMutationInProgress,
        // The basis Home's hero title names: the status of the newest Home
        // estimate, kept until the next one lands and updated in place. The
        // first value is the current one (no start-with-null: that would
        // reach the combine after the seed and blank the row for a frame).
        e2EstimateRepository.latestHome
            .map { estimate -> estimate?.let { it.hormone to it.calibration?.adjusted } }
            .distinctUntilChanged(),
        modeBeforeSwitch,
    ) { values ->
        val settingsState = values[0] as SettingsState
        val profile = values[1] as UserProfile?
        val prompt = values[2] as AuthenticationPromptRequest?
        val errorRes = values[3] as Int?
        val weightInProgress = values[4] as Boolean
        @Suppress("UNCHECKED_CAST")
        val calibration = values[5] as Pair<PkHormone, Boolean?>?
        val held = values[6] as HeldMode?
        SettingsUiState(
            settingsState = if (held == null) settingsState else settingsState.copy(hrtMode = held.mode),
            userProfile = profile ?: UserProfile(),
            pendingPrompt = prompt,
            securityErrorMessageRes = errorRes,
            isWeightMutationInProgress = weightInProgress,
            calibrationAdjusted = if (held == null) {
                calibration.adjustedFor(settingsState.hrtMode)
            } else {
                held.calibrationAdjusted
            },
            isUpdating = held != null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        // Seeded from the estimate Home already has (stored or derived) so
        // the calibration row has its support text on the first frame; the
        // combine above waits on a Room read before its first value.
        // The settings too, so the language row doesn't show the language name before Follow system.
        initialValue = settingsRepository.settingsState.value.let { initialSettings ->
            SettingsUiState(
                settingsState = initialSettings,
                calibrationAdjusted = e2EstimateRepository.latestHome.value
                    ?.let { it.hormone to it.calibration?.adjusted }
                    .adjustedFor(initialSettings.hrtMode),
            )
        },
    )

    init {
        preloadCalibrationData()
        preloadBackupPage()
    }

    val healthConnectState: StateFlow<HealthConnectCapabilityState> =
        healthConnectCapabilityReconciler.state
    val isWeightSyncing: StateFlow<Boolean> = weightSyncCoordinator.isSyncing
    val healthConnectReadingProblem: StateFlow<ReadingProblem?> = weightSyncCoordinator.readingProblem

    /** As [clearWeight], whether it went through. */
    fun setWeight(value: Double, unit: WeightUnit) = launchWeightMutation {
        userProfileRepository.setWeight(value, unit)
    }

    /** The unit switch with sync on; the sync rewrites it from Health Connect's value. */
    fun setWeightUnit(unit: WeightUnit) {
        launchWeightMutation {
            userProfileRepository.setWeightUnit(unit)
            healthConnectCapabilityReconciler.requestReconcile("weight_unit_changed", sync = true)
        }
    }

    fun clearWeight() = launchWeightMutation {
        userProfileRepository.clearWeight()
    }

    /** Called once READ weight is granted. */
    fun enableHealthConnectWeightSync() {
        launchSettingsMutation {
            if (!healthConnectCapabilityReconciler.enableSync()) {
                weightEvents.tryEmit(WeightMutationEvent.SyncNotTurnedOn)
            }
        }
    }

    fun disableHealthConnectWeightSync() {
        launchSettingsMutation {
            // The weight and its date stay.
            healthConnectCapabilityReconciler.disableSync()
        }
    }

    fun syncWeightNow() {
        healthConnectCapabilityReconciler.requestReconcile("weight_sync_now", sync = true)
    }

    private fun launchWeightMutation(block: suspend () -> Unit): Deferred<Boolean> {
        if (isWeightMutationInProgress.value) return CompletableDeferred(false)
        isWeightMutationInProgress.value = true
        return viewModelScope.async {
            try {
                block()
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                weightEvents.tryEmit(WeightMutationEvent.Failure(error))
                false
            } finally {
                isWeightMutationInProgress.value = false
            }
        }
    }

    fun setDarkModeOption(option: DarkModeOption) {
        launchSettingsMutation {
            settingsRepository.setDarkModeOption(option)
        }
    }

    /**
     * The switch as Home shows a logged dose: the updating indicator, and the
     * rows on the state before it, until the new mode's estimate has landed
     * and no sooner than [UPDATING_MIN_HOLD_MILLIS], so the mode and the
     * calibration status change together as the indicator leaves. It waits for
     * the database first, which that estimate is read from, and its result,
     * whether the mode was switched, is there before the estimate.
     */
    fun setHrtMode(mode: HrtMode): Deferred<Boolean> {
        val switched = CompletableDeferred<Boolean>()
        launchSettingsMutation {
            try {
                homeRepository.awaitDatabase()
                val shown = uiState.value
                if (shown.isUpdating || mode == shown.settingsState.hrtMode) return@launchSettingsMutation
                modeBeforeSwitch.value = HeldMode(shown.settingsState.hrtMode, shown.calibrationAdjusted)
                val minHold = viewModelScope.launch { delay(UPDATING_MIN_HOLD_MILLIS) }
                try {
                    homeRepository.setHrtMode(mode)
                    switched.complete(true)
                    // ponytail: a fixed limit, for a run that fails or an estimate nothing
                    // derives; the worker's give-up signal if the limit shows on a device.
                    withTimeoutOrNull(MODE_SWITCH_MAX_HOLD_MILLIS) {
                        e2EstimateRepository.latestHome.first { estimate -> estimate?.hormone == mode.primaryHormone }
                    }
                    minHold.join()
                } finally {
                    minHold.cancel()
                    modeBeforeSwitch.value = null
                }
            } finally {
                // Unless it was switched.
                switched.complete(false)
            }
        }
        return switched
    }

    fun setAdaptiveColorEnabled(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setAdaptiveColorEnabled(enabled)
        }
    }

    fun setPureBlackEnabled(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setPureBlackEnabled(enabled)
        }
    }

    fun setHazeBlurEnabled(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setHazeBlurEnabled(enabled)
        }
    }

    fun setClassicNavigationBarEnabled(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setClassicNavigationBarEnabled(enabled)
        }
    }

    fun setShowArchivedGroupRecords(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setShowArchivedGroupRecords(enabled)
        }
    }

    fun setHideReferenceRanges(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setHideReferenceRanges(enabled)
        }
    }

    fun setHideMedicationDetails(hidden: Boolean) {
        launchSettingsMutation {
            settingsRepository.setHideMedicationDetails(hidden)
            // Reminders on screen show or hide their medications too, reposted silently.
            withContext(NonCancellable) {
                runReminderSideEffectBestEffort {
                    medicationReminderScheduler.refreshDoseReminderNotifications()
                }
            }
        }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            // Startup reconciles if the process dies before the reschedule; it outlives Settings.
            var reconcileMark: MedicationReminderScheduler.ReconcileMark? = null
            runReminderSideEffectBestEffort {
                reconcileMark = medicationReminderScheduler.markReconcilePending()
            }
            try {
                settingsRepository.setRemindersEnabled(enabled)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                settingsEvents.tryEmit(SettingsMutationEvent.Failure(error))
                return@launch
            } finally {
                reconcileMark?.committed()
            }
            withContext(NonCancellable) {
                runReminderSideEffectBestEffort {
                    medicationReminderScheduler.rescheduleAll()
                }
            }
        }
    }

    /** Dismiss, Open App info or [forever] "Don’t remind me again" on Dose reminders' failure sheet. */
    fun dismissChecks(forever: Boolean) {
        viewModelScope.launch {
            dismissPermissionChecks(medicationReminderScheduler, scheduledBackupStore, hideReminders = forever)
        }
    }

    /** Every plan's alerts move to the new repeats: each armed alarm is armed again. */
    fun setReminderRepeats(repeats: ReminderRepeats) {
        launchSettingsMutation {
            settingsRepository.setReminderRepeats(repeats)
            withContext(NonCancellable) {
                runReminderSideEffectBestEffort {
                    medicationReminderScheduler.rescheduleAll()
                }
            }
        }
    }

    /** Null follows the system. */
    fun setAppLanguageOption(option: AppLanguageOption?) {
        settingsRepository.setAppLanguageOption(option)
    }

    fun setFirstDayOfWeekOption(option: FirstDayOfWeekOption) {
        launchSettingsMutation {
            settingsRepository.setFirstDayOfWeekOption(option)
        }
    }

    fun setAppLockGracePeriodOption(option: AppLockGracePeriodOption) {
        launchSettingsMutation {
            settingsRepository.setAppLockGracePeriodOption(option)
        }
    }

    fun setHideScreenContentEnabled(enabled: Boolean) {
        launchSettingsMutation {
            settingsRepository.setHideScreenContentEnabled(enabled)
        }
    }

    fun onScreenLockProtectionToggle(enabled: Boolean) {
        if (enabled == uiState.value.settingsState.screenLockProtectionEnabled) {
            return
        }

        val availabilityError = appLockSecurityManager.availabilityErrorMessageRes()
        if (availabilityError != null) {
            // If biometrics are unavailable, gracefully fall back: enable cannot
            // proceed (surface the error). Disable can still proceed without auth
            // because the device cannot prompt — preserves the recovery path.
            if (enabled) {
                securityErrorMessageRes.value = availabilityError
                pendingPrompt.value = null
                pendingScreenLockIntent = null
                return
            }
            launchSettingsMutation {
                settingsRepository.setScreenLockProtectionEnabled(false)
                securityErrorMessageRes.value = null
                pendingPrompt.value = null
                pendingScreenLockIntent = null
            }
            return
        }

        securityErrorMessageRes.value = null
        pendingScreenLockIntent = if (enabled) {
            ScreenLockPromptIntent.ENABLE
        } else {
            ScreenLockPromptIntent.DISABLE
        }
        pendingPrompt.value = AuthenticationPromptRequest(
            id = ++nextPromptId,
            titleRes = if (enabled) {
                R.string.enable_screen_lock_prompt_title
            } else {
                R.string.disable_screen_lock_prompt_title
            },
            subtitleRes = if (enabled) {
                R.string.enable_screen_lock_prompt_subtitle
            } else {
                R.string.disable_screen_lock_prompt_subtitle
            },
        )
    }

    fun onScreenLockProtectionAuthenticated() {
        pendingPrompt.value = null
        // None after process death: a redelivered result can't say what it was for.
        val intent = pendingScreenLockIntent ?: return
        pendingScreenLockIntent = null
        launchSettingsMutation {
            when (intent) {
                ScreenLockPromptIntent.ENABLE -> {
                    settingsRepository.setScreenLockProtectionEnabled(true)
                    settingsRepository.setHideScreenContentEnabled(true)
                }

                ScreenLockPromptIntent.DISABLE -> {
                    settingsRepository.setScreenLockProtectionEnabled(false)
                }
            }
            securityErrorMessageRes.value = null
        }
    }

    fun onScreenLockProtectionPromptError(errorCode: Int) {
        pendingPrompt.value = null
        pendingScreenLockIntent = null
        securityErrorMessageRes.value = appLockSecurityManager.promptErrorMessageRes(errorCode)
    }

    // Clears the security error after it has been surfaced as a toast so it
    // doesn't re-trigger on recomposition or configuration change.
    fun consumeSecurityError() {
        securityErrorMessageRes.value = null
    }

    private enum class ScreenLockPromptIntent { ENABLE, DISABLE }

    val weightMutationEvents: SharedFlow<WeightMutationEvent> = weightEvents.asSharedFlow()
    val settingsMutationEvents: SharedFlow<SettingsMutationEvent> = settingsEvents.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeWeightMutationEvent() {
        weightEvents.resetReplayCache()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeSettingsMutationEvent() {
        settingsEvents.resetReplayCache()
    }

    fun diagnosticsExportFileName(): String {
        return diagnosticsExportService.buildExportFileName()
    }

    suspend fun exportDiagnosticLogs(
        destinationUri: Uri,
    ): AppDiagnosticsExportedFile {
        return diagnosticsExportService.exportLogs(destinationUri = destinationUri)
    }

    private fun preloadCalibrationData() {
        viewModelScope.launch {
            runCatching {
                bloodTestRepository.getPanels()
                bloodTestRepository.preloadActiveCustomAnalytes()
            }
        }
    }

    // As calibration's: starts the reads the Backup & restore page waits on (the key, and
    // automatic backup's state and folder), so it opens with no spinner.
    private fun preloadBackupPage() {
        backupKeyStore.keyState
        autoBackupRepository.loaded
    }

    private fun launchSettingsMutation(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                settingsEvents.tryEmit(SettingsMutationEvent.Failure(error))
            }
        }
    }

    private suspend fun runReminderSideEffectBestEffort(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: CancellationException) {
            // Still active, it was the step's own failure, not a cancel: best effort goes on.
            currentCoroutineContext().ensureActive()
        } catch (_: Exception) {
            // Reminder alarms are reconciled again by lifecycle
            // hooks; the settings DataStore write above is the user-visible change.
        }
    }
}

data class SettingsUiState(
    val settingsState: SettingsState = SettingsState(),
    val userProfile: UserProfile = UserProfile(),
    val pendingPrompt: AuthenticationPromptRequest? = null,
    val securityErrorMessageRes: Int? = null,
    val isWeightMutationInProgress: Boolean = false,
    /**
     * The basis Home's hero title names: null until a Home estimate for the
     * HRT mode with a calibration status exists.
     */
    val calibrationAdjusted: Boolean? = null,
    /** A switch of the HRT mode is settling: its rows show the state before it. */
    val isUpdating: Boolean = false,
)

private data class HeldMode(val mode: HrtMode, val calibrationAdjusted: Boolean?)

/** The status of an estimate for [mode]'s hormone; null for the other hormone's, left from before a switch or a restore. */
private fun Pair<PkHormone, Boolean?>?.adjustedFor(mode: HrtMode): Boolean? =
    this?.takeIf { (hormone, _) -> hormone == mode.primaryHormone }?.second

private const val MODE_SWITCH_MAX_HOLD_MILLIS = 10_000L

sealed class WeightMutationEvent {
    data class Failure(val error: Throwable) : WeightMutationEvent()

    /** Health Connect was too slow for sync to be turned on: it stays off. */
    data object SyncNotTurnedOn : WeightMutationEvent()
}

sealed class SettingsMutationEvent {
    data class Failure(val error: Throwable) : SettingsMutationEvent()
}

/**
 * Dismiss or Open App info on either failure sheet: clears both lines, reminders' and backup's,
 * until a newer failure, as Home has one icon for both. "Don’t remind me again" does that and
 * hides its own sheet's line for good: [hideReminders] or [hideBackup], never both.
 */
internal suspend fun dismissPermissionChecks(
    scheduler: MedicationReminderScheduler,
    backupStore: ScheduledBackupStore,
    hideReminders: Boolean = false,
    hideBackup: Boolean = false,
    now: Instant = Instant.now(),
) {
    scheduler.dismissDeliveryFailure(now, forever = hideReminders)
    try {
        backupStore.dismissCheck(now, forever = hideBackup)
    } catch (error: IOException) {
        // The backup line stays; the reminders' is cleared.
        AppDiagnosticsLogger().warning("SettingsViewModel", "dismiss_checks_backup_failed", error)
    }
}
