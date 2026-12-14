package com.mkx.hrttracker.data.reportscan

import java.util.Optional
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether this phone can scan a report, and whether its models are on it, asked until the
 * phone says it can, then not again in this process. The calibration list asks, so the editor
 * it opens already knows: its scan button does not pop in, nor the scan sheet's model row.
 */
@Singleton
class BloodReportScanSupport @Inject constructor(scanner: Optional<BloodReportScanner>) {
    val scanner: BloodReportScanner? = scanner.orElse(null)
    private val asked = AtomicBoolean(false)
    private val _isSupported = MutableStateFlow(false)
    val isSupported: StateFlow<Boolean> = _isSupported.asStateFlow()
    private val _isModelReady = MutableStateFlow(false)
    val isModelReady: StateFlow<Boolean> = _isModelReady.asStateFlow()

    suspend fun check() {
        val scanner = scanner ?: return
        if (!asked.compareAndSet(false, true)) return
        try {
            _isSupported.value = scanner.isSupported()
            // Only a yes is kept: AICore says no until it has fetched its configuration.
            if (_isSupported.value) _isModelReady.value = scanner.isModelReady() else asked.set(false)
        } catch (e: CancellationException) {
            asked.set(false)
            throw e
        } catch (e: Exception) {
            // Play services did not answer: what is known stays, and the next screen to check asks again.
            asked.set(false)
        }
    }

    /**
     * Whether the models are on the phone now, asked again: Play services can remove one, and the
     * answer from the start can be wrong either way. What is known stays when it does not answer in time.
     */
    suspend fun readModelReady(): Boolean {
        val scanner = scanner ?: return false
        try {
            withTimeoutOrNull(MODEL_READY_TIMEOUT_MILLIS) { scanner.isModelReady() }?.let { _isModelReady.value = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Play services did not answer.
        }
        return _isModelReady.value
    }

    fun markModelReady() {
        _isModelReady.value = true
    }

    private companion object {
        // The answer takes about 75 ms on a Pixel 11 Pro; past this the sheet opens on what is known.
        const val MODEL_READY_TIMEOUT_MILLIS = 1_000L
    }
}
