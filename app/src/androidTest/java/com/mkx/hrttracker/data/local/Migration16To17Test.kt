package com.mkx.hrttracker.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mkx.hrttracker.data.repository.toMedicineModelStrict
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/** Names become NFC, and a name that then collides gets " (1)". The rules are in StoredNamesTest. */
@RunWith(AndroidJUnit4::class)
class Migration16To17Test {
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
    fun migrate16To17_namesBecomeNfcAndTwinsGetANumber() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)

        migrationHelper.createDatabase(testDb, 16).use { db ->
            db.insertMedicine("1", customName = NFC, key = "X|estradi\u00f3l|$PILL")
            db.insertMedicine("2", customName = NFD, key = "X|estradio\u0301l|$PILL")
            db.insertMedicine("3", displayName = NFD, key = "C|ESTRADIOL|$PILL|name=estradio\u0301l")
            db.insertMedicine("4", key = "C|ESTRADIOL|$PILL")
            db.insertAnalyte("1", NFC, "\u03a9")
            db.insertAnalyte("2", NFD, "\u2126")
            db.insertAnalyte("3", "DHT", "ng/dl")
            db.execSQL(
                """
                INSERT INTO blood_test_panels (
                    uuid, collectedAtInstantEpochMillis, collectedAtTimeZoneId, createdAtEpochMillis, updatedAtEpochMillis
                ) VALUES ('p', 1000, 'UTC', 1000, 1000)
                """.trimIndent()
            )
            db.insertResult("1", custom = null, builtin = "ESTRADIOL", unit = "PMOL_L")
            db.insertResult("2", custom = "2", builtin = null, unit = "\u2126")
            // The analyte was archived and added again; and a unit that is not its analyte's at all.
            db.insertResult("3", custom = "3", builtin = null, unit = "ng/dL")
            db.insertResult("4", custom = "1", builtin = null, unit = "mg")
        }

        migrationHelper.runMigrationsAndValidate(testDb, 17, true, MIGRATION_16_17).use { db ->
            assertEquals(
                listOf(
                    listOf("1", NFC, "estradi\u00f3l", null, "X|estradi\u00f3l|$PILL", "1000"),
                    listOf("2", "$NFC (1)", "estradi\u00f3l (1)", null, "X|estradi\u00f3l (1)|$PILL", "1000"),
                    listOf("3", null, null, NFC, "C|ESTRADIOL|$PILL|name=estradi\u00f3l", "1000"),
                    listOf("4", null, null, null, "C|ESTRADIOL|$PILL", "1000"),
                ),
                db.rows(
                    """
                    SELECT uuid, customMedicationName, customMedicationNameNormalized, displayName, identityKey,
                        updatedAtEpochMillis
                    FROM medicines ORDER BY uuid
                    """.trimIndent()
                ),
            )
            assertEquals(
                listOf(
                    listOf("1", NFC, "estradi\u00f3l", "\u03a9", "\u03c9"),
                    listOf("2", "$NFC (1)", "estradi\u00f3l (1)", "\u03a9", "\u03c9"),
                    listOf("3", "DHT", "dht", "ng/dl", "ng/dl"),
                ),
                db.rows(
                    """
                    SELECT uuid, name, normalizedName, unitLabel, normalizedUnitLabel
                    FROM custom_blood_analytes ORDER BY uuid
                    """.trimIndent()
                ),
            )
            assertEquals(
                listOf(listOf("1", "PMOL_L"), listOf("2", "\u03a9"), listOf("3", "ng/dl"), listOf("4", "mg")),
                db.rows("SELECT uuid, unitSnapshot FROM blood_test_results ORDER BY uuid"),
            )
        }

        // Reopen through Room too, so its runtime identity-hash check runs with the SQLCipher
        // factory used by production, and read as a backup does: every key is the one its names give.
        val roomDatabase = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, testDb)
            .openHelperFactory(cipherFactory())
            .addMigrations(MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        migrationHelper.closeWhenFinished(roomDatabase)
        val rows = runBlocking { roomDatabase.medicineDao().getAll() }
        assertEquals(4, rows.map { it.copy(uuid = UUID_PREFIX + it.uuid).toMedicineModelStrict() }.size)
    }

    private fun SupportSQLiteDatabase.insertMedicine(
        uuid: String,
        key: String,
        customName: String? = null,
        displayName: String? = null,
    ) = execSQL(
        """
        INSERT INTO medicines (
            uuid, selectionKind, medicationKey, customMedicationName, customMedicationNameNormalized,
            category, preparationType, strengthMgPerTablet, displayName, identityKey,
            createdAtEpochMillis, updatedAtEpochMillis
        ) VALUES (?, ?, ?, ?, ?, ?, 'PILL', 2.0, ?, ?, 1000, 1000)
        """.trimIndent(),
        arrayOf(
            uuid,
            if (customName == null) "CATALOG" else "CUSTOM",
            if (customName == null) "ESTRADIOL" else null,
            customName,
            customName?.lowercase(),
            if (customName == null) "ESTRADIOL" else "CUSTOM",
            displayName,
            key,
        ),
    )

    private fun SupportSQLiteDatabase.insertAnalyte(uuid: String, name: String, unit: String) = execSQL(
        """
        INSERT INTO custom_blood_analytes (
            uuid, abbreviation, name, normalizedName, unitLabel, normalizedUnitLabel,
            createdAtEpochMillis, updatedAtEpochMillis
        ) VALUES (?, 'E', ?, ?, ?, ?, 1000, 1000)
        """.trimIndent(),
        arrayOf(uuid, name, name.lowercase(), unit, unit.lowercase()),
    )

    private fun SupportSQLiteDatabase.insertResult(uuid: String, custom: String?, builtin: String?, unit: String) =
        execSQL(
            """
            INSERT INTO blood_test_results (
                uuid, panelUuid, createdAtEpochMillis, displayOrder, builtinAnalyteKey, customAnalyteUuid,
                value, unitSnapshot, canonicalValue
            ) VALUES (?, 'p', 1000, ?, ?, ?, 1.0, ?, 1.0)
            """.trimIndent(),
            arrayOf<Any?>(uuid, uuid.toInt(), builtin, custom, unit),
        )

    private fun SupportSQLiteDatabase.rows(sql: String): List<List<String?>> = query(sql).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add((0 until cursor.columnCount).map(cursor::getString))
        }
    }

    private companion object {
        const val NFC = "Estradi\u00f3l"
        const val NFD = "Estradio\u0301l"
        const val PILL = "PILL|strengthMgPerTablet=2"
        const val UUID_PREFIX = "00000000-0000-0000-0000-00000000000"

        fun cipherFactory(): SupportOpenHelperFactory {
            return SupportOpenHelperFactory(
                "migration-test-passphrase".toByteArray(Charsets.UTF_8)
            )
        }
    }
}
