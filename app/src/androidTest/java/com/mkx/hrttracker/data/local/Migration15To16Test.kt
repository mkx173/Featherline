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
 * An injection's subcutaneous flag: the column is added to records and plan items, and no row
 * from before has one, so every injection stays intramuscular.
 */
@RunWith(AndroidJUnit4::class)
class Migration15To16Test {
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
    fun migrate15To16_noExistingRowIsSubcutaneous() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)

        migrationHelper.createDatabase(testDb, 15).use { version15 ->
            version15.insertMedicine(PATCH_MEDICINE, "PATCH")
            version15.insertMedicine(PILL_MEDICINE, "PILL")
            version15.insertLog("1", PATCH_MEDICINE, "PATCH_ON", "WHOLE_UNIT")
            version15.insertLog("2", null, "PATCH_OFF", "NOOP")
            version15.insertLog("3", PILL_MEDICINE, "ORAL", "WHOLE_UNIT")
            // Put on in one plan, removed in another, as patches were planned before.
            version15.insertGroup("1", item = Triple("1", PATCH_MEDICINE, "PATCH_ON"))
            version15.insertGroup("2", item = Triple("2", null, "PATCH_OFF"))
            version15.insertGroup("3", item = Triple("3", PILL_MEDICINE, "ORAL"))
            version15.insertGroup("4", item = null)
        }

        migrationHelper.runMigrationsAndValidate(testDb, 16, true, MIGRATION_15_16).use { db ->
            assertMigrated(db)
        }

        // Reopen through Room too, so its runtime identity-hash check runs with
        // the SQLCipher factory used by production.
        val roomDatabase = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, testDb)
            .openHelperFactory(cipherFactory())
            .addMigrations(MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        migrationHelper.closeWhenFinished(roomDatabase)
        assertMigrated(roomDatabase.openHelper.writableDatabase)
    }

    private fun assertMigrated(db: SupportSQLiteDatabase) {
        assertEquals(
            listOf(listOf<Long?>(null), listOf(null), listOf(null)),
            db.rows("SELECT isSubcutaneous FROM medication_log_entries ORDER BY uuid"),
        )
        assertEquals(
            listOf(listOf<Long?>(null), listOf(null), listOf(null)),
            db.rows("SELECT isSubcutaneous FROM medication_group_items ORDER BY uuid"),
        )
        assertEquals(listOf(listOf<Long?>(4L)), db.rows("SELECT COUNT(*) FROM medication_groups"))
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
