package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.shared.IOException
import com.mkx.hrttracker.shared.readTestFixtureText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The snapshot's JSON against files written by the Moshi codec that 1.5.1 and earlier shipped
 * with. They are frozen: files in people's hands look like this, so a change that fails here is
 * what gets fixed, never the fixture.
 */
class SnapshotJsonFixturesTest {
    private val full = fixture("snapshot-full.json")

    @Test
    fun writesEveryByteAsBefore() {
        assertEquals(full, BackupSnapshotJsonCodec.encode(fullSnapshot()))
        assertEquals(fixture("snapshot-minimal.json"), BackupSnapshotJsonCodec.encode(minimalSnapshot()))
    }

    // New in v10, so not in the fixtures: a plan's earlier revisions, written only where there are any.
    @Test
    fun aChangedPlansEarlierRevisionsAreWrittenAndRead() {
        val changed = fullSnapshot().let { snapshot ->
            snapshot.copy(
                medicationGroups = snapshot.medicationGroups.map { plan ->
                    plan.copy(earlierRevisions = listOf(BackupPlanRevisionSnapshot("2026-05-01T12:00", plan.schedule, plan.medications, dayEndsAtFourAm = true)))
                },
            )
        }
        val json = BackupSnapshotJsonCodec.encode(changed)
        assertTrue(""""earlierRevisions":[{"untilLocalIso":"2026-05-01T12:00","schedule":{""" in json)
        assertTrue(""","dayEndsAtFourAm":true}]""" in json)
        assertEquals(changed, BackupSnapshotJsonCodec.decode(json))
        // A revision from before it had its own says nothing of it.
        val older = BackupSnapshotJsonCodec.decode(json.replace(""","dayEndsAtFourAm":true}]""", "}]"))
        assertTrue(older!!.medicationGroups.all { plan -> plan.earlierRevisions.single().dayEndsAtFourAm == null })
    }

    @Test
    fun readsWhatWasWritten() {
        assertEquals(fullSnapshot(), BackupSnapshotJsonCodec.decode(full))
        assertEquals(minimalSnapshot(), BackupSnapshotJsonCodec.decode(fixture("snapshot-minimal.json")))
    }

    // v2 is the oldest version a restore takes, v7 what 1.4.2 wrote.
    @Test
    fun readsOlderVersionsAsBefore() {
        listOf("v2", "v7").forEach { version ->
            assertEquals(fixture("snapshot-$version-read.json"), reread(fixture("snapshot-$version.json")), version)
        }
    }

    /**
     * Each case replaces `from` in the full snapshot with `to`. `reads` is what stands there once
     * read and written again; null where the file is refused.
     */
    @Test
    fun readsAndRefusesUnusualJsonAsBefore() {
        val changed = cases().filter { case ->
            val from = case.getValue("from")!!
            val reads = if (case["name"] == "missing snapshotVersion") {
                // No app wrote such a file. It is taken as one of the current version, then v9.
                """"snapshotVersion":$CURRENT_BACKUP_SNAPSHOT_VERSION,"""
            } else {
                case["reads"]
            }
            val before = reads?.let { full.replace(from, it) }
            val now = try {
                reread(full.replace(from, case.getValue("to")!!))
            } catch (_: IOException) {
                null
            }
            now != before
        }
        assertEquals(REFUSED_LATER_BEFORE + NOT_JSON, changed.map { it["name"] })
    }

    @Test
    fun leavesOutANullCardName() {
        val json = full.replace("""["TIMELINE","E2_HERO"]""", """["TIMELINE",null]""")

        assertEquals(listOf("TIMELINE"), BackupSnapshotJsonCodec.decode(json)?.settings?.homeCardOrder)
    }

    @Test
    fun refusesATruncatedFile() {
        // Never as an IllegalArgumentException, which says the file is of another kind.
        for (length in full.indices) {
            assertFailsWith<IOException> { BackupSnapshotJsonCodec.decode(full.take(length)) }
        }
    }

