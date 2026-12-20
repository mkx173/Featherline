package com.mkx.hrttracker.ui.alarm

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.mkx.hrttracker.MainActivity
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.settings.DoseAlarmSettings
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.ACTION_MEDICATION_REMINDER_LOG_NOW
import com.mkx.hrttracker.reminder.ACTION_MEDICATION_REMINDER_SKIP
import com.mkx.hrttracker.reminder.ACTION_MEDICATION_REMINDER_SNOOZE
import com.mkx.hrttracker.reminder.EXTRA_NOTIFICATION_TAG
import com.mkx.hrttracker.reminder.EXTRA_REMINDER_SLOTS
import com.mkx.hrttracker.reminder.MedicationReminderBundle
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.ReminderNotificationManager
import com.mkx.hrttracker.reminder.buildReminderActionIntent
import com.mkx.hrttracker.reminder.buildReminderContentIntent
import com.mkx.hrttracker.reminder.medicationReminderSlotFromStorageValue
import com.mkx.hrttracker.reminder.remainingMedicationReminderBundle
import com.mkx.hrttracker.reminder.toStorageValue
import com.mkx.hrttracker.ui.security.applyHideScreenContent
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import com.mkx.hrttracker.util.rememberAppLanguageContext
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/**
 * The full-screen dose alarm. The system opens it from a dose reminder's full-screen intent while
 * the phone is locked or its screen is off; it turns the screen on, shows over the lock screen and
 * rings until it is answered or [DoseAlarmSettings.ringSeconds] pass.
 *
 * It is another face of the notification, not a second pipeline: Log, Skip and Snooze send the
 * notification's own broadcasts, and Dismiss or no answer only closes it, so the notification and
 * its repeats go on. It shows no more than the notification does on the lock screen: medication
 * details follow Hide medication details, and stay hidden over the lock screen with app lock on.
 */
