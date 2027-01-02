package com.mkx.hrttracker.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.RoomWarnings
import java.time.LocalDate
import java.util.UUID

@Entity(tableName = "medication_groups")
data class MedicationGroupEntity(
    @PrimaryKey val uuid: String,
    val name: String,
    val colorKey: String,
    val notificationsEnabled: Boolean = false,
    val scheduleType: String,
    val scheduleInterval: Int,
    val scheduleSinceEpochDay: Long,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val archivedAtEpochMillis: Long? = null,
    val archivedAtLocalIso: String? = null,
    val includePastScheduledSlots: Boolean = true,
    val replacedByGroupUuid: String? = null,
    val recreatedFromGroupUuid: String? = null,

    @ColumnInfo(defaultValue = "0")
    val dayEndsAtFourAm: Boolean = false,
)

@Entity(
    tableName = "medication_group_items",
    foreignKeys = [
        ForeignKey(
            entity = MedicationGroupEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["groupUuid"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MedicineEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["medicineUuid"],
            onDelete = ForeignKey.RESTRICT,
        )
    ],
    indices = [Index("groupUuid"), Index("medicineUuid")]
)
data class MedicationGroupItemEntity(
    @PrimaryKey val uuid: String,
    val groupUuid: String,
    val sortOrder: Int,
    val count: Int,
    val medicineUuid: String?,
    val applicationType: String,
    val doseInstructionKind: String,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
    val gelApplicationArea: String = "DEFAULT",
    val patchWearHours: Double? = null,
    // Added in v16 (MIGRATION_15_16): null or false = intramuscular, true = subcutaneous.
    val isSubcutaneous: Boolean? = null,
)

@Entity(
    tableName = "medication_group_schedule_times",
    foreignKeys = [
        ForeignKey(
            entity = MedicationGroupEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["groupUuid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupUuid")]
)
data class MedicationGroupScheduleTimeEntity(
    val groupUuid: String,
    val sortOrder: Int,
    val hourOfDay: Int,
    val minuteOfHour: Int,
    val effectiveFromLocalIso: String = LocalDate.of(1970, 1, 1).atStartOfDay().toString(),
    @PrimaryKey val uuid: String = UUID.randomUUID().toString(),
)

@Entity(
    tableName = "medication_group_weekly_days",
    primaryKeys = ["groupUuid", "dayOfWeek"],
    foreignKeys = [
        ForeignKey(
            entity = MedicationGroupEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["groupUuid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupUuid")]
)
data class MedicationGroupWeeklyDayEntity(
    val groupUuid: String,
    val dayOfWeek: Int,
)

/**
 * What a plan asked for until [untilLocalIso], when a change took over. The plan's own rows hold the
 * latest, and no plan from before v19 (MIGRATION_18_19) has any of these. In the order of [position].
 */
@Entity(
    tableName = "medication_group_revisions",
    foreignKeys = [
        ForeignKey(
            entity = MedicationGroupEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["groupUuid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupUuid")]
)
data class MedicationGroupRevisionEntity(
    @PrimaryKey val uuid: String,
    val groupUuid: String,
    val position: Int,
    val untilLocalIso: String,
    val scheduleType: String,
    val scheduleInterval: Int,
    val scheduleSinceEpochDay: Long,
    /** As "1,4", Monday to Sunday 1 to 7; empty for a daily schedule. */
    val weeklyDays: String,
    /** Added in v20 (MIGRATION_19_20): until then a plan with a revision couldn't change it. */
    @ColumnInfo(defaultValue = "0")
    val dayEndsAtFourAm: Boolean = false,
)

/** One of a revision's items, as [MedicationGroupItemEntity] had it: an item keeps its ID across revisions. */
@Entity(
    tableName = "medication_group_revision_items",
    primaryKeys = ["revisionUuid", "uuid"],
    foreignKeys = [
        ForeignKey(
            entity = MedicationGroupRevisionEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["revisionUuid"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MedicineEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["medicineUuid"],
            onDelete = ForeignKey.RESTRICT,
        )
    ],
    indices = [Index("medicineUuid")]
)
@Suppress(RoomWarnings.PRIMARY_KEY_FROM_EMBEDDED_IS_DROPPED, RoomWarnings.INDEX_FROM_EMBEDDED_ENTITY_IS_DROPPED)
data class MedicationGroupRevisionItemEntity(
    val revisionUuid: String,
    @Embedded val item: MedicationGroupItemEntity,
)

/** One of a revision's slots, as [MedicationGroupScheduleTimeEntity] had it: a slot keeps its ID across revisions. */
@Entity(
    tableName = "medication_group_revision_schedule_times",
    primaryKeys = ["revisionUuid", "uuid"],
    foreignKeys = [
        ForeignKey(
            entity = MedicationGroupRevisionEntity::class,
            parentColumns = ["uuid"],
            childColumns = ["revisionUuid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
)
@Suppress(RoomWarnings.PRIMARY_KEY_FROM_EMBEDDED_IS_DROPPED, RoomWarnings.INDEX_FROM_EMBEDDED_ENTITY_IS_DROPPED)
data class MedicationGroupRevisionScheduleTimeEntity(
    val revisionUuid: String,
    @Embedded val scheduleTime: MedicationGroupScheduleTimeEntity,
)

data class MedicationGroupRevisionWithItemsEntity(
    @Embedded val revision: MedicationGroupRevisionEntity,
    @Relation(
        parentColumn = "uuid",
        entityColumn = "revisionUuid"
    )
    val items: List<MedicationGroupRevisionItemEntity>,
    @Relation(
        parentColumn = "uuid",
        entityColumn = "revisionUuid"
    )
    val scheduleTimes: List<MedicationGroupRevisionScheduleTimeEntity>,
)

data class MedicationGroupWithItemsEntity(
    @Embedded val group: MedicationGroupEntity,
    @Relation(
        parentColumn = "uuid",
        entityColumn = "groupUuid"
    )
    val items: List<MedicationGroupItemEntity>,
    @Relation(
        parentColumn = "uuid",
        entityColumn = "groupUuid"
    )
    val scheduleTimes: List<MedicationGroupScheduleTimeEntity>,
    @Relation(
        parentColumn = "uuid",
        entityColumn = "groupUuid"
    )
    val weeklyDays: List<MedicationGroupWeeklyDayEntity>,
    @Relation(
        entity = MedicationGroupRevisionEntity::class,
        parentColumn = "uuid",
        entityColumn = "groupUuid"
    )
    val revisions: List<MedicationGroupRevisionWithItemsEntity> = emptyList(),
)
