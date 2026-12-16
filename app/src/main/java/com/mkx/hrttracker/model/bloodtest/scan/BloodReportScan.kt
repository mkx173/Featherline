package com.mkx.hrttracker.model.bloodtest.scan

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import java.time.Duration
import java.time.LocalDateTime

/** One OCR line and its box, in image pixels. */
data class OcrLine(val text: String, val left: Int, val top: Int, val bottom: Int)

/** The collection time and results extracted by the on-device model. */
data class ScannedReport(
    val collectedAt: LocalDateTime?,
    val results: List<ScannedResult>,
)

/** [analyte] is a [BloodAnalyteKey.storageValue]; [value] is null when the report prints a bound (<0.2) or no number. */
data class ScannedResult(val analyte: String, val value: Double?, val unit: String)

enum class ScanSkipReason { OUT_OF_RANGE, INVALID_RESULT, UNIT_NOT_ACCEPTED, LISTED_TWICE, CONFLICTING_VALUES, DIFFERS_BETWEEN_PAGES }

/** [unread]: tests the report prints whose value the form cannot take (a bound, a unit it does not take, conflicting readings). */
data class BloodReportScanOutcome(
    val collectedAt: LocalDateTime?,
    val results: List<BloodTestResultInput.Builtin>,
    val skipped: List<ScanSkipReason>,
    val unread: Set<BloodAnalyteKey> = emptySet(),
    val conflicted: Set<BloodAnalyteKey> = emptySet(),
)

object BloodReportScan {
    fun prompt(ocrText: String): String {
        // A page past the limit is refused, not cut: the tests under the cut would go missing unnoticed.
        require(ocrText.length <= MAX_OCR_CHARS) { "The page is too long to read" }
        return """
            Extract the hormone results from this blood test report. It was read by OCR: each line is
            one row of the report, with cells separated by " | ".

            Report text:
            """.trimIndent() + "\n" + ocrText
    }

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

    /** Keeps one usable result per analyte for the user to review in the form; conflicting duplicates are dropped. */
    fun read(report: ScannedReport): BloodReportScanOutcome {
        val valid = mutableListOf<BloodTestResultInput.Builtin>()
        val skipped = mutableListOf<ScanSkipReason>()
        val unread = mutableSetOf<BloodAnalyteKey>()
        for (scanned in report.results) {
            val value = scanned.value
            val analyte = BloodAnalyteKey.fromStorageValue(scanned.analyte)
            val unit = unitFrom(scanned.unit)
            val reason = when {
                analyte == null -> ScanSkipReason.INVALID_RESULT
                value == null -> ScanSkipReason.OUT_OF_RANGE
                !value.isFinite() || value <= 0 -> ScanSkipReason.INVALID_RESULT
                unit == null || unit !in BloodTestCatalog.definitionFor(analyte).allowedUnits ->
                    ScanSkipReason.UNIT_NOT_ACCEPTED
                else -> null
            }
            if (reason != null) {
                skipped += reason
                if (analyte != null && (reason == ScanSkipReason.OUT_OF_RANGE || reason == ScanSkipReason.UNIT_NOT_ACCEPTED)) {
                    unread += analyte
                }
            } else {
                valid += BloodTestResultInput.Builtin(analyteKey = analyte!!, unit = unit!!, value = value!!)
            }
        }
        val results = mutableListOf<BloodTestResultInput.Builtin>()
        val conflicted = mutableSetOf<BloodAnalyteKey>()
        resolveReadings(valid, ScanSkipReason.CONFLICTING_VALUES, results, skipped, unread, conflicted)
        return BloodReportScanOutcome(
            report.collectedAt, results, skipped, unread - results.map { it.analyteKey }.toSet(), conflicted,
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
        val conflicted = outcomes.flatMapTo(mutableSetOf()) { it.conflicted }
        resolveReadings(outcomes.flatMap { it.results }, ScanSkipReason.DIFFERS_BETWEEN_PAGES, results, skipped, unread, conflicted)
        return BloodReportScanOutcome(
            collectedAt, results, skipped, unread - results.map { it.analyteKey }.toSet(), conflicted,
        )
    }

    private fun resolveReadings(
        readings: List<BloodTestResultInput.Builtin>,
        conflictReason: ScanSkipReason,
        results: MutableList<BloodTestResultInput.Builtin>,
        skipped: MutableList<ScanSkipReason>,
        unread: MutableSet<BloodAnalyteKey>,
        conflicted: MutableSet<BloodAnalyteKey>,
    ) {
        for ((analyte, group) in readings.groupBy { it.analyteKey }) {
            if (analyte in conflicted) {
                repeat(group.size) { skipped += conflictReason }
                unread += analyte
            } else if (group.allAgree()) {
                results += group.first()
                repeat(group.size - 1) { skipped += ScanSkipReason.LISTED_TWICE }
            } else {
                repeat(group.size) { skipped += conflictReason }
                unread += analyte
                conflicted += analyte
            }
        }
    }

    /** The same result, maybe printed in another unit: 56 pg/mL and 206 pmol/L agree, to rounding. */
    private fun List<BloodTestResultInput.Builtin>.allAgree(): Boolean {
        if (size <= 1) return true
        val canonical = map { BloodTestCatalog.toCanonical(it.analyteKey, it.value, it.unit) }
        val min = canonical.min()
        val max = canonical.max()
        return max - min <= SAME_READING * max
    }

    /** "pmol/L" and "PMOL_L" both name PMOL_L: compare letters only. A unit that is another's amount under a different name counts as that one. */
    private fun unitFrom(text: String): BloodUnitKey? {
        val key = text.lowercase().filter(Char::isLetter)
        return BloodUnitKey.entries.firstOrNull { it.storageValue.filter(Char::isLetter) == key } ?: SAME_AMOUNT[key]
    }

    // ng/L, µg/L, µIU/mL, U/L and mU/L, as letters.
    private val SAME_AMOUNT = mapOf(
        "ngl" to BloodUnitKey.PG_ML, "µgl" to BloodUnitKey.NG_ML, "µiuml" to BloodUnitKey.MIU_L,
        "ul" to BloodUnitKey.IU_L, "mul" to BloodUnitKey.MIU_L,
    )

    private val OcrLine.center get() = (top + bottom) / 2.0
    private val ONE_DRAW = Duration.ofHours(1)
    private const val SAME_READING = 0.02

    // A crude limit to stay inside Gemini Nano's ~4k-token window; a report runs well under it.
    private const val MAX_OCR_CHARS = 3000
}
