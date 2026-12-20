package com.mkx.hrttracker.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@AndroidEntryPoint
class MedicationReminderActionReceiver : BroadcastReceiver() {
    @Inject
    @AppScope
    lateinit var appScope: CoroutineScope

    @Inject
    lateinit var actionHandler: MedicationReminderActionHandler

    @Inject
    lateinit var diagnosticsLogger: AppDiagnosticsLogger

    @Inject
    lateinit var homeSnapshotRepository: HomeSnapshotRepository

    override fun onReceive(context: Context, intent: Intent) {
        val deadline = TimeSource.Monotonic.markNow() + HANDLE_BUDGET_MS.milliseconds
        if (intent.action == ACTION_PATCH_REMOVAL_CONFIRM) {
            val recordUuid = intent.getStringExtra(EXTRA_PATCH_RECORD_UUID)
                ?.let { value -> runCatching { UUID.fromString(value) }.getOrNull() }
                ?: return
            // The automatic removal time the reminder was posted for.
            val removedAt = intent.getLongExtra(EXTRA_PATCH_REMOVAL_AT, -1L).takeIf { it >= 0 }
                ?.let(Instant::ofEpochMilli)
                ?: return
            val pendingResult = goAsync()
            appScope.launch {
                runCatching {
                    actionHandler.confirmPatchRemoval(recordUuid, removedAt)
                    // As Log now: Home shows the patch removed at the next open.
                    withTimeoutOrNull(-deadline.elapsedNow()) { homeSnapshotRepository.rebuildNow() }
                }.onFailure { throwable ->
                    diagnosticsLogger.warning(TAG, "patch_removal_confirm_failed recordUuid=$recordUuid", throwable)
                }.also { pendingResult.finish() }
            }
            return
        }
        val slots =intent.getStringArrayListExtra(EXTRA_REMINDER_SLOTS)
            .orEmpty()
            .mapNotNull(::medicationReminderSlotFromStorageValue)
        if (slots.isEmpty()) {
            diagnosticsLogger.info(
                TAG,
                "reminder_action_receiver_ignored reason=empty_or_invalid_slots action=${intent.action}"
            )
            return
        }

        val notificationTag = intent.getStringExtra(EXTRA_NOTIFICATION_TAG)
        val pendingResult = goAsync()
        diagnosticsLogger.info(
            TAG,
            "reminder_action_receiver_received action=${intent.action} " +
                    "slots=${slots.size} notificationTag=${notificationTag.orEmpty()}"
        )
        // Log targets are only shipped for log-now; absent extras come from a
        // pre-upgrade notification posted before the shipping format existed.
        // Fall back to null so the handler can take the legacy "log everything
        // missing" path. When extras are present, count parse failures so a
        // silent encoding bug doesn't masquerade as an empty restriction.
        val logTargets = intent.getStringArrayListExtra(EXTRA_REMINDER_LOG_TARGETS)
            ?.let { rawTargets ->
                val parsed = rawTargets.mapNotNull(::medicationReminderLogTargetFromStorageValue)
                val dropped = rawTargets.size - parsed.size
                if (dropped > 0) {
                    diagnosticsLogger.warning(
                        TAG,
                        "reminder_action_receiver_log_targets_drop dropped=$dropped " +
                                "raw=${rawTargets.size} action=${intent.action}"
                    )
                }
                parsed
            }
        handleReminderAction(
            action = intent.action,
            slots = slots,
            logTargets = logTargets,
            notificationTag = notificationTag,
            deadline = deadline,
            appScope = appScope,
            actionHandler = actionHandler,
            homeSnapshotRepository = homeSnapshotRepository,
            diagnosticsLogger = diagnosticsLogger,
            pendingResult = pendingResult,
        )
    }
}

/** Runs a reminder notification's action and finishes the broadcast once it is done. */
internal fun handleReminderAction(
    action: String?,
    slots: List<MedicationReminderSlot>,
    logTargets: List<MedicationReminderLogTarget>?,
    notificationTag: String?,
    /** The end of the broadcast's budget, counted from its receipt. */
    deadline: TimeMark,
    appScope: CoroutineScope,
    actionHandler: MedicationReminderActionHandler,
    homeSnapshotRepository: HomeSnapshotRepository,
    diagnosticsLogger: AppDiagnosticsLogger,
    pendingResult: BroadcastReceiver.PendingResult,
) {
    appScope.launch {
        runCatching {
            when (action) {
                ACTION_MEDICATION_REMINDER_LOG_NOW -> {
                    actionHandler.logNow(
                        slots = slots,
                        logTargets = logTargets,
                        notificationTag = notificationTag,
                    )
                    // Finish only once a run that read the log, and its
                    // warm-up, stored Home's estimate, so the next open shows
                    // it at once. Bounded by what is left of the budget; the
                    // run itself carries on in the app scope.
                    val rebuilt = withTimeoutOrNull(-deadline.elapsedNow()) {
                        homeSnapshotRepository.rebuildNow()
                    }
                    if (rebuilt == null) {
                        diagnosticsLogger.warning(TAG, "reminder_action_receiver_rebuild_timeout")
                    }
                }

                ACTION_MEDICATION_REMINDER_SKIP -> actionHandler.skip(
                    slots = slots,
                    notificationTag = notificationTag,
                )

                ACTION_MEDICATION_REMINDER_SNOOZE -> actionHandler.snooze(
                    slots = slots,
                    notificationTag = notificationTag,
                )

                ACTION_MEDICATION_REMINDER_DISMISSED -> actionHandler.dismissed(slots = slots)

                // A v1.4.2 Remind later on a reminder still on screen, or its snooze alarm: posts nothing.
                else -> diagnosticsLogger.info(
                    TAG,
                    "reminder_action_receiver_ignored reason=unknown_action action=$action"
                )
            }
        }.onFailure { throwable ->
            diagnosticsLogger.warning(
                TAG,
                "reminder_action_receiver_failed action=$action slots=${slots.size}",
                throwable,
            )
        }.also {
            pendingResult.finish()
        }
    }
}

private const val TAG = "MedicationReminderActionReceiver"

// Inside the ~10s background-broadcast goAsync allowance, as in
// WidgetDateReceiver; the log itself is never cut short.
private const val HANDLE_BUDGET_MS = 8_000L

const val ACTION_MEDICATION_REMINDER_LOG_NOW =
    "com.mkx.hrttracker.action.MEDICATION_REMINDER_LOG_NOW"
const val ACTION_MEDICATION_REMINDER_SKIP =
    "com.mkx.hrttracker.action.MEDICATION_REMINDER_SKIP"

/** Not v1.4.2's Remind later action, whose taps and alarms stay ignored. */
const val ACTION_MEDICATION_REMINDER_SNOOZE =
    "com.mkx.hrttracker.action.MEDICATION_REMINDER_SNOOZE_DOSE"

/** The notification's delete intent: you swiped it away, or tapped Clear all. */
const val ACTION_MEDICATION_REMINDER_DISMISSED =
    "com.mkx.hrttracker.action.MEDICATION_REMINDER_DISMISSED"
/** A patch removal reminder's Confirm. */
const val ACTION_PATCH_REMOVAL_CONFIRM =
    "com.mkx.hrttracker.action.PATCH_REMOVAL_CONFIRM"
const val EXTRA_REMINDER_SLOTS = "reminderSlots"
const val EXTRA_REMINDER_LOG_TARGETS = "reminderLogTargets"
const val EXTRA_NOTIFICATION_TAG = "notificationTag"
