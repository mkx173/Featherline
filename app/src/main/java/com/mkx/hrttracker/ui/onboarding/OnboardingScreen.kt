package com.mkx.hrttracker.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Region
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.createChildTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.reminder.rememberReminderCapabilityReconciler
import com.mkx.hrttracker.reminder.shouldShowNotificationPermissionRecoveryToast
import com.mkx.hrttracker.ui.catalog.CreateMedicineThenDoseSheet
import com.mkx.hrttracker.ui.catalog.CreateMedicineThenDoseSheetMode
import com.mkx.hrttracker.ui.catalog.MedicineManagerLaunchMode
import com.mkx.hrttracker.ui.catalog.MedicinesScreen
import com.mkx.hrttracker.ui.catalog.NewMedicineSlotViewModel
import com.mkx.hrttracker.ui.components.AppContentMaxWidth
import com.mkx.hrttracker.ui.components.BackHandler
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.rememberAccessDenials
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.LocalChromeHazeState
import com.mkx.hrttracker.ui.components.UnsavedChangesDialog
import com.mkx.hrttracker.ui.components.shortLabelRes
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.components.HrtModeOptions
import com.mkx.hrttracker.ui.components.SegmentedProgress
import com.mkx.hrttracker.ui.components.follow
import com.mkx.hrttracker.ui.components.rememberSeekableBack
import com.mkx.hrttracker.ui.navigation.sharedAxisXEnterTransition
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitTransition
import com.mkx.hrttracker.ui.plan.MedicationGroupEditorScreen
import com.mkx.hrttracker.ui.plan.MedicationGroupEditorViewModel
import com.mkx.hrttracker.ui.settings.WeightSheet
import com.mkx.hrttracker.ui.settings.weightRowText
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HRT_MODE_STEP = 3

internal enum class OnboardingNotificationPermissionAction {
    REQUEST_PERMISSION,
    OPEN_NOTIFICATION_SETTINGS,
    SHOW_UNAVAILABLE_TOAST
}

internal fun resolveOnboardingProgressAlpha(showProgress: Boolean): Float =
    if (showProgress) 1f else 0f

internal fun resolveOnboardingNotificationPermissionAction(
    sdkInt: Int,
    hasRuntimePermission: Boolean,
    areNotificationsEnabled: Boolean,
    hasRequestedPermissionBefore: Boolean,
    shouldShowPermissionRationale: Boolean
): OnboardingNotificationPermissionAction {
    if (sdkInt < Build.VERSION_CODES.TIRAMISU) {
        return OnboardingNotificationPermissionAction.OPEN_NOTIFICATION_SETTINGS
    }

    if (!hasRuntimePermission) {
        return if (
            shouldShowNotificationPermissionRecoveryToast(
                sdkInt = sdkInt,
                hasRequestedPermissionBefore = hasRequestedPermissionBefore,
                shouldShowPermissionRationale = shouldShowPermissionRationale
            )
        ) {
            OnboardingNotificationPermissionAction.SHOW_UNAVAILABLE_TOAST
        } else {
            OnboardingNotificationPermissionAction.REQUEST_PERMISSION
        }
    }

    return if (areNotificationsEnabled) {
        OnboardingNotificationPermissionAction.OPEN_NOTIFICATION_SETTINGS
    } else {
        OnboardingNotificationPermissionAction.SHOW_UNAVAILABLE_TOAST
    }
}

internal fun shouldShowNotificationPermissionOnboardingCard(
    notificationsGrantedAtStart: Boolean,
    notificationsGranted: Boolean,
): Boolean {
    // Show the permission card whenever access was missing as onboarding began.
    // Visibility keys off the captured start state so the card — and the step's
    // subtitle — stay stable: granting during onboarding flips the card to a
    // granted state instead of making it disappear. Access lost since then shows
    // it too: Continue needs access, so the card and Skip are the way forward.
    return !notificationsGrantedAtStart || !notificationsGranted
}

internal fun shouldShowReminderMasterOnboardingCard(
    notificationsGranted: Boolean,
    notificationsGrantedAtStart: Boolean,
): Boolean {
    // Only ask whether to enable reminders when the user already had
    // notification access as onboarding began. Granting access during
    // onboarding is itself the opt-in, so the extra toggle is skipped.
    return notificationsGranted && notificationsGrantedAtStart
}

