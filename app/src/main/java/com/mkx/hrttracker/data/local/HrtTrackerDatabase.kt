package com.mkx.hrttracker.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.normalizeCustomMedicationName
import com.mkx.hrttracker.shared.toNfc

@Database(
    entities = [
        MedicineEntity::class,
        MedicationLogEntryEntity::class,
        MedicationGroupEntity::class,
        MedicationGroupItemEntity::class,
        MedicationGroupScheduleTimeEntity::class,
        MedicationGroupWeeklyDayEntity::class,
        MedicationGroupRevisionEntity::class,
        MedicationGroupRevisionItemEntity::class,
        MedicationGroupRevisionScheduleTimeEntity::class,
        UserProfileEntity::class,
        BloodTestPanelEntity::class,
        BloodTestResultEntity::class,
        CustomBloodAnalyteEntity::class,
        E2CalibrationMetadataEntity::class,
        TrackedDateEntity::class,
        NoteEntity::class,
    ],
    version = 20,
    exportSchema = true,
)
abstract class HrtTrackerDatabase : RoomDatabase() {
    abstract fun medicineDao(): MedicineDao
    abstract fun medicationLogDao(): MedicationLogDao
    abstract fun medicationGroupDao(): MedicationGroupDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun bloodTestDao(): BloodTestDao
    abstract fun pkCalibrationDao(): PkCalibrationDao
    abstract fun homeDao(): HomeDao
    abstract fun journalDao(): JournalDao
}

// v1 → v2: adds `displayDoseUnit` to `medicines`. Rows that pre-date this
// column default to `MG`, which matches the model default and matches existing
// behavior (all medicines were displayed in mg before the picker existed).
internal val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE medicines ADD COLUMN displayDoseUnit TEXT NOT NULL DEFAULT 'MG'"
        )
    }
}

internal val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // medicines: stock state + session generation
        db.execSQL("ALTER TABLE medicines ADD COLUMN trackingEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE medicines ADD COLUMN stockUnitsRemaining REAL")
        db.execSQL("ALTER TABLE medicines ADD COLUMN stockUnitsLastTotal REAL")
        db.execSQL("ALTER TABLE medicines ADD COLUMN openContainerAmount REAL")
        db.execSQL("ALTER TABLE medicines ADD COLUMN warnAtDaysRemaining INTEGER NOT NULL DEFAULT 14")
        db.execSQL("ALTER TABLE medicines ADD COLUMN stockGeneration INTEGER NOT NULL DEFAULT 0")

        // medication_log_entries: per-log deduction marker + session token
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN stockDeductionUnits REAL")
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN stockGeneration INTEGER")
    }
}

internal val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE medication_log_entries_new (
                uuid TEXT NOT NULL PRIMARY KEY,
                category TEXT NOT NULL,
                medicineUuid TEXT,
                applicationType TEXT NOT NULL,
                doseInstructionKind TEXT NOT NULL,
                tabletFractionNumerator INTEGER,
                tabletFractionDenominator INTEGER,
                doseVolumeMl REAL,
                doseWeightGrams REAL,
                equivalentE2Mg REAL,
                sourceGroupUuid TEXT,
                scheduleTimeUuid TEXT,
                appliedAtEpochMillis INTEGER NOT NULL,
                appliedAtTimeZoneId TEXT NOT NULL,
                scheduledForIso TEXT,
                count INTEGER NOT NULL DEFAULT 1,
                gelApplicationArea TEXT NOT NULL DEFAULT 'DEFAULT'
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO medication_log_entries_new (
                uuid, category, medicineUuid, applicationType,
                doseInstructionKind, tabletFractionNumerator,
                tabletFractionDenominator, doseVolumeMl, doseWeightGrams,
                equivalentE2Mg, sourceGroupUuid, scheduleTimeUuid,
                appliedAtEpochMillis, appliedAtTimeZoneId, scheduledForIso,
                count, gelApplicationArea
            )
            SELECT
                uuid, category, medicineUuid, applicationType,
                doseInstructionKind, tabletFractionNumerator,
                tabletFractionDenominator, doseVolumeMl, doseWeightGrams,
                equivalentE2Mg, sourceGroupUuid, scheduleTimeUuid,
                appliedAtEpochMillis, appliedAtTimeZoneId, scheduledForIso,
                count, gelApplicationArea
            FROM medication_log_entries
            """.trimIndent()
        )
        db.execSQL("DROP TABLE medication_log_entries")
        db.execSQL("ALTER TABLE medication_log_entries_new RENAME TO medication_log_entries")
    }
}

internal val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE medication_log_entries ADD COLUMN doseAmountDelta REAL"
        )
    }
}

internal val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS index_medication_log_entries_category_appliedAtEpochMillis
            ON medication_log_entries(category, appliedAtEpochMillis)
            """.trimIndent()
        )
    }
}

