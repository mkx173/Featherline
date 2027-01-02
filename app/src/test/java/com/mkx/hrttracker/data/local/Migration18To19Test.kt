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

/** A plan from before revisions has none, and keeps its rows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration18To19Test {
    @Test
    fun aVersion18PlanOpensWithNoEarlierRevision() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("migration-18-19").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.createVersion18()
            db.execSQL(
                """
                INSERT INTO medication_groups (
                    uuid, name, colorKey, notificationsEnabled, scheduleType, scheduleInterval,
                    scheduleSinceEpochDay, createdAtEpochMillis, updatedAtEpochMillis, includePastScheduledSlots
                ) VALUES ('plan', 'Plan', 'ROSE', 1, 'DAILY', 2, 20000, 1, 2, 1)
                """.trimIndent(),
            )
        }

        // Room checks every table against the entities when it opens.
        val room = Room.databaseBuilder(context, HrtTrackerDatabase::class.java, file.name)
            .addMigrations(MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        try {
            val plan = room.medicationGroupDao().getGroups().single()
            assertEquals(Triple("plan", 2, emptyList<Any>()), Triple(plan.group.uuid, plan.group.scheduleInterval, plan.revisions))
        } finally {
            room.close()
        }
    }

    private fun SQLiteDatabase.createVersion18() {
        val schema = File("schemas/${HrtTrackerDatabase::class.java.name}/18.json")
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
        version = 18
    }
}
