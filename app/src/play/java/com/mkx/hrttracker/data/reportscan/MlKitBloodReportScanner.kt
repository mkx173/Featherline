package com.mkx.hrttracker.data.reportscan

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.util.Log
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generateTypedContentRequest
import com.google.mlkit.genai.schema.annotations.Generable
import com.google.mlkit.genai.schema.annotations.Guide
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.model.bloodtest.scan.BloodReportScan
import com.mkx.hrttracker.model.bloodtest.scan.OcrLine
import com.mkx.hrttracker.model.bloodtest.scan.ScannedReport
import com.mkx.hrttracker.model.bloodtest.scan.ScannedResult
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.DateTimeException
import java.time.LocalDateTime
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * ML Kit's Chinese text recognition (it reads Latin too), then Gemini Nano with structured
 * output. Both models come through Google Play services and download on first use, with ML Kit's
 * document scanner, which takes the report's photo.
 */
// Structured output, and the check for it, are marked experimental in genai-prompt 1.0.0.
@OptIn(ExperimentalGenAiApi::class)
class MlKitBloodReportScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : BloodReportScanner {
    override suspend fun isSupported(): Boolean {
        val model = Generation.getClient()
        return try {
            when (model.checkStatus()) {
                FeatureStatus.AVAILABLE -> model.isStructuredOutputFeatureAvailable()
                // Whether structured output comes with it is known once it is downloaded.
                FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> true
                else -> false
            }
            // A Play services error is thrown on: BloodReportScanSupport then asks again.
        } finally {
            model.close()
        }
    }

    override suspend fun isModelReady(): Boolean = withClients { model, recognizer ->
        if (model.checkStatus() != FeatureStatus.AVAILABLE) return@withClients false
        if (!model.isStructuredOutputFeatureAvailable()) throw BloodReportScanUnsupportedException()
        ModuleInstall.getClient(context).areModulesAvailable(recognizer, documentScanner).await().areModulesAvailable()
    }

    override suspend fun downloadModel(onProgress: (Float) -> Unit) = withClients { model, recognizer ->
        // Gemini Nano is the large one: its bytes fill most of the ring, the OCR model the rest.
        // ponytail: fixed shares, not bytes; Play services reports the OCR model's size only once it starts.
        val nanoShare = if (model.checkStatus() == FeatureStatus.AVAILABLE) 0f else NANO_SHARE
        if (nanoShare > 0f) {
            var total = 0L
            var failure: Throwable? = null
            model.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> total = status.bytesToDownload
                    is DownloadStatus.DownloadProgress -> if (total > 0) {
                        onProgress(nanoShare * (status.totalBytesDownloaded.toFloat() / total).coerceIn(0f, 1f))
                    }
                    is DownloadStatus.DownloadFailed -> failure = status.e
                    else -> Unit
                }
            }
            if (failure != null || model.checkStatus() != FeatureStatus.AVAILABLE) {
                throw BloodReportScanDownloadException(failure)
            }
        }
        if (!model.isStructuredOutputFeatureAvailable()) throw BloodReportScanUnsupportedException()
        installOcrModel(recognizer) { fraction -> onProgress(nanoShare + (1f - nanoShare) * fraction) }
        onProgress(1f)
    }

    override suspend fun pageScanIntent(activity: Activity): IntentSender =
        documentScanner.getStartScanIntent(activity).await()

    override fun scannedPages(result: Intent?): List<Uri> =
        GmsDocumentScanningResult.fromActivityResultIntent(result)?.pages.orEmpty().map { it.imageUri }

    override suspend fun scan(image: Uri, onStage: (BloodReportScanStage) -> Unit): ScannedReport =
        withClients { model, recognizer ->
            onStage(BloodReportScanStage.READING)
            // fromFilePath decodes the photo where it is called.
            val page = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, image) }
            val text = recognizer.process(page).await()
            val ocrText = BloodReportScan.joinRows(
                text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    line.boundingBox?.let { OcrLine(line.text, it.left, it.top, it.bottom) }
                },
            )
            if (ocrText.isBlank()) return@withClients ScannedReport(null, emptyList())
            onStage(BloodReportScanStage.EXTRACTING)
            val extracted = extract(model, ocrText)
            // Debug builds only: which analytes the model found, to see why one was missed. Never
            // the report's text or values: a diagnostics export carries the log.
            if (BuildConfig.DEBUG) Log.d(TAG, "Model found: ${extracted.results.map { it.analyte }}")
            extracted.toScannedReport()
        }

    // The camera, or an image chosen in it. The base mode crops and rotates; the filters and the
    // stain eraser would only change what the OCR reads.
    private val documentScanner: GmsDocumentScanner by lazy {
        GmsDocumentScanning.getClient(
            GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
                .build(),
        )
    }

    private suspend fun <T> withClients(block: suspend (GenerativeModel, TextRecognizer) -> T): T {
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        val model = Generation.getClient()
        try {
            return block(model, recognizer)
        } finally {
            model.close()
            recognizer.close()
        }
    }

    /** Asks Play services for the OCR model and the document scanner, and waits until they are installed, or not. */
    private suspend fun installOcrModel(recognizer: TextRecognizer, onProgress: (Float) -> Unit) {
        val client = ModuleInstall.getClient(context)
        val finished = CompletableDeferred<Int>()
        val listener = InstallStatusListener { update ->
            update.progressInfo?.let { info ->
                if (info.totalBytesToDownload > 0) {
                    onProgress((info.bytesDownloaded.toFloat() / info.totalBytesToDownload).coerceIn(0f, 1f))
                }
            }
            when (update.installState) {
                InstallState.STATE_COMPLETED, InstallState.STATE_FAILED, InstallState.STATE_CANCELED ->
                    finished.complete(update.installState)
            }
        }
        val state = try {
            val request = ModuleInstallRequest.newBuilder().addApi(recognizer).addApi(documentScanner).setListener(listener).build()
            if (client.installModules(request).await().areModulesAlreadyInstalled()) {
                InstallState.STATE_COMPLETED
            } else {
                finished.await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw BloodReportScanDownloadException(e)
        } finally {
            client.unregisterListener(listener)
        }
        if (state != InstallState.STATE_COMPLETED) throw BloodReportScanDownloadException(null)
    }

    private suspend fun extract(model: GenerativeModel, ocrText: String): ExtractedReport {
        val request = generateContentRequest(TextPart(BloodReportScan.prompt(ocrText))) {
            temperature = 0f
            maxOutputTokens = 512
        }
        return checkNotNull(
            model.generateContent(generateTypedContentRequest(request, ExtractedReport::class))
                .candidates.firstOrNull()?.response,
        ) { "The model returned no report" }
    }

    private fun ExtractedReport.toScannedReport() = ScannedReport(
        collectedAt = collectedAt?.let { at ->
            try {
                LocalDateTime.of(at.year, at.month, at.day, at.hour, at.minute)
            } catch (e: DateTimeException) {
                null // a day the month does not have
            }
        },
        // The two parts back into one unit; "none" in either leaves it empty, which the form does not take.
        results = results.map { ScannedResult(it.analyte, it.value, if ("none" in setOf(it.unitAmount, it.unitVolume)) "" else "${it.unitAmount}/${it.unitVolume}") },
    )
}

