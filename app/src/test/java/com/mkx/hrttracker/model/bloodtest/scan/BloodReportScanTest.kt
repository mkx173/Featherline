package com.mkx.hrttracker.model.bloodtest.scan

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class BloodReportScanTest {
    // As OCR reads a report once rows are rebuilt: it splits decimals ("16. 89").
    private val page = """
        采样日期:2026-08-18 07:23:19
        1 | PRL | 垂体泌乳素 | 16. 89 | ↑ ng/mL | 2.64-13. 13
        3 | LH | 促黄休生咸素 | <0.2 | ↓mIU/mL | 1. 24-8. 62
        4 | E2 | 雌二醇 | 206 | pmol/L | ND-143
    """.trimIndent()

    private fun report(vararg results: ScannedResult, collectedAt: String = "2026-08-18 07:23:19") =
        ScannedReport(page, collectedAt, results.toList())

    @Test
    fun keeps_only_exact_results_printed_on_the_report() {
        val outcome = BloodReportScan.read(
            report(
                ScannedResult("prl", "16.89", "ng/mL"),
                ScannedResult("lh", "<0.2", "mIU/mL"),
                ScannedResult("t", "1.37", "nmol/L"), // filled in by the model, not printed
                ScannedResult("e2", "206", "pmol/L"),
                ScannedResult("e2", "206", "pmol/L"),
                ScannedResult("prl", "16.89", "IU/L"),
            ),
        )

        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), outcome.collectedAt)
        assertEquals(listOf(BloodAnalyteKey.PRL, BloodAnalyteKey.E2), outcome.results.map { it.analyteKey })
        assertEquals(listOf(BloodUnitKey.NG_ML, BloodUnitKey.PMOL_L), outcome.results.map { it.unit })
        assertEquals(listOf(16.89, 206.0), outcome.results.map { it.value })
        assertEquals(
            listOf(
                ScanSkipReason.OUT_OF_RANGE,
                ScanSkipReason.NOT_ON_REPORT,
                ScanSkipReason.LISTED_TWICE,
                ScanSkipReason.UNIT_NOT_ACCEPTED,
            ),
            outcome.skipped,
        )
    }

    @Test
    fun refuses_what_the_model_invents() {
        val outcome = BloodReportScan.read(
            report(
                ScannedResult("tsh", "206", "pmol/L"),
                ScannedResult("e2", "206", "furlongs"),
                ScannedResult("e2", "none", "pmol/L"),
            ),
        )
        assertEquals(emptyList<Any>(), outcome.results)
        assertEquals(
            listOf(ScanSkipReason.NOT_ON_REPORT, ScanSkipReason.UNIT_NOT_ACCEPTED, ScanSkipReason.NOT_ON_REPORT),
            outcome.skipped,
        )
    }

    @Test
    fun reads_the_date_as_printed_and_never_a_date_alone() {
        val at = LocalDateTime.of(2026, 8, 18, 7, 23)
        listOf("2026-08-18 07:23:19", "2026/8/18 07:23", "2026-08-18T07:23").forEach { printed ->
            assertEquals(printed, at, BloodReportScan.read(report(collectedAt = printed)).collectedAt)
        }
        assertNull(BloodReportScan.read(report(collectedAt = "2026-08-18")).collectedAt)
        assertNull(BloodReportScan.read(report(collectedAt = "")).collectedAt)
        assertNull(BloodReportScan.read(report(collectedAt = "2026-13-40 07:23")).collectedAt)
    }

    @Test
    fun merges_images_of_one_report() {
        val first = BloodReportScanOutcome(
            collectedAt = null,
            results = listOf(BloodTestResultInput.Builtin(analyteKey = BloodAnalyteKey.E2, unit = BloodUnitKey.PMOL_L, value = 206.0)),
            skipped = listOf(ScanSkipReason.OUT_OF_RANGE),
        )
        val second = BloodReportScanOutcome(
            collectedAt = LocalDateTime.of(2026, 8, 18, 7, 23),
            results = listOf(
                BloodTestResultInput.Builtin(analyteKey = BloodAnalyteKey.E2, unit = BloodUnitKey.PG_ML, value = 56.0),
                BloodTestResultInput.Builtin(analyteKey = BloodAnalyteKey.PROG, unit = BloodUnitKey.NMOL_L, value = 1.98),
            ),
            skipped = emptyList(),
        )

        val merged = BloodReportScan.merge(listOf(first, second))

        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), merged.collectedAt)
        assertEquals(listOf(206.0, 1.98), merged.results.map { it.value })
        assertEquals(listOf(ScanSkipReason.OUT_OF_RANGE, ScanSkipReason.LISTED_TWICE), merged.skipped)
    }

    @Test
    fun rebuilds_rows_from_columns() {
        // Column order, as OCR gives it; each column sits a few pixels off the others.
        val lines = listOf(
            OcrLine("PRL", left = 10, top = 100, bottom = 120),
            OcrLine("E2", left = 10, top = 140, bottom = 160),
            OcrLine("16.89", left = 200, top = 102, bottom = 122),
            OcrLine("206", left = 200, top = 143, bottom = 163),
            OcrLine("ng/mL", left = 300, top = 99, bottom = 119),
            OcrLine("pmol/L", left = 300, top = 141, bottom = 161),
        )

        assertEquals("PRL | 16.89 | ng/mL\nE2 | 206 | pmol/L", BloodReportScan.joinRows(lines))
    }
}
