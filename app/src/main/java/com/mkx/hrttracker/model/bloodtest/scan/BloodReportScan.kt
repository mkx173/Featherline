package com.mkx.hrttracker.model.bloodtest.scan

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.max

// Reading a photographed blood test report: the rules, free of any platform. The platform reads
// the text (OCR) and asks an on-device model to fill in [ScannedReport]; everything it returns is
// checked here before it reaches the form, because the model fills in tests that are not printed.

/** One OCR line and its box, in image pixels. */
data class OcrLine(val text: String, val left: Int, val top: Int, val bottom: Int)

/** What the model read, with the report's text: when the sample was taken, and each result. */
data class ScannedReport(
    val ocrText: String,
    val collectedAt: LocalDateTime?,
    val results: List<ScannedResult>,
)

/** [analyte] is a [BloodAnalyteKey.storageValue]; [value] is null when the report prints a bound (<0.2) or no number. */
data class ScannedResult(val analyte: String, val value: Double?, val unit: String)

enum class ScanSkipReason { OUT_OF_RANGE, NOT_ON_REPORT, UNIT_NOT_ACCEPTED, LISTED_TWICE, DIFFERS_BETWEEN_PAGES }

/** [unread]: tests the report prints whose value the form cannot take (a bound, a unit it does not take, pages that differ). */
data class BloodReportScanOutcome(
    val collectedAt: LocalDateTime?,
    val results: List<BloodTestResultInput.Builtin>,
    val skipped: List<ScanSkipReason>,
    val unread: Set<BloodAnalyteKey> = emptySet(),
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
     * Keeps a result the form can take: a number the report's text prints, since the model
     * fills in tests that are not printed; not a bound ("<0.2"); in a unit the catalog accepts
     * for the analyte; once per analyte. The user checks the rest in the form.
     */
    fun read(report: ScannedReport): BloodReportScanOutcome {
        // OCR splits decimals ("16. 89"): compare without whitespace.
        val page = report.ocrText.filterNot(Char::isWhitespace)
        val results = mutableListOf<BloodTestResultInput.Builtin>()
        val skipped = mutableListOf<ScanSkipReason>()
        val unread = mutableSetOf<BloodAnalyteKey>()
        for (scanned in report.results) {
            val value = scanned.value
            val analyte = BloodAnalyteKey.fromStorageValue(scanned.analyte)
            val unit = unitFrom(scanned.unit)
            // As a report prints it: 16.89, 206, or 1,98 with a decimal comma.
            val printed = value?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }
                ?.let { listOf(it, it.replace('.', ',')) }
                .orEmpty()
            val reason = when {
                analyte == null -> ScanSkipReason.NOT_ON_REPORT
                // A model that writes 0.2 for "<0.2": the page prints the bound.
                value == null || printed.any { number -> COMPARATORS.any { "$it$number" in page } } ->
                    ScanSkipReason.OUT_OF_RANGE
                value <= 0 || printed.none { it in page } -> ScanSkipReason.NOT_ON_REPORT
                unit == null || unit !in BloodTestCatalog.definitionFor(analyte).allowedUnits ->
                    ScanSkipReason.UNIT_NOT_ACCEPTED
                results.any { it.analyteKey == analyte } -> ScanSkipReason.LISTED_TWICE
                else -> null
            }
            if (reason != null) {
                skipped += reason
                if (analyte != null && (reason == ScanSkipReason.OUT_OF_RANGE || reason == ScanSkipReason.UNIT_NOT_ACCEPTED)) {
                    unread += analyte
                }
            } else {
                results += BloodTestResultInput.Builtin(analyteKey = analyte!!, unit = unit!!, value = value!!)
            }
        }
        return BloodReportScanOutcome(
            report.collectedAt, results, skipped, unread - results.map { it.analyteKey }.toSet(),
        )
    }

    /**
     * Several images of one report as one outcome, or null when they are not one report: their
     * collected times lie more than an hour apart. The earliest time is kept; a later one is
     * when the lab received or reported the sample. An analyte read on several images is kept
     * once when the readings agree, in whatever units, and dropped when they differ.
     */
    fun merge(outcomes: List<BloodReportScanOutcome>): BloodReportScanOutcome? {
        val times = outcomes.mapNotNull { it.collectedAt }
        val collectedAt = times.minOrNull()
        if (collectedAt != null && times.any { it > collectedAt.plus(ONE_DRAW) }) return null
        val results = mutableListOf<BloodTestResultInput.Builtin>()
        val skipped = outcomes.flatMapTo(mutableListOf()) { it.skipped }
        val unread = outcomes.flatMapTo(mutableSetOf()) { it.unread }
        for (readings in outcomes.flatMap { it.results }.groupBy { it.analyteKey }.values) {
            if (readings.all { it.agreesWith(readings.first()) }) {
                results += readings.first()
                repeat(readings.size - 1) { skipped += ScanSkipReason.LISTED_TWICE }
            } else {
                repeat(readings.size) { skipped += ScanSkipReason.DIFFERS_BETWEEN_PAGES }
                unread += readings.first().analyteKey
            }
        }
        return BloodReportScanOutcome(collectedAt, results, skipped, unread - results.map { it.analyteKey }.toSet())
    }

    /** The same result, maybe printed in another unit: 56 pg/mL and 206 pmol/L agree, to rounding. */
    private fun BloodTestResultInput.Builtin.agreesWith(other: BloodTestResultInput.Builtin): Boolean {
        val a = BloodTestCatalog.toCanonical(analyteKey, value, unit)
        val b = BloodTestCatalog.toCanonical(other.analyteKey, other.value, other.unit)
        return abs(a - b) <= SAME_READING * max(a, b)
    }

    /** "pmol/L" and "PMOL_L" both name PMOL_L: compare letters only. */
    private fun unitFrom(text: String): BloodUnitKey? {
        val key = text.lowercase().filter(Char::isLetter)
        return BloodUnitKey.entries.firstOrNull { it.storageValue.filter(Char::isLetter) == key }
    }

    private val OcrLine.center get() = (top + bottom) / 2.0
    private val ONE_DRAW = Duration.ofHours(1)
    private const val SAME_READING = 0.02
    private const val COMPARATORS = "<>≤≥＜＞"

    // A crude cut to stay inside Gemini Nano's ~4k-token window; a report runs well under it.
    private const val MAX_OCR_CHARS = 3000
}
