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

/** Issue 121: a named medication gets its name in its key; unnamed, imported and PATCH_OFF keys stay. */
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
            version13.insertMedicine("1", "'  Estrade  Taiwan '", "$VALERATE_2MG", imported = false)
            version13.insertMedicine("2", "NULL", "$VALERATE_1MG", imported = false)
            version13.insertMedicine("3", "''", "$VALERATE_3MG", imported = false)
            version13.insertMedicine("4", "'Imported'", IMPORTED_KEY, imported = true)
            version13.insertMedicine("5", "'Off'", "P|PATCH_OFF", imported = false)
        }

        migrationHelper.runMigrationsAndValidate(testDb, 14, true, MIGRATION_13_14).use { db ->
            assertEquals(
                listOf(
                    "$VALERATE_2MG|name=estrade taiwan",
                    VALERATE_1MG,
                    VALERATE_3MG,
                    IMPORTED_KEY,
                    "P|PATCH_OFF",
                ),
                db.identityKeys(),
            )
        }

        // Reopen through Room too, so its runtime identity-hash check runs with
        // the SQLCipher factory used by production.
        val roomDatabase = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, testDb)
            .openHelperFactory(cipherFactory())
            .addMigrations(MIGRATION_13_14)
            .allowMainThreadQueries()
            .build()
        migrationHelper.closeWhenFinished(roomDatabase)
        assertEquals(5, roomDatabase.openHelper.writableDatabase.identityKeys().size)
    }

    private fun SupportSQLiteDatabase.insertMedicine(
        suffix: String,
        displayNameSql: String,
        identityKey: String,
        imported: Boolean,
    ) {
        execSQL(
            """
            INSERT INTO medicines (
                uuid, selectionKind, medicationKey, category, preparationType,
                strengthMgPerTablet, displayName, identityKey, createdAtEpochMillis,
                updatedAtEpochMillis, importedFromExternalTracker
            ) VALUES (
                '00000000-0000-0000-0000-00000000001$suffix', 'CATALOG', 'ESTRADIOL_VALERATE',
                'ESTRADIOL', 'PILL', 2.0, $displayNameSql, '$identityKey', 1000, 1000,
                ${if (imported) 1 else 0}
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
        const val IMPORTED_KEY = "E|featherline|ORAL|EV|mg:2"

        fun cipherFactory(): SupportOpenHelperFactory {
            return SupportOpenHelperFactory(
                "migration-test-passphrase".toByteArray(Charsets.UTF_8)
            )
        }
    }
}
