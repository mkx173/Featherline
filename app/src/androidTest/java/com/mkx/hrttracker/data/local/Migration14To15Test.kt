package com.mkx.hrttracker.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/**
 * Patch v2: every patch record from before is legacy, and so is every plan with a patch step
 * (put on or remove). Nothing else is, and no record has a removal time.
 */
@RunWith(AndroidJUnit4::class)
class Migration14To15Test {
    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        HrtTrackerDatabase::class.java,
        emptyList(),
        cipherFactory(),
    )

    @get:Rule
    val testName: TestName = TestName()

    private val testDb get() = "migration-test-db-${testName.methodName}"

    @Before
    fun loadSqlCipher() {
        System.loadLibrary("sqlcipher")
    }

    @After
    fun tearDown() {
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(testDb)
    }

    @Test
    fun migrate14To15_existingPatchesAndPatchPlansAreLegacy() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)

        migrationHelper.createDatabase(testDb, 14).use { version14 ->
            version14.insertMedicine(PATCH_MEDICINE, "PATCH")
            version14.insertMedicine(PILL_MEDICINE, "PILL")
            version14.insertLog("1", PATCH_MEDICINE, "PATCH_ON", "WHOLE_UNIT")
            version14.insertLog("2", null, "PATCH_OFF", "NOOP")
            version14.insertLog("3", PILL_MEDICINE, "ORAL", "WHOLE_UNIT")
            // Put on in one plan, removed in another, as patches were planned before.
            version14.insertGroup("1", item = Triple("1", PATCH_MEDICINE, "PATCH_ON"))
            version14.insertGroup("2", item = Triple("2", null, "PATCH_OFF"))
            version14.insertGroup("3", item = Triple("3", PILL_MEDICINE, "ORAL"))
            version14.insertGroup("4", item = null)
        }

        migrationHelper.runMigrationsAndValidate(testDb, 15, true, MIGRATION_14_15).use { db ->
            assertMigrated(db)
        }

        // Reopen through Room too, so its runtime identity-hash check runs with
        // the SQLCipher factory used by production.
        val roomDatabase = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, testDb)
            .openHelperFactory(cipherFactory())
            .addMigrations(MIGRATION_14_15)
            .allowMainThreadQueries()
            .build()
        migrationHelper.closeWhenFinished(roomDatabase)
        assertMigrated(roomDatabase.openHelper.writableDatabase)
    }

    private fun assertMigrated(db: SupportSQLiteDatabase) {
        assertEquals(
            listOf(listOf(1L, null), listOf(0L, null), listOf(0L, null)),
            db.rows("SELECT patchLegacy, patchRemovedAtEpochMillis FROM medication_log_entries ORDER BY uuid"),
        )
        assertEquals(
            listOf(listOf(1L), listOf(1L), listOf(0L), listOf(0L)),
            db.rows("SELECT patchLegacy FROM medication_groups ORDER BY uuid"),
        )
    }

    private fun uuid(suffix: String) = "00000000-0000-0000-0000-00000000001$suffix"

    private fun SupportSQLiteDatabase.insertMedicine(uuid: String, preparationType: String) {
        execSQL(
            """
            INSERT INTO medicines (
                uuid, selectionKind, category, preparationType, identityKey,
                createdAtEpochMillis, updatedAtEpochMillis
            ) VALUES (
                '$uuid', 'CATALOG', 'ESTRADIOL', '$preparationType', 'test|$uuid', 1000, 1000
            )
            """.trimIndent()
        )
    }

    private fun SupportSQLiteDatabase.insertLog(
        suffix: String,
        medicineUuid: String?,
        applicationType: String,
        doseInstructionKind: String,
    ) {
        execSQL(
            """
            INSERT INTO medication_log_entries (
                uuid, category, medicineUuid, applicationType, doseInstructionKind,
                appliedAtEpochMillis, appliedAtTimeZoneId, count, gelApplicationArea
            ) VALUES (
                '${uuid(suffix)}', 'ESTRADIOL', ${medicineUuid?.let { "'$it'" } ?: "NULL"},
                '$applicationType', '$doseInstructionKind', 1700000000000, 'UTC', 1, 'DEFAULT'
            )
            """.trimIndent()
        )
    }

    // item: (suffix, medicineUuid, applicationType), or none.
    private fun SupportSQLiteDatabase.insertGroup(suffix: String, item: Triple<String, String?, String>?) {
        execSQL(
            """
            INSERT INTO medication_groups (
                uuid, name, colorKey, notificationsEnabled, scheduleType, scheduleInterval,
                scheduleSinceEpochDay, createdAtEpochMillis, updatedAtEpochMillis,
                includePastScheduledSlots
            ) VALUES ('${uuid(suffix)}', 'Plan $suffix', 'ROSE', 0, 'DAILY', 1, 19000, 1000, 1000, 1)
            """.trimIndent()
        )
        item ?: return
        val (itemSuffix, medicineUuid, applicationType) = item
        execSQL(
            """
            INSERT INTO medication_group_items (
                uuid, groupUuid, sortOrder, count, medicineUuid, applicationType,
                doseInstructionKind, gelApplicationArea
            ) VALUES (
                '${uuid("9$itemSuffix")}', '${uuid(suffix)}', 0, 1,
                ${medicineUuid?.let { "'$it'" } ?: "NULL"}, '$applicationType',
                '${if (applicationType == "PATCH_OFF") "NOOP" else "WHOLE_UNIT"}', 'DEFAULT'
            )
            """.trimIndent()
        )
    }

    private fun SupportSQLiteDatabase.rows(sql: String): List<List<Long?>> {
        return query(sql).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add((0 until cursor.columnCount).map { column ->
                        if (cursor.isNull(column)) null else cursor.getLong(column)
                    })
                }
            }
        }
    }

    private companion object {
        const val PATCH_MEDICINE = "00000000-0000-0000-0000-000000000021"
        const val PILL_MEDICINE = "00000000-0000-0000-0000-000000000022"

        fun cipherFactory(): SupportOpenHelperFactory {
            return SupportOpenHelperFactory(
                "migration-test-passphrase".toByteArray(Charsets.UTF_8)
            )
        }
    }
}