// SCHEDULE_EXACT_ALARM does not exist before API 31, and from API 31 onward it
// is granted by default. We therefore only surface the card when the user had
// revoked it before onboarding began (edge case). Visibility keys off the
// captured start state, so once shown the card stays stable — it does not
// vanish when the user re-grants the permission during onboarding.
internal fun shouldShowExactAlarmOnboardingCard(
    sdkInt: Int = Build.VERSION.SDK_INT,
    exactAlarmGrantedAtStart: Boolean,
): Boolean {
    return sdkInt >= Build.VERSION_CODES.S && !exactAlarmGrantedAtStart
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnboardingScreen(
    leave: OnboardingLeave,
    onOpenPrivacyPolicy: () -> Unit,
    onCompleteEnabled: (onFailure: () -> Unit) -> Unit,
    onCompleteDeclined: (onFailure: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val healthConnectState by viewModel.healthConnectState.collectAsStateWithLifecycle()
    val isWeightSyncing by viewModel.isWeightSyncing.collectAsStateWithLifecycle()
    val healthConnectReadingProblem by viewModel.healthConnectReadingProblem.collectAsStateWithLifecycle()
    val totalSteps = 5
    val progressSteps = totalSteps - 1
    var step by rememberSaveable { mutableIntStateOf(0) }
    var accepted by rememberSaveable { mutableStateOf(false) }
    var disclaimerReadToBottom by rememberSaveable { mutableStateOf(false) }
    var startAnimationPlayed by rememberSaveable { mutableStateOf(false) }
    // None until the user chooses: the stored mode has a default, which must not pass for a choice.
    var hrtModeChoice by rememberSaveable { mutableStateOf<HrtMode?>(null) }
    var showWeightDialog by rememberSaveable { mutableStateOf(false) }
    var showGroupEditor by rememberSaveable { mutableStateOf(false) }
    var showStockOnboarding by rememberSaveable { mutableStateOf(false) }
    var groupEditorOpenCount by rememberSaveable { mutableIntStateOf(0) }
    // Onboarding starts every user from an opt-in baseline (reminders off) and
    // only enables them through an explicit action. Both flags are one-shot and
    // survive process death so the baseline/auto-enable writes never clobber a
    // later choice (e.g. enabling reminders in the step-4 group editor).
    var reminderBaselineApplied by rememberSaveable { mutableStateOf(false) }
    var remindersAutoEnabled by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    // The app swaps UI language in place via composition locals (see
    // MainActivity) without recreating the Activity, so the long-lived
    // LaunchedEffect(viewModel) toast collector below must read the latest
    // localized context at emit time instead of capturing a pre-resolved string.
    val latestContext by rememberUpdatedState(context)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val activity = LocalActivity.current
    val coroutineScope = rememberCoroutineScope()
    val reminderCapabilityReconciler = rememberReminderCapabilityReconciler()
    val reminderCapabilityState by reminderCapabilityReconciler.state.collectAsStateWithLifecycle()
    val notificationsGranted = reminderCapabilityState.hasNotificationAccess
    val exactAlarmGranted = reminderCapabilityState.hasExactAlarmAccess
    // Capture the grant state as onboarding begins. The reconciler is seeded
    // with the real capability state on construction, so the first composition
    // value is accurate. These drive whether we ask the user to opt in versus
    // treating an in-onboarding grant as the opt-in itself.
    val notificationsGrantedAtStart = rememberSaveable { notificationsGranted }
    val exactAlarmGrantedAtStart = rememberSaveable { exactAlarmGranted }
    val showNotificationPermissionCard =
        shouldShowNotificationPermissionOnboardingCard(
            notificationsGrantedAtStart = notificationsGrantedAtStart,
            notificationsGranted = notificationsGranted,
        )
    val showReminderMasterCard = shouldShowReminderMasterOnboardingCard(
        notificationsGranted = notificationsGranted,
        notificationsGrantedAtStart = notificationsGrantedAtStart,
    )
    val showExactAlarmCard = shouldShowExactAlarmOnboardingCard(
        exactAlarmGrantedAtStart = exactAlarmGrantedAtStart,
    )
    var hasRequestedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    // The master switch and finish decision read the persisted setting (gated by
    // notification access) so they always mirror reality, including changes made
    // outside step 2.
    val remindersEnabledEffective = notificationsGranted && uiState.remindersEnabled
    val notificationsUnavailableMessage =
        stringResource(R.string.settings_reminders_notifications_unavailable)

    LaunchedEffect(reminderCapabilityReconciler) {
        reminderCapabilityReconciler.requestReconcile("onboarding_start")
    }

    // Establish the opt-in baseline once, before any in-onboarding choice, so the
    // persisted setting starts from a known "off" regardless of its prior value.
    LaunchedEffect(Unit) {
        if (!reminderBaselineApplied) {
            reminderBaselineApplied = true
            viewModel.setRemindersEnabledDuringOnboarding(false)
        }
    }

    // Granting notification access during onboarding is itself the opt-in, so we
    // enable reminders once when access first appears.
    LaunchedEffect(notificationsGranted) {
        if (notificationsGranted && !notificationsGrantedAtStart && !remindersAutoEnabled) {
            remindersAutoEnabled = true
            viewModel.setRemindersEnabledDuringOnboarding(true)
        }
    }

    // The step-4 group editor can grant notification/exact-alarm access. Reconcile
    // when its overlay closes so step 2 reflects that access on return (e.g. the
    // Skip button disables once there is nothing left to skip).
    LaunchedEffect(showGroupEditor) {
        if (!showGroupEditor) {
            reminderCapabilityReconciler.requestReconcile("onboarding_group_editor_dismissed")
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.onboardingMutationEvents.collect { event ->
            val messageRes = when (event) {
                is OnboardingMutationEvent.Failure -> event.messageRes
                OnboardingMutationEvent.SyncNotTurnedOn -> R.string.health_connect_status_sync_failed
            }
            Toast.makeText(latestContext, latestContext.getString(messageRes), Toast.LENGTH_SHORT).show()
            viewModel.consumeOnboardingMutationEvent()
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        reminderCapabilityReconciler.requestReconcile("onboarding_notification_permission_result")
        if (!isGranted) {
            Toast.makeText(
                context,
                notificationsUnavailableMessage,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val exactAlarmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        reminderCapabilityReconciler.requestReconcile("onboarding_exact_alarm_result")
    }

    val finishOnboarding = { forward: Boolean ->
        // As they are now, not as last composed: a back gesture keeps the lambda it started with,
        // and declining would turn off reminders that were turned on meanwhile.
        val remindersEnabledNow = reminderCapabilityReconciler.state.value.hasNotificationAccess &&
            viewModel.uiState.value.remindersEnabled
        leave.start(forward, if (remindersEnabledNow) onCompleteEnabled else onCompleteDeclined)
    }

    val goNext = {
        if (step < totalSteps - 1) {
            step += 1
        } else {
            finishOnboarding(true)
        }
    }
    val declineRemindersAndGoNext: () -> Unit = {
        coroutineScope.launch {
            if (viewModel.setRemindersEnabledDuringOnboarding(false)) {
                goNext()
            }
        }
    }

    val saveHrtModeAndGoNext: () -> Unit = {
        hrtModeChoice?.let { mode ->
            coroutineScope.launch {
                // Still on this step: a second tap, or a Back, during the write must not move on.
                if (viewModel.setHrtModeDuringOnboarding(mode) && step == HRT_MODE_STEP) goNext()
            }
        }
    }

    val stepMotion = rememberSeekableBack(step, label = "onboarding-step")
    stepMotion.follow(step)
    val groupEditorMotion = rememberSeekableBack(showGroupEditor, label = "onboarding-group-editor")
    groupEditorMotion.follow(showGroupEditor)
    val stockMotion = rememberSeekableBack(showStockOnboarding, label = "onboarding-stock-medicine-manager")
    stockMotion.follow(showStockOnboarding)

    // Plain Backs, for while a page is still moving, when the gestures below are off. On the last
    // step it does nothing: a second Back out of the plan editor must not finish onboarding.
    BackHandler(enabled = step > 0 && !showGroupEditor && !showStockOnboarding) {
        if (step < totalSteps - 1) step -= 1
    }
    BackHandler(enabled = showGroupEditor) { showGroupEditor = false }
    BackHandler(enabled = showStockOnboarding) { showStockOnboarding = false }

    val backStep = (step - 1).takeIf {
        step in 1 until totalSteps - 1 && !showGroupEditor && !showStockOnboarding
    }
    // To the step the gesture drew, also if saving the HRT mode moved on meanwhile.
    stepMotion.BackHandler(backTo = backStep) { backStep?.let { step = it } }
    groupEditorMotion.BackHandler(backTo = if (showGroupEditor) false else null) { showGroupEditor = false }
    stockMotion.BackHandler(backTo = if (showStockOnboarding) false else null) { showStockOnboarding = false }
    // The last step's Back opens the app, as its button does, once the step is in place and a page
    // over it has gone.
    val isLastStepOnTop = step == totalSteps - 1 && stepMotion.isSettledAt(step) &&
        !showGroupEditor && groupEditorMotion.isSettledAt(false) &&
        !showStockOnboarding && stockMotion.isSettledAt(false)
    leave.motion.BackHandler(backTo = if (isLastStepOnTop) false else null) { finishOnboarding(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        OnboardingContentFrame(
            modifier = Modifier
                .pageUnder(groupEditorMotion.transition)
                .pageUnder(stockMotion.transition),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
            ) {
                OnboardingTopChrome(step = stepMotion.transition, progressTotal = progressSteps)
                stepMotion.transition.AnimatedContent(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    transitionSpec = {
                        val forward = targetState > initialState
                        sharedAxisXEnterTransition(
                            density = density,
                            layoutDirection = layoutDirection,
                            forward = forward,
                        ) togetherWith sharedAxisXExitTransition(
                            density = density,
                            layoutDirection = layoutDirection,
                            forward = forward,
                        )
                    },
                ) { currentStep ->
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            when (currentStep) {
                                0 -> StartStep(
                                    animationPlayed = startAnimationPlayed,
                                    onAnimationPlayed = { startAnimationPlayed = true },
                                )

                                1 -> DisclaimerStep(
                                    accepted = accepted,
                                    onAcceptedChange = { accepted = it },
                                    readToBottom = disclaimerReadToBottom,
                                    onReadToBottom = { disclaimerReadToBottom = true },
                                    onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                                )

                                2 -> NotificationsStep(
                                    notificationsGranted = notificationsGranted,
                                    exactAlarmGranted = exactAlarmGranted,
                                    showNotificationPermissionCard = showNotificationPermissionCard,
                                    showReminderMasterCard = showReminderMasterCard,
                                    showExactAlarmCard = showExactAlarmCard,
                                    remindersEnabled = remindersEnabledEffective,
                                    onRemindersEnabledChange = { enabled ->
                                        coroutineScope.launch {
                                            viewModel.setRemindersEnabledDuringOnboarding(enabled)
                                        }
                                    },
                                    onAllowNotifications = {
                                        val hasRuntimePerm: Boolean
                                        val shouldShowRationale: Boolean
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            hasRuntimePerm = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) == PackageManager.PERMISSION_GRANTED
                                            shouldShowRationale = activity?.let {
                                                ActivityCompat.shouldShowRequestPermissionRationale(
                                                    it,
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                )
                                            } ?: false
                                        } else {
                                            hasRuntimePerm = false
                                            shouldShowRationale = false
                                        }
                                        when (
                                            resolveOnboardingNotificationPermissionAction(
                                                sdkInt = Build.VERSION.SDK_INT,
                                                hasRuntimePermission = hasRuntimePerm,
                                                areNotificationsEnabled = NotificationManagerCompat
                                                    .from(context)
                                                    .areNotificationsEnabled(),
                                                hasRequestedPermissionBefore = hasRequestedNotificationPermission,
                                                shouldShowPermissionRationale = shouldShowRationale,
                                            )
                                        ) {
                                            OnboardingNotificationPermissionAction.REQUEST_PERMISSION -> {
                                                hasRequestedNotificationPermission = true
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                            }

                                            OnboardingNotificationPermissionAction.OPEN_NOTIFICATION_SETTINGS -> {
                                                val intent =
                                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                        .putExtra(
                                                            Settings.EXTRA_APP_PACKAGE,
                                                            context.packageName
                                                        )
                                                context.startActivity(intent)
                                            }

                                            OnboardingNotificationPermissionAction.SHOW_UNAVAILABLE_TOAST -> {
                                                Toast.makeText(
                                                    context,
                                                    notificationsUnavailableMessage,
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    onAllowExactAlarm = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            val intent = Intent(
                                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                "package:${context.packageName}".toUri()
                                            )
                                            exactAlarmLauncher.launch(intent)
                                        }
                                    },
                                )

                                HRT_MODE_STEP -> HrtModeStep(
                                    selected = hrtModeChoice,
                                    onSelect = { hrtModeChoice = it },
                                )

                                4 -> UsefulInfoStep(
                                    profile = uiState.userProfile,
                                    weightSyncOn = uiState.healthConnectWeightSyncEnabled &&
                                        healthConnectState.hasAccess,
                                    // With sync on, a Health Connect update pending included:
                                    // no weight means no records, not the prompt.
                                    weightEmptyRes = if (
                                        healthConnectState.isSyncOn(uiState.healthConnectWeightSyncEnabled)
                                    ) {
                                        R.string.personalization_weight_no_records
                                    } else {
                                        R.string.onboarding_useful_weight_desc
                                    },
                                    activeGroupCount = uiState.activeGroupCount,
                                    trackedMedicineCount = uiState.trackedMedicineCount,
                                    onSetWeightClick = { showWeightDialog = true },
                                    onAddGroupClick = {
                                        groupEditorOpenCount += 1
                                        showGroupEditor = true
                                    },
                                    onEnableStockClick = { showStockOnboarding = true },
                                )
                            }
                        }

                        OnboardingBottomChrome(
                            ctaLabel = when (currentStep) {
                                0 -> stringResource(R.string.onboarding_start_cta)
                                totalSteps - 1 -> stringResource(R.string.onboarding_open_app)
                                else -> stringResource(R.string.onboarding_continue)
                            },
                            ctaEnabled = when (currentStep) {
                                1 -> accepted
                                2 -> notificationsGranted
                                HRT_MODE_STEP -> hrtModeChoice != null
                                else -> true
                            },
                            secondaryButtonLabel = if (currentStep == 2 && showNotificationPermissionCard) {
                                stringResource(R.string.onboarding_skip_notifications)
                            } else {
                                null
                            },
                            onSecondaryButtonClick = if (currentStep == 2 && showNotificationPermissionCard) {
                                declineRemindersAndGoNext
                            } else {
                                null
                            },
                            // Once access is granted there is nothing left to skip, so
                            // the Skip action is disabled (kept in place for stability).
                            secondaryButtonEnabled = !notificationsGranted,
                            onCta = if (currentStep == HRT_MODE_STEP) saveHrtModeAndGoNext else goNext,
                        )
                    }
                }
            }
        }
    }

    if (showWeightDialog) {
        WeightSheet(
            profile = uiState.userProfile,
            syncEnabled = uiState.healthConnectWeightSyncEnabled,
            healthConnect = healthConnectState,
            isSyncing = isWeightSyncing,
            readingProblem = healthConnectReadingProblem,
            isInProgress = false,
            onSave = { value, unit -> viewModel.setWeight(value, unit).await() },
            onUnitChange = { unit -> viewModel.setWeightUnit(unit) },
            onClear = { viewModel.clearWeight().await() },
            onSyncEnable = viewModel::enableHealthConnectWeightSync,
            onSyncDisable = viewModel::disableHealthConnectWeightSync,
            onSyncNow = viewModel::syncWeightNow,
            onDismissRequest = { showWeightDialog = false },
            healthConnectDenial = rememberAccessDenials().healthConnect,
        )
    }

    // Onboarding's own host for its plan editor's discard dialog, blurring onboarding rather
    // than the app hidden beneath it.
    UnsavedChangesDialog(hazeState = LocalChromeHazeState.current)

    groupEditorMotion.transition.AnimatedVisibility(
        visible = { it },
        modifier = Modifier.fillMaxSize(),
        enter = sharedAxisXEnterTransition(
            density = density,
            layoutDirection = layoutDirection,
            forward = true,
        ),
        exit = sharedAxisXExitTransition(
            density = density,
            layoutDirection = layoutDirection,
            forward = false,
        ),
    ) {
        val editorViewModel: MedicationGroupEditorViewModel =
            hiltViewModel(key = "onboarding-group-editor-$groupEditorOpenCount")
        var pendingNewMedicineSlotLocalId by rememberSaveable {
            mutableStateOf<String?>(null)
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            MedicationGroupEditorScreen(
                onNavigateBack = {
                    showGroupEditor = false
                    true
                },
                onGroupSaved = {
                    showGroupEditor = false
                    true
                },
                drawBehindNavigationBar = true,
                viewModel = editorViewModel,
                unsavedChangesUntilDisposed = true,
                // Only for a plan with records, and the one made here is new.
                onErrorMessage = {},
                // Onboarding has no medicine catalog yet, so we skip the
                // (necessarily empty) medicine manager and open the
                // create-medicine-and-dose sheet directly.
                onOpenMedicinePicker = { localId ->
                    pendingNewMedicineSlotLocalId = localId
                },
            )
        }
        OnboardingNewMedicineSlotHost(
            pendingLocalId = pendingNewMedicineSlotLocalId,
            slotInstanceKey = "onboarding-new-medicine-slot-$groupEditorOpenCount",
            onDismiss = { pendingNewMedicineSlotLocalId = null },
            onSlotResolved = { localId, slot ->
                editorViewModel.addCompletedMedicationSlot(
                    localId = localId,
                    slot = slot,
                )
            },
        )
    }

    stockMotion.transition.AnimatedVisibility(
        visible = { it },
        modifier = Modifier.fillMaxSize(),
        enter = sharedAxisXEnterTransition(
            density = density,
            layoutDirection = layoutDirection,
            forward = true,
        ),
        exit = sharedAxisXExitTransition(
            density = density,
            layoutDirection = layoutDirection,
            forward = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            MedicinesScreen(
                onNavigateBack = { showStockOnboarding = false },
                onMedicineClick = { /* unreachable in OnboardingStockOptIn mode */ },
                launchMode = MedicineManagerLaunchMode.OnboardingStockOptIn,
            )
        }
    }
}

@Composable
internal fun OnboardingContentFrame(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val contentWidth = minOf(maxWidth, AppContentMaxWidth)
        Box(
            modifier = modifier
                .width(contentWidth)
                .fillMaxHeight(),
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnboardingNewMedicineSlotHost(
    pendingLocalId: String?,
    slotInstanceKey: String,
    onDismiss: () -> Unit,
    onSlotResolved: (
        localId: String,
        slot: com.mkx.hrttracker.ui.catalog.MedicineSlotResult,
    ) -> Unit,
) {
    if (pendingLocalId == null) return
    val viewModel: NewMedicineSlotViewModel = hiltViewModel(key = slotInstanceKey)
    // The sheet holds still while it saves (HrtSheetScaffold's isSaving); its own hide on
    // success goes through.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    LaunchedEffect(pendingLocalId) { viewModel.reset() }

    CreateMedicineThenDoseSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        onCloseClick = { hideBottomSheet(scope, sheetState) { onDismiss() } },
        onGroupSlotResolved = { slotResult, _, consumeSavedState ->
            // Append the medication synchronously so the editor underneath
            // reflects it while the sheet is still sliding away, instead of
            // popping in after the dismiss animation completes.
            onSlotResolved(pendingLocalId, slotResult)
            hideBottomSheet(scope, sheetState) {
                consumeSavedState()
                onDismiss()
            }
        },
        mode = CreateMedicineThenDoseSheetMode.GROUP_SLOT,
        viewModel = viewModel,
    )
}

// Stays in place while the steps slide below it; the first step hides it.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingTopChrome(
    step: Transition<Int>,
    progressTotal: Int,
) {
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // On a child transition, as the segments are: a seekable one, once ended, can seek its own
    // animations back to their start (when its total duration changes), which hid the bar.
    val showProgress = step.createChildTransition(label = "onboarding-progress-shown") { it >= 1 }
    val alpha by showProgress.animateFloat({ effects }, label = "onboarding-progress-alpha") {
        resolveOnboardingProgressAlpha(showProgress = it)
    }
    SegmentedProgress(
        total = progressTotal,
        current = step.createChildTransition(label = "onboarding-progress") {
            (it - 1).coerceIn(0, progressTotal - 1)
        },
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha)
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingBottomChrome(
    ctaLabel: String,
    ctaEnabled: Boolean,
    secondaryButtonLabel: String? = null,
    onSecondaryButtonClick: (() -> Unit)? = null,
    secondaryButtonEnabled: Boolean = true,
    onCta: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
    ) {
        if (secondaryButtonLabel != null && onSecondaryButtonClick != null) {
            FilledTonalButton(
                onClick = onSecondaryButtonClick,
                enabled = secondaryButtonEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = secondaryButtonLabel,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        HrtButton(
            text = ctaLabel,
            onClick = onCta,
            enabled = ctaEnabled,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = ImageVector.vectorResource(R.drawable.ic_arrow_forward),
            iconModifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)),
            iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight),
        )
    }
}

@Composable
private fun StartStep(
    animationPlayed: Boolean,
    onAnimationPlayed: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            AppIconHero(
                animationPlayed = animationPlayed,
                onAnimationPlayed = onAnimationPlayed,
            )
        }
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.onboarding_start_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            textAlign = TextAlign.Center
        )
    }
}

