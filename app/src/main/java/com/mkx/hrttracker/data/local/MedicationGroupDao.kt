package com.mkx.hrttracker.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationGroupDao {
    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        ORDER BY updatedAtEpochMillis DESC, createdAtEpochMillis DESC
        """
    )
    fun observeGroups(): Flow<List<MedicationGroupWithItemsEntity>>

    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        WHERE uuid = :uuid
        LIMIT 1
        """
    )
    suspend fun getGroup(uuid: String): MedicationGroupWithItemsEntity?

    @Transaction
    @Query(
        """
        SELECT * FROM medication_groups
        ORDER BY updatedAtEpochMillis DESC, createdAtEpochMillis DESC
        """
    )
    suspend fun getGroups(): List<MedicationGroupWithItemsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: MedicationGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<MedicationGroupEntity>)

    @Query(
        """
        DELETE FROM medication_group_items
        WHERE groupUuid = :groupUuid
        """
    )
    suspend fun deleteItemsForGroup(groupUuid: String)

    @Query(
        """
        DELETE FROM medication_group_schedule_times
        WHERE groupUuid = :groupUuid
        """
    )
    suspend fun deleteScheduleTimesForGroup(groupUuid: String)

    @Query(
        """
        DELETE FROM medication_group_weekly_days
        WHERE groupUuid = :groupUuid
        """
    )
    suspend fun deleteWeeklyDaysForGroup(groupUuid: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<MedicationGroupItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduleTimes(scheduleTimes: List<MedicationGroupScheduleTimeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeeklyDays(weeklyDays: List<MedicationGroupWeeklyDayEntity>)

    @Insert
    suspend fun insertRevisions(revisions: List<MedicationGroupRevisionEntity>)

    @Insert
    suspend fun insertRevisionItems(items: List<MedicationGroupRevisionItemEntity>)

    @Insert
    suspend fun insertRevisionScheduleTimes(scheduleTimes: List<MedicationGroupRevisionScheduleTimeEntity>)

    @Query(
        """
        DELETE FROM medication_groups
        WHERE uuid = :uuid
        """
    )
    suspend fun deleteGroup(uuid: String)

    @Query(
        """
        UPDATE medication_groups
        SET archivedAtEpochMillis = :archivedAtEpochMillis,
            archivedAtLocalIso = :archivedAtLocalIso,
            updatedAtEpochMillis = :updatedAtEpochMillis
        WHERE uuid = :uuid
        """
    )
    suspend fun updateGroupArchiveState(
        uuid: String,
        archivedAtEpochMillis: Long?,
        archivedAtLocalIso: String?,
        updatedAtEpochMillis: Long,
    )

    @Query(
        """
        DELETE FROM medication_groups
        """
    )
    suspend fun deleteAllGroups()

    @Query(
        """
        SELECT medicineUuid FROM medication_group_items
        WHERE groupUuid = :groupUuid
        """
    )
    suspend fun getMedicineUuidsForGroup(groupUuid: String): List<String>

    /**
     * Writes the whole plan. Replacing its row deletes every row under it, the revisions too, so
     * [revisions] is all that it has after, those it had before included.
     */
    @Transaction
    suspend fun upsertGroupWithItems(
        group: MedicationGroupEntity,
        items: List<MedicationGroupItemEntity>,
        scheduleTimes: List<MedicationGroupScheduleTimeEntity>,
        weeklyDays: List<MedicationGroupWeeklyDayEntity>,
        revisions: List<MedicationGroupRevisionWithItemsEntity> = emptyList(),
    ) {
        insertGroup(group)
        deleteItemsForGroup(group.uuid)
        deleteScheduleTimesForGroup(group.uuid)
        deleteWeeklyDaysForGroup(group.uuid)
        if (items.isNotEmpty()) {
            insertItems(items)
        }
        if (scheduleTimes.isNotEmpty()) {
            insertScheduleTimes(scheduleTimes)
        }
        if (weeklyDays.isNotEmpty()) {
            insertWeeklyDays(weeklyDays)
        }
        insertRevisionsWithItems(revisions)
    }

    @Transaction
    suspend fun insertRevisionsWithItems(revisions: List<MedicationGroupRevisionWithItemsEntity>) {
        if (revisions.isEmpty()) return
        insertRevisions(revisions.map(MedicationGroupRevisionWithItemsEntity::revision))
        insertRevisionItems(revisions.flatMap(MedicationGroupRevisionWithItemsEntity::items))
        insertRevisionScheduleTimes(revisions.flatMap(MedicationGroupRevisionWithItemsEntity::scheduleTimes))
    }
}
