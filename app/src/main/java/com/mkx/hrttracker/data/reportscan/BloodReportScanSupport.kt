package com.mkx.hrttracker.data.reportscan

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Optional
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether this phone can scan a report, and whether its models are on it, asked until the
 * phone says it can, then not again in this process. The calibration list asks, so the editor
 * it opens already knows: its scan button does not pop in, nor the scan sheet's model row.
 * Also tracks scanned page photos so pages left behind by a process death are deleted on recovery.
 */
@Singleton
class BloodReportScanSupport internal constructor(
    scanner: Optional<BloodReportScanner>,
    private val cacheDir: File?,
) {
    @Inject
    constructor(
        scanner: Optional<BloodReportScanner>,
        @ApplicationContext context: Context,
    ) : this(scanner, context.cacheDir)

    internal constructor(scanner: Optional<BloodReportScanner>) : this(scanner, cacheDir = null)

    val scanner: BloodReportScanner? = scanner.orElse(null)
    private val asked = AtomicBoolean(false)
    private val _isSupported = MutableStateFlow(false)
    val isSupported: StateFlow<Boolean> = _isSupported.asStateFlow()
    private val _isModelReady = MutableStateFlow(false)
    val isModelReady: StateFlow<Boolean> = _isModelReady.asStateFlow()

    // File paths owned by scans in this process, so recovery cleanup never deletes a live scan's pages.
    private val activeThisProcess = mutableSetOf<String>()
    private val pageCacheLock = Any()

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
        } catch (_: BloodReportScanUnsupportedException) {
            markUnsupported()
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
        } catch (_: BloodReportScanUnsupportedException) {
            markUnsupported()
        } catch (e: Exception) {
            // Play services did not answer.
        }
        return _isModelReady.value
    }

    fun markModelReady() {
        _isModelReady.value = true
    }

    /** The model turned out to lack structured output on this device: hide the scan button. */
    fun markUnsupported() {
        _isSupported.value = false
        _isModelReady.value = false
        asked.set(true)
    }

    /**
     * Records [pages] before reading starts so that if the process dies mid-scan,
     * [discardAbandonedPages] deletes them on the next start.
     */
    suspend fun trackPages(pages: List<Uri>) {
        if (cacheDir == null) return
        val paths = filePathsOf(pages)
        if (paths.isEmpty()) return
        withContext(Dispatchers.IO) {
            synchronized(pageCacheLock) {
                activeThisProcess += paths
                writePendingPagesLocked(readPendingPagesLocked() + paths)
            }
        }
    }

    /** Deletes [pages] from cache and clears them from the pending list. */
    suspend fun deletePages(pages: List<Uri>) {
        val paths = filePathsOf(pages)
        if (paths.isEmpty()) return
        withContext(NonCancellable + Dispatchers.IO) {
            paths.forEach { path -> runCatching { File(path).delete() } }
            synchronized(pageCacheLock) {
                activeThisProcess -= paths.toSet()
                writePendingPagesLocked(readPendingPagesLocked() - paths.toSet())
            }
        }
    }

    /**
     * Deletes report photographs left behind by an earlier process that died mid-scan, and stale
     * files left in ML Kit's document-scanner cache directory if a process died before the scanner
     * returned. Pages owned by an active scan in this process are kept.
     */
    suspend fun discardAbandonedPages(nowMillis: Long = System.currentTimeMillis()) {
        val root = cacheDir ?: return
        withContext(Dispatchers.IO) {
            val toDelete = synchronized(pageCacheLock) {
                val pending = readPendingPagesLocked()
                val abandoned = pending.filterNot { it in activeThisProcess }
                writePendingPagesLocked(pending.filter { it in activeThisProcess })
                abandoned
            }
            toDelete.forEach { path ->
                val file = File(path)
                if (isInsideDir(file, root)) runCatching { file.delete() }
            }

            val scannerDir = File(root, MLKIT_DOCSCAN_CACHE_DIR)
            if (!scannerDir.isDirectory) return@withContext
            val staleBefore = nowMillis - STALE_SCANNER_CACHE_MILLIS
            val activeSnapshot = synchronized(pageCacheLock) { activeThisProcess.toSet() }
            scannerDir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.absolutePath !in activeSnapshot &&
                    file.lastModified() in 1 until staleBefore
                ) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    private fun pendingFile(): File? = cacheDir?.let { File(it, PENDING_PAGES_FILE) }

    private fun readPendingPagesLocked(): Set<String> {
        val file = pendingFile() ?: return emptySet()
        if (!file.isFile) return emptySet()
        return runCatching { file.readLines().filter { it.isNotBlank() }.toSet() }.getOrDefault(emptySet())
    }

    private fun writePendingPagesLocked(paths: Collection<String>) {
        val file = pendingFile() ?: return
        runCatching {
            if (paths.isEmpty()) {
                file.delete()
            } else {
                file.parentFile?.mkdirs()
                file.writeText(paths.distinct().joinToString("\n"))
            }
        }
    }

    private fun filePathsOf(pages: List<Uri>): List<String> =
        pages.mapNotNull { page -> page.path?.takeIf { page.scheme == "file" }?.let { File(it).absolutePath } }

    private fun isInsideDir(file: File, dir: File): Boolean = runCatching {
        val rootPath = dir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
        file.canonicalPath.startsWith(rootPath)
    }.getOrDefault(false)

    private companion object {
        // The answer takes about 75 ms on a Pixel 11 Pro; past this the sheet opens on what is known.
        const val MODEL_READY_TIMEOUT_MILLIS = 1_000L
        const val PENDING_PAGES_FILE = "report-scan-pending-pages.txt"
        const val MLKIT_DOCSCAN_CACHE_DIR = "mlkit_docscan_ui_client"
        // Long enough that a process recreated to deliver a fresh document-scanner result keeps its
        // pages, short enough to sweep files left by a process killed while the camera was open.
        const val STALE_SCANNER_CACHE_MILLIS = 10 * 60 * 1_000L
    }
}
