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

/** A revision from before each had its own day ending takes its plan's, the only one it could have. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration19To20Test {
    @Test
    fun aVersion19RevisionTakesItsPlansDayEnding() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("migration-19-20").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.createVersion19()
            for ((plan, nightOwl) in listOf("day" to 0, "night" to 1)) {
                db.execSQL(
                    """
                    INSERT INTO medication_groups (
                        uuid, name, colorKey, notificationsEnabled, scheduleType, scheduleInterval,
                        scheduleSinceEpochDay, createdAtEpochMillis, updatedAtEpochMillis, includePastScheduledSlots, dayEndsAtFourAm
                    ) VALUES ('$plan', 'Plan', 'ROSE', 1, 'DAILY', 2, 20000, 1, 2, 1, $nightOwl)
                    """.trimIndent(),
                )
                db.execSQL("INSERT INTO medication_group_revisions VALUES ('$plan-1', '$plan', 0, '2026-11-08T12:00', 'DAILY', 1, 20000, '')")
            }
        }

        // Room checks every table against the entities when it opens.
        val room = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, file.name)
            .addMigrations(MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        try {
            val endings = room.medicationGroupDao().getGroups().associate { plan ->
                plan.group.uuid to (plan.group.dayEndsAtFourAm to plan.revisions.single().revision.dayEndsAtFourAm)
            }
            assertEquals(mapOf("day" to (false to false), "night" to (true to true)), endings)
        } finally {
            room.close()
        }
    }

    private fun SQLiteDatabase.createVersion19() {
        val schema = File("schemas/${HrtTrackerDatabase::class.java.name}/19.json")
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
        version = 19
    }
}