// The 1024 px artwork that the adaptive icon's 72 dp safe zone shows (the hero's circle).
private const val ICON_VIEWPORT = 1024f
private const val FEATHER_ICON_SCALE = 1.5f
// Outlines of the two feathers in ic_launcher_foreground, each starting where its quill's
// round cap ends and running clockwise.
private const val BLUE_FEATHER_PATH_DATA =
    "M248.114 780.481C252.962 778.011 259.108 780.418 277.502 777.084A151.302 151.302 0 0 0 347.860 744.041A1.800 1.800 0 0 0 348.502 742.670A258.900 258.900 0 0 1 357.573 675.759C360.498 665.002 365.101 650.817 373.703 634.821A185.755 185.755 0 0 1 486.736 544.053A1.800 1.800 0 0 0 488.045 542.375A160.565 160.565 0 0 0 479.280 485.024C479.013 484.251 478.781 483.603 479.137 482.912A1.800 1.800 0 0 1 480.717 481.936C481.490 481.928 481.974 482.420 482.538 483.014A81.282 81.282 0 0 1 489.349 491.207C491.589 494.294 491.730 494.943 492.349 495.357A1.800 1.800 0 0 0 494.765 494.973C495.246 494.361 495.141 493.678 495.021 492.867A200.705 200.705 0 0 1 528.098 350.125C528.562 349.448 528.959 348.878 529.729 348.763A1.800 1.800 0 0 1 531.751 350.148C531.911 350.861 531.579 351.406 531.052 355.233A87.900 87.900 0 0 0 530.644 375.805C530.725 376.632 530.806 377.339 531.442 377.808A1.800 1.800 0 0 0 533.328 377.961C534.036 377.600 534.222 376.914 534.445 376.115A219.157 219.157 0 0 1 590.518 280.014C604.563 265.953 615.952 258.376 624.502 252.004A233.529 233.529 0 0 0 688.278 179.625C688.631 179.001 688.896 178.525 689.497 178.290A1.800 1.800 0 0 1 691.084 178.428C691.635 178.762 691.817 179.276 692.054 179.953A382.935 382.935 0 0 1 696.884 418.325A1.800 1.800 0 0 0 696.806 418.888A371.651 371.651 0 0 1 348.557 797.496A1.800 1.800 0 0 1 348.443 797.500L256.441 797.500C251.946 797.500 247.614 797.500 244.919 793.790A9.000 9.000 0 0 1 248.114 780.481"
