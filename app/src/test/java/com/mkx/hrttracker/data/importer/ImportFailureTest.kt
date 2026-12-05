package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.data.backup.NewerBackupVersionException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportFailureTest {
    @Test
    fun aNewerFileSaysSo_anythingElseIsGeneric() {
        assertEquals(ImportFailure.NEWER_VERSION, importFailureOf(NewerBackupVersionException("newer")))
        // Anything else, such as a snapshot restore refuses, a site file or a failed read, is generic.
        assertEquals(ImportFailure.FAILED, importFailureOf(ExternalImportFatalException("Unknown external import JSON shape.")))
        assertEquals(ImportFailure.FAILED, importFailureOf(IllegalArgumentException("Duplicate medicine")))
        assertEquals(ImportFailure.FAILED, importFailureOf(IOException("read")))
    }

    @Test
    fun aFeatherlineSnapshotIsOne_anyOtherFileIsNot() {
        val export = importFixture("featherline-export-v8.json")
        assertTrue(isFeatherlineSnapshot(export))
        // A newer one is still ours: validation says it's newer.
        assertTrue(isFeatherlineSnapshot(export.replace("\"snapshotVersion\": 8", "\"snapshotVersion\": 99")))

        listOf(
            """{"events":[]}""",
            """{"version":2,"events":[],"gelProducts":[]}""",
            "[]",
            "42",
            export.replace("\"com.mkx.hrttracker\"", "\"com.example.other\""),
            export.replace("\"snapshotVersion\": 8", "\"snapshotVersion\": \"8\""),
            "\u0000\u0001 encrypted bytes",
        ).forEach { json -> assertFalse(json.take(40), isFeatherlineSnapshot(json)) }
    }

    private fun importFixture(name: String): String =
        requireNotNull(javaClass.getResource("/import/$name")).readText()
}
