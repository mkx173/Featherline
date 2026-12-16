package com.mkx.hrttracker.data.reportscan

import android.net.Uri
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Optional
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BloodReportScanSupportTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fileUri(file: File): Uri = mockk {
        every { scheme } returns "file"
        every { path } returns file.absolutePath
    }
    @Test
    fun a_check_play_services_fails_is_asked_again() = runTest {
        val scanner = mockk<BloodReportScanner>()
        coEvery { scanner.isSupported() } returns true
        coEvery { scanner.isModelReady() } throws IllegalStateException("Play services") andThen true
        val support = BloodReportScanSupport(Optional.of(scanner))

        support.check()
        assertTrue(support.isSupported.value)
        assertFalse(support.isModelReady.value)

        support.check()
        assertTrue(support.isModelReady.value)
    }

    @Test
    fun only_a_yes_is_kept() = runTest {
        val scanner = mockk<BloodReportScanner>()
        coEvery { scanner.isSupported() } throws IllegalStateException("Play services") andThen false andThen true
        coEvery { scanner.isModelReady() } returns true
        val support = BloodReportScanSupport(Optional.of(scanner))

        support.check() // Play services fails
        support.check() // AICore has not fetched its configuration
        assertFalse(support.isSupported.value)

        support.check()
        assertTrue(support.isSupported.value)
        support.check()
        coVerify(exactly = 3) { scanner.isSupported() }
    }

    @Test
    fun the_models_are_asked_for_again_and_a_failure_keeps_what_is_known() = runTest {
        val scanner = mockk<BloodReportScanner>()
        coEvery { scanner.isSupported() } returns true
        coEvery { scanner.isModelReady() } returnsMany listOf(true, false) andThenThrows IllegalStateException("Play services")
        val support = BloodReportScanSupport(Optional.of(scanner))
        support.check()
        assertTrue(support.isModelReady.value)

        assertFalse(support.readModelReady()) // a model was removed since the start
        assertFalse(support.readModelReady()) // no answer: still what was known
        support.markModelReady()
        assertTrue(support.readModelReady())
    }

    @Test
    fun marks_unsupported_when_model_ready_reports_missing_structured_output() = runTest {
        val scanner = mockk<BloodReportScanner>()
        coEvery { scanner.isSupported() } returns true
        coEvery { scanner.isModelReady() } returns false andThenThrows BloodReportScanUnsupportedException()
        val support = BloodReportScanSupport(Optional.of(scanner))

        support.check()
        assertTrue(support.isSupported.value)
        assertFalse(support.isModelReady.value)

        // After download completes on a device without structured output, reopening marks it unsupported.
        assertFalse(support.readModelReady())
        assertFalse(support.isSupported.value)
        assertFalse(support.isModelReady.value)

        // Subsequent checks in the same process keep it unsupported.
        support.check()
        assertFalse(support.isSupported.value)
        coVerify(exactly = 1) { scanner.isSupported() }
    }

    @Test
    fun discardAbandonedPages_deletesOnlyPagesNotOwnedByActiveScans() = runTest {
        val cacheDir = tempFolder.newFolder("cache")
        val scannerCacheDir = File(cacheDir, "mlkit_docscan_ui_client").apply { mkdirs() }
        val abandonedTracked = File(scannerCacheDir, "abandoned-page.jpg").apply { writeText("old-scan") }
        val activeTracked = File(scannerCacheDir, "active-page.jpg").apply { writeText("live-scan") }
        val staleUntracked = File(scannerCacheDir, "stale-camera.jpg").apply {
            writeText("stale-camera")
            setLastModified(1_000L)
        }
        val freshUntracked = File(scannerCacheDir, "fresh-camera.jpg").apply {
            writeText("fresh-camera")
            setLastModified(999_000L)
        }
        val unrelated = File(cacheDir, "other.tmp").apply { writeText("keep") }

        // Previous process recorded a page before dying mid-scan.
        val previousProcess = BloodReportScanSupport(Optional.empty(), cacheDir)
        previousProcess.trackPages(listOf(fileUri(abandonedTracked)))

        // New process starts an active scan and runs recovery cleanup.
        val currentProcess = BloodReportScanSupport(Optional.empty(), cacheDir)
        currentProcess.trackPages(listOf(fileUri(activeTracked)))
        currentProcess.discardAbandonedPages(nowMillis = 1_000_000L)

        assertFalse("abandoned tracked page should be deleted", abandonedTracked.exists())
        assertFalse("stale untracked scanner image should be deleted", staleUntracked.exists())
        assertTrue("active scan's page must stay", activeTracked.exists())
        assertTrue("fresh camera image waiting for ActivityResult must stay", freshUntracked.exists())
        assertTrue("unrelated cache file must stay", unrelated.exists())

        currentProcess.deletePages(listOf(fileUri(activeTracked)))
        assertFalse("completed scan's page should be deleted", activeTracked.exists())
    }
}
