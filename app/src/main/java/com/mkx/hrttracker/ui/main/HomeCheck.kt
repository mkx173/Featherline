package com.mkx.hrttracker.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.data.backup.ScheduledBackupScheduler
import com.mkx.hrttracker.data.backup.ScheduledBackupStore
import com.mkx.hrttracker.data.backup.showsBackupCheck
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.reminder.HomeCheck
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.ReminderCapabilityReconciler
import com.mkx.hrttracker.reminder.homeCheck
import com.mkx.hrttracker.ui.settings.dismissPermissionChecks
import com.mkx.hrttracker.ui.settings.instant
import com.mkx.hrttracker.util.AppTimeSource
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HomeCheckEntryPoint {
    fun reminderCapabilityReconciler(): ReminderCapabilityReconciler
    fun settingsRepository(): SettingsRepository
    fun scheduledBackupScheduler(): ScheduledBackupScheduler
    fun scheduledBackupStore(): ScheduledBackupStore
    fun medicationReminderScheduler(): MedicationReminderScheduler
    fun appTimeSource(): AppTimeSource
}

/**
 * Home's top-bar icon and what its sheet's buttons do, for the [cause] it was opened for: Dismiss
 * ([forever] false) or "Don’t remind me again".
 */
class HomeCheckState(val check: HomeCheck, val dismiss: (cause: HomeCheck, forever: Boolean) -> Unit)

/**
 * Home's "Check permissions" icon, from the same state and rules as the Settings rows. Every flow
 * here is already held from the app's start, so the icon is there at Home's first frame.
 */
// ponytail: an entry point, not MainViewModel, whose 42 test constructions would each need these.
@Composable
fun rememberHomeCheck(): HomeCheckState {
    val applicationContext = LocalContext.current.applicationContext
    val entryPoint = remember(applicationContext) {
        EntryPointAccessors.fromApplication(applicationContext, HomeCheckEntryPoint::class.java)
    }
    val reconciler = entryPoint.reminderCapabilityReconciler()
    val capability by reconciler.state.collectAsStateWithLifecycle()
    val health by reconciler.deliveryHealth.collectAsStateWithLifecycle()
    val settings by entryPoint.settingsRepository().settingsState.collectAsStateWithLifecycle()
    val backup by entryPoint.scheduledBackupScheduler().state.collectAsStateWithLifecycle()
    val time by entryPoint.appTimeSource().currentSnapshot.collectAsStateWithLifecycle()
    val now = time.instant()
    val check = homeCheck(
        remindersOn = settings.remindersEnabled && capability.hasNotificationAccess,
        health = health,
        backupCheckShows = showsBackupCheck(
            isOn = BuildConfig.NEW_BACKUP && backup.isOn,
            dailyWorkRanAt = backup.dailyWorkRanAt,
            onSince = backup.onSince,
            dailyWorkLate = backup.dailyWorkLate,
            checkDismissedAt = backup.checkDismissedAt,
            failureLineHidden = backup.failureLineHidden,
            now = now,
        ),
    )
    val scope = rememberCoroutineScope()
    return HomeCheckState(check) { cause, forever ->
        scope.launch {
            dismissPermissionChecks(
                entryPoint.medicationReminderScheduler(),
                entryPoint.scheduledBackupStore(),
                hideReminders = forever && cause == HomeCheck.REMINDERS,
                hideBackup = forever && cause == HomeCheck.BACKUP,
            )
        }
    }
}
