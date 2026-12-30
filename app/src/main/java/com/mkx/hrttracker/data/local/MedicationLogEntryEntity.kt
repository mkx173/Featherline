package com.mkx.hrttracker.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.ZoneId

@Entity(
    tableName = "medication_log_entries",
    indices = [
        Index(
            name = "index_medication_log_entries_category_appliedAtEpochMillis",
            value = ["category", "appliedAtEpochMillis"],
        ),
        Index(value = ["importSourceApp", "importExternalId"], unique = true),
    ],
)
data class MedicationLogEntryEntity(
    @PrimaryKey val uuid: String,
    val category: String,
    val medicineUuid: String?,
    val applicationType: String,
    val doseInstructionKind: String,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
    val equivalentE2Mg: Double?,
    val sourceGroupUuid: String?,
    val scheduleTimeUuid: String? = null,
    val appliedAtEpochMillis: Long,
    val appliedAtTimeZoneId: String = ZoneId.systemDefault().id,
    val scheduledForIso: String? = null,
    val count: Int = 1,
    val gelApplicationArea: String = "DEFAULT",
    val doseAmountDelta: Double? = null,
    val patchWearHours: Double? = null,
    val importSourceApp: String? = null,
    val importExternalId: String? = null,
    val patchRemovedAtEpochMillis: Long? = null,
    // Added in v16 (MIGRATION_15_16): null or false = intramuscular, true = subcutaneous.
    val isSubcutaneous: Boolean? = null,
    // Added in v18, an imported PATCH_ON only: whether its wear time and removal time, or having
    // neither, are the file's (true) or were set in the app since (false; the DAO's two updates of
    // them say so). Null = not known: imported before this was recorded.
    val patchEndImported: Boolean? = null,
)

data class ScheduledEntryEntity(
    val uuid: String,
    val scheduledForIso: String,
)
