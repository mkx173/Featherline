package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.data.backup.NewerBackupVersionException
import java.io.IOException
import org.junit.Assert.assertEquals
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
}