private const val PINK_FEATHER_PATH_DATA =
    "M245.988 778.075C252.776 774.617 261.938 778.298 284.043 772.710A134.102 134.102 0 0 0 356.317 725.939C362.630 717.965 369.330 707.639 383.517 691.246A416.692 416.692 0 0 1 571.194 567.197A1.800 1.800 0 0 0 572.350 566.059A356.479 356.479 0 0 1 713.203 382.872C729.724 371.925 741.904 365.836 751.327 360.752A405.018 405.018 0 0 0 841.586 294.467C842.075 293.990 842.436 293.637 843.037 293.561A1.800 1.800 0 0 1 844.476 294.018C844.921 294.425 845.015 294.922 845.137 295.595A286.559 286.559 0 0 1 741.080 571.586C740.428 572.102 739.866 572.542 739.810 573.338A1.800 1.800 0 0 0 740.695 575.017C741.381 575.420 742.063 575.209 742.857 574.959A252.282 252.282 0 0 0 782.262 558.769C782.967 558.407 783.541 558.108 784.248 558.329A1.800 1.800 0 0 1 785.465 559.637C785.633 560.356 785.295 560.910 784.879 561.585A343.494 343.494 0 0 1 639.588 691.816C638.865 692.159 638.269 692.438 638.017 693.145A1.800 1.800 0 0 0 638.349 694.921C638.836 695.488 639.493 695.538 640.292 695.592A141.750 141.750 0 0 0 668.368 694.691C669.181 694.584 669.867 694.486 670.473 694.976A1.800 1.800 0 0 1 671.107 696.730C670.954 697.493 670.365 697.860 669.669 698.292A684.382 684.382 0 0 1 384.364 797.057C366.737 799.020 351.988 799.968 340.408 800.528A857.957 857.957 0 0 1 256.806 800.489C250.116 800.159 245.072 799.833 241.835 795.377A11.700 11.700 0 0 1 245.988 778.075"

