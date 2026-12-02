package com.mkx.hrttracker.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationLogDao {
    @Query(
        """
        SELECT * FROM medication_log_entries
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    fun observeEntries(): Flow<List<MedicationLogEntryEntity>>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE uuid = :uuid
        LIMIT 1
        """
    )
    suspend fun getEntry(uuid: String): MedicationLogEntryEntity?

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE importSourceApp = :sourceApp
          AND importExternalId = :externalId
        LIMIT 1
        """
    )
    suspend fun getImportedEntry(
        sourceApp: String,
        externalId: String,
    ): MedicationLogEntryEntity?

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE importSourceApp = :sourceApp
          AND importExternalId IS NOT NULL
        """
    )
    suspend fun getImportedEntries(sourceApp: String): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE uuid IN (:uuids)
        """
    )
    suspend fun getEntriesByIds(uuids: List<String>): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    suspend fun getEntries(): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE sourceGroupUuid IS NOT NULL
          AND scheduledForIso IS NOT NULL
          AND scheduledForIso BETWEEN :scheduledStartIso AND :scheduledEndIso
        """
    )
    suspend fun getScheduledEntriesInWindow(
        scheduledStartIso: String,
        scheduledEndIso: String,
    ): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE sourceGroupUuid IS NOT NULL
          AND scheduledForIso IS NOT NULL
          AND scheduledForIso BETWEEN :scheduledStartIso AND :scheduledEndIso
        """
    )
    fun observeScheduledEntriesInWindow(
        scheduledStartIso: String,
        scheduledEndIso: String,
    ): Flow<List<MedicationLogEntryEntity>>

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE category = :category
          AND appliedAtEpochMillis <= :onOrBeforeEpochMillis
        ORDER BY appliedAtEpochMillis DESC
        LIMIT 1
        """
    )
    suspend fun getLatestEntryByCategoryOnOrBefore(
        category: String,
        onOrBeforeEpochMillis: Long,
    ): MedicationLogEntryEntity?

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE sourceGroupUuid IS NOT NULL
          AND scheduledForIso IS NOT NULL
          AND scheduledForIso >= :sinceIso
        ORDER BY appliedAtEpochMillis DESC
        """
    )
    suspend fun getScheduledGroupEntriesSince(sinceIso: String): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT COUNT(*) FROM medication_log_entries
        WHERE sourceGroupUuid = :groupUuid
        """
    )
    suspend fun getEntryCountForGroup(groupUuid: String): Int

    @Query(
        """
        SELECT COUNT(*) AS count, MAX(appliedAtEpochMillis) AS newestAtEpochMillis
        FROM medication_log_entries
        """
    )
    suspend fun getEntrySummary(): MedicationLogSummary

    @Query(
        """
        SELECT * FROM medication_log_entries
        WHERE sourceGroupUuid = :groupUuid
        """
    )
    suspend fun getEntriesForGroup(groupUuid: String): List<MedicationLogEntryEntity>

    @Query(
        """
        SELECT COUNT(DISTINCT scheduledForIso) FROM medication_log_entries
        WHERE sourceGroupUuid = :groupUuid
          AND scheduledForIso IS NOT NULL
          AND scheduledForIso >= :onOrAfterScheduledForIso
        """
    )
    suspend fun getCurrentOrFuturePlannedSlotCountForGroup(
        groupUuid: String,
        onOrAfterScheduledForIso: String,
    ): Int

    @Query(
        """
        DELETE FROM medication_log_entries
        WHERE uuid IN (:uuids)
        """
    )
    suspend fun deleteEntries(uuids: List<String>)

    @Query(
        """
        DELETE FROM medication_log_entries
        WHERE sourceGroupUuid = :groupUuid
        """
    )
    suspend fun deleteEntriesForGroup(groupUuid: String)

    @Query(
        """
        DELETE FROM medication_log_entries
        """
    )
    suspend fun deleteAllEntries()

    @Query(
        """
        UPDATE medication_log_entries
        SET sourceGroupUuid = NULL,
            scheduleTimeUuid = NULL,
            scheduledForIso = NULL
        WHERE sourceGroupUuid = :groupUuid
        """
    )
    suspend fun reclassifyEntriesForDeletedGroup(groupUuid: String)

    @Query(
        """
        SELECT uuid, scheduledForIso FROM medication_log_entries
        WHERE sourceGroupUuid = :groupUuid
          AND scheduledForIso IS NOT NULL
          AND (
              scheduleTimeUuid = :scheduleTimeUuid
              OR (scheduleTimeUuid IS NULL AND substr(scheduledForIso, 12) = :oldTimeIso)
          )
        """
    )
    suspend fun getPlannedEntriesForGroupSlotTime(
        groupUuid: String,
        scheduleTimeUuid: String,
        oldTimeIso: String,
    ): List<ScheduledEntryEntity>

    /** Moves each record to [newTimeIso], [dayShift] days on (an SQLite modifier: "1 days", "-1 days"). */
    @Query(
        """
        UPDATE medication_log_entries
        SET scheduledForIso = date(substr(scheduledForIso, 1, 10), :dayShift) || 'T' || :newTimeIso
        WHERE uuid IN (:entryUuids)
        """
    )
    suspend fun moveScheduledForEntries(
        entryUuids: List<String>,
        dayShift: String,
        newTimeIso: String,
    )

    @Query(
        """
        UPDATE medication_log_entries
        SET appliedAtEpochMillis = :appliedAtEpochMillis,
            appliedAtTimeZoneId = :appliedAtTimeZoneId,
            scheduledForIso = :scheduledForIso
        WHERE uuid = :uuid
        """
    )
    suspend fun updateEditableLogFields(
        uuid: String,
        appliedAtEpochMillis: Long,
        appliedAtTimeZoneId: String,
        scheduledForIso: String?,
    )

    @Query(
        """
        UPDATE medication_log_entries SET
            appliedAtEpochMillis = :appliedAtEpochMillis,
            appliedAtTimeZoneId = :appliedAtTimeZoneId,
            scheduledForIso = :scheduledForIso
        WHERE uuid IN (:uuids)
        """
    )
    suspend fun updateEditableLogFieldsForUuids(
        uuids: List<String>,
        appliedAtEpochMillis: Long,
        appliedAtTimeZoneId: String,
        scheduledForIso: String?,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: MedicationLogEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<MedicationLogEntryEntity>)
}

/** How many records there are, and the newest one's time (null with none). */
data class MedicationLogSummary(
    val count: Int,
    val newestAtEpochMillis: Long?,
)
