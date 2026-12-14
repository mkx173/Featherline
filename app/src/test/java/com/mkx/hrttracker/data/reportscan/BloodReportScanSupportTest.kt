package com.mkx.hrttracker.data.reportscan

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.util.Optional
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BloodReportScanSupportTest {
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
}