// The schema the model fills in. The analyte enum is BloodAnalyteKey's storage values. The unit comes in
// two parts, each from a short list, so the model can copy whatever the report prints: given only the
// units the form takes, Gemini Nano names the nearest one for any other (ng/L came back as ng/mL).
// BloodReportScan.read then refuses a unit the form does not take. mIU stands before µIU: the other way
// round, OCR's "mlU" was read as µIU.

@Generable("Hormone results from one blood test report")
data class ExtractedReport(
    @Guide(description = "When the blood sample was taken (采样). Null if the report does not print both its date and time.")
    val collectedAt: ExtractedTime?,
    @Guide(description = "Only the tests printed on the report; leave out every other hormone", maxItems = 6)
    val results: List<ExtractedResult>,
)

@Generable("A date and a time of day, in 24-hour time")
data class ExtractedTime(
    @Guide(description = "The year", minimum = 2000.0, maximum = 2100.0)
    val year: Int,
    @Guide(description = "The month, 1 to 12", minimum = 1.0, maximum = 12.0)
    val month: Int,
    @Guide(description = "The day of the month", minimum = 1.0, maximum = 31.0)
    val day: Int,
    @Guide(description = "The hour, 0 to 23: 2 PM or 下午 2 is 14", minimum = 0.0, maximum = 23.0)
    val hour: Int,
    @Guide(description = "The minute", minimum = 0.0, maximum = 59.0)
    val minute: Int,
)

@Generable("One hormone test result printed on the report")
data class ExtractedResult(
    @Guide(
        description = "Which hormone, whatever the report calls it: " +
            "e2 is estradiol (E2, 雌二醇); t is testosterone (T, TESTO, 睾酮); " +
            "prog is progesterone (PRG, PROG, P, P4, 孕酮); prl is prolactin (PRL, 泌乳素, 催乳素); " +
            "fsh is follicle-stimulating hormone (FSH, 卵泡生成素, 促卵泡生成素); " +
            "lh is luteinizing hormone (LH, 黄体生成素, 促黄体生成素)",
        enumValues = ["e2", "t", "prog", "prl", "fsh", "lh"],
    )
    val analyte: String,
    @Guide(
        description = "The result as a number, such as 16.89. A comma can be the decimal mark: 16,89 is 16.89. " +
            "Null if the result cell starts with < or >, such as <0.2 or >100, or has no number. Never the reference range.",
        minimum = 0.0,
    )
    val value: Double?,
    @Guide(
        description = "The part of the printed unit before the slash; none if the row prints no unit",
        enumValues = ["pg", "ng", "pmol", "nmol", "mIU", "IU", "µg", "µIU", "mU", "U", "none"],
    )
    val unitAmount: String,
    @Guide(
        description = "The part of the printed unit after the slash; none if the row prints no unit",
        enumValues = ["mL", "dL", "L", "none"],
    )
    val unitVolume: String,
)

private const val TAG = "BloodReportScan"
private const val NANO_SHARE = 0.9f

internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    // Direct executor (as kotlinx-coroutines-play-services uses): continuation handles dispatching.
    addOnCompleteListener(Executor { it.run() }) { task ->
        when {
            task.isCanceled -> continuation.resumeWithException(IllegalStateException("Play services task was canceled"))
            task.isSuccessful -> continuation.resume(task.result)
            else -> continuation.resumeWithException(
                task.exception ?: IllegalStateException("Play services task failed without an exception"),
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayBloodReportScannerModule {
    @Binds
    abstract fun bloodReportScanner(scanner: MlKitBloodReportScanner): BloodReportScanner
}
