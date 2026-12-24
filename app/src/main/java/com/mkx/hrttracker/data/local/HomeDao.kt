package com.mkx.hrttracker.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HomeDao {
    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        WHERE archivedAtEpochMillis IS NULL
        ORDER BY createdAtEpochMillis ASC, updatedAtEpochMillis DESC, uuid ASC
        """
    )
    fun observeActiveGroups(): Flow<List<MedicationGroupWithItemsEntity>>

    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        WHERE archivedAtEpochMillis IS NULL
        ORDER BY createdAtEpochMillis ASC, updatedAtEpochMillis DESC, uuid ASC
        """
    )
    suspend fun getActiveGroups(): List<MedicationGroupWithItemsEntity>

    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        WHERE archivedAtEpochMillis IS NOT NULL
        ORDER BY createdAtEpochMillis ASC, updatedAtEpochMillis DESC, uuid ASC
        """
    )
    fun observeArchivedGroups(): Flow<List<MedicationGroupWithItemsEntity>>

    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        WHERE archivedAtEpochMillis IS NOT NULL
        ORDER BY createdAtEpochMillis ASC, updatedAtEpochMillis DESC, uuid ASC
        """
    )
    suspend fun getArchivedGroups(): List<MedicationGroupWithItemsEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE (
            scheduledForIso IS NOT NULL
            AND scheduledForIso >= :scheduledStartIso
            AND scheduledForIso <= :scheduledEndIso
        ) OR (
            scheduledForIso IS NULL
            AND appliedAtEpochMillis >= :manualStartEpochMillis
            AND appliedAtEpochMillis < :manualEndEpochMillis
        )
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    fun observeScheduleEntries(
        scheduledStartIso: String,
        scheduledEndIso: String,
        manualStartEpochMillis: Long,
        manualEndEpochMillis: Long,
    ): Flow<List<MedicationLogEntryEntity>>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE (
            scheduledForIso IS NOT NULL
            AND scheduledForIso >= :scheduledStartIso
            AND scheduledForIso <= :scheduledEndIso
        ) OR (
            scheduledForIso IS NULL
            AND appliedAtEpochMillis >= :manualStartEpochMillis
            AND appliedAtEpochMillis < :manualEndEpochMillis
        )
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    suspend fun getScheduleEntries(
        scheduledStartIso: String,
        scheduledEndIso: String,
        manualStartEpochMillis: Long,
        manualEndEpochMillis: Long,
    ): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT
            uuid, category, medicineUuid, applicationType, doseInstructionKind,
            tabletFractionNumerator, tabletFractionDenominator, doseVolumeMl,
            doseWeightGrams, equivalentE2Mg, sourceGroupUuid, scheduleTimeUuid,
            appliedAtEpochMillis, appliedAtTimeZoneId, scheduledForIso, count,
            gelApplicationArea, doseAmountDelta, patchWearHours,
            patchRemovedAtEpochMillis
        FROM (
            SELECT *, ROW_NUMBER() OVER (
                PARTITION BY applicationType, medicineUuid, sourceGroupUuid,
                             doseInstructionKind, tabletFractionNumerator,
                             tabletFractionDenominator, doseVolumeMl, doseWeightGrams
                ORDER BY appliedAtEpochMillis DESC, uuid DESC
            ) AS rn
            FROM medication_log_entries
            WHERE category IN ('ANTIANDROGEN', 'SERM', 'GNRH_AGONIST')
              AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        )
        WHERE rn = 1
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    fun observeLatestAntiandrogenEntriesOnOrBefore(
        onOrBeforeEpochMillis: Long,
    ): Flow<List<MedicationLogEntryEntity>>

    @Query(
        """
        SELECT
            uuid, category, medicineUuid, applicationType, doseInstructionKind,
            tabletFractionNumerator, tabletFractionDenominator, doseVolumeMl,
            doseWeightGrams, equivalentE2Mg, sourceGroupUuid, scheduleTimeUuid,
            appliedAtEpochMillis, appliedAtTimeZoneId, scheduledForIso, count,
            gelApplicationArea, doseAmountDelta, patchWearHours,
            patchRemovedAtEpochMillis
        FROM (
            SELECT *, ROW_NUMBER() OVER (
                PARTITION BY applicationType, medicineUuid, sourceGroupUuid,
                             doseInstructionKind, tabletFractionNumerator,
                             tabletFractionDenominator, doseVolumeMl, doseWeightGrams
                ORDER BY appliedAtEpochMillis DESC, uuid DESC
            ) AS rn
            FROM medication_log_entries
            WHERE category IN ('ANTIANDROGEN', 'SERM', 'GNRH_AGONIST')
              AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        )
        WHERE rn = 1
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    suspend fun getLatestAntiandrogenEntriesOnOrBefore(
        onOrBeforeEpochMillis: Long,
    ): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE (category = 'ESTRADIOL' OR applicationType = 'PATCH_OFF')
          AND appliedAtEpochMillis >= :startEpochMillis
          AND appliedAtEpochMillis <= :endEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    suspend fun getEstradiolPkEntries(
        startEpochMillis: Long,
        endEpochMillis: Long,
    ): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE (category = 'TESTOSTERONE' OR applicationType = 'PATCH_OFF')
          AND appliedAtEpochMillis >= :startEpochMillis
          AND appliedAtEpochMillis <= :endEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    suspend fun getTestosteronePkEntries(
        startEpochMillis: Long,
        endEpochMillis: Long,
    ): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE category = 'ESTRADIOL'
          AND applicationType != 'PATCH_OFF'
          AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        LIMIT 1
        """
    )
    fun observeLatestEstradiolEntryOnOrBefore(
        onOrBeforeEpochMillis: Long,
    ): Flow<MedicationLogEntryEntity?>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE category = 'ESTRADIOL'
          AND applicationType != 'PATCH_OFF'
          AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        LIMIT 1
        """
    )
    suspend fun getLatestEstradiolEntryOnOrBefore(
        onOrBeforeEpochMillis: Long,
    ): MedicationLogEntryEntity?

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE category = 'TESTOSTERONE'
          AND applicationType != 'PATCH_OFF'
          AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        LIMIT 1
        """
    )
    fun observeLatestTestosteroneEntryOnOrBefore(
        onOrBeforeEpochMillis: Long,
    ): Flow<MedicationLogEntryEntity?>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE category = 'TESTOSTERONE'
          AND applicationType != 'PATCH_OFF'
          AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        LIMIT 1
        """
    )
    suspend fun getLatestTestosteroneEntryOnOrBefore(
        onOrBeforeEpochMillis: Long,
    ): MedicationLogEntryEntity?

    // Every patch and "Remove patch" record, for the Patch card: a patch worn until removed
    // can date from any time. ponytail: a few hundred rows a year; bound it if that grows.
    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE applicationType IN ('PATCH_ON', 'PATCH_OFF')
        ORDER BY appliedAtEpochMillis ASC
        """
    )
    fun observePatchEntries(): Flow<List<MedicationLogEntryEntity>>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE applicationType IN ('PATCH_ON', 'PATCH_OFF')
        ORDER BY appliedAtEpochMillis ASC
        """
    )
    suspend fun getPatchEntries(): List<MedicationLogEntryEntity>
}