private class FeatherOutline(pathData: String) {
    val path = PathParser().parsePathString(pathData).toPath().asAndroidPath()
    private val measure = android.graphics.PathMeasure(path, false)
    val length = measure.length
    private val position = FloatArray(2)

    fun pointAt(distance: Float): Offset {
        measure.getPosTan(distance, position, null)
        return Offset(position[0], position[1])
    }

    fun segment(from: Float, to: Float): Path =
        android.graphics.Path().also { measure.getSegment(from, to, it, true) }.asComposePath()
}

// Two pens leave the quill together at the same speed: pink traces its whole outline, and
// blue branches off where it comes out from under pink and stops where it goes back under.
private class FeatherTrace {
    val blue = FeatherOutline(BLUE_FEATHER_PATH_DATA)
    val pink = FeatherOutline(PINK_FEATHER_PATH_DATA)
    val blueFrom: Float
    val blueLength: Float
    val branchAt: Float

    init {
        val samples = 1500
        val pinkArea = Region().apply {
            setPath(pink.path, Region(0, 0, ICON_VIEWPORT.toInt(), ICON_VIEWPORT.toInt()))
        }
        fun outsidePink(i: Int) = blue.pointAt(blue.length * i / samples)
            .let { !pinkArea.contains(it.x.toInt(), it.y.toInt()) }
        var first = 0
        while (first < samples && !outsidePink(first)) first++
        var last = first
        while (last < samples && outsidePink(last + 1)) last++
        blueFrom = blue.length * first / samples
        blueLength = blue.length * (last - first) / samples
        val emerges = blue.pointAt(blueFrom)
        branchAt = pink.length / samples * (0..samples).minBy {
            (pink.pointAt(pink.length * it / samples) - emerges).getDistanceSquared()
        }
    }
}