@AndroidEntryPoint
class DoseAlarmActivity : AppCompatActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var medicationGroupRepository: MedicationGroupRepository

    @Inject
    lateinit var medicationLogRepository: MedicationLogRepository

    @Inject
    lateinit var medicationReminderScheduler: MedicationReminderScheduler

    @Inject
    lateinit var diagnosticsLogger: AppDiagnosticsLogger

    private val ringer by lazy { DoseAlarmRinger(this) }

    @Inject
    lateinit var reminderNotificationManager: ReminderNotificationManager

    /** The alarms waiting, the first one shown. */
    private var requests by mutableStateOf(emptyList<DoseAlarmRequest>())

    /** Closed here, and not opened again by [nextAlarms] while their notification is still up. */
    private var closed = emptySet<DoseAlarmRequest>()
    private val openedAt = Instant.now()

    /** What the shown alarm rings with, from when ([SystemClock.elapsedRealtime]); null once silent. */
    private var ringing: Pair<DoseAlarmSettings, Long>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.Transparent.toArgb(), Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.auto(Color.Transparent.toArgb(), Color.Transparent.toArgb()),
        )
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        requests = listOfNotNull(doseAlarmRequestFrom(intent))
        if (requests.isEmpty()) {
            diagnosticsLogger.info(TAG, "dose_alarm_finish reason=invalid_intent")
            finish()
            return
        }
        setContent {
            // The theme, the language and what may be shown all come from them: nothing is drawn
            // before they are read.
            val settings by produceState<SettingsState?>(initialValue = null) {
                value = try {
                    settingsRepository.getCurrentSettings()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    diagnosticsLogger.warning(TAG, "dose_alarm_settings_failed", error)
                    finish()
                    null
                }
            }
            val request = requests.firstOrNull()
            settings?.let { loaded -> request?.let { key(it) { Alarm(request = it, settings = loaded) } } }
        }
    }

    @Composable
    private fun Alarm(request: DoseAlarmRequest, settings: SettingsState) {
        val content by produceState<DoseAlarmContent?>(initialValue = null) {
            if (request is DoseAlarmRequest.Preview) {
                value = DoseAlarmContent.Preview
                return@produceState
            }
            // Logged or skipped from the notification or the app while this shows: it closes.
            while (true) {
                val pending = loadPendingBundle(request as DoseAlarmRequest.Dose)
                if (pending == null) {
                    close(request, reason = "nothing_pending")
                    return@produceState
                }
                value = DoseAlarmContent.Pending(pending)
                delay(PENDING_RECHECK_MS)
            }
        }
        val shown = content ?: return
        // Only once there is a dose to show, so one logged meanwhile closes without a sound.
        LaunchedEffect(Unit) {
            startRinging(settings.doseAlarm)
            delay(settings.doseAlarm.ringSeconds * 1_000L)
            // Left up, it would wait for a stray touch. Those behind it have waited as long.
            diagnosticsLogger.info(TAG, "dose_alarm_finish reason=unanswered")
            stopRinging()
            finish()
        }
        LaunchedEffect(settings.hideScreenContentEnabled) {
            applyHideScreenContent(settings.hideScreenContentEnabled)
        }
        val localizedContext = rememberAppLanguageContext(settings.appLanguageOption.languageTag)
        CompositionLocalProvider(
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedContext.resources.configuration,
            LocalActivity provides this,
        ) {
            HrtTrackerTheme(
                darkTheme = settings.darkModeOption.resolveDarkTheme(isSystemInDarkTheme()),
                dynamicColor = settings.adaptiveColorEnabled,
                amoled = settings.pureBlackEnabled,
            ) {
                val bundle = (shown as? DoseAlarmContent.Pending)?.bundle
                DoseAlarmScreen(
                    content = shown,
                    hideMedicationDetails = settings.hideMedicationDetails ||
                        (settings.screenLockProtectionEnabled && isKeyguardLocked()),
                    onLog = { answer(request, bundle, ACTION_MEDICATION_REMINDER_LOG_NOW) },
                    onSkip = { answer(request, bundle, ACTION_MEDICATION_REMINDER_SKIP) },
                    snoozeMinutes = settings.reminderSnoozeMinutes,
                    onSnooze = { answer(request, bundle, ACTION_MEDICATION_REMINDER_SNOOZE) },
                    onDismiss = { close(request, reason = "dismissed") },
                    onOpenApp = { openApp(bundle) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val request = doseAlarmRequestFrom(intent) ?: return
        closed = closed - request
        // A repeat of one already waiting shows it once.
        if (request !in requests) requests = requests + request
    }

    override fun onStart() {
        super.onStart()
        // Turning the screen on over the lock screen can stop and start the activity again.
        ringing?.let { (settings, _) -> ringer.start(settings) }
    }

    override fun onStop() {
        super.onStop()
        ringer.stop()
        // Stopped by you, as with the power button, and not by the screen coming on: it stays silent.
        ringing = ringing?.takeIf { (_, since) -> SystemClock.elapsedRealtime() - since < SCREEN_ON_SETTLE_MS }
    }

    override fun onDestroy() {
        ringer.stop()
        super.onDestroy()
    }

    /** A volume key silences the alarm, as a phone call's, and leaves it on the screen. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isVolumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!isVolumeKey || ringing == null) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) stopRinging()
        return true
    }

    private fun startRinging(settings: DoseAlarmSettings) {
        ringing = settings to SystemClock.elapsedRealtime()
        ringer.start(settings)
    }

    private fun stopRinging() {
        ringing = null
        ringer.stop()
    }

    /** Sends the notification's own [action] for what is shown, then closes; a preview only closes. */
    private fun answer(request: DoseAlarmRequest, bundle: MedicationReminderBundle?, action: String) {
        // One answer per alarm: nothing more is sent once it has gone.
        if (request !in requests) return
        if (bundle != null && request is DoseAlarmRequest.Dose) {
            sendBroadcast(buildReminderActionIntent(this, action, bundle, request.notificationTag))
        }
        close(request, reason = action)
    }

    /** Goes on to the next alarm waiting, if any. */
    private fun close(request: DoseAlarmRequest, reason: String) {
        stopRinging()
        closed = closed + request
        requests = (requests - request).ifEmpty { if (request is DoseAlarmRequest.Dose) nextAlarms() else emptyList() }
        diagnosticsLogger.info(TAG, "dose_alarm_close reason=$reason waiting=${requests.size}")
        if (requests.isEmpty()) finish()
    }

    /**
     * The alarms posted with this one that it hasn't shown. Plans due at one time each post theirs,
     * but the system opens only the first: that one has woken the screen.
     */
    private fun nextAlarms(): List<DoseAlarmRequest> =
        reminderNotificationManager.activeDoseAlarms(since = openedAt.minus(POSTED_TOGETHER))
            .mapNotNull(::doseAlarmRequestFrom)
            .filter { request -> request !in closed }

    private fun openApp(bundle: MedicationReminderBundle?) {
        stopRinging()
        val launch = {
            startActivity(
                if (bundle == null) {
                    Intent(this, MainActivity::class.java)
                } else {
                    buildReminderContentIntent(this, bundle, bundle.notificationTag)
                }
            )
            finish()
        }
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        if (keyguardManager?.isKeyguardLocked != true) return launch()
        keyguardManager.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = launch()
            },
        )
    }

    private fun isKeyguardLocked(): Boolean =
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /** What the dose still misses, as the notification would show it; null once there is nothing to take. */
    private suspend fun loadPendingBundle(request: DoseAlarmRequest.Dose): MedicationReminderBundle? {
        return try {
            // One plan's dose per reminder.
            val slot = request.slots.first()
            val skippedThrough = medicationReminderScheduler.skippedThrough(slot.groupUuid)
            if (skippedThrough != null && !slot.scheduledAt.isAfter(skippedThrough)) return null
            val snooze = medicationReminderScheduler.snooze(slot.groupUuid)
            if (snooze?.doseAt == slot.scheduledAt && snooze.until.isAfter(Instant.now())) return null
            val group = medicationGroupRepository.getGroup(slot.groupUuid) ?: return null
            remainingMedicationReminderBundle(
                slots = request.slots,
                group = group,
                entries = medicationLogRepository.getScheduledGroupEntriesSince(
                    request.slots.minOf(MedicationReminderSlot::scheduledAt)
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            diagnosticsLogger.warning(TAG, "dose_alarm_load_failed", error)
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        /** The full-screen intent of the reminder for [bundle]. */
        internal fun intent(context: Context, bundle: MedicationReminderBundle): Intent =
            Intent(context, DoseAlarmActivity::class.java).apply {
                // Its own per reminder, so each one's PendingIntent stays its own.
                data = "$ALARM_URI_PREFIX/${bundle.notificationTag}".toUri()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
                putStringArrayListExtra(
                    EXTRA_REMINDER_SLOTS,
                    ArrayList(bundle.slots.map(MedicationReminderSlot::toStorageValue)),
                )
                putExtra(EXTRA_NOTIFICATION_TAG, bundle.notificationTag)
            }

        /** The alarm with a sample dose, for Settings' Try the alarm. */
        internal fun previewIntent(context: Context): Intent =
            Intent(context, DoseAlarmActivity::class.java).putExtra(EXTRA_PREVIEW, true)
    }
}

/** What one launch asks the alarm to show. */
internal sealed interface DoseAlarmRequest {
    data class Dose(val slots: List<MedicationReminderSlot>, val notificationTag: String) : DoseAlarmRequest
    data object Preview : DoseAlarmRequest
}

internal sealed interface DoseAlarmContent {
    data class Pending(val bundle: MedicationReminderBundle) : DoseAlarmContent
    data object Preview : DoseAlarmContent
}

internal fun doseAlarmRequestFrom(intent: Intent): DoseAlarmRequest? {
    if (intent.getBooleanExtra(EXTRA_PREVIEW, false)) return DoseAlarmRequest.Preview
    val slots = intent.getStringArrayListExtra(EXTRA_REMINDER_SLOTS)
        .orEmpty()
        .mapNotNull(::medicationReminderSlotFromStorageValue)
        .ifEmpty { return null }
    val notificationTag = intent.getStringExtra(EXTRA_NOTIFICATION_TAG) ?: return null
    return DoseAlarmRequest.Dose(slots, notificationTag)
}

private const val TAG = "DoseAlarmActivity"
private const val EXTRA_PREVIEW = "doseAlarmPreview"
private const val ALARM_URI_PREFIX = "hrttracker://medication-reminder-alarm"
// The posts come a moment before the activity; a minute covers a slow phone waking up.
private val POSTED_TOGETHER = Duration.ofMinutes(1)
private const val PENDING_RECHECK_MS = 2_000L
private const val SCREEN_ON_SETTLE_MS = 2_000L
