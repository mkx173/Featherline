package com.mkx.hrttracker.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Whose end an imported patch has is not known for the records already there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration17To18Test {
    @Test
    fun aVersion17DatabaseOpensWithNoPatchEndKnown() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("migration-17-18").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.createVersion17()
            db.execSQL(
                """
                INSERT INTO medication_log_entries (
                    uuid, category, applicationType, doseInstructionKind, appliedAtEpochMillis,
                    appliedAtTimeZoneId, count, gelApplicationArea, patchRemovedAtEpochMillis,
                    importSourceApp, importExternalId
                ) VALUES ('on', 'ESTRADIOL', 'PATCH_ON', 'WHOLE_UNIT', 1000, 'UTC', 1, 'DEFAULT', 2000, 'oyama', 'on')
                """.trimIndent(),
            )
        }

        // Room checks every table against the entities when it opens.
        val room = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, file.name)
            .addMigrations(MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        try {
            val entry = room.medicationLogDao().getEntries().single()
            assertEquals(2000L to null, entry.patchRemovedAtEpochMillis to entry.patchEndImported)
        } finally {
            room.close()
        }
    }

    private fun SQLiteDatabase.createVersion17() {
        val schema = File("schemas/${HrtTrackerDatabase::class.java.name}/17.json")
        val database = JSONObject(schema.readText()).getJSONObject("database")
        val entities = database.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            fun sql(from: JSONObject) = from.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName"))
            execSQL(sql(entity))
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) execSQL(sql(indices.getJSONObject(j)))
        }
        val setup = database.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) execSQL(setup.getString(i))
        version = 17
    }
}
