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
        5 | PROG | 孕酮 | 1,98 | nmol/L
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
                ScannedResult("prog", "1,98", "nmol/L"), // a decimal comma
            ),
        )

        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), outcome.collectedAt)
        assertEquals(listOf(BloodAnalyteKey.PRL, BloodAnalyteKey.E2, BloodAnalyteKey.PROG), outcome.results.map { it.analyteKey })
        assertEquals(listOf(BloodUnitKey.NG_ML, BloodUnitKey.PMOL_L, BloodUnitKey.NMOL_L), outcome.results.map { it.unit })
        assertEquals(listOf(16.89, 206.0, 1.98), outcome.results.map { it.value })
        assertEquals(
            listOf(
                ScanSkipReason.OUT_OF_RANGE,
                ScanSkipReason.NOT_ON_REPORT,
                ScanSkipReason.LISTED_TWICE,
                ScanSkipReason.UNIT_NOT_ACCEPTED,
            ),
            outcome.skipped,
        )
        // PRL in IU/L is not one: PRL was read in ng/mL.
        assertEquals(setOf(BloodAnalyteKey.LH), outcome.unread)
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
        assertEquals(setOf(BloodAnalyteKey.E2), outcome.unread)
    }

    @Test
    fun reads_the_models_date_and_never_a_date_alone() {
        val at = LocalDateTime.of(2026, 8, 18, 7, 23)
        listOf("2026-08-18 07:23:19", "2026/8/18 07:23", "2026-08-18T07:23").forEach { printed ->
            assertEquals(printed, at, BloodReportScan.read(report(collectedAt = printed)).collectedAt)
        }
        assertNull(BloodReportScan.read(report(collectedAt = "2026-08-18")).collectedAt)
        assertNull(BloodReportScan.read(report(collectedAt = "")).collectedAt)
        assertNull(BloodReportScan.read(report(collectedAt = "2026-13-40 07:23")).collectedAt)
    }

    private fun result(analyte: BloodAnalyteKey, value: Double, unit: BloodUnitKey) =
        BloodTestResultInput.Builtin(analyteKey = analyte, unit = unit, value = value)

    @Test
    fun merges_images_of_one_report() {
        val first = BloodReportScanOutcome(
            collectedAt = null,
            results = listOf(result(BloodAnalyteKey.E2, 206.0, BloodUnitKey.PMOL_L)),
            skipped = listOf(ScanSkipReason.OUT_OF_RANGE),
        )
        val second = BloodReportScanOutcome(
            collectedAt = LocalDateTime.of(2026, 8, 18, 7, 23),
            results = listOf(
                result(BloodAnalyteKey.E2, 56.0, BloodUnitKey.PG_ML), // 206 pmol/L, to rounding
                result(BloodAnalyteKey.PROG, 1.98, BloodUnitKey.NMOL_L),
            ),
            skipped = emptyList(),
        )

        val merged = BloodReportScan.merge(listOf(first, second))!!

        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), merged.collectedAt)
        assertEquals(listOf(206.0, 1.98), merged.results.map { it.value })
        assertEquals(listOf(ScanSkipReason.OUT_OF_RANGE, ScanSkipReason.LISTED_TWICE), merged.skipped)
    }

    @Test
    fun drops_an_analyte_the_images_read_differently() {
        val first = BloodReportScanOutcome(
            null,
            listOf(result(BloodAnalyteKey.E2, 206.0, BloodUnitKey.PMOL_L), result(BloodAnalyteKey.T, 0.5, BloodUnitKey.NMOL_L)),
            emptyList(),
        )
        val second = BloodReportScanOutcome(null, listOf(result(BloodAnalyteKey.E2, 150.0, BloodUnitKey.PMOL_L)), emptyList())

        val merged = BloodReportScan.merge(listOf(first, second))!!

        assertEquals(listOf(BloodAnalyteKey.T), merged.results.map { it.analyteKey })
        assertEquals(List(2) { ScanSkipReason.DIFFERS_BETWEEN_PAGES }, merged.skipped)
        assertEquals(setOf(BloodAnalyteKey.E2), merged.unread)
    }

    @Test
    fun takes_the_earliest_time_of_one_draw_and_refuses_two() {
        fun at(hour: Int, minute: Int) = BloodReportScanOutcome(
            LocalDateTime.of(2026, 8, 18, hour, minute),
            listOf(result(BloodAnalyteKey.E2, 206.0, BloodUnitKey.PMOL_L)),
            emptyList(),
        )
        val none = BloodReportScanOutcome(null, emptyList(), emptyList())

        // Collected at 07:23, received by the lab at 08:10: one draw.
        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), BloodReportScan.merge(listOf(at(8, 10), none, at(7, 23)))?.collectedAt)
        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), BloodReportScan.merge(listOf(at(7, 23), at(8, 23)))?.collectedAt)
        assertNull(BloodReportScan.merge(listOf(at(7, 23), at(8, 24))))
        assertNull(BloodReportScan.merge(listOf(none, none))?.collectedAt)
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