@Composable
private fun AppIconHero(
    animationPlayed: Boolean,
    onAnimationPlayed: () -> Unit,
) {
    val trace = remember { FeatherTrace() }
    val strokeColor = MaterialTheme.colorScheme.outlineVariant

    val drawProgress = remember { Animatable(if (animationPlayed) 1f else 0f) }
    val iconAlpha = remember { Animatable(if (animationPlayed) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (animationPlayed) return@LaunchedEffect
        delay(150)
        drawProgress.animateTo(1f, animationSpec = tween(durationMillis = 1100, easing = EaseInOut))
        iconAlpha.animateTo(1f, animationSpec = tween(durationMillis = 450))
        onAnimationPlayed()
    }

    Box(modifier = Modifier.size(160.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .alpha(1f - iconAlpha.value)
        ) {
            val pinkDrawn = drawProgress.value * trace.pink.length
            val blueDrawn = (pinkDrawn - trace.branchAt).coerceIn(0f, trace.blueLength)
            val stroke = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val scale = size.minDimension / ICON_VIEWPORT
            withTransform({ scale(scale, scale, pivot = Offset.Zero) }) {
                drawPath(trace.blue.segment(trace.blueFrom, trace.blueFrom + blueDrawn), strokeColor, style = stroke)
                drawPath(trace.pink.segment(0f, pinkDrawn), strokeColor, style = stroke)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .alpha(iconAlpha.value)
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher_background),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(FEATHER_ICON_SCALE)
            )

            // The launcher's foreground mipmap gives at most 288 px across this circle, soft at
            // 160 dp: this is the same artwork at 1024 px, already cropped to the circle.
            Image(
                painter = painterResource(R.drawable.onboarding_icon_foreground),
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun StepHeader(
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    iconBg: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconFg: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    title: String,
    desc: String,
) {
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(MaterialTheme.shapes.large)
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(36.dp),
                )
            } else if (iconPainter != null) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = desc,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DisclaimerStep(
    accepted: Boolean,
    onAcceptedChange: (Boolean) -> Unit,
    readToBottom: Boolean,
    onReadToBottom: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    // canScrollForward starts true (maxValue is Int.MAX_VALUE pre-layout) and
    // becomes false either at the bottom or when the text already fits, so this
    // also unlocks the checkbox immediately when there's nothing to scroll.
    LaunchedEffect(scrollState.canScrollForward) {
        if (!scrollState.canScrollForward) onReadToBottom()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        StepHeader(
            iconPainter = painterResource(R.drawable.ic_privacy_tip),
            title = stringResource(R.string.onboarding_disclaimer_title),
            desc = stringResource(R.string.onboarding_disclaimer_subtitle),
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
            ) {
                DisclaimerSection(
                    heading = stringResource(R.string.onboarding_disclaimer_data_heading),
                    body = stringResource(R.string.onboarding_disclaimer_data_body),
                )
                DisclaimerSection(
                    heading = stringResource(R.string.onboarding_disclaimer_estimates_heading),
                    body = stringResource(R.string.onboarding_disclaimer_estimates_body),
                )
                DisclaimerSection(
                    heading = stringResource(R.string.onboarding_disclaimer_advice_heading),
                    body = stringResource(R.string.onboarding_disclaimer_advice_body),
                )
                DisclaimerSection(
                    heading = stringResource(R.string.onboarding_disclaimer_reminders_heading),
                    body = stringResource(R.string.onboarding_disclaimer_reminders_body),
                    isLast = true,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                color = MaterialTheme.colorScheme.primary,
                                textDecoration = TextDecoration.Underline,
                            )
                        ) {
                            append(stringResource(R.string.onboarding_disclaimer_view_full_policy))
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clickable(onClick = onOpenPrivacyPolicy)
                        .padding(vertical = 4.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        AcceptanceCheckbox(
            checked = accepted,
            locked = !readToBottom,
            label = stringResource(R.string.onboarding_disclaimer_acknowledge_read),
            onToggle = {
                if (readToBottom) {
                    onAcceptedChange(!accepted)
                } else {
                    // Nudge the user to actually read it: tapping before
                    // reaching the bottom scrolls there, which unlocks the
                    // checkbox via the canScrollForward effect above.
                    scope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
                }
            },
            index = 0,
            count = 1,
        )
    }
}

@Composable
private fun DisclaimerSection(
    heading: String,
    body: String,
    isLast: Boolean = false,
) {
    Text(
        text = heading,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 4.dp),
    )
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = if (isLast) 0.dp else 12.dp),
    )
}

@Composable
private fun AcceptanceCheckbox(
    checked: Boolean,
    locked: Boolean,
    label: String,
    onToggle: () -> Unit,
    index: Int,
    count: Int,
) {
    val containerColor = if (checked) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val textColor = if (checked) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    EditorSegmentedListItem(
        index = index,
        count = count,
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth(),
        containerColor = containerColor,
        trailingContent = {
            Crossfade(targetState = locked, label = "acceptanceTrailing") { isLocked ->
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLocked) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_downward),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onToggle() },
                        )
                    }
                }
            }
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier
                .padding(start = 8.dp),
        )
    }
}

