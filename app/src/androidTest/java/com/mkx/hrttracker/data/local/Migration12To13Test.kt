package com.mkx.hrttracker.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Migration12To13Test {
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
    fun migrate12To13_existingPatchStaysOnUntilARemoval() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)

        migrationHelper.createDatabase(testDb, 12).use { version12 ->
            version12.execSQL(
                """
                INSERT INTO medication_log_entries (
                    uuid, category, medicineUuid, applicationType, doseInstructionKind,
                    appliedAtEpochMillis, appliedAtTimeZoneId, count, gelApplicationArea
                ) VALUES (
                    '$LOG_UUID', 'ESTRADIOL', NULL, 'PATCH_OFF', 'NOOP',
                    1700000000000, 'UTC', 1, 'DEFAULT'
                )
                """.trimIndent()
            )
        }

        migrationHelper.runMigrationsAndValidate(testDb, 13, true, MIGRATION_12_13).use { db ->
            assertNoWearTime(db, "medication_log_entries")
            assertNoWearTime(db, "medication_group_items")
        }

        // Reopen through Room too, so its runtime identity-hash check runs with
        // the SQLCipher factory used by production.
        val roomDatabase = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, testDb)
            .openHelperFactory(cipherFactory())
            .addMigrations(MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        migrationHelper.closeWhenFinished(roomDatabase)
        assertNoWearTime(roomDatabase.openHelper.writableDatabase, "medication_log_entries")
    }

    // Every row from before v13 has no wear time.
    private fun assertNoWearTime(db: SupportSQLiteDatabase, table: String) {
        db.query("SELECT COUNT(*) FROM $table WHERE patchWearHours IS NOT NULL").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.getInt(0) == 0)
        }
    }

    private companion object {
        const val LOG_UUID = "00000000-0000-0000-0000-000000000013"

        fun cipherFactory(): SupportOpenHelperFactory {
            return SupportOpenHelperFactory(
                "migration-test-passphrase".toByteArray(Charsets.UTF_8)
            )
        }
    }
}
