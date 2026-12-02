package com.mkx.hrttracker.data.backup

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** Runs the shared cases in scheduled-backup-cases.json, which the iOS app runs too. */
class ScheduledBackupRulesTest {
    @Suppress("UNCHECKED_CAST")
    private val cases: Map<String, Any?> = run {
        val json = requireNotNull(javaClass.getResource("/backup/scheduled-backup-cases.json")).readText()
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        requireNotNull(Moshi.Builder().build().adapter<Map<String, Any?>>(type).fromJson(json))
    }

    @Suppress("UNCHECKED_CAST")
    private fun list(key: String) = cases.getValue(key) as List<Map<String, Any?>>

    @Test
    fun every_file_name_case_gives_its_name_and_parses_back() {
        assertEquals(12, list("fileName").size)
        for (case in list("fileName")) {
            val model = case["model"] as String?
            val deviceId = case["deviceId"] as String
            val createdAt = Instant.parse(case["createdAt"] as String)
            val name = scheduledBackupFileName(model, deviceId, createdAt)

            assertEquals("model $model", case["name"], name)
            assertEquals(
                ScheduledBackupName(fileNameModel(model), deviceId, Instant.ofEpochSecond(createdAt.epochSecond)),
                parseScheduledBackupName(name),
            )
        }
    }

    @Test
    fun every_parse_case_gives_its_fields_or_null() {
        assertEquals(11, list("parse").size)
        for (case in list("parse")) {
            @Suppress("UNCHECKED_CAST")
            val expected = (case["parsed"] as Map<String, Any?>?)?.let {
                ScheduledBackupName(it["model"] as String, it["deviceId"] as String, Instant.parse(it["createdAt"] as String))
            }
            assertEquals(case["name"] as String, expected, parseScheduledBackupName(case["name"] as String))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun a_device_id_that_is_not_8_hex_characters_is_refused() {
        scheduledBackupFileName("SM-S948Q", "A3F9C2D1", Instant.EPOCH)
    }
}