internal val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medicines ADD COLUMN importedFromExternalTracker INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN importSourceApp TEXT")
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN importExternalId TEXT")
        db.execSQL("ALTER TABLE blood_test_panels ADD COLUMN importSourceApp TEXT")
        db.execSQL("ALTER TABLE blood_test_panels ADD COLUMN importPanelKey INTEGER")
        db.execSQL("ALTER TABLE blood_test_results ADD COLUMN importSourceApp TEXT")
        db.execSQL("ALTER TABLE blood_test_results ADD COLUMN importExternalId TEXT")
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS index_medication_log_entries_importSourceApp_importExternalId
            ON medication_log_entries(importSourceApp, importExternalId)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS index_blood_test_panels_importSourceApp_importPanelKey
            ON blood_test_panels(importSourceApp, importPanelKey)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS index_blood_test_results_importSourceApp_importExternalId
            ON blood_test_results(importSourceApp, importExternalId)
            """.trimIndent()
        )
    }
}

internal val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE tracked_dates (
                uuid TEXT NOT NULL PRIMARY KEY,
                name TEXT NOT NULL,
                iconKey TEXT NOT NULL,
                dateIso TEXT NOT NULL,
                paletteKey TEXT,
                pinnedOrder INTEGER,
                createdAtEpochMillis INTEGER NOT NULL,
                updatedAtEpochMillis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_tracked_dates_pinnedOrder ON tracked_dates(pinnedOrder)")
        db.execSQL("CREATE INDEX index_tracked_dates_dateIso ON tracked_dates(dateIso)")
        db.execSQL(
            """
            CREATE TABLE notes (
                uuid TEXT NOT NULL PRIMARY KEY,
                dateIso TEXT NOT NULL,
                text TEXT NOT NULL,
                createdAtEpochMillis INTEGER NOT NULL,
                updatedAtEpochMillis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX index_notes_dateIso ON notes(dateIso)")
    }
}

// v8 -> v9: adds nullable `heroBackgroundKey` to `tracked_dates`. Rows that
// pre-date this column default to NULL, which the mapper now reads as the Date
// color background default.
internal val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracked_dates ADD COLUMN heroBackgroundKey TEXT")
    }
}

