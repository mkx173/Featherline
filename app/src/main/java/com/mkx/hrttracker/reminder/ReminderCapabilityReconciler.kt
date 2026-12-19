package com.mkx.hrttracker.reminder

import android.content.Context
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderCapabilityReconciler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @AppScope private val appScope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    private val _state = MutableStateFlow(
        ReminderCapabilityState(
            hasNotificationAccess = canPostNotifications(context),
            hasExactAlarmAccess = canScheduleExactAlarms(context),
        )
    )
    val state: StateFlow<ReminderCapabilityState> = _state.asStateFlow()

    // Serializes reconciles so a stacked burst of requests (e.g. several
    // pause/resume cycles around a permission dialog) runs one at a time: the
    // first applies the change, the rest observe an unchanged snapshot and
    // short-circuit. Also closes the interleaving where a stale pass could
    // cancel-all after a newer pass had already re-applied alarms.
    private val reconcileMutex = Mutex()

    // The capability snapshot the alarms were last (re)scheduled against. Null
    // until the first reconcile, so the first run of a process always applies
    // once even when capability matches the construction-time seed.
    private var lastReconciledSnapshot: ReminderCapabilityState? = null

    /**
     * Whether reminders arrive, for Dose reminders' "Check permissions" line. Loaded from the app's
     * start, so a screen has the stored value at its first frame instead of a blank default.
     */
    val deliveryHealth: StateFlow<ReminderDeliveryHealth> = medicationReminderScheduler.deliveryHealth
        .stateIn(appScope, SharingStarted.Eagerly, ReminderDeliveryHealth())

    /** "Don’t remind me again" on the exact-alarm sheet: its line never shows again. */
    fun hideExactAlarmLine() {
        appScope.launch {
            runCatching { medicationReminderScheduler.hideExactAlarmLine() }
                .onFailure { throwable -> diagnosticsLogger.warning(TAG, "exact_alarm_line_hide_failed", throwable) }
        }
    }

    fun requestReconcile(reason: String) {
        diagnosticsLogger.info(TAG, "reminder_capability_request_reconcile reason=$reason")
        appScope.launch {
            // Before the pass, which arms a missed alert again.
            // ponytail: only on the app's own requests, not in daily work: the line shows only in the
            // app, and a force-stopped or frozen app runs no daily work anyway.
            runCatching { medicationReminderScheduler.checkDeliveryHealth() }
                .onFailure { throwable -> diagnosticsLogger.warning(TAG, "reminder_delivery_check_failed reason=$reason", throwable) }
            runCatching { reconcile(reason) }
                .onFailure { throwable ->
                    diagnosticsLogger.warning(
                        TAG,
                        "reminder_capability_reconcile_failed reason=$reason",
                        throwable,
                    )
                }
        }
    }

    /**
     * Reconciles reminder scheduling against the current notification /
     * exact-alarm capability. Cheap when nothing changed: callers fire this on
     * every resume, but the master-disable check and the (expensive) full
     * reschedule only run when a capability actually flipped since the last
     * reconcile — or when [forceReschedule] is set for system events (boot,
     * time / time-zone change) that invalidate already-scheduled alarms
     * regardless of capability.
     *
     * Firing reminders advance themselves (the firing receiver reschedules its
     * own group), so a per-resume reschedule was only ever a self-heal net, not
     * part of the normal advance cycle — skipping it when capability is
     * unchanged loses no alarms.
     */
    suspend fun reconcile(
        reason: String = "explicit",
        forceReschedule: Boolean = false,
        /** Reposts every reminder on screen still due, as after a restore. */
        repostShown: Boolean = false,
    ) = reconcileMutex.withLock {
        val snapshot = ReminderCapabilityState(
            hasNotificationAccess = canPostNotifications(context),
            hasExactAlarmAccess = canScheduleExactAlarms(context),
        )
        _state.value = snapshot

        val capabilityChanged = snapshot != lastReconciledSnapshot
        diagnosticsLogger.info(
            TAG,
            "reminder_capability_reconcile_start reason=$reason " +
                    "notification=${snapshot.hasNotificationAccess} " +
                    "exactAlarm=${snapshot.hasExactAlarmAccess} " +
                    "changed=$capabilityChanged force=$forceReschedule"
        )

        if (!capabilityChanged && !forceReschedule) {
            diagnosticsLogger.info(TAG, "reminder_capability_reconcile_skipped reason=$reason")
            return@withLock
        }

        var disabledReminders = false
        if (!snapshot.hasNotificationAccess) {
            val currentSettings = settingsRepository.getCurrentSettings()
            // Access is checked again inside the write: a grant that lands after the snapshot
            // above, with its switch-on, keeps reminders on.
            if (
                currentSettings.remindersEnabled &&
                settingsRepository.turnRemindersOffUnless { canPostNotifications(context) }
            ) {
                disabledReminders = true
                diagnosticsLogger.info(
                    TAG,
                    "reminder_capability_reconcile_disabled_master reason=$reason"
                )
            }
        }

        // The upgrade from v1.4.2: the first pass after it (the package replaced, or the first
        // start) cancels its snooze alarms. Its reminders, merged ones included, the system
        // cleared when it replaced the package.
        runCatching { cancelLegacySnoozes(context) }
            .onSuccess { cancelled ->
                if (cancelled > 0) diagnosticsLogger.info(TAG, "reminder_legacy_snoozes_cancelled bundles=$cancelled")
            }
            .onFailure { throwable -> diagnosticsLogger.warning(TAG, "reminder_legacy_snoozes_failed", throwable) }

        medicationReminderScheduler.rescheduleAll(repostShown = repostShown)
        lastReconciledSnapshot = snapshot
        diagnosticsLogger.info(
            TAG,
            "reminder_capability_reconcile_complete reason=$reason " +
                    "disabledMaster=$disabledReminders"
        )
    }

    private companion object {
        const val TAG = "ReminderCapabilityReconciler"
    }
}
