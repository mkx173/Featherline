package com.mkx.hrttracker.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mkx.hrttracker.reminder.ReminderCapabilityReconciler
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import com.mkx.hrttracker.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The daily work and Back up now, through WorkManager. The daily run also re-arms
 * every reminder. On iOS a BGTaskScheduler refresh task.
 */
class ScheduledBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, ScheduledBackupEntryPoint::class.java)
        val keyStore = entryPoint.backupKeyStore()
        val restoreService = entryPoint.backupRestoreService()
        if (inputData.getBoolean(REARM_REMINDERS, false)) {
            // The daily run, as Back up automatically's "Check permissions" counts it: its first
            // attempt only (the count goes back to 0 each period), as a retry ~30 s after a late
            // run would count as on time and clear the line. Best effort: a failed write never
            // stops the re-arm or the backup.
            try {
                if (runAttemptCount == 0) entryPoint.scheduledBackupStore().recordDailyWorkRun(Instant.now())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppDiagnosticsLogger().warning(TAG, "daily_work_run_record_failed", error)
            }
            rearmReminders(reconcile = { entryPoint.reminderCapabilityReconciler().reconcile("daily_work", forceReschedule = true) })
        }
        val outcome = try {
            runScheduledBackup(
                store = entryPoint.scheduledBackupStore(),
                storageFor = { FolderBackupStorage(applicationContext, Uri.parse(it)) },
                readKey = {
                    keyStore.masterKey()?.let { mk ->
                        // The run zeroes the key it is handed; here, when the second read throws or finds none.
                        val keyringJson = try {
                            keyStore.keyringJson()
                        } catch (error: Throwable) {
                            mk.fill(0)
                            throw error
                        }
                        keyringJson?.let { BackupKeyMaterial(mk, it) } ?: run { mk.fill(0); null }
                    }
                },
                buildSnapshot = { entryPoint.backupExportService().buildSnapshot(it) },
                validateSnapshotJson = { restoreService.validateSnapshotJson(it) },
                backupCrypto = entryPoint.backupCrypto(),
                keyringCrypto = entryPoint.keyringCrypto(),
                deviceId = entryPoint.backupDevice().id(),
                model = Build.MODEL,
                now = Instant.now(),
                kind = if (inputData.getBoolean(BACK_UP_NOW, false)) ScheduledBackupKind.MANUAL else ScheduledBackupKind.AUTO,
            )
        } finally {
            // The run records the backup before it deletes the old files, and that record is
            // what lists the folder again: listed once more now, after the deletes.
            entryPoint.autoBackupRepository().refresh()
        }
        return when (outcome) {
            ScheduledBackupOutcome.WRITTEN, ScheduledBackupOutcome.UNCHANGED -> Result.success()
            ScheduledBackupOutcome.RETRY -> Result.retry()
            ScheduledBackupOutcome.FAILURE -> Result.failure()
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ScheduledBackupEntryPoint {
    fun scheduledBackupStore(): ScheduledBackupStore
    fun backupKeyStore(): BackupKeyStore
    fun backupExportService(): BackupExportService
    fun backupRestoreService(): BackupRestoreService
    fun backupCrypto(): BackupCrypto
    fun keyringCrypto(): KeyringCrypto
    fun backupDevice(): BackupDevice
    fun autoBackupRepository(): AutoBackupRepository
    fun reminderCapabilityReconciler(): ReminderCapabilityReconciler
}

/** Queues scheduled backups. The rules for when are in ScheduledBackupRules.kt. */
@Singleton
class ScheduledBackupScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: ScheduledBackupStore,
    @AppScope appScope: CoroutineScope,
) {
    private val workManager get() = WorkManager.getInstance(context)

    /**
     * The stored state, read from the app's start (MainActivity injects this), so Home has it at
     * its first frame for its "Check permissions" line.
     */
    val state: StateFlow<ScheduledBackupState> = store.state.stateIn(appScope, SharingStarted.Eagerly, ScheduledBackupState())

    /**
     * On every app start: the daily work again (kept if queued), and a backup now
     * when the last is over a day old, since some phone makers stop background
     * work for apps the user hasn't exempted.
     */
    suspend fun onAppStart(now: Instant = Instant.now()) {
        // ponytail: always queued, for its reminder re-arm too; with reminders and
        // backups off a run is one pass that arms nothing. Gate it if that matters.
        queueDaily()
        // A dismissal or an "on since" after now (the clock was moved back) would hide every stall
        // until that date: both become now.
        store.pullFutureTimesBack(now)
        val state = store.current()
        // From the first start that watches it: an update doesn't count the time before. A run
        // time after now (the clock was moved back) restarts it too: it would hide a stall.
        val ranAt = state.dailyWorkRanAt
        if (ranAt == null || ranAt.isAfter(now)) store.recordDailyWorkRun(now)
        if (isCatchUpDue(state.isOn, state.lastSuccessAt, now)) queueNow(ExistingWorkPolicy.KEEP)
    }

    /** A first key, set up or kept from a restore, after a key error: back up now. */
    suspend fun onKeyInstalled() {
        if (store.current().isOn) queueNow(ExistingWorkPolicy.KEEP)
    }

    /** A Replace installed a new key: the first backup under it deletes this phone's older ones. */
    suspend fun onKeyReplaced() {
        if (!store.current().isOn) return
        store.setDeleteOldFiles(true)
        // REPLACE: a run still under the old key is cancelled.
        queueNow(ExistingWorkPolicy.REPLACE)
    }

    // No constraints: the reminder re-arm mustn't wait for a charge. A backup that
    // finds no room fails and retries. ponytail: no time or interval setting; Android
    // decides when within the day (and iOS's background tasks can't be timed at all).
    fun queueDaily() {
        val request = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(24, TimeUnit.HOURS)
            .setInputData(workDataOf(REARM_REMINDERS to true))
            .build()
        workManager.enqueueUniquePeriodicWork(DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * The Back up now row: a run of its own, so the row follows this run's [runStatus]
     * and never an earlier or a daily one's. Under its own name, so it never waits
     * behind an automatic run's retry, showing "Backing up…" for the whole backoff;
     * the run's mutex keeps the two from writing at once. A new tap takes the place of
     * an earlier one that failed and waits to retry.
     */
    fun backUpNow(): UUID = queueNow(ExistingWorkPolicy.REPLACE, manual = true)

    /** [manual]: Back up now's, a backup the user keeps; otherwise automatic backup's own. */
    fun queueNow(policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE, manual: Boolean = false): UUID {
        val request = OneTimeWorkRequestBuilder<ScheduledBackupWorker>()
            .setInputData(workDataOf(BACK_UP_NOW to manual))
            .build()
        workManager.enqueueUniqueWork(if (manual) MANUAL_WORK else NOW_WORK, policy, request)
        return request.id
    }

    /** How the run [id] is going, for Back up now's line; null once it's gone or cancelled. */
    fun runStatus(id: UUID): Flow<BackUpNowStatus?> = workManager.getWorkInfoByIdFlow(id).map { info ->
        info?.let { backUpNowStatusOf(it.state, it.runAttemptCount) }
    }

    /** Scheduled backups turned off. The daily work stays for the reminders; its backup finds no folder. */
    fun cancelNow() {
        workManager.cancelUniqueWork(NOW_WORK)
        workManager.cancelUniqueWork(MANUAL_WORK)
    }

    private companion object {
        const val DAILY_WORK = "daily-work"
        const val NOW_WORK = "scheduled-backup-now"
        const val MANUAL_WORK = "scheduled-backup-manual"
    }
}

private const val REARM_REMINDERS = "rearm_reminders"
private const val BACK_UP_NOW = "back_up_now"

/**
 * Re-arms every reminder through the forced capability reconcile (decision R5 in
 * notes/2026-11-10-reminders-v2.md): Android drops exact alarms when their access
 * is revoked, and a delivery whose own reschedule failed leaves its plan unarmed;
 * neither tells the app. A failure is logged and the backup still runs.
 */
internal suspend fun rearmReminders(
    reconcile: suspend () -> Unit,
    diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    try {
        reconcile()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        diagnosticsLogger.warning(TAG, "daily_reminder_rearm_failed", error)
    }
}

internal enum class ScheduledBackupOutcome { WRITTEN, UNCHANGED, RETRY, FAILURE }

/** Back up now's line: "Backing up…", then "Backed up" or why not. */
enum class BackUpNowStatus { RUNNING, WRITTEN, FAILED }

/**
 * A run's WorkManager state as Back up now's line. A run that will retry
 * (queued again after an attempt) failed this time; a cancelled one (turned off,
 * or a Replace's run took its place) shows nothing.
 */
internal fun backUpNowStatusOf(state: WorkInfo.State, runAttemptCount: Int): BackUpNowStatus? = when (state) {
    WorkInfo.State.ENQUEUED -> if (runAttemptCount > 0) BackUpNowStatus.FAILED else BackUpNowStatus.RUNNING
    WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> BackUpNowStatus.RUNNING
    // Back up now always writes: it never skips as an automatic run does.
    WorkInfo.State.SUCCEEDED -> BackUpNowStatus.WRITTEN
    WorkInfo.State.FAILED -> BackUpNowStatus.FAILED
    WorkInfo.State.CANCELLED -> null
}

/** The backup master key and its keyring; the run zeroes [mk]. */
internal class BackupKeyMaterial(val mk: ByteArray, val keyringJson: String)

// The two unique works can run at once; one run at a time in the process.
private val runMutex = Mutex()

/**
 * One scheduled backup: build the snapshot, skip it when nothing changed since
 * the last file, else write it, read it back, decrypt and validate it, record
 * it, then delete this phone's files past the newest [KEEP_SCHEDULED_BACKUPS].
 * No failure deletes a file that existed before the run; a new file that fails
 * its check is deleted.
 */
internal suspend fun runScheduledBackup(
    store: ScheduledBackupStore,
    storageFor: (folderUri: String) -> BackupStorage,
    readKey: suspend () -> BackupKeyMaterial?,
    buildSnapshot: suspend (Instant) -> BackupSnapshot,
    validateSnapshotJson: (String) -> Unit,
    backupCrypto: BackupCrypto,
    keyringCrypto: KeyringCrypto,
    deviceId: String,
    model: String?,
    now: Instant,
    // Back up now's is MANUAL: kept, and never deleted by retention or a Replace.
    kind: ScheduledBackupKind = ScheduledBackupKind.AUTO,
    diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
): ScheduledBackupOutcome = runMutex.withLock {
    val state = store.current()
    val folderUri = state.folderUri ?: return@withLock ScheduledBackupOutcome.UNCHANGED
    val key = try {
        readKey()
    } catch (error: BackupKeyUnreadableException) {
        diagnosticsLogger.warning(TAG, "scheduled_backup_key_lost", error)
        null
    } catch (error: BackupKeyReadFailedException) {
        // A Keystore that is down for now: the key isn't lost.
        diagnosticsLogger.warning(TAG, "scheduled_backup_key_read_failed", error)
        return@withLock ScheduledBackupOutcome.RETRY
    }
    if (key == null) {
        store.setError(ScheduledBackupError.KEY)
        return@withLock ScheduledBackupOutcome.FAILURE
    }
    try {
        val storage = storageFor(folderUri)
        val snapshot = buildSnapshot(now)
        val hash = scheduledBackupHash(snapshot, key.keyringJson)
        var listed = folder { storage.list() }
        // A run that died while it wrote left its file, cut short, under its final name: it
        // goes before it is counted among the ten or offered for a restore.
        state.pendingFileName?.let { pending ->
            val leftover = listed.filter { it.name == pending }
            for (file in leftover) folder { storage.delete(file) }
            listed = listed - leftover.toSet()
        }
        // An automatic run with nothing new skips; Back up now always writes a kept copy.
        if (kind == ScheduledBackupKind.AUTO &&
            isUnchanged(hash, state.lastHash, state.lastFileId, state.lastFileSize, listed, state.deleteOldFiles)
        ) {
            store.recordUnchanged(now)
            return@withLock ScheduledBackupOutcome.UNCHANGED
        }
        // One backup a second: a name already in the folder is this second's backup, from a run
        // just before. So the name noted below is only ever this run's own file, and what is
        // deleted under it later is never a backup that was verified.
        val name = scheduledBackupFileName(model, deviceId, now, kind)
        if (listed.any { it.name == name }) {
            diagnosticsLogger.info(TAG, "scheduled_backup_same_second")
            return@withLock ScheduledBackupOutcome.UNCHANGED
        }
        val payload = try {
            encryptBackupSnapshot(snapshot, key.mk, key.keyringJson, backupCrypto, keyringCrypto)
        } catch (error: DamagedKeyringException) {
            // Files made with it couldn't be opened with the recovery key: the key's error, and
            // nothing written or deleted. The key store reads such a keyring as no key, so
            // this is a second guard, at the write.
            diagnosticsLogger.warning(TAG, "scheduled_backup_keyring_damaged", error)
            store.setError(ScheduledBackupError.KEY)
            return@withLock ScheduledBackupOutcome.FAILURE
        } catch (error: IllegalArgumentException) {
            // A Replace came between the two key reads; the next run reads them again.
            diagnosticsLogger.warning(TAG, "scheduled_backup_keyring_mismatch", error)
            return@withLock ScheduledBackupOutcome.RETRY
        }
        val stored = try {
            store.setPendingFile(name)
            folder { storage.put(name, payload) }
        } finally {
            payload.fill(0)
        }
        // The snapshot is built from several reads, not one transaction: a write in
        // between can make a file that decrypts but won't restore.
        val verifyError = try {
            val plaintext = backupCrypto.decryptWithKey(folder { storage.get(stored) }, key.mk)
            try {
                validateSnapshotJson(plaintext.toString(Charsets.UTF_8))
            } finally {
                plaintext.fill(0)
            }
            null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            error
        }
        if (verifyError != null) {
            runCatching { storage.delete(stored) }
            if (verifyError is FolderUnreachableException) throw verifyError
            diagnosticsLogger.warning(TAG, "scheduled_backup_verify_failed", verifyError)
            return@withLock ScheduledBackupOutcome.RETRY
        }
        store.recordBackup(hash, stored.id, stored.sizeBytes, now)
        var prunedAll = true
        for (file in scheduledBackupsToDelete(listed + stored, deviceId, stored.id, state.deleteOldFiles)) {
            try {
                folder { storage.delete(file) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The new backup is saved; the next run tries again.
                prunedAll = false
                diagnosticsLogger.warning(TAG, "scheduled_backup_prune_failed", error)
            }
        }
        // ponytail: a Replace during this run sets the flag again after this read; its
        // own run (queued with REPLACE) deletes what this one left.
        if (state.deleteOldFiles && prunedAll) store.setDeleteOldFiles(false)
        diagnosticsLogger.info(TAG, "scheduled_backup_written bytes=${stored.sizeBytes}")
        ScheduledBackupOutcome.WRITTEN
    } catch (error: FolderUnreachableException) {
        diagnosticsLogger.warning(TAG, "scheduled_backup_folder_unreachable", error.cause)
        store.setError(ScheduledBackupError.FOLDER)
        ScheduledBackupOutcome.FAILURE
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        diagnosticsLogger.warning(TAG, "scheduled_backup_failed", error)
        ScheduledBackupOutcome.RETRY
    } finally {
        key.mk.fill(0)
    }
}

private class FolderUnreachableException(cause: Exception) : IOException(cause)

// What a revoked grant, a deleted folder or a removed card throws from SAF.
private inline fun <T> folder(block: () -> T): T = try {
    block()
} catch (error: SecurityException) {
    throw FolderUnreachableException(error)
} catch (error: FileNotFoundException) {
    throw FolderUnreachableException(error)
} catch (error: IllegalArgumentException) {
    throw FolderUnreachableException(error)
}

private const val TAG = "ScheduledBackup"