@Composable
private fun NotificationsStep(
    notificationsGranted: Boolean,
    exactAlarmGranted: Boolean,
    showNotificationPermissionCard: Boolean,
    showReminderMasterCard: Boolean,
    showExactAlarmCard: Boolean,
    remindersEnabled: Boolean,
    onRemindersEnabledChange: (Boolean) -> Unit,
    onAllowNotifications: () -> Unit,
    onAllowExactAlarm: () -> Unit,
) {
    // The notification permission and reminder master cards are mutually
    // exclusive primary cards; either, both-absent, or neither may be shown.
    val primaryCardShown = showNotificationPermissionCard || showReminderMasterCard
    val cardCount =
        (if (primaryCardShown) 1 else 0) + (if (showExactAlarmCard) 1 else 0)
    val exactAlarmIndex = if (primaryCardShown) 1 else 0
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        StepHeader(
            iconPainter = painterResource(R.drawable.ic_notifications),
            title = stringResource(R.string.onboarding_notifications_title),
            desc = stringResource(
                when {
                    showNotificationPermissionCard && showExactAlarmCard ->
                        R.string.onboarding_notifications_subtitle

                    showNotificationPermissionCard ->
                        R.string.onboarding_notifications_permission_subtitle

                    showExactAlarmCard ->
                        R.string.onboarding_notifications_master_alarm_subtitle

                    else ->
                        R.string.onboarding_notifications_master_subtitle
                }
            ),
        )

        if (showNotificationPermissionCard) {
            PermissionCard(
                iconPainter = painterResource(R.drawable.ic_notifications),
                title = stringResource(R.string.onboarding_notifications_app_title),
                desc = stringResource(R.string.onboarding_notifications_app_desc),
                granted = notificationsGranted,
                optional = false,
                onAllow = onAllowNotifications,
                index = 0,
                count = cardCount,
            )
        }
        if (showReminderMasterCard) {
            ReminderMasterCard(
                iconPainter = painterResource(R.drawable.ic_notifications),
                title = stringResource(R.string.settings_reminders),
                desc = stringResource(R.string.onboarding_notifications_app_desc),
                remindersEnabled = remindersEnabled,
                onRemindersEnabledChange = onRemindersEnabledChange,
                index = 0,
                count = cardCount,
            )
        }
        if (showExactAlarmCard) {
            if (primaryCardShown) {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.list_segment_gap)))
            }
            PermissionCard(
                iconPainter = painterResource(R.drawable.ic_alarm_filled),
                title = stringResource(R.string.onboarding_notifications_alarm_title),
                desc = stringResource(R.string.onboarding_notifications_alarm_desc),
                granted = exactAlarmGranted,
                optional = true,
                onAllow = onAllowExactAlarm,
                index = exactAlarmIndex,
                count = cardCount,
            )
        }
    }
}

@Composable
private fun ReminderMasterCard(
    iconPainter: Painter,
    title: String,
    desc: String,
    remindersEnabled: Boolean,
    onRemindersEnabledChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
) {
    EditorSegmentedListItem(
        index = index,
        count = count,
        onClick = { onRemindersEnabledChange(!remindersEnabled) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = remindersEnabled,
                onCheckedChange = onRemindersEnabledChange,
            )
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    title: String,
    desc: String,
    granted: Boolean,
    optional: Boolean,
    onAllow: () -> Unit,
    index: Int,
    count: Int,
) {
    EditorSegmentedListItem(
        index = index,
        count = count,
        onClick = { if (!granted) onAllow() },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                } else if (iconPainter != null) {
                    Icon(
                        painter = iconPainter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .alignByBaseline()
                    )
                    if (optional) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.onboarding_notifications_optional),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .alignByBaseline()
                        )
                    }
                }
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            AllowButton(
                granted = granted,
                onClick = { if (!granted) onAllow() },
                actionIconPainter = painterResource(R.drawable.ic_arrow_forward)
            )
        }

    }
}

@Composable
private fun AllowButton(
    granted: Boolean,
    onClick: () -> Unit,
    actionIconPainter: Painter,
    actionIconSize: Dp = 18.dp,
) {
    CompositionLocalProvider(
        LocalMinimumInteractiveComponentSize provides Dp.Unspecified
    ) {
        if (granted) {
            IconButton(
                onClick = {},
                enabled = false,
                colors = IconButtonDefaults.iconButtonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.primary,
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            FilledTonalIconButton(
                onClick = onClick,
            ) {
                Icon(
                    painter = actionIconPainter,
                    contentDescription = null,
                    modifier = Modifier.size(actionIconSize),
                )
            }
        }
    }
}

@Composable
private fun HrtModeStep(
    selected: HrtMode?,
    onSelect: (HrtMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        StepHeader(
            iconPainter = painterResource(R.drawable.ic_flag),
            title = stringResource(R.string.onboarding_hrt_mode_title),
            desc = stringResource(R.string.onboarding_hrt_mode_desc),
        )
        HrtModeOptions(selected = selected, onSelect = onSelect)
    }
}

@Composable
private fun UsefulInfoStep(
    profile: UserProfile,
    weightSyncOn: Boolean,
    @StringRes weightEmptyRes: Int,
    activeGroupCount: Int,
    trackedMedicineCount: Int,
    onSetWeightClick: () -> Unit,
    onAddGroupClick: () -> Unit,
    onEnableStockClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        StepHeader(
            icon = Icons.Rounded.Checklist,
            title = stringResource(R.string.onboarding_useful_title),
            desc = stringResource(R.string.onboarding_useful_subtitle),
        )

        InfoCard(
            iconPainter = painterResource(R.drawable.ic_monitor_weight),
            title = stringResource(R.string.onboarding_useful_weight_title),
            // Sync on counts as set, like the Settings weight row.
            desc = formatWeightSummary(profile, weightEmptyRes).let { summary ->
                weightRowText(
                    summary = summary,
                    withSource = stringResource(R.string.personalization_weight_display_health_connect, summary),
                    syncOn = weightSyncOn,
                    profile = profile,
                )
            },
            index = 0,
            count = 3,
            actionGranted = weightSyncOn || profile.weightOriginalValue != null,
            onActionClick = onSetWeightClick,
            actionIconPainter = painterResource(R.drawable.ic_edit),
            actionIconSize = 16.dp
        )
        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.list_segment_gap)))
        val hasGroup = activeGroupCount > 0
        InfoCard(
            iconPainter = painterResource(R.drawable.ic_medication),
            title = stringResource(R.string.onboarding_useful_plan_title),
            desc = if (hasGroup) {
                stringResource(R.string.onboarding_useful_plan_added)
            } else {
                stringResource(R.string.onboarding_useful_plan_desc)
            },
            index = 1,
            count = 3,
            actionGranted = hasGroup,
            onActionClick = if (hasGroup) null else onAddGroupClick,
            showActionWhenGranted = true,
            actionIconPainter = painterResource(R.drawable.ic_add),
            actionIconSize = 22.dp
        )
        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.list_segment_gap)))
        val hasTrackedStock = trackedMedicineCount > 0
        InfoCard(
            iconPainter = painterResource(R.drawable.ic_box),
            title = stringResource(R.string.onboarding_useful_stock_title),
            desc = if (hasTrackedStock) {
                stringResource(R.string.onboarding_useful_stock_added)
            } else {
                stringResource(R.string.onboarding_useful_stock_desc)
            },
            index = 2,
            count = 3,
            actionGranted = hasTrackedStock,
            onActionClick = if (hasTrackedStock) null else onEnableStockClick,
            showActionWhenGranted = true,
            actionIconPainter = painterResource(R.drawable.ic_arrow_forward),
            actionIconSize = 18.dp,
            iconSize = 22.dp
        )
    }
}

