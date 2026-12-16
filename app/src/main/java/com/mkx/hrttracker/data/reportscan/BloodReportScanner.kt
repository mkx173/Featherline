package com.mkx.hrttracker.data.reportscan

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import com.mkx.hrttracker.model.bloodtest.scan.ScannedReport

/**
 * Reads a photographed blood test report on the device: OCR, then an on-device model. Only the
 * play flavor binds one (ML Kit and Gemini Nano come through Google Play services); elsewhere
 * the binding is absent and the editor shows no scan button. An iOS port would put Vision's text
 * recognition, VisionKit's document camera and Apple's on-device model behind the same calls.
 */
interface BloodReportScanner {
    /** Whether this phone can scan: the models are downloaded, or can be. */
    suspend fun isSupported(): Boolean

    /** Whether the models are on the phone, so a scan downloads nothing. */
    suspend fun isModelReady(): Boolean

    /**
     * Downloads the models the phone lacks, reporting progress from 0 to 1. Throws
     * [BloodReportScanDownloadException] when a download does not finish.
     */
    suspend fun downloadModel(onProgress: (Float) -> Unit)

    /**
     * The system's document scanner screen, to launch for a result: it finds the page as the
     * camera moves, takes it, flattens it, and lets it be cropped. Its pages come out of
     * [scannedPages]. The models must be ready: the scanner downloads with them.
     */
    suspend fun pageScanIntent(activity: Activity): IntentSender

    /** The pages a finished [pageScanIntent] returned, as JPEG files in the app's cache. */
    fun scannedPages(result: Intent?): List<Uri>

    /** Reads [image] and asks the model, reporting each [BloodReportScanStage]. The models must be ready. */
    suspend fun scan(image: Uri, onStage: (BloodReportScanStage) -> Unit): ScannedReport
}

enum class BloodReportScanStage { READING, EXTRACTING }

/** A model download that did not finish. */
open class BloodReportScanDownloadException(cause: Throwable?) : Exception(cause)

/** The model is on the phone, but structured output is unavailable on this device. */
class BloodReportScanUnsupportedException : BloodReportScanDownloadException(null)
