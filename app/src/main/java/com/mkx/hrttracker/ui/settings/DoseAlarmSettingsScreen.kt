package com.mkx.hrttracker.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.settings.DoseAlarmSettings
import com.mkx.hrttracker.model.settings.DoseAlarmVibrationPattern
import com.mkx.hrttracker.reminder.canUseFullScreenIntents
import com.mkx.hrttracker.ui.alarm.DoseAlarmActivity
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenuItem
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.PreferenceMenuListItem
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Settings' Full-screen alarm page: whether a dose reminder opens the alarm, and how it rings. */
@Composable
fun DoseAlarmSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DoseAlarmSettingsViewModel = hiltViewModel(),
) {
    val alarm = viewModel.settingsState.collectAsStateWithLifecycle().value.doseAlarm
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val latestContext by rememberUpdatedState(context)
    val activity = LocalActivity.current
    // Nothing announces the grant, so it is read again on the way back from the system's page.
    var hasFullScreenAccess by remember { mutableStateOf(canUseFullScreenIntents(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasFullScreenAccess = canUseFullScreenIntents(context)
    }
    LaunchedEffect(viewModel) {
        viewModel.updateFailures.collect {
            Toast.makeText(
                latestContext,
                latestContext.getString(R.string.settings_update_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val soundPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val picked = result.data?.let { data ->
            IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        }
        // The picker's Default is stored as none, which rings whatever the device's alarm tone is.
        viewModel.update { it.copy(soundUri = picked?.takeUnless(RingtoneManager::isDefault)?.toString()) }
    }
    val soundPickerTitle = stringResource(R.string.dose_alarm_settings_tone)
    val defaultToneLabel = stringResource(R.string.dose_alarm_settings_tone_default)
    val unknownToneLabel = stringResource(R.string.dose_alarm_settings_tone_unknown)
    val toneLabel by produceState(initialValue = "", alarm.soundUri, defaultToneLabel, unknownToneLabel) {
        value = when (val uri = alarm.soundUri) {
            null -> defaultToneLabel
            else -> withContext(Dispatchers.IO) {
                runCatching { RingtoneManager.getRingtone(context, uri.toUri())?.getTitle(context) }.getOrNull()
            } ?: unknownToneLabel
        }
    }

    DoseAlarmSettingsScreenContent(
        alarm = alarm,
        plans = plans,
        toneLabel = toneLabel,
        hasFullScreenAccess = hasFullScreenAccess,
        onUpdate = viewModel::update,
        onPlanIncludedChange = viewModel::setPlanIncluded,
        onPickTone = {
            try {
                soundPickerLauncher.launch(alarmTonePickerIntent(soundPickerTitle, alarm.soundUri))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, context.getString(R.string.settings_update_failed), Toast.LENGTH_SHORT).show()
            }
        },
        onOpenFullScreenAccess = { activity?.let(::openFullScreenAccessSettings) },
        onTryAlarm = { activity?.startActivity(DoseAlarmActivity.previewIntent(activity)) },
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DoseAlarmSettingsScreenContent(
    alarm: DoseAlarmSettings,
    plans: List<MedicationGroup>?,
    toneLabel: String,
    hasFullScreenAccess: Boolean,
    onUpdate: ((DoseAlarmSettings) -> DoseAlarmSettings) -> Unit,
    onPlanIncludedChange: (UUID, Boolean) -> Unit,
    onPickTone: () -> Unit,
    onOpenFullScreenAccess: () -> Unit,
    onTryAlarm: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(scrollState = scrollState, state = rememberTopAppBarState())
    val pageTitleText = stringResource(R.string.dose_alarm_settings_title)
    val pageTitle = rememberPageTitleState()
    var isPatternMenuOpen by remember { mutableStateOf(false) }
    var isRingTimeMenuOpen by remember { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                title = { Text(text = pageTitleText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                pageTitle = pageTitle,
                navigationIcon = {
                    TopAppBarNavigation {
                        TopAppBarButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.navigate_back),
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
            ) {
                PageTitle(text = pageTitleText, state = pageTitle)
                HrtSection(title = null, topPadding = false) {
                    item {
                        DoseAlarmSwitchItem(
                            title = stringResource(R.string.dose_alarm_settings_show),
                            supportingText = stringResource(R.string.dose_alarm_settings_show_summary),
                            icon = R.drawable.ic_alarm_filled,
                            checked = alarm.enabled,
                            onCheckedChange = { on -> onUpdate { it.copy(enabled = on) } },
                        )
                    }
                    animatedItem(visible = alarm.enabled && !hasFullScreenAccess) {
                        SettingsSupportMessage(
                            text = stringResource(R.string.dose_alarm_settings_access),
                            painter = painterResource(R.drawable.ic_error_outline),
                            onClick = onOpenFullScreenAccess,
                            showChevron = true,
                        )
                    }
                    animatedItem(visible = alarm.enabled) {
                        DoseAlarmSwitchItem(
                            title = stringResource(R.string.dose_alarm_settings_sound),
                            supportingText = stringResource(R.string.dose_alarm_settings_sound_summary),
                            icon = R.drawable.ic_notifications,
                            checked = alarm.soundEnabled,
                            onCheckedChange = { on -> onUpdate { it.copy(soundEnabled = on) } },
                        )
                    }
                    animatedItem(visible = alarm.enabled && alarm.soundEnabled) {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.dose_alarm_settings_tone),
                            supportingText = toneLabel,
                            onClick = onPickTone,
                            leadingContent = {
                                SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_schedule))
                            },
                            trailingContent = { SettingsChevronTrailingIcon() },
                        )
                    }
                    animatedItem(visible = alarm.enabled) {
                        DoseAlarmSwitchItem(
                            title = stringResource(R.string.dose_alarm_settings_vibration),
                            icon = R.drawable.ic_smartphone,
                            checked = alarm.vibrationEnabled,
                            onCheckedChange = { on -> onUpdate { it.copy(vibrationEnabled = on) } },
                        )
                    }
                    animatedItem(visible = alarm.enabled && alarm.vibrationEnabled) {
                        PreferenceMenuListItem(
                            title = stringResource(R.string.dose_alarm_settings_vibration_pattern),
                            value = vibrationPatternLabel(alarm.vibrationPattern),
                            expanded = isPatternMenuOpen,
                            onExpandedChange = { isPatternMenuOpen = it },
                            leadingContent = {
                                SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_repeat))
                            },
                            items = DoseAlarmVibrationPattern.entries.map { pattern ->
                                HrtDropdownMenuItem(
                                    text = vibrationPatternLabel(pattern),
                                    onClick = { onUpdate { it.copy(vibrationPattern = pattern) } },
                                    selected = pattern == alarm.vibrationPattern,
                                )
                            },
                        )
                    }
                    animatedItem(visible = alarm.enabled) {
                        PreferenceMenuListItem(
                            title = stringResource(R.string.dose_alarm_settings_ring_time),
                            value = ringTimeLabel(alarm.ringSeconds),
                            expanded = isRingTimeMenuOpen,
                            onExpandedChange = { isRingTimeMenuOpen = it },
                            leadingContent = {
                                SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_timer))
                            },
                            items = DoseAlarmSettings.RING_SECONDS.map { seconds ->
                                HrtDropdownMenuItem(
                                    text = ringTimeLabel(seconds),
                                    onClick = { onUpdate { it.copy(ringSeconds = seconds) } },
                                    selected = seconds == alarm.ringSeconds,
                                )
                            },
                        )
                    }
                    animatedItem(visible = alarm.enabled) {
                        SupportMessageListItem(
                            text = stringResource(R.string.dose_alarm_settings_ring_time_summary),
                            painter = painterResource(R.drawable.ic_info),
                        )
                    }
                }

                if (alarm.enabled) {
                    HrtFilledTonalButton(
                        text = stringResource(R.string.dose_alarm_settings_try),
                        onClick = onTryAlarm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        iconPainter = painterResource(R.drawable.ic_alarm_filled),
                    )
                    plans?.let { shown ->
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                        HrtSection(title = stringResource(R.string.dose_alarm_settings_plans)) {
                            if (shown.isEmpty()) {
                                item {
                                    SupportMessageListItem(
                                        text = stringResource(R.string.dose_alarm_settings_plans_empty),
                                        painter = painterResource(R.drawable.ic_info),
                                    )
                                }
                            }
                            shown.forEach { plan ->
                                item {
                                    DoseAlarmSwitchItem(
                                        title = plan.name,
                                        icon = R.drawable.ic_medication,
                                        checked = plan.uuid !in alarm.excludedGroupUuids,
                                        onCheckedChange = { on -> onPlanIncludedChange(plan.uuid, on) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DoseAlarmSwitchItem(
    title: String,
    @DrawableRes icon: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    supportingText: String? = null,
) {
    SettingsSegmentedListItem(
        title = title,
        supportingText = supportingText,
        onClick = { onCheckedChange(!checked) },
        leadingContent = { SettingsLeadingIconSlot(painter = painterResource(icon)) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
    )
}

@Composable
private fun vibrationPatternLabel(pattern: DoseAlarmVibrationPattern): String = stringResource(
    when (pattern) {
        DoseAlarmVibrationPattern.CONTINUOUS -> R.string.dose_alarm_settings_vibration_continuous
        DoseAlarmVibrationPattern.THREE_PULSES -> R.string.dose_alarm_settings_vibration_three_pulses
    }
)

@Composable
private fun ringTimeLabel(seconds: Int): String =
    if (seconds < 60) {
        stringResource(R.string.dose_alarm_settings_ring_time_seconds, seconds)
    } else {
        stringResource(R.string.settings_reminder_repeats_interval_value, seconds / 60)
    }

private fun alarmTonePickerIntent(title: String, currentUri: String?): Intent =
    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
        .putExtra(
            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
            currentUri?.toUri() ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
        )

/** The system's page for full-screen notifications, or the app's notifications where it has none. */
private fun openFullScreenAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:${context.packageName}".toUri())
            )
            return
        } catch (_: ActivityNotFoundException) {
            // Some builds leave the page out.
        }
    }
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
}
