package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.StopScrollingOffScreen
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.ScheduledBackupState
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityState
import com.mkx.hrttracker.healthconnect.ReadingProblem
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.personalization.WeightUnit
import com.mkx.hrttracker.model.settings.AppLanguageOption
import com.mkx.hrttracker.model.settings.AppLockGracePeriodOption
import com.mkx.hrttracker.model.settings.DarkModeOption
import com.mkx.hrttracker.model.settings.FirstDayOfWeekOption
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.canScheduleExactAlarms
import com.mkx.hrttracker.reminder.rememberReminderCapabilityReconciler
import com.mkx.hrttracker.reminder.ReminderCheck
import com.mkx.hrttracker.reminder.reminderCheck
import com.mkx.hrttracker.ui.components.SplitSwitchListItem
import com.mkx.hrttracker.ui.components.AccessDenial
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.CheckPermissionsSheet
import com.mkx.hrttracker.ui.components.ExactAlarmSheet
import com.mkx.hrttracker.ui.components.FollowAccessDenial
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenuItem
import com.mkx.hrttracker.ui.components.labelRes
import com.mkx.hrttracker.ui.components.PreferenceMenuListItem
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.ScrollToTopSignalEffect
import com.mkx.hrttracker.ui.components.TopUpdatingIndicator
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.isHazeBlurSupported
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.rememberAccessDenials
import com.mkx.hrttracker.ui.components.shortLabelRes
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.security.AppAuthenticationPromptEffect
import com.mkx.hrttracker.ui.security.AppLockViewModel
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.LocalAppLanguageFollowsSystem
import com.mkx.hrttracker.util.rememberAppLocale
import java.time.Instant
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    scrollToTopSignal: Int = 0,
    onCalibrationClick: () -> Unit = {},
    onBackupRestoreClick: () -> Unit = {},
    onWidgetsClick: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    appLockViewModel: AppLockViewModel = hiltViewModel(
        viewModelStoreOwner = LocalActivity.current as ComponentActivity
    ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scheduledBackup by viewModel.scheduledBackup.collectAsStateWithLifecycle()
    val timeSnapshot by viewModel.timeSnapshot.collectAsStateWithLifecycle()
    val settingsState = uiState.settingsState
    val context = LocalContext.current
    // The app swaps UI language in place via composition locals (see
    // MainActivity) without recreating the Activity, so LocalContext.current is
    // rebuilt on a language change. The long-lived LaunchedEffect(viewModel)
    // toast collectors below never restart, so they must read the latest
    // localized context at emit time rather than capturing a context / a
    // pre-resolved string from the composition that first launched them.
    val latestContext by rememberUpdatedState(context)
    val activity = LocalActivity.current
    val coroutineScope = rememberCoroutineScope()
    val reminderCapabilityReconciler = rememberReminderCapabilityReconciler()
    val reminderCapabilityState by reminderCapabilityReconciler.state.collectAsStateWithLifecycle()
    val hasNotificationAccess = reminderCapabilityState.hasNotificationAccess
    var isReminderEnablePending by rememberSaveable { mutableStateOf(false) }
    // As the Health Connect switch's: lives until access returns or the app restarts.
    val accessDenials = rememberAccessDenials()
    val notificationAccessDenial = accessDenials.notifications
    FollowAccessDenial(
        denial = notificationAccessDenial,
        hasAccess = hasNotificationAccess,
        onAccessAllowed = {
            isReminderEnablePending = true
            viewModel.setRemindersEnabled(true)
        },
    )
    val reminderSupportState = resolveSettingsReminderSupportState(
        hasNotificationAccess = reminderCapabilityState.hasNotificationAccess,
        hasExactAlarmAccess = reminderCapabilityState.hasExactAlarmAccess,
        remindersEnabled = settingsState.remindersEnabled,
        isReminderEnablePending = isReminderEnablePending,
        isNotificationAccessDenied = notificationAccessDenial.isDenied,
    )
    val reminderDeliveryHealth by reminderCapabilityReconciler.deliveryHealth.collectAsStateWithLifecycle()
    val reminderCheck = reminderCheck(
        remindersOn = (settingsState.remindersEnabled || isReminderEnablePending) && hasNotificationAccess,
        hasExactAlarmAccess = reminderCapabilityState.hasExactAlarmAccess,
        health = reminderDeliveryHealth,
    )
    var isDiagnosticsExportInProgress by rememberSaveable { mutableStateOf(false) }
    val reminderNotificationsUnavailableMessage =
        stringResource(R.string.settings_reminders_notifications_unavailable)
    LaunchedEffect(uiState.securityErrorMessageRes) {
        val messageRes = uiState.securityErrorMessageRes ?: return@LaunchedEffect
        Toast.makeText(latestContext, latestContext.getString(messageRes), Toast.LENGTH_LONG).show()
        viewModel.consumeSecurityError()
    }
    LaunchedEffect(viewModel) {
        viewModel.weightMutationEvents.collect { event ->
            when (event) {
                is WeightMutationEvent.Failure -> {
                    Toast.makeText(
                        latestContext,
                        latestContext.getString(R.string.personalization_weight_update_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                WeightMutationEvent.SyncNotTurnedOn -> {
                    Toast.makeText(
                        latestContext,
                        latestContext.getString(R.string.health_connect_status_sync_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            viewModel.consumeWeightMutationEvent()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.settingsMutationEvents.collect { event ->
            when (event) {
                is SettingsMutationEvent.Failure -> {
                    // A pending enable whose write failed must not keep the
                    // reminders switch drawn on.
                    isReminderEnablePending = false
                    Toast.makeText(
                        latestContext,
                        latestContext.getString(R.string.settings_update_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            viewModel.consumeSettingsMutationEvent()
        }
    }
    val diagnosticsExportSuccessMessage =
        stringResource(R.string.settings_diagnostics_export_success)
    val diagnosticsExportFailedMessage = stringResource(R.string.settings_diagnostics_export_failed)
    val healthConnectState by viewModel.healthConnectState.collectAsStateWithLifecycle()
    val isWeightSyncing by viewModel.isWeightSyncing.collectAsStateWithLifecycle()
    val healthConnectReadingProblem by viewModel.healthConnectReadingProblem.collectAsStateWithLifecycle()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        isReminderEnablePending = isGranted
        notificationAccessDenial.isDenied = !isGranted
        reminderCapabilityReconciler.requestReconcile("settings_notification_permission_result")
        viewModel.setRemindersEnabled(isGranted)
    }
    val exactAlarmAccessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        reminderCapabilityReconciler.requestReconcile("settings_exact_alarm_result")
    }
    val diagnosticsExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DIAGNOSTICS_EXPORT_MIME_TYPE)
    ) { destinationUri ->
        if (
            destinationUri == null ||
            isDiagnosticsExportInProgress ||
            !BuildConfig.DEBUG
        ) {
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            isDiagnosticsExportInProgress = true
            try {
                viewModel.exportDiagnosticLogs(destinationUri)
                Toast.makeText(
                    context,
                    diagnosticsExportSuccessMessage,
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    diagnosticsExportFailedMessage,
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                isDiagnosticsExportInProgress = false
            }
        }
    }

    LaunchedEffect(settingsState.remindersEnabled, hasNotificationAccess) {
        if (settingsState.remindersEnabled || !hasNotificationAccess) {
            isReminderEnablePending = false
        }
    }

    // Below API 30 the toggle's PIN screen stops MainActivity: tell the app lock it isn't a leave.
    val togglePromptId = uiState.pendingPrompt?.id
    DisposableEffect(togglePromptId) {
        if (togglePromptId != null) {
            appLockViewModel.onOtherPromptStarted()
        }
        onDispose {
            if (togglePromptId != null) {
                appLockViewModel.onOtherPromptEnded(succeeded = false)
            }
        }
    }
    AppAuthenticationPromptEffect(
        request = uiState.pendingPrompt,
        onAuthenticated = {
            appLockViewModel.onOtherPromptEnded(succeeded = true)
            viewModel.onScreenLockProtectionAuthenticated()
        },
        onError = { errorCode ->
            appLockViewModel.onOtherPromptEnded(succeeded = false)
            viewModel.onScreenLockProtectionPromptError(errorCode)
        },
    )

    val onRemindersEnabledChange = { enabled: Boolean ->
        if (!enabled) {
            isReminderEnablePending = false
            viewModel.setRemindersEnabled(false)
        } else {
            when (
                reminderEnableStep(
                    sdkInt = Build.VERSION.SDK_INT,
                    hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED,
                    areNotificationsEnabled = NotificationManagerCompat.from(context)
                        .areNotificationsEnabled(),
                )
            ) {
                // Denied for good, Android answers at once with no dialog: a denial all the same.
                ReminderEnableStep.REQUEST_PERMISSION ->
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)

                ReminderEnableStep.ASK_TO_ALLOW_IN_SETTINGS -> {
                    notificationAccessDenial.isDenied = true
                    // The message shows once the reconciler sees access is gone, as after a denial.
                    reminderCapabilityReconciler.requestReconcile("settings_notifications_blocked")
                }
                ReminderEnableStep.ENABLE -> {
                    isReminderEnablePending = true
                    viewModel.setRemindersEnabled(true)
                }
            }
        }
    }
    val onOpenNotificationSettings = {
        val opened = notificationAccessDenial.openSettings(
            context,
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
        if (!opened) {
            Toast.makeText(context, reminderNotificationsUnavailableMessage, Toast.LENGTH_SHORT).show()
        }
    }

    SettingsScreenContent(
        uiState = uiState,
        hasNotificationAccess = hasNotificationAccess,
        reminderSupportState = reminderSupportState,
        isReminderEnablePending = isReminderEnablePending,
        reminderCheck = reminderCheck,
        onHideExactAlarmLine = reminderCapabilityReconciler::hideExactAlarmLine,
        onDismissChecks = viewModel::dismissChecks,
        onWeightSave = { value, unit -> viewModel.setWeight(value, unit).await() },
        onWeightUnitChange = viewModel::setWeightUnit,
        onWeightClear = { viewModel.clearWeight().await() },
        healthConnectState = healthConnectState,
        isWeightSyncing = isWeightSyncing,
        healthConnectReadingProblem = healthConnectReadingProblem,
        onWeightSyncEnable = viewModel::enableHealthConnectWeightSync,
        onWeightSyncDisable = viewModel::disableHealthConnectWeightSync,
        onWeightSyncNow = viewModel::syncWeightNow,
        onRemindersEnabledChange = onRemindersEnabledChange,
        onReminderRepeatsChange = viewModel::setReminderRepeats,
        onOpenNotificationSettings = onOpenNotificationSettings,
        healthConnectDenial = accessDenials.healthConnect,
        onRequestExactAlarmAccess = {
            requestExactAlarmAccess(context, exactAlarmAccessLauncher::launch)
        },
        onScreenLockProtectionToggle = viewModel::onScreenLockProtectionToggle,
        onAppLockGracePeriodOptionChange = viewModel::setAppLockGracePeriodOption,
        onHideScreenContentEnabledChange = viewModel::setHideScreenContentEnabled,
        onAppLanguageOptionChange = viewModel::setAppLanguageOption,
        onFirstDayOfWeekOptionChange = viewModel::setFirstDayOfWeekOption,
        onDarkModeOptionChange = viewModel::setDarkModeOption,
        onHrtModeChange = { mode -> viewModel.setHrtMode(mode).await() },
        onAdaptiveColorEnabledChange = viewModel::setAdaptiveColorEnabled,
        onPureBlackEnabledChange = viewModel::setPureBlackEnabled,
        onHazeBlurEnabledChange = viewModel::setHazeBlurEnabled,
        onClassicNavigationBarEnabledChange = viewModel::setClassicNavigationBarEnabled,
        onShowArchivedGroupRecordsChange = viewModel::setShowArchivedGroupRecords,
        onHideReferenceRangesChange = viewModel::setHideReferenceRanges,
        onHideMedicationDetailsChange = viewModel::setHideMedicationDetails,
        onOpenWidgetSettings = onWidgetsClick,
        onBackupRestoreClick = onBackupRestoreClick,
        scheduledBackup = scheduledBackup,
        now = timeSnapshot.instant(),
        showDiagnosticsExport = BuildConfig.DEBUG,
        onExportDiagnosticLogsClick = {
            if (!isDiagnosticsExportInProgress && BuildConfig.DEBUG) {
                try {
                    diagnosticsExportLauncher.launch(viewModel.diagnosticsExportFileName())
                } catch (_: Exception) {
                    Toast.makeText(
                        context,
                        diagnosticsExportFailedMessage,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        onCalibrationClick = onCalibrationClick,
        scrollToTopSignal = scrollToTopSignal,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreenContent(
    modifier: Modifier = Modifier,
    uiState: SettingsUiState,
    hasNotificationAccess: Boolean,
    reminderSupportState: SettingsReminderSupportState,
    isReminderEnablePending: Boolean = false,
    /** Why Dose reminders' line says "Check permissions", if it does. */
    reminderCheck: ReminderCheck = ReminderCheck.NONE,
    /** "Don’t remind me again" on the exact-alarm sheet. */
    onHideExactAlarmLine: () -> Unit = {},
    /** Dismiss, Open App info, or "Don’t remind me again" ([forever]) on the reminders failure sheet. */
    onDismissChecks: (forever: Boolean) -> Unit = {},
    /** This, [onWeightClear] and [onHrtModeChange] return whether it went through: their sheets wait. */
    onWeightSave: suspend (Double, WeightUnit) -> Boolean,
    onWeightClear: suspend () -> Boolean,
    onWeightUnitChange: (WeightUnit) -> Unit = {},
    healthConnectState: HealthConnectCapabilityState = HealthConnectCapabilityState(),
    isWeightSyncing: Boolean = false,
    healthConnectReadingProblem: ReadingProblem? = null,
    onWeightSyncEnable: () -> Unit = {},
    onWeightSyncDisable: () -> Unit = {},
    onWeightSyncNow: () -> Unit = {},
    onRemindersEnabledChange: (Boolean) -> Unit,
    onReminderRepeatsChange: (ReminderRepeats) -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    /** The weight sheet's Health Connect denial; the app's, from [rememberAccessDenials]. */
    healthConnectDenial: AccessDenial = remember { AccessDenial() },
    onRequestExactAlarmAccess: () -> Unit,
    onScreenLockProtectionToggle: (Boolean) -> Unit,
    onAppLockGracePeriodOptionChange: (AppLockGracePeriodOption) -> Unit,
    onHideScreenContentEnabledChange: (Boolean) -> Unit,
    // Null follows the system.
    onAppLanguageOptionChange: (AppLanguageOption?) -> Unit,
    onFirstDayOfWeekOptionChange: (FirstDayOfWeekOption) -> Unit,
    onDarkModeOptionChange: (DarkModeOption) -> Unit,
    onHrtModeChange: suspend (HrtMode) -> Boolean = { true },
    onAdaptiveColorEnabledChange: (Boolean) -> Unit,
    onPureBlackEnabledChange: (Boolean) -> Unit,
    onHazeBlurEnabledChange: (Boolean) -> Unit,
    onClassicNavigationBarEnabledChange: (Boolean) -> Unit,
    onShowArchivedGroupRecordsChange: (Boolean) -> Unit,
    onHideReferenceRangesChange: (Boolean) -> Unit,
    onHideMedicationDetailsChange: (Boolean) -> Unit,
    onOpenWidgetSettings: () -> Unit,
    onBackupRestoreClick: () -> Unit,
    // Automatic backup's state, for the Backup & restore row's line.
    scheduledBackup: ScheduledBackupState = ScheduledBackupState(),
    now: Instant = Instant.now(),
    showDiagnosticsExport: Boolean,
    onExportDiagnosticLogsClick: () -> Unit,
    onCalibrationClick: () -> Unit,
    scrollToTopSignal: Int = 0,
) {
    val settingsState = uiState.settingsState
    val context = LocalContext.current
    var showWeightDialog by rememberSaveable { mutableStateOf(false) }
    var showHrtModeSheet by rememberSaveable { mutableStateOf(false) }
    var showExactAlarmSheet by rememberSaveable { mutableStateOf(false) }
    var showRemindersCheckSheet by rememberSaveable { mutableStateOf(false) }
    var isReminderRepeatsOpen by rememberSaveable { mutableStateOf(false) }
    // A close request takes effect after the wheels save their last turn, as in patch wear time.
    var reminderRepeatsScrolling by remember { mutableStateOf(false) }
    var pendingExternalUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExternalLinkTitleRes by rememberSaveable { mutableStateOf<Int?>(null) }
    val privacyPolicyUrl = stringResource(R.string.privacy_policy_url)
    var showFeedbackEmailDialog by rememberSaveable { mutableStateOf(false) }
    val (isAppLockGracePeriodMenuExpanded, setAppLockGracePeriodMenuExpanded) =
        remember { mutableStateOf(false) }
    val (isDarkModeMenuExpanded, setDarkModeMenuExpanded) = remember { mutableStateOf(false) }
    val (isLanguageMenuExpanded, setLanguageMenuExpanded) = remember { mutableStateOf(false) }
    // Hold the chosen language until the dropdown has fully closed, then apply it.
    // Applying immediately re-localizes the whole screen (~one frame after the tap)
    // while the menu is still playing its exit animation, so the menu visibly lingers
    // over the already-translated UI. Deferring to onExitFinished keeps the switch from
    // overlapping the dismiss.
    var pendingLanguageChange by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Same deferral for dark mode: applying it immediately re-themes the whole screen
    // while the dropdown is still animating out, leaving the menu lingering over the
    // already-recolored UI. The row's supporting text still reflects the pick right away
    // (see below); only the theme switch waits for the dismiss.
    var pendingDarkModeOption by remember { mutableStateOf<DarkModeOption?>(null) }
    // Drop the optimistic value once the committed setting catches up, so the row tracks
    // the source of truth again without flickering back to the previous option.
    LaunchedEffect(settingsState.darkModeOption, pendingDarkModeOption) {
        if (pendingDarkModeOption == settingsState.darkModeOption) pendingDarkModeOption = null
    }
    val (isFirstDayOfWeekMenuExpanded, setFirstDayOfWeekMenuExpanded) =
        remember { mutableStateOf(false) }
    val appName = stringResource(R.string.app_name)
    val appVersionInfo = remember(context) { resolveAppVersionInfo(context) }
    val copyAppInfoMessage = stringResource(R.string.settings_about_app_info_copied)
    val easterEggMessage = stringResource(R.string.settings_about_app_info_easter_egg)
    var versionTapCount by remember { mutableIntStateOf(0) }
    var firstVersionTapAt by remember { mutableLongStateOf(0L) }
    var lastAppInfoCopiedAt by remember { mutableLongStateOf(-VERSION_COPY_THROTTLE_MS) }
    var lastCopiedToast by remember { mutableStateOf<Toast?>(null) }
    val appInfoSummary = stringResource(
        R.string.settings_about_app_info_version,
        appVersionInfo.versionName,
        appVersionInfo.versionCode.toString()
    )
    val appInfoCopyText = stringResource(
        R.string.settings_about_app_info_copy_text,
        appVersionInfo.versionName,
        appVersionInfo.versionCode.toString()
    )
    val feedbackSubject = stringResource(R.string.settings_about_feedback_subject, appName)
    val feedbackBody = stringResource(
        R.string.settings_about_feedback_body,
        appVersionInfo.versionName,
        appVersionInfo.versionCode.toString()
    )
    val feedbackChooserTitle = stringResource(R.string.settings_about_feedback_chooser_title)
    val feedbackNoEmailAppMessage = stringResource(R.string.settings_about_feedback_no_email_app)
    fun showExternalLinkDialog(url: String, @StringRes titleRes: Int) {
        pendingExternalUrl = url
        pendingExternalLinkTitleRes = titleRes
    }

    val scrollState = rememberScrollState()
    StopScrollingOffScreen(scrollState)
    val syncEnabled = settingsState.healthConnectWeightSyncEnabled
    val isWeightSyncOn = syncEnabled && healthConnectState.hasAccess
    val weightSummary = formatWeightSummary(
        uiState.userProfile,
        // With sync on, a Health Connect update pending included: no weight
        // means no records, not "Not set".
        emptyRes = if (healthConnectState.isSyncOn(syncEnabled)) {
            R.string.personalization_weight_no_records
        } else {
            R.string.personalization_weight_not_set
        },
    ).let { summary ->
        weightRowText(
            summary = summary,
            withSource = stringResource(R.string.personalization_weight_display_health_connect, summary),
            syncOn = isWeightSyncOn,
            profile = uiState.userProfile,
        )
    }
    val appLanguageOption = AppLanguageOption.fromLocale(rememberAppLocale())

    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = topAppBarState
    )

    ScrollToTopSignalEffect(
        signal = scrollToTopSignal,
        topAppBarState = topAppBarState,
        scrollState = scrollState,
    )

    val title = stringResource(R.string.tab_settings)
    val pageTitle = rememberPageTitleState()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                scrollBehavior = scrollBehavior,
                pageTitle = pageTitle,
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
            ) {
                PageTitle(text = title, state = pageTitle)
                HrtSection(
                    title = stringResource(R.string.settings_personalization),
                    topPadding = false
                ) {
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_hrt_mode),
                            supportingText = stringResource(settingsState.hrtMode.labelRes),
                            // Blocked while a switch settles: the row still shows the mode before it.
                            onClick = { if (!uiState.isUpdating) showHrtModeSheet = true },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_flag)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.personalization_weight),
                            supportingText = weightSummary,
                            onClick = {
                                if (!uiState.isWeightMutationInProgress) {
                                    showWeightDialog = true
                                }
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_monitor_weight)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_personalization_calibration),
                            supportingText = when (uiState.calibrationAdjusted) {
                                true -> stringResource(R.string.calibration_pk_hero_adjusted)
                                false -> stringResource(R.string.calibration_pk_hero_population)
                                null -> null
                            },
                            onClick = onCalibrationClick,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_experiment)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                // As the Health Connect switch: on, it asks for notifications; after a denial the
                // message below is the way to allow them, so the switch waits for it.
                val reminderSwitchEnabled =
                    reminderSupportState != SettingsReminderSupportState.NOTIFICATION_OFF
                HrtSection(title = stringResource(R.string.settings_notifications)) {
                    item {
                        val isRemindersChecked = (settingsState.remindersEnabled || isReminderEnablePending) &&
                                hasNotificationAccess
                        val reminderLeadingIcon: @Composable () -> Unit = {
                            SettingsLeadingIconSlot(
                                painter = painterResource(R.drawable.ic_notifications)
                            )
                        }
                        val showsCheck = reminderCheck != ReminderCheck.NONE
                        // Split while the line says "Check permissions": the text side opens its
                        // cause's sheet, the switch side only toggles. One row either way, so the
                        // switch animates when a tap turns on the line too.
                        SplitSwitchListItem(
                            title = stringResource(R.string.settings_reminders),
                            // Tracks the pending enable too: after a permission grant the capability
                            // state flips in memory at once while the setting write goes through
                            // DataStore, so without it the switch shows enabled-but-off for a few
                            // frames before turning on.
                            checked = isRemindersChecked,
                            onCheckedChange = onRemindersEnabledChange,
                            onClick = when (reminderCheck) {
                                ReminderCheck.NONE -> null
                                ReminderCheck.EXACT_ALARM -> { { showExactAlarmSheet = true } }
                                else -> { { showRemindersCheckSheet = true } }
                            },
                            enabled = reminderSwitchEnabled,
                            supportingText = stringResource(
                                if (showsCheck) R.string.check_permissions else R.string.settings_reminders_summary
                            ),
                            supportingTextStyle = if (showsCheck) staleStatusStyle() else null,
                            supportingTextColor = if (showsCheck) MaterialTheme.colorScheme.onSurface else null,
                            // Pinned to the enabled/disabled value: the switch's enabled state snaps
                            // when access is granted, and an animated title faded in a frame behind it.
                            titleColor = if (reminderSwitchEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                            leadingContent = reminderLeadingIcon,
                        )
                    }

                    // The same condition as the switch, so this row expands on the switch's frame.
                    animatedItem(
                        visible = (settingsState.remindersEnabled || isReminderEnablePending) &&
                            hasNotificationAccess
                    ) {
                        // Split, as the patch wear row: the switch is on or off, and while on the
                        // text side opens the wheels in the card.
                        SplitSwitchListItem(
                            title = stringResource(R.string.settings_reminder_repeats),
                            supportingText = reminderRepeatsLabel(settingsState.reminderRepeats),
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_snooze),
                                    iconSize = 22.dp
                                )
                            },
                            checked = settingsState.reminderRepeats.count != 0,
                            onCheckedChange = { on ->
                                onReminderRepeatsChange(
                                    settingsState.reminderRepeats.copy(count = if (on) settingsState.reminderRepeatLastCount else 0)
                                )
                                // Off, there is nothing to set: the wheels close.
                                if (!on) isReminderRepeatsOpen = false
                            },
                            onClick = { isReminderRepeatsOpen = !isReminderRepeatsOpen },
                            belowContent = {
                                AnimatedVisibility(
                                    visible = (isReminderRepeatsOpen || reminderRepeatsScrolling) &&
                                        settingsState.reminderRepeats.count != 0,
                                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                                ) {
                                    ReminderRepeatsWheels(
                                        repeats = settingsState.reminderRepeats,
                                        onRepeatsChange = onReminderRepeatsChange,
                                        // The row's own bottom inset, so the card ends as it starts.
                                        modifier = Modifier.padding(
                                            bottom = ListItemDefaults.ContentPadding.calculateBottomPadding(),
                                        ),
                                        onScrollingChange = { reminderRepeatsScrolling = it },
                                    )
                                }
                            },
                        )
                    }

                    animatedItem(
                        visible = reminderSupportState == SettingsReminderSupportState.NOTIFICATION_OFF
                    ) {
                        SettingsSupportMessage(
                            text = stringResource(R.string.settings_reminders_notifications_unavailable),
                            painter = painterResource(R.drawable.ic_error_outline),
                            onClick = onOpenNotificationSettings,
                            showChevron = true,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_security)) {
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_screen_lock_protection),
                            supportingText = stringResource(R.string.settings_screen_lock_protection_summary),
                            onClick = {
                                onScreenLockProtectionToggle(
                                    !settingsState.screenLockProtectionEnabled
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_lock)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settingsState.screenLockProtectionEnabled,
                                    onCheckedChange = onScreenLockProtectionToggle
                                )
                            },
                        )
                    }

                    animatedItem(visible = settingsState.screenLockProtectionEnabled) {
                        PreferenceMenuListItem(
                            title = stringResource(R.string.settings_app_lock_grace_period),
                            value = stringResource(settingsState.appLockGracePeriodOption.labelRes),
                            expanded = isAppLockGracePeriodMenuExpanded,
                            onExpandedChange = setAppLockGracePeriodMenuExpanded,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_lock_clock)
                                )
                            },
                            items = AppLockGracePeriodOption.entries.map { option ->
                                HrtDropdownMenuItem(
                                    text = stringResource(option.labelRes),
                                    onClick = { onAppLockGracePeriodOptionChange(option) },
                                    selected = option == settingsState.appLockGracePeriodOption,
                                )
                            },
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_hide_screen_content),
                            supportingText = stringResource(R.string.settings_hide_screen_content_summary),
                            onClick = {
                                onHideScreenContentEnabledChange(
                                    !settingsState.hideScreenContentEnabled
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_visibility_off)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settingsState.hideScreenContentEnabled,
                                    onCheckedChange = onHideScreenContentEnabledChange
                                )
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_display)) {
                    item {
                        PreferenceMenuListItem(
                            title = stringResource(R.string.settings_first_day_of_week),
                            value = stringResource(settingsState.firstDayOfWeekOption.menuLabelRes),
                            expanded = isFirstDayOfWeekMenuExpanded,
                            onExpandedChange = setFirstDayOfWeekMenuExpanded,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_today)
                                )
                            },
                            items = FirstDayOfWeekOption.entries.map { option ->
                                HrtDropdownMenuItem(
                                    text = stringResource(option.menuLabelRes),
                                    onClick = { onFirstDayOfWeekOptionChange(option) },
                                    selected = option == settingsState.firstDayOfWeekOption,
                                )
                            },
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_hide_reference_ranges),
                            onClick = {
                                onHideReferenceRangesChange(!settingsState.hideReferenceRanges)
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_auto_stories_off),
                                    iconSize = 22.dp
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settingsState.hideReferenceRanges,
                                    onCheckedChange = onHideReferenceRangesChange
                                )
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_hide_archived_group_records),
                            onClick = {
                                onShowArchivedGroupRecordsChange(!settingsState.showArchivedGroupRecords)
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_history_off)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = !settingsState.showArchivedGroupRecords,
                                    onCheckedChange = { hideArchivedGroupRecords ->
                                        onShowArchivedGroupRecordsChange(!hideArchivedGroupRecords)
                                    }
                                )
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_hide_medication_details),
                            supportingText = stringResource(R.string.settings_hide_medication_details_summary),
                            onClick = {
                                onHideMedicationDetailsChange(!settingsState.hideMedicationDetails)
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_pill_off)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settingsState.hideMedicationDetails,
                                    onCheckedChange = onHideMedicationDetailsChange
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_appearance)) {
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_widget_appearance),
                            onClick = onOpenWidgetSettings,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_widgets)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }

                    item {
                        // From the locale the UI renders in and, beside it, whether it
                        // follows the system, not the ViewModel's state: that relays a
                        // change a frame after the locale flips, so the row briefly showed
                        // the old choice in the new language.
                        val languageFollowsSystem = LocalAppLanguageFollowsSystem.current
                        PreferenceMenuListItem(
                            title = stringResource(R.string.settings_app_language),
                            value = stringResource(
                                if (languageFollowsSystem) {
                                    R.string.dark_mode_follow_system
                                } else {
                                    appLanguageOption.labelRes
                                }
                            ),
                            expanded = isLanguageMenuExpanded,
                            onExpandedChange = setLanguageMenuExpanded,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_language)
                                )
                            },
                            items = (listOf(null) + AppLanguageOption.entries).map { option ->
                                HrtDropdownMenuItem(
                                    text = stringResource(
                                        option?.labelRes ?: R.string.dark_mode_follow_system
                                    ),
                                    onClick = {
                                        pendingLanguageChange = { onAppLanguageOptionChange(option) }
                                    },
                                    selected = if (languageFollowsSystem) {
                                        option == null
                                    } else {
                                        option == appLanguageOption
                                    },
                                )
                            },
                            onExitFinished = {
                                pendingLanguageChange?.invoke()
                                pendingLanguageChange = null
                            },
                        )
                    }

                    item {
                        PreferenceMenuListItem(
                            title = stringResource(R.string.settings_dark_mode),
                            // Show the just-picked option immediately even though the actual
                            // theme switch is deferred until the dropdown finishes dismissing.
                            value = stringResource(
                                (pendingDarkModeOption ?: settingsState.darkModeOption).labelRes
                            ),
                            expanded = isDarkModeMenuExpanded,
                            onExpandedChange = setDarkModeMenuExpanded,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_dark_mode)
                                )
                            },
                            items = DarkModeOption.entries.map { option ->
                                HrtDropdownMenuItem(
                                    text = stringResource(option.labelRes),
                                    onClick = { pendingDarkModeOption = option },
                                    selected = option == (pendingDarkModeOption ?: settingsState.darkModeOption),
                                )
                            },
                            onExitFinished = {
                                // Apply the deferred switch once the menu is gone. The pending
                                // value is cleared by the LaunchedEffect above once the committed
                                // setting catches up, so the row never flickers back.
                                pendingDarkModeOption?.let(onDarkModeOptionChange)
                            },
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_amoled_black),
                            onClick = {
                                onPureBlackEnabledChange(!settingsState.pureBlackEnabled)
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_invert_colors)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settingsState.pureBlackEnabled,
                                    onCheckedChange = onPureBlackEnabledChange
                                )
                            }
                        )
                    }

                    if (shouldShowAdaptiveColor()) {
                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_adaptive_color),
                                onClick = {
                                    onAdaptiveColorEnabledChange(!settingsState.adaptiveColorEnabled)
                                },
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        painter = painterResource(R.drawable.ic_palette),
                                        iconSize = 22.dp
                                    )
                                },
                                trailingContent = {
                                    Switch(
                                        checked = settingsState.adaptiveColorEnabled,
                                        onCheckedChange = onAdaptiveColorEnabledChange
                                    )
                                }
                            )
                        }
                    }

                    if (isHazeBlurSupported()) {
                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_haze_blur),
                                onClick = {
                                    onHazeBlurEnabledChange(!settingsState.hazeBlurEnabled)
                                },
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        painter = painterResource(R.drawable.ic_blur_on)
                                    )
                                },
                                trailingContent = {
                                    Switch(
                                        checked = settingsState.hazeBlurEnabled,
                                        onCheckedChange = onHazeBlurEnabledChange
                                    )
                                }
                            )
                        }
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_classic_navigation_bar),
                            onClick = {
                                onClassicNavigationBarEnabledChange(
                                    !settingsState.classicNavigationBarEnabled
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_bottom_navigation)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settingsState.classicNavigationBarEnabled,
                                    onCheckedChange = onClassicNavigationBarEnabledChange
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_data)) {
                    item {
                        // While automatic backup is on: when the last one was, or why none comes.
                        val backupStatus = autoBackupStatus(scheduledBackup.lastSuccessAt, scheduledBackup.onSince, scheduledBackup.error, now)
                            .takeIf { BuildConfig.NEW_BACKUP && scheduledBackup.isOn }
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_backup_restore),
                            // No line while automatic backup is off.
                            supportingText = backupStatus?.let { it.line ?: stringResource(R.string.settings_backup_auto_summary_on) },
                            supportingTextColor = MaterialTheme.colorScheme.error.takeIf { backupStatus?.isError == true },
                            // Stale: when the last one was, in bold, as on Back up now.
                            supportingTextStyle = staleStatusStyle().takeIf { backupStatus?.isStale == true && backupStatus.line != null },
                            onClick = onBackupRestoreClick,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_settings_backup_restore)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }
                }

                if (showDiagnosticsExport) {
                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                    HrtSection(title = stringResource(R.string.settings_diagnostics)) {
                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_diagnostics_export_logs),
                                onClick = onExportDiagnosticLogsClick,
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        painter = painterResource(R.drawable.ic_bug_report)
                                    )
                                },
                                trailingContent = {
                                    SettingsChevronTrailingIcon()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_about)) {
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_about_privacy_policy),
                            onClick = {
                                showExternalLinkDialog(
                                    url = privacyPolicyUrl,
                                    titleRes = R.string.settings_about_privacy_policy
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_privacy_tip)
                                )
                            },
                            trailingContent = {
                                SettingsLinkTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_about_open_source_licenses),
                            onClick = {
                                showExternalLinkDialog(
                                    url = BuildConfig.THIRD_PARTY_NOTICES_URL,
                                    titleRes = R.string.settings_about_open_source_licenses
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_code_blocks)
                                )
                            },
                            trailingContent = {
                                SettingsLinkTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_about_model),
                            onClick = {
                                showExternalLinkDialog(
                                    url = MODEL_REPOSITORY_URL,
                                    titleRes = R.string.settings_about_model
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_quick_reference)
                                )
                            },
                            trailingContent = {
                                SettingsLinkTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_github_repo),
                            onClick = {
                                showExternalLinkDialog(
                                    url = APP_REPOSITORY_URL,
                                    titleRes = R.string.settings_github_repo
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_github),
                                    iconSize = 20.dp
                                )
                            },
                            trailingContent = {
                                SettingsLinkTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_about_contact_developer),
                            onClick = {
                                showExternalLinkDialog(
                                    url = DEVELOPER_X_URL,
                                    titleRes = R.string.settings_about_contact_developer
                                )
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_x),
                                    iconSize = 18.dp
                                )
                            },
                            trailingContent = {
                                SettingsLinkTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_about_feedback),
                            supportingText = stringResource(R.string.settings_about_feedback_summary),
                            onClick = { showFeedbackEmailDialog = true },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_contact_support)
                                )
                            },
                            trailingContent = {
                                SettingsLinkTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = appName,
                            supportingText = appInfoSummary,
                            onClick = {
                                val now = SystemClock.elapsedRealtime()
                                val isInsideTapWindow =
                                    versionTapCount > 0 && now - firstVersionTapAt <= VERSION_TAP_WINDOW_MS
                                versionTapCount = if (isInsideTapWindow) {
                                    versionTapCount + 1
                                } else {
                                    firstVersionTapAt = now
                                    1
                                }
                                if (versionTapCount >= VERSION_EASTER_EGG_TAP_COUNT) {
                                    versionTapCount = 0
                                    firstVersionTapAt = 0L
                                    lastCopiedToast?.cancel()
                                    lastCopiedToast = null
                                    Toast.makeText(context, easterEggMessage, Toast.LENGTH_SHORT)
                                        .show()
                                } else if (now - lastAppInfoCopiedAt >= VERSION_COPY_THROTTLE_MS) {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(
                                            ClipData.newPlainText(
                                                appName,
                                                appInfoCopyText
                                            )
                                        )
                                    lastAppInfoCopiedAt = now
                                    lastCopiedToast?.cancel()
                                    lastCopiedToast = Toast.makeText(
                                        context,
                                        copyAppInfoMessage,
                                        Toast.LENGTH_SHORT
                                    )
                                        .also { it.show() }
                                }
                            },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_info_filled),
                                    iconSize = 22.dp
                                )
                            }
                        )
                    }
                }
            }
            TopUpdatingIndicator(isUpdating = uiState.isUpdating, innerPadding = innerPadding)
        }
    }

    if (showExactAlarmSheet) {
        ExactAlarmSheet(
            onOpenSettings = onRequestExactAlarmAccess,
            onHideLine = {
                showExactAlarmSheet = false
                onHideExactAlarmLine()
            },
            onDismiss = { showExactAlarmSheet = false },
        )
    }

    if (showRemindersCheckSheet) {
        CheckPermissionsSheet(
            forBackup = false,
            onDismissCheck = onDismissChecks,
            onDismiss = { showRemindersCheckSheet = false },
        )
    }

    val externalUrl = pendingExternalUrl
    if (externalUrl != null || showFeedbackEmailDialog) {
        @StringRes val dialogTitleRes = when {
            externalUrl != null -> pendingExternalLinkTitleRes
            showFeedbackEmailDialog -> R.string.settings_about_feedback
            else -> null
        } ?: R.string.settings_about_open_link_title
        HazeAlertDialog(
            onDismissRequest = {
                pendingExternalUrl = null
                pendingExternalLinkTitleRes = null
                showFeedbackEmailDialog = false
            },
            title = { Text(text = stringResource(dialogTitleRes)) },
            text = { Text(text = stringResource(R.string.settings_about_open_link_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when {
                            externalUrl != null -> {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        externalUrl.toUri()
                                    )
                                )
                            }

                            showFeedbackEmailDialog -> {
                                launchFeedbackEmail(
                                    context = context,
                                    subject = feedbackSubject,
                                    body = feedbackBody,
                                    chooserTitle = feedbackChooserTitle,
                                    noEmailAppMessage = feedbackNoEmailAppMessage
                                )
                            }
                        }
                        pendingExternalUrl = null
                        pendingExternalLinkTitleRes = null
                        showFeedbackEmailDialog = false
                    }
                ) {
                    Text(text = stringResource(R.string.settings_about_open_link_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingExternalUrl = null
                        pendingExternalLinkTitleRes = null
                        showFeedbackEmailDialog = false
                    }
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showHrtModeSheet) {
        HrtModeSheet(
            current = settingsState.hrtMode,
            onSave = onHrtModeChange,
            onDismissRequest = { showHrtModeSheet = false },
        )
    }

    if (showWeightDialog) {
        WeightSheet(
            profile = uiState.userProfile,
            syncEnabled = settingsState.healthConnectWeightSyncEnabled,
            healthConnect = healthConnectState,
            isSyncing = isWeightSyncing,
            readingProblem = healthConnectReadingProblem,
            healthConnectDenial = healthConnectDenial,
            isInProgress = uiState.isWeightMutationInProgress,
            onSave = onWeightSave,
            onUnitChange = onWeightUnitChange,
            onClear = onWeightClear,
            onSyncEnable = onWeightSyncEnable,
            onSyncDisable = onWeightSyncDisable,
            onSyncNow = onWeightSyncNow,
            onDismissRequest = { showWeightDialog = false },
        )
    }
}

internal enum class SettingsReminderSupportState {
    NONE,
    NOTIFICATION_OFF,
    EXACT_ALARM_OFF,
}

internal fun resolveSettingsReminderSupportState(
    hasNotificationAccess: Boolean,
    hasExactAlarmAccess: Boolean,
    remindersEnabled: Boolean,
    isReminderEnablePending: Boolean = false,
    /** Turning reminders on found notifications denied or blocked. */
    isNotificationAccessDenied: Boolean = false,
): SettingsReminderSupportState {
    // No message up front: only once turning reminders on was denied, as the Health Connect switch.
    if (!hasNotificationAccess) {
        return if (isNotificationAccessDenied) {
            SettingsReminderSupportState.NOTIFICATION_OFF
        } else {
            SettingsReminderSupportState.NONE
        }
    }

    return if ((remindersEnabled || isReminderEnablePending) && !hasExactAlarmAccess) {
        SettingsReminderSupportState.EXACT_ALARM_OFF
    } else {
        SettingsReminderSupportState.NONE
    }
}

internal enum class ReminderEnableStep { ENABLE, REQUEST_PERMISSION, ASK_TO_ALLOW_IN_SETTINGS }

/**
 * What turning the reminders switch on does: ask for POST_NOTIFICATIONS (API 33+), else, with
 * notifications blocked for the app (also below API 33, with no runtime permission), point to
 * Android's notification settings.
 */
internal fun reminderEnableStep(
    sdkInt: Int,
    hasPermission: Boolean,
    areNotificationsEnabled: Boolean,
): ReminderEnableStep = when {
    sdkInt >= Build.VERSION_CODES.TIRAMISU && !hasPermission -> ReminderEnableStep.REQUEST_PERMISSION
    !areNotificationsEnabled -> ReminderEnableStep.ASK_TO_ALLOW_IN_SETTINGS
    else -> ReminderEnableStep.ENABLE
}

internal fun shouldShowAdaptiveColor(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

@Composable
internal fun SettingsLeadingIconSlot(
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    painter: Painter? = null,
    tint: Color? = null,
    iconSize: Dp? = null,
) {
    val resolvedTint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant
    val iconContent: @Composable (Modifier) -> Unit = { iconModifier ->
        when {
            icon != null -> {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = resolvedTint,
                    modifier = iconModifier
                )
            }

            painter != null -> {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = resolvedTint,
                    modifier = iconModifier
                )
            }
        }
    }
    if (iconSize != null) {
        // Center a sub-24.dp icon inside the standard 24.dp slot so every row's
        // leading content keeps the same footprint regardless of the asset size.
        Box(
            modifier = modifier.size(24.dp),
            contentAlignment = Alignment.Center
        ) {
            iconContent(Modifier.size(iconSize))
        }
    } else {
        iconContent(modifier)
    }
}