// v9 -> v10: result-owned review metadata (an explicit exclusion of one E2
// result from route calibration). The table starts empty; no earlier
// calibration state ever shipped, so there is nothing to convert.
internal val MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `e2_calibration_metadata` (
                `resultUuid` TEXT NOT NULL,
                `disposition` TEXT NOT NULL,
                `updatedAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`resultUuid`),
                FOREIGN KEY(`resultUuid`) REFERENCES `blood_test_results`(`uuid`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }
}

// v10 -> v11: Health Connect weight sync (read-only). The time of the adopted
// HC reading; every existing weight was typed, so all rows start null.
internal val MIGRATION_10_11: Migration = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_profile ADD COLUMN weightMeasuredAtEpochMillis INTEGER")
    }
}

// v11 -> v12: a plan's own day ending (night owl). Existing plans keep midnight.
internal val MIGRATION_11_12: Migration = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medication_groups ADD COLUMN dayEndsAtFourAm INTEGER NOT NULL DEFAULT 0")
    }
}

// v12 -> v13: a patch's planned wear time, on a plan's patch item and on each patch record.
// Existing patches have none and stay on until a removal, as before.
internal val MIGRATION_12_13: Migration = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medication_group_items ADD COLUMN patchWearHours REAL")
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN patchWearHours REAL")
    }
}

// v13 -> v14: a display name is part of a medication's identity (issue 121), so a named one gets
// its name in its key. Imported (E|) keys and the PATCH_OFF singleton's carry none. Each old key
// was unique, and a name only adds to it, so no two rows can end up with one key.
internal val MIGRATION_13_14: Migration = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val renamed = mutableListOf<Pair<String, String>>()
        db.query(
            """
            SELECT uuid, identityKey, displayName FROM medicines
            WHERE displayName IS NOT NULL
              AND identityKey NOT LIKE 'E|%'
              AND identityKey != '${MedicineIdentityKey.PATCH_OFF}'
            """.trimIndent()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val identityKey = cursor.getString(1)
                val named = MedicineIdentityKey.withDisplayName(identityKey, cursor.getString(2))
                if (named != identityKey) renamed += cursor.getString(0) to named
            }
        }
        renamed.forEach { (uuid, identityKey) ->
            db.execSQL("UPDATE medicines SET identityKey = ? WHERE uuid = ?", arrayOf(identityKey, uuid))
        }
    }
}

// v14 -> v15: a patch's own removal time, when it was taken off by hand. Null on every patch
// logged before: those end at the next "Remove patch" record, as they did.
internal val MIGRATION_14_15: Migration = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN patchRemovedAtEpochMillis INTEGER")
    }
}

// v15 -> v16: an additive nullable column for testosterone support: the
// subcutaneous injection modifier on log entries and plan items.
internal val MIGRATION_15_16: Migration = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN isSubcutaneous INTEGER")
        db.execSQL("ALTER TABLE medication_group_items ADD COLUMN isSubcutaneous INTEGER")
    }
}

// v16 -> v17: names in Unicode NFC. The same visible name in two forms made two medications that
// look alike; they get different names (" (1)"), and no new such pair can be made.
internal val MIGRATION_16_17: Migration = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val medicines = db.query(
            "SELECT uuid, createdAtEpochMillis, customMedicationName, displayName, identityKey FROM medicines"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        StoredMedicineName(
                            uuid = cursor.getString(0),
                            createdAtEpochMillis = cursor.getLong(1),
                            customName = cursor.getString(2),
                            displayName = cursor.getString(3),
                            identityKey = cursor.getString(4),
                        )
                    )
                }
            }
        }
        namesInNfc(medicines).forEach { row ->
            db.execSQL(
                """
                UPDATE medicines
                SET customMedicationName = ?, customMedicationNameNormalized = ?, displayName = ?, identityKey = ?
                WHERE uuid = ?
                """.trimIndent(),
                arrayOf(
                    row.customName,
                    row.customName?.let(::normalizeCustomMedicationName),
                    row.displayName,
                    row.identityKey,
                    row.uuid,
                ),
            )
        }

        val analytes = db.query(
            """
            SELECT uuid, createdAtEpochMillis, name, unitLabel, normalizedName, normalizedUnitLabel
            FROM custom_blood_analytes
            """.trimIndent()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        StoredAnalyteName(
                            uuid = cursor.getString(0),
                            createdAtEpochMillis = cursor.getLong(1),
                            name = cursor.getString(2),
                            unitLabel = cursor.getString(3),
                            normalizedName = cursor.getString(4),
                            normalizedUnitLabel = cursor.getString(5),
                        )
                    )
                }
            }
        }
        namesInNfc(analytes).forEach { row ->
            db.execSQL(
                """
                UPDATE custom_blood_analytes
                SET name = ?, unitLabel = ?, normalizedName = ?, normalizedUnitLabel = ?
                WHERE uuid = ?
                """.trimIndent(),
                arrayOf(row.name, row.unitLabel, row.normalizedName, row.normalizedUnitLabel, row.uuid),
            )
        }

        // A custom result repeats its analyte's unit, and restore refuses a backup where the two
        // differ. Adding an archived analyte again could already leave them in different case.
        val units = db.query(
            """
            SELECT DISTINCT analyte.uuid, analyte.unitLabel, result.unitSnapshot
            FROM blood_test_results AS result
            JOIN custom_blood_analytes AS analyte ON analyte.uuid = result.customAnalyteUuid
            WHERE result.unitSnapshot != analyte.unitLabel
            """.trimIndent()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
            }
        }
        units.forEach { (analyteUuid, unitLabel, unitSnapshot) ->
            if (normalizeAnalyteField(unitSnapshot.toNfc()) == normalizeAnalyteField(unitLabel)) {
                db.execSQL(
                    """
                    UPDATE blood_test_results SET unitSnapshot = ?
                    WHERE customAnalyteUuid = ? AND unitSnapshot = ?
                    """.trimIndent(),
                    arrayOf(unitLabel, analyteUuid, unitSnapshot),
                )
            }
        }
    }
}

// v17 -> v18: whether an imported patch's end is the file's or was set in the app. Not known for
// the patches already there.
internal val MIGRATION_17_18: Migration = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN patchEndImported INTEGER")
    }
}

/** A plan's earlier revisions. No plan has one yet: a change to a plan with records was refused. */
internal val MIGRATION_18_19: Migration = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `medication_group_revisions` (
                `uuid` TEXT NOT NULL,
                `groupUuid` TEXT NOT NULL,
                `position` INTEGER NOT NULL,
                `untilLocalIso` TEXT NOT NULL,
                `scheduleType` TEXT NOT NULL,
                `scheduleInterval` INTEGER NOT NULL,
                `scheduleSinceEpochDay` INTEGER NOT NULL,
                `weeklyDays` TEXT NOT NULL,
                PRIMARY KEY(`uuid`),
                FOREIGN KEY(`groupUuid`) REFERENCES `medication_groups`(`uuid`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX `index_medication_group_revisions_groupUuid` ON `medication_group_revisions` (`groupUuid`)")
        db.execSQL(
            """
            CREATE TABLE `medication_group_revision_items` (
                `revisionUuid` TEXT NOT NULL,
                `uuid` TEXT NOT NULL,
                `groupUuid` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `count` INTEGER NOT NULL,
                `medicineUuid` TEXT,
                `applicationType` TEXT NOT NULL,
                `doseInstructionKind` TEXT NOT NULL,
                `tabletFractionNumerator` INTEGER,
                `tabletFractionDenominator` INTEGER,
                `doseVolumeMl` REAL,
                `doseWeightGrams` REAL,
                `gelApplicationArea` TEXT NOT NULL,
                `patchWearHours` REAL,
                `isSubcutaneous` INTEGER,
                PRIMARY KEY(`revisionUuid`, `uuid`),
                FOREIGN KEY(`revisionUuid`) REFERENCES `medication_group_revisions`(`uuid`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`medicineUuid`) REFERENCES `medicines`(`uuid`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX `index_medication_group_revision_items_medicineUuid` ON `medication_group_revision_items` (`medicineUuid`)")
        db.execSQL(
            """
            CREATE TABLE `medication_group_revision_schedule_times` (
                `revisionUuid` TEXT NOT NULL,
                `groupUuid` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `hourOfDay` INTEGER NOT NULL,
                `minuteOfHour` INTEGER NOT NULL,
                `effectiveFromLocalIso` TEXT NOT NULL,
                `uuid` TEXT NOT NULL,
                PRIMARY KEY(`revisionUuid`, `uuid`),
                FOREIGN KEY(`revisionUuid`) REFERENCES `medication_group_revisions`(`uuid`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }
}

/** Each revision's own day ending. Until now every one had its plan's: a plan with records couldn't change it. */
internal val MIGRATION_19_20: Migration = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medication_group_revisions ADD COLUMN dayEndsAtFourAm INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """
            UPDATE medication_group_revisions SET dayEndsAtFourAm =
                (SELECT dayEndsAtFourAm FROM medication_groups WHERE uuid = medication_group_revisions.groupUuid)
            """.trimIndent()
        )
    }
}
