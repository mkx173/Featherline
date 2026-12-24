package com.mkx.hrttracker.ui.catalog

import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.reminder.captureStockStatesForLog
import com.mkx.hrttracker.reminder.resolvePostLogStockWarning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.UUID

internal suspend fun saveManualMedicineLog(
    medicationLogRepository: MedicationLogRepository,
    medicineStockRepository: MedicineStockRepository,
    medicationReminderScheduler: MedicationReminderScheduler,
    medicineUuid: UUID,
    resolvedApplicationType: MedicationApplicationType,
    doseInstruction: DoseInstruction,
    count: Int,
    doseAmountDelta: Double? = null,
    patchWearHours: Double? = null,
    isSubcutaneous: Boolean? = null,
    isOralFasted: Boolean? = null,
    appliedDate: LocalDate,
    appliedTime: LocalTime,
    appliedZoneId: ZoneId,
    // Which pass of a repeated fall-back hour the date and time mean.
    appliedOffset: ZoneOffset?,
): ManualMedicineLogSaveOutcome {
    val appliedAt = ZonedDateTime.ofLocal(
        LocalDateTime.of(appliedDate, appliedTime.withSecond(0).withNano(0)),
        appliedZoneId,
        appliedOffset,
    ).toInstant()
    val resolvedDose = if (resolvedApplicationType == MedicationApplicationType.PATCH_OFF) {
        DoseInstruction.Noop
    } else {
        doseInstruction
    }

    // Snapshot stock before the deduction so the warning only fires when this
    // log actually worsens the medicine's tier.
    val beforeStockStates = captureStockStatesForLog(
        medicineStockRepository = medicineStockRepository,
        now = Instant.now(),
    )
    val saveResult = try {
        medicationLogRepository.saveEntry(
            uuid = null,
            medicineUuid = medicineUuid,
            applicationType = resolvedApplicationType,
            doseInstruction = resolvedDose,
            sourceGroupUuid = null,
            scheduleTimeUuid = null,
            appliedAt = appliedAt,
            scheduledFor = null,
            count = count.coerceAtLeast(1),
            appliedAtTimeZoneId = appliedZoneId.id,
            doseAmountDelta = doseAmountDelta,
            patchWearHours = patchWearHours
                .takeIf { resolvedApplicationType == MedicationApplicationType.PATCH_ON },
            isSubcutaneous = isSubcutaneous
                .takeIf { resolvedApplicationType == MedicationApplicationType.INJECTION },
            isOralFasted = isOralFasted
                .takeIf { resolvedApplicationType == MedicationApplicationType.ORAL },
        )
        null
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        MedicineSlotDraftSaveResult.FAILURE
    }
    if (saveResult != null) {
        return ManualMedicineLogSaveOutcome(saveResult = saveResult)
    }
    val postLogStockWarning = runCatching {
        resolvePostLogStockWarning(
            projections = medicineStockRepository.projectAllOnce(now = Instant.now()),
            affectedMedicineUuids = setOf(medicineUuid),
            beforeStatesByUuid = beforeStockStates,
        )
    }.getOrElse { failure ->
        if (failure is CancellationException) throw failure
        null
    }
    withContext(NonCancellable) {
        runCatching { medicationReminderScheduler.rescheduleAll() }
    }
    return ManualMedicineLogSaveOutcome(
        saveResult = null,
        postLogStockWarning = postLogStockWarning,
    )
}

internal data class ManualMedicineLogSaveOutcome(
    val saveResult: MedicineSlotDraftSaveResult?,
    val postLogStockWarning: PostLogStockWarning? = null,
) {
    val isSuccess: Boolean
        get() = saveResult == null
}