@Composable
internal fun SettingsChevronTrailingIcon() {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SettingsLinkTrailingIcon() {
    Box(
        modifier = Modifier.size(24.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_open_in_new),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun SettingsSegmentedListItem(
    title: String,
    index: Int? = null,
    count: Int? = null,
    // Null: a static row, no ripple.
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supportingText: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    titleTextStyle: TextStyle? = null,
    supportingTextStyle: TextStyle? = null,
    titleColor: Color? = null,
    supportingTextColor: Color? = null,
) {
    PreferenceSegmentedListItem(
        title = title,
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        supportingText = supportingText,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        titleTextStyle = titleTextStyle,
        supportingTextStyle = supportingTextStyle,
        titleColor = titleColor,
        supportingTextColor = supportingTextColor,
    )
}

@Composable
private fun SettingsSupportMessage(
    text: String,
    icon: ImageVector? = null,
    painter: Painter? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = false,
) {
    CompositionLocalProvider(
        LocalMinimumInteractiveComponentSize provides Dp.Unspecified
    ) {
        SettingsSegmentedListItem(
            title = text,
            onClick = onClick ?: {},
            modifier = Modifier.wrapContentHeight(),
            leadingContent = {
                SettingsLeadingIconSlot(
                    icon = icon,
                    painter = painter,
                    tint = MaterialTheme.colorScheme.tertiary,
                    iconSize = 22.dp
                )
            },
            trailingContent = if (showChevron) {
                { SettingsChevronTrailingIcon() }
            } else {
                null
            },
            titleTextStyle = MaterialTheme.typography.labelMedium,
            titleColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun requestExactAlarmAccess(
    context: Context,
    launch: (Intent) -> Unit
) {
    if (canScheduleExactAlarms(context)) {
        return
    }

    launch(
        Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            "package:${context.packageName}".toUri()
        )
    )
}

@Composable
private fun formatWeightSummary(
    profile: UserProfile,
    @StringRes emptyRes: Int = R.string.personalization_weight_not_set,
): String {
    val value = profile.weightOriginalValue
    val unit = profile.weightOriginalUnit
    return if (value == null) {
        stringResource(emptyRes)
    } else {
        val formatted = if (value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            value.toString()
        }
        stringResource(
            R.string.personalization_weight_display,
            formatted,
            stringResource(unit.shortLabelRes)
        )
    }
}

/**
 * The weight row's text, Settings' and onboarding's: [summary] (the weight, or its empty text),
 * or [withSource] ("[summary] · Health Connect") only with sync on and a weight that is a Health
 * Connect reading. A typed weight kept for want of a reading, or no weight, names no source.
 */
internal fun weightRowText(
    summary: String,
    withSource: String,
    syncOn: Boolean,
    profile: UserProfile,
): String = if (syncOn && profile.isHealthConnectReading) withSource else summary

private data class AppVersionInfo(
    val versionName: String,
    val versionCode: Long
)

private fun resolveAppVersionInfo(context: Context): AppVersionInfo {
    val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0)
        )
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    val versionCode = resolvePackageVersionCode(packageInfo)
    val versionName = packageInfo.versionName?.takeIf { it.isNotBlank() } ?: versionCode.toString()
    return AppVersionInfo(
        versionName = versionName,
        versionCode = versionCode
    )
}

internal fun resolvePackageVersionCode(
    packageInfo: PackageInfo,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Long {
    if (sdkInt < Build.VERSION_CODES.P) {
        @Suppress("DEPRECATION")
        return packageInfo.versionCode.toLong()
    }
    return resolveLongPackageVersionCode(packageInfo)
}

@SuppressLint("NewApi")
private fun resolveLongPackageVersionCode(packageInfo: PackageInfo): Long {
    return packageInfo.longVersionCode
}

private fun launchFeedbackEmail(
    context: Context,
    subject: String,
    body: String,
    chooserTitle: String,
    noEmailAppMessage: String
) {
    val uri = (FEEDBACK_EMAIL_URI +
            "?subject=${Uri.encode(subject)}" +
            "&body=${Uri.encode(body)}").toUri()

    val intent = Intent(Intent.ACTION_SENDTO, uri)

    try {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    } catch (exception: ActivityNotFoundException) {
        Toast.makeText(context, noEmailAppMessage, Toast.LENGTH_SHORT).show()
    }
}

private const val FEEDBACK_EMAIL_URI = "mailto:support@asterismlabs.io"
private const val MODEL_REPOSITORY_URL =
    "https://github.com/mkx173/Featherline/blob/main/docs/pk-differences.md"

private const val APP_REPOSITORY_URL =
    "https://github.com/mkx173/Featherline"
private const val DEVELOPER_X_URL = "https://x.com/mikanmkx"
// Also how long the recovery key's Copy button shows its check.
internal const val VERSION_COPY_THROTTLE_MS = 2_000L
private const val VERSION_EASTER_EGG_TAP_COUNT = 5
private const val VERSION_TAP_WINDOW_MS = 1_000L

@Preview(
    name = "Settings Screen",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun SettingsScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        SettingsScreenContent(
            uiState = SettingsUiState(
                settingsState = SettingsState(
                    darkModeOption = DarkModeOption.DARK,
                    adaptiveColorEnabled = true,
                    appLanguageOption = AppLanguageOption.ENGLISH,
                    remindersEnabled = true,
                    screenLockProtectionEnabled = true,
                    appLockGracePeriodOption = AppLockGracePeriodOption.ONE_MINUTE,
                    hideScreenContentEnabled = true,
                ),
                userProfile = UserProfile(
                    weightKg = 52.2,
                    weightOriginalValue = 115.0,
                    weightOriginalUnit = WeightUnit.POUNDS,
                )
            ),
            hasNotificationAccess = true,
            reminderSupportState = SettingsReminderSupportState.EXACT_ALARM_OFF,
            onWeightSave = { _, _ -> true },
            onWeightClear = { true },
            onRemindersEnabledChange = { },
            onRequestExactAlarmAccess = { },
            onScreenLockProtectionToggle = { },
            onAppLockGracePeriodOptionChange = { },
            onHideScreenContentEnabledChange = { },
            onAppLanguageOptionChange = { },
            onFirstDayOfWeekOptionChange = { },
            onDarkModeOptionChange = { },
            onAdaptiveColorEnabledChange = { },
            onPureBlackEnabledChange = { },
            onHazeBlurEnabledChange = { },
            onClassicNavigationBarEnabledChange = { },
            onShowArchivedGroupRecordsChange = { },
            onHideReferenceRangesChange = { },
            onHideMedicationDetailsChange = { },
            onOpenWidgetSettings = { },
            onBackupRestoreClick = { },
            showDiagnosticsExport = true,
            onExportDiagnosticLogsClick = { },
            onCalibrationClick = { },
        )
    }
}

private const val DIAGNOSTICS_EXPORT_MIME_TYPE = "text/plain"
