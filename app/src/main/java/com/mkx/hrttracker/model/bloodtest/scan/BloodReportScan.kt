package com.mkx.hrttracker.model.bloodtest.scan

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import java.time.LocalDateTime

// Reading a photographed blood test report: the rules, free of any platform. The platform reads
// the text (OCR) and asks an on-device model to fill in [ScannedReport]; everything it returns is
// checked here before it reaches the form, because the model fills in tests that are not printed.

/** One OCR line and its box, in image pixels. */
data class OcrLine(val text: String, val left: Int, val top: Int, val bottom: Int)

/** What the model read: [collectedAt] and each result as printed, with the report's text. */
data class ScannedReport(
    val ocrText: String,
    val collectedAt: String,
    val results: List<ScannedResult>,
)

/** [analyte] is a [BloodAnalyteKey.storageValue]; [printedResult] is the result cell as printed. */
data class ScannedResult(val analyte: String, val printedResult: String, val unit: String)

enum class ScanSkipReason { OUT_OF_RANGE, NOT_ON_REPORT, UNIT_NOT_ACCEPTED, LISTED_TWICE }

data class BloodReportScanOutcome(
    val collectedAt: LocalDateTime?,
    val results: List<BloodTestResultInput.Builtin>,
    val skipped: List<ScanSkipReason>,
)

object BloodReportScan {
    fun prompt(ocrText: String): String = """
        Extract the hormone results from this blood test report. It was read by OCR: each line is
        one row of the report, with cells separated by " | ".

        Report text:
        """.trimIndent() + "\n" + ocrText.take(MAX_OCR_CHARS)

    /**
     * OCR returns a table column by column (names, then results, then units), which lets the
     * model pair a name with the wrong number. Put lines back into rows by their vertical center,
     * left to right, cells joined by " | ".
     */
    // Assumes a roughly level photo: a tilted table merges or splits rows.
    fun joinRows(lines: List<OcrLine>): String {
        val rows = mutableListOf<MutableList<OcrLine>>()
        for (line in lines.sortedBy { it.center }) {
            val row = rows.lastOrNull()
            if (row != null && kotlin.math.abs(line.center - row.map { it.center }.average()) <
                row.map { it.bottom - it.top }.average() / 2
            ) {
                row += line
            } else {
                rows += mutableListOf(line)
            }
        }
        return rows.joinToString("\n") { row -> row.sortedBy { it.left }.joinToString(" | ") { it.text } }
    }

    /**
     * Keeps what the app can trust: an exact result whose number is printed in the report's
     * text, in a unit the catalog accepts for the analyte, once per analyte. The model judges
     * none of this.
     */
    fun read(report: ScannedReport): BloodReportScanOutcome {
        // OCR splits decimals ("16. 89"): compare without whitespace.
        val pageNumbers = NUMBER.findAll(report.ocrText.filterNot(Char::isWhitespace))
            .mapNotNull { it.value.toDoubleOrNull() }.toSet()
        val results = mutableListOf<BloodTestResultInput.Builtin>()
        val skipped = mutableListOf<ScanSkipReason>()
        for (scanned in report.results) {
            val printed = scanned.printedResult.filterNot(Char::isWhitespace)
            val value = NUMBER.find(printed)?.value?.toDoubleOrNull()
            val analyte = BloodAnalyteKey.fromStorageValue(scanned.analyte)
            val unit = unitFrom(scanned.unit)
            val reason = when {
                printed.any { it in "<>≤≥" } -> ScanSkipReason.OUT_OF_RANGE
                value == null || value <= 0 || value !in pageNumbers || analyte == null ->
                    ScanSkipReason.NOT_ON_REPORT
                unit == null || unit !in BloodTestCatalog.definitionFor(analyte).allowedUnits ->
                    ScanSkipReason.UNIT_NOT_ACCEPTED
                results.any { it.analyteKey == analyte } -> ScanSkipReason.LISTED_TWICE
                else -> null
            }
            if (reason != null) {
                skipped += reason
            } else {
                results += BloodTestResultInput.Builtin(analyteKey = analyte!!, unit = unit!!, value = value!!)
            }
        }
        return BloodReportScanOutcome(dateTimeFrom(report.collectedAt), results, skipped)
    }

    /**
     * Several images of one report as one outcome: the first collected time read, the first
     * result for each analyte (a later one is [ScanSkipReason.LISTED_TWICE]), every skip.
     */
    fun merge(outcomes: List<BloodReportScanOutcome>): BloodReportScanOutcome {
        val results = mutableListOf<BloodTestResultInput.Builtin>()
        val skipped = mutableListOf<ScanSkipReason>()
        for (outcome in outcomes) {
            skipped += outcome.skipped
            for (result in outcome.results) {
                if (results.any { it.analyteKey == result.analyteKey }) {
                    skipped += ScanSkipReason.LISTED_TWICE
                } else {
                    results += result
                }
            }
        }
        return BloodReportScanOutcome(outcomes.firstNotNullOfOrNull { it.collectedAt }, results, skipped)
    }

    /** "pmol/L" and "PMOL_L" both name PMOL_L: compare letters only. */
    private fun unitFrom(text: String): BloodUnitKey? {
        val key = text.lowercase().filter(Char::isLetter)
        return BloodUnitKey.entries.firstOrNull { it.storageValue.filter(Char::isLetter) == key }
    }

    /** "2026-08-18 07:23:19", "2026/8/18 07:23" or "2026-08-18T07:23"; a date alone has no time to give. */
    private fun dateTimeFrom(text: String): LocalDateTime? {
        val (y, mo, d, h, mi) = DATE_TIME.find(text)?.destructured ?: return null
        return runCatching { LocalDateTime.of(y.toInt(), mo.toInt(), d.toInt(), h.toInt(), mi.toInt()) }.getOrNull()
    }

    private val OcrLine.center get() = (top + bottom) / 2.0
    private val NUMBER = Regex("""\d+(?:\.\d+)?""")
    private val DATE_TIME = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})[T ]+(\d{1,2}):(\d{2})""")

    // A crude cut to stay inside Gemini Nano's ~4k-token window; a report runs well under it.
    private const val MAX_OCR_CHARS = 3000
}
