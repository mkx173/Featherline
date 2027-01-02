package com.mkx.hrttracker.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mkx.hrttracker.data.repository.toMedicineModel
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/**
 * Issue 121: a named medication gets its name in its key; unnamed, imported and PATCH_OFF keys
 * stay. Every row is one the app could have written, and each must still read through the
 * production mapper, which checks the key against the selection, preparation and name.
 */
@RunWith(AndroidJUnit4::class)
class Migration13To14Test {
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
    fun migrate13To14_aNamedMedicationsKeyCarriesItsName() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)

        migrationHelper.createDatabase(testDb, 13).use { version13 ->
            version13.insertPill("1", "'  Estrade  Taiwan '", VALERATE_2MG, strengthMg = 2.0)
            version13.insertPill("2", "NULL", VALERATE_1MG, strengthMg = 1.0)
            version13.insertPill("3", "''", VALERATE_3MG, strengthMg = 3.0)
            // An import names its medication after the catalog's; its E| key has no name.
            version13.insertPill("4", "'Estradiol valerate'", IMPORTED_KEY, strengthMg = 2.0, imported = true)
            version13.execSQL(
                """
                INSERT INTO medicines (
                    uuid, selectionKind, category, preparationType, displayName, identityKey,
                    createdAtEpochMillis, updatedAtEpochMillis
                ) VALUES (
                    '${uuid("5")}', 'CATALOG', 'ESTRADIOL', 'PATCH_OFF', 'Off', 'P|PATCH_OFF',
                    1000, 1000
                )
                """.trimIndent()
            )
            // A named custom medication, archived: its X| key gets the name too.
            version13.execSQL(
                """
                INSERT INTO medicines (
                    uuid, selectionKind, customMedicationName, customMedicationNameNormalized,
                    category, preparationType, strengthMgPerTablet, displayName, identityKey,
                    createdAtEpochMillis, updatedAtEpochMillis, archivedAtEpochMillis
                ) VALUES (
                    '${uuid("6")}', 'CUSTOM', 'Progesterone', 'progesterone', 'CUSTOM', 'PILL', 100.0,
                    'Utrogestan', '$PROGESTERONE_100MG', 1000, 1000, 2000
                )
                """.trimIndent()
            )
        }

        migrationHelper.runMigrationsAndValidate(testDb, 14, true, MIGRATION_13_14).use { db ->
            assertEquals(
                listOf(
                    "$VALERATE_2MG|name=estrade taiwan",
                    VALERATE_1MG,
                    VALERATE_3MG,
                    IMPORTED_KEY,
                    "P|PATCH_OFF",
                    "$PROGESTERONE_100MG|name=utrogestan",
                ),
                db.identityKeys(),
            )
        }

        // Reopen through Room too, so its runtime identity-hash check runs with
        // the SQLCipher factory used by production.
        val roomDatabase = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, testDb)
            .openHelperFactory(cipherFactory())
            .addMigrations(MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        migrationHelper.closeWhenFinished(roomDatabase)
        val medicines = runBlocking { roomDatabase.medicineDao().getAll() }
            .sortedBy { it.uuid }
            .map { entity -> entity.toMedicineModel() }
        assertEquals(
            listOf("  Estrade  Taiwan ", null, "", "Estradiol valerate", "Off", "Utrogestan"),
            medicines.map { it.displayName },
        )
    }

    private fun uuid(suffix: String) = "00000000-0000-0000-0000-00000000001$suffix"

    private fun SupportSQLiteDatabase.insertPill(
        suffix: String,
        displayNameSql: String,
        identityKey: String,
        strengthMg: Double,
        imported: Boolean = false,
    ) {
        execSQL(
            """
            INSERT INTO medicines (
                uuid, selectionKind, medicationKey, category, preparationType,
                strengthMgPerTablet, displayName, identityKey, createdAtEpochMillis,
                updatedAtEpochMillis, importedFromExternalTracker
            ) VALUES (
                '${uuid(suffix)}', 'CATALOG', 'ESTRADIOL_VALERATE', 'ESTRADIOL', 'PILL',
                $strengthMg, $displayNameSql, '$identityKey', 1000, 1000, ${if (imported) 1 else 0}
            )
            """.trimIndent()
        )
    }

    private fun SupportSQLiteDatabase.identityKeys(): List<String> {
        return query("SELECT identityKey FROM medicines ORDER BY uuid").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
    }

    private companion object {
        const val VALERATE_2MG = "C|ESTRADIOL_VALERATE|PILL|strengthMgPerTablet=2"
        const val VALERATE_1MG = "C|ESTRADIOL_VALERATE|PILL|strengthMgPerTablet=1"
        const val VALERATE_3MG = "C|ESTRADIOL_VALERATE|PILL|strengthMgPerTablet=3"
        const val IMPORTED_KEY = "E|featherline|ORAL|ESTRADIOL_VALERATE|mg:2"
        const val PROGESTERONE_100MG = "X|progesterone|PILL|strengthMgPerTablet=100"

        fun cipherFactory(): SupportOpenHelperFactory {
            return SupportOpenHelperFactory(
                "migration-test-passphrase".toByteArray(Charsets.UTF_8)
            )
        }
    }
}
