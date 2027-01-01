package com.mkx.hrttracker.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker.Result
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.UUID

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
            input = inputData,
            actionHandler = entryPoint.medicationReminderActionHandler(),
            homeSnapshotRepository = entryPoint.homeSnapshotRepository(),
            diagnosticsLogger = entryPoint.diagnosticsLogger(),
        )
    }

    companion object {
        fun logNow(
            context: Context,
            slots: List<MedicationReminderSlot>,
            logTargets: List<MedicationReminderLogTarget>?,
            notificationTag: String?,
            tappedAt: Instant,
        ) = enqueue(
            context = context,
            // A second tap while the first waits adds nothing.
            name = "reminder-log-now:${notificationTag ?: slots.map(MedicationReminderSlot::toStorageValue)}",
            input = logNowInput(slots, logTargets, notificationTag, tappedAt),
        )

        fun confirmPatchRemoval(context: Context, recordUuid: UUID, removedAt: Instant) = enqueue(
            context = context,
            name = "reminder-patch-confirm:$recordUuid",
            input = workDataOf(
                EXTRA_PATCH_RECORD_UUID to recordUuid.toString(),
                EXTRA_PATCH_REMOVAL_AT to removedAt.toEpochMilli(),
            ),
        )

        private fun enqueue(context: Context, name: String, input: Data) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                name,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ReminderActionWorker>().setInputData(input).build(),
            )
        }
    }
}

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
    input: Data,
    actionHandler: MedicationReminderActionHandler,
    homeSnapshotRepository: HomeSnapshotRepository,
    diagnosticsLogger: AppDiagnosticsLogger,
): Result = try {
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
