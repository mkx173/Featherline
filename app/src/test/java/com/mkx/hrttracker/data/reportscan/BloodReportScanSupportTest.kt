package com.mkx.hrttracker.data.reportscan

import io.mockk.coEvery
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
}