@Composable
private fun InfoCard(
    iconPainter: Painter,
    iconSize: Dp = 24.dp,
    iconBg: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    iconFg: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    title: String,
    desc: String,
    index: Int,
    count: Int,
    actionGranted: Boolean = false,
    onActionClick: (() -> Unit)? = null,
    actionIconPainter: Painter,
    actionIconSize: Dp,
    showActionWhenGranted: Boolean = false,
) {
    val showAction = onActionClick != null || (actionGranted && showActionWhenGranted)
    EditorSegmentedListItem(
        index = index,
        count = count,
        onClick = onActionClick ?: {},
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(iconSize),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showAction) {
                Spacer(modifier = Modifier.width(12.dp))
                AllowButton(
                    granted = actionGranted,
                    onClick = onActionClick ?: {},
                    actionIconPainter = actionIconPainter,
                    actionIconSize = actionIconSize
                )
            }
        }
    }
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

@Composable
private fun OnboardingStepPreviewFrame(
    step: Int,
    ctaLabel: String,
    ctaEnabled: Boolean = true,
    secondaryButtonLabel: String? = null,
    showSkip: Boolean = false,
    content: @Composable () -> Unit,
) {
    HrtTrackerTheme(dynamicColor = false) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            OnboardingContentFrame {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding(),
                ) {
                    OnboardingTopChrome(
                        step = updateTransition(step, label = "onboarding-step"),
                        progressTotal = 4,
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        content()
                    }
                    OnboardingBottomChrome(
                        ctaLabel = ctaLabel,
                        ctaEnabled = ctaEnabled,
                        secondaryButtonLabel = secondaryButtonLabel,
                        onSecondaryButtonClick = if (secondaryButtonLabel != null) {
                            {}
                        } else {
                            null
                        },
                        secondaryButtonEnabled = true,
                        onCta = { },
                    )
                }
            }
        }
    }
}

@Preview(
    name = "Onboarding Start",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun OnboardingStartPreview() {
    OnboardingStepPreviewFrame(
        step = 0,
        ctaLabel = stringResource(R.string.onboarding_start_cta),
    ) {
        StartStep(animationPlayed = false, onAnimationPlayed = { })
    }
}

@Preview(
    name = "Onboarding Disclaimer",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun OnboardingDisclaimerPreview() {
    OnboardingStepPreviewFrame(
        step = 1,
        ctaLabel = stringResource(R.string.onboarding_continue),
        ctaEnabled = false,
    ) {
        DisclaimerStep(
            accepted = false,
            onAcceptedChange = { },
            readToBottom = false,
            onReadToBottom = { },
            onOpenPrivacyPolicy = { },
        )
    }
}

@Preview(
    name = "Onboarding Notifications",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun OnboardingNotificationsPreview() {
    OnboardingStepPreviewFrame(
        step = 2,
        ctaLabel = stringResource(R.string.onboarding_continue),
        ctaEnabled = false,
        secondaryButtonLabel = stringResource(R.string.onboarding_skip_notifications),
        showSkip = true,
    ) {
        NotificationsStep(
            notificationsGranted = false,
            exactAlarmGranted = false,
            showNotificationPermissionCard = true,
            showReminderMasterCard = false,
            showExactAlarmCard = true,
            remindersEnabled = false,
            onRemindersEnabledChange = { },
            onAllowNotifications = { },
            onAllowExactAlarm = { },
        )
    }
}

@Preview(
    name = "Onboarding HRT Mode",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun OnboardingHrtModePreview() {
    OnboardingStepPreviewFrame(
        step = HRT_MODE_STEP,
        ctaLabel = stringResource(R.string.onboarding_continue),
        ctaEnabled = false,
    ) {
        HrtModeStep(selected = null, onSelect = { })
    }
}

@Preview(
    name = "Onboarding Useful Info",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun OnboardingUsefulInfoPreview() {
    OnboardingStepPreviewFrame(
        step = 4,
        ctaLabel = stringResource(R.string.onboarding_open_app),
        showSkip = true,
    ) {
        UsefulInfoStep(
            profile = UserProfile(),
            weightSyncOn = false,
            weightEmptyRes = R.string.onboarding_useful_weight_desc,
            activeGroupCount = 0,
            trackedMedicineCount = 0,
            onSetWeightClick = {},
            onAddGroupClick = {},
            onEnableStockClick = {},
        )
    }
}
