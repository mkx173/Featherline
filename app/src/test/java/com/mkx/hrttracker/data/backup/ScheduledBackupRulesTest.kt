package com.mkx.hrttracker.data.backup

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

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
        assertEquals(13, list("fileName").size)
        for (case in list("fileName")) {
            val model = case["model"] as String?
            val deviceId = case["deviceId"] as String
            val createdAt = Instant.parse(case["createdAt"] as String)
            val kind = kindOf(case["kind"])
            val name = scheduledBackupFileName(model, deviceId, createdAt, kind)

            assertEquals("model $model", case["name"], name)
            assertEquals(
                ScheduledBackupName(fileNameModel(model), deviceId, Instant.ofEpochSecond(createdAt.epochSecond), kind),
                parseScheduledBackupName(name),
            )
        }
    }

    @Test
    fun every_parse_case_gives_its_fields_or_null() {
        assertEquals(15, list("parse").size)
        for (case in list("parse")) {
            @Suppress("UNCHECKED_CAST")
            val expected = (case["parsed"] as Map<String, Any?>?)?.let {
                ScheduledBackupName(it["model"] as String, it["deviceId"] as String, Instant.parse(it["createdAt"] as String), kindOf(it["kind"]))
            }
            assertEquals(case["name"] as String, expected, parseScheduledBackupName(case["name"] as String))
        }
    }

    @Test
    fun every_retention_case_deletes_its_files() {
        assertEquals(6, list("retention").size)
        for (case in list("retention")) {
            @Suppress("UNCHECKED_CAST")
            val files = (case["files"] as List<String>).map { StoredBackup(id = it, name = it, sizeBytes = 1, modifiedAtEpochMillis = 0) }
            val deleted = scheduledBackupsToDelete(
                files = files,
                deviceId = case["deviceId"] as String,
                newFileId = case["newFile"] as String,
                deleteAllOthers = case["deleteAllOthers"] as Boolean,
            )
            assertEquals(case["about"] as String, (case["deleted"] as List<*>).toSet(), deleted.map { it.name }.toSet())
        }
    }

    @Test
    fun every_catch_up_case_is_due_or_not() {
        assertEquals(6, list("catchUp").size)
        for (case in list("catchUp")) {
            assertEquals(
                case["about"] as String,
                case["due"],
                isCatchUpDue(
                    enabled = case["enabled"] as Boolean,
                    lastSuccessAt = (case["lastSuccessAt"] as String?)?.let(Instant::parse),
                    now = Instant.parse(case["now"] as String),
                ),
            )
        }
    }

    @Test
    fun every_stale_case_is_stale_or_not() {
        assertEquals(7, list("stale").size)
        for (case in list("stale")) {
            assertEquals(
                case["about"] as String,
                case["stale"],
                isScheduledBackupStale(
                    lastSuccessAt = (case["lastSuccessAt"] as String?)?.let(Instant::parse),
                    onSince = (case["onSince"] as String?)?.let(Instant::parse),
                    hasError = case["hasError"] as Boolean,
                    now = Instant.parse(case["now"] as String),
                ),
            )
        }
    }

    @Test
    fun every_label_case_gives_its_labels() {
        assertEquals(2, list("labels").size)
        for (case in list("labels")) {
            @Suppress("UNCHECKED_CAST")
            val names = (case["files"] as List<String>).map { requireNotNull(parseScheduledBackupName(it)) }
            @Suppress("UNCHECKED_CAST")
            val expected = (case["labels"] as List<Map<String, Any?>>).map {
                if (it["thisDevice"] == true) ScheduledBackupLabel.ThisDevice
                else ScheduledBackupLabel.OtherDevice(it["model"] as String, it["idPrefix"] as String?)
            }
            assertEquals(case["about"] as String, expected, names.map { scheduledBackupLabel(it, names, case["deviceId"] as String) })
        }
    }

    private fun kindOf(value: Any?) =
        if (value == "manual") ScheduledBackupKind.MANUAL else ScheduledBackupKind.AUTO

    @Test(expected = IllegalArgumentException::class)
    fun a_device_id_that_is_not_8_hex_characters_is_refused() {
        scheduledBackupFileName("SM-S948Q", "A3F9C2D1", Instant.EPOCH)
    }
}
