package com.mkx.hrttracker.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker.Result
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.mkx.hrttracker.data.repository.AnchorSnapshotCrypto
import com.mkx.hrttracker.data.repository.AndroidAnchorSnapshotCrypto
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * A reminder's Log now or Confirm whose database didn't open within its broadcast
 * ([MedicationReminderActionReceiver]). It waits for the open as long as it takes, and a process
 * that dies first runs it again. The write checks what is logged already, so a run again adds
 * nothing. It isn't retried once it failed: a toast said so, and the reminder is still there.
 */
class ReminderActionWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, ReminderActionEntryPoint::class.java)
        return runReminderAction(
            sealedInput = inputData,
            crypto = AndroidAnchorSnapshotCrypto(),
            actionHandler = entryPoint.medicationReminderActionHandler(),
            homeSnapshotRepository = entryPoint.homeSnapshotRepository(),
            diagnosticsLogger = entryPoint.diagnosticsLogger(),
        )
    }

    companion object {
        /** Returns once the work is stored, so the broadcast can end; throws if it can't be. */
        suspend fun logNow(
            context: Context,
            slots: List<MedicationReminderSlot>,
            logTargets: List<MedicationReminderLogTarget>?,
            notificationTag: String?,
            tappedAt: Instant,
        ) = enqueue(
            context = context,
            // A second tap while the first waits adds nothing.
            key = notificationTag ?: slots.map(MedicationReminderSlot::toStorageValue).toString(),
            input = logNowInput(slots, logTargets, notificationTag, tappedAt),
        )

        /** As [logNow]. */
        suspend fun confirmPatchRemoval(context: Context, recordUuid: UUID, removedAt: Instant) = enqueue(
            context = context,
            key = recordUuid.toString(),
            input = workDataOf(
                EXTRA_PATCH_RECORD_UUID to recordUuid.toString(),
                EXTRA_PATCH_REMOVAL_AT to removedAt.toEpochMilli(),
            ),
        )

        private suspend fun enqueue(context: Context, key: String, input: Data) {
            val sealed = input.sealed(AndroidAnchorSnapshotCrypto())
            // The caller may have given up while the key was read.
            currentCoroutineContext().ensureActive()
            WorkManager.getInstance(context).enqueueUniqueWork(
                // Hashed: a tag names the dose's time.
                "reminder-action:${UUID.nameUUIDFromBytes(key.toByteArray())}",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ReminderActionWorker>().setInputData(sealed).build(),
            ).await()
        }
    }
}

/**
 * This input encrypted, as WorkManager keeps a job's input in a database of its own, unencrypted,
 * for a day past its end, and this one holds a dose.
 */
internal fun Data.sealed(crypto: AnchorSnapshotCrypto): Data = workDataOf(SEALED_INPUT to crypto.encrypt(toByteArray()))

private fun Data.unsealed(crypto: AnchorSnapshotCrypto): Data =
    Data.fromByteArray(crypto.decrypt(checkNotNull(getByteArray(SEALED_INPUT))))

internal fun logNowInput(
    slots: List<MedicationReminderSlot>,
    logTargets: List<MedicationReminderLogTarget>?,
    notificationTag: String?,
    tappedAt: Instant,
): Data = workDataOf(
    EXTRA_REMINDER_SLOTS to slots.map(MedicationReminderSlot::toStorageValue).toTypedArray(),
    EXTRA_REMINDER_LOG_TARGETS to logTargets?.map(MedicationReminderLogTarget::toStorageValue)?.toTypedArray(),
    EXTRA_NOTIFICATION_TAG to notificationTag,
    TAPPED_AT to tappedAt.toEpochMilli(),
)

internal suspend fun runReminderAction(
    /** As [sealed]. */
    sealedInput: Data,
    crypto: AnchorSnapshotCrypto,
    actionHandler: MedicationReminderActionHandler,
    homeSnapshotRepository: HomeSnapshotRepository,
    diagnosticsLogger: AppDiagnosticsLogger,
): Result = try {
    val input = sealedInput.unsealed(crypto)
    val patchRecordUuid = input.getString(EXTRA_PATCH_RECORD_UUID)
    if (patchRecordUuid != null) {
        actionHandler.confirmPatchRemoval(
            recordUuid = UUID.fromString(patchRecordUuid),
            removedAt = Instant.ofEpochMilli(input.getLong(EXTRA_PATCH_REMOVAL_AT, 0)),
        )
    } else {
        actionHandler.logNow(
            slots = input.getStringArray(EXTRA_REMINDER_SLOTS).orEmpty().mapNotNull(::medicationReminderSlotFromStorageValue),
            logTargets = input.getStringArray(EXTRA_REMINDER_LOG_TARGETS)?.mapNotNull(::medicationReminderLogTargetFromStorageValue),
            notificationTag = input.getString(EXTRA_NOTIFICATION_TAG),
            // The dose was taken at the tap, not once the database opened.
            now = Instant.ofEpochMilli(input.getLong(TAPPED_AT, 0)),
        )
    }
    // As the receiver's: the next open shows it at once.
    homeSnapshotRepository.rebuildNow()
    Result.success()
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    diagnosticsLogger.warning(TAG, "reminder_action_worker_failed", error)
    actionHandler.showSaveFailed()
    Result.failure()
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderActionEntryPoint {
    fun medicationReminderActionHandler(): MedicationReminderActionHandler
    fun homeSnapshotRepository(): HomeSnapshotRepository
    fun diagnosticsLogger(): AppDiagnosticsLogger
}

private const val TAG = "ReminderActionWorker"
private const val TAPPED_AT = "tappedAt"
private const val SEALED_INPUT = "sealedInput"