    @Test
    fun refusesAnythingAfterTheSnapshot() {
        assertEquals(fullSnapshot(), BackupSnapshotJsonCodec.decode("$full \n"))
        listOf("x", "{}", ",", "\u0000").forEach { rest ->
            assertFailsWith<IOException> { BackupSnapshotJsonCodec.decode(full + rest) }
            assertFailsWith<IOException> { BackupSnapshotJsonCodec.peekSnapshotVersion(full + rest) }
        }
    }

    @Test
    fun aDocumentThatIsNoSnapshot() {
        listOf("null", " null ").forEach { json ->
            assertNull(BackupSnapshotJsonCodec.decode(json))
            assertNull(BackupSnapshotJsonCodec.peekSnapshotVersion(json))
            assertNull(BackupSnapshotJsonCodec.peekDetails(json))
        }
        listOf("", " ", "nul", "[]", "3", "\"x\"", "true").forEach { json ->
            assertFailsWith<IOException> { BackupSnapshotJsonCodec.decode(json) }
            assertFailsWith<IOException> { BackupSnapshotJsonCodec.peekSnapshotVersion(json) }
            assertFailsWith<IOException> { BackupSnapshotJsonCodec.peekDetails(json) }
        }
        assertFailsWith<IOException> { BackupSnapshotJsonCodec.decode("{}") }
        assertEquals(BackupDetails(), BackupSnapshotJsonCodec.peekDetails("{}"))
    }

    @Test
    fun writesHalfASurrogatePairAsAQuestionMark() {
        val broken = minimalSnapshot().copy(
            deviceName = "\ud800a\udc00\ud83c\udff3\udff3\ud83c",
            settings = minimalSnapshot().settings.copy(calibrationDefaultUnits = mapOf("\ud800" to "\udc00")),
        )
        val json = BackupSnapshotJsonCodec.encode(broken)

        assertEquals("?a?\ud83c\udff3??", BackupSnapshotJsonCodec.decode(json)?.deviceName)
        assertEquals(mapOf("?" to "?"), BackupSnapshotJsonCodec.decode(json)?.settings?.calibrationDefaultUnits)
        assertFalse(json.contains('\ud800'))
    }

    @Test
    fun refusesToWriteANumberJsonHasNoFormFor() {
        val profile = minimalSnapshot().userProfile
        listOf(Double.NaN, Double.POSITIVE_INFINITY).forEach { value ->
            assertFailsWith<IllegalArgumentException> {
                BackupSnapshotJsonCodec.encode(minimalSnapshot().copy(userProfile = profile.copy(weightKg = value)))
            }
        }
    }

    private fun reread(json: String): String? =
        BackupSnapshotJsonCodec.decode(json)?.let(BackupSnapshotJsonCodec::encode)

    private fun cases() = Json.parseToJsonElement(fixture("snapshot-decode-cases.json")).jsonArray.map { case ->
        case.jsonObject.mapValues { it.value.jsonPrimitive.contentOrNull }
    }

    private fun fixture(name: String): String = readTestFixtureText("backup/$name")

    private companion object {
        // Moshi let a null into these, and the restore failed on it with the same message; a card
        // name's null it skipped ([leavesOutANullCardName]).
        private val REFUSED_LATER_BEFORE = listOf(
            "null map value",
            "null in a list of Strings",
            "null in a list of Ints",
            "null in a list of objects",
        )

        // No version of the app wrote any of these. The first three were read and are refused now.
        // The rest are read now: in the app only a file that Moshi's isFeatherlineSnapshot has
        // read, or one whose tag has passed, gets this far.
        private val NOT_JSON = listOf(
            "escaped apostrophe",
            "escaped line feed",
            "upper-case null",
            "missing comma",
            "bare word in an unknown member",
            "bare word inside an unknown object",
            "broken structure inside an unknown object",
            "bad number in an unknown member",
        )
    }
}
