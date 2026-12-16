package com.mkx.hrttracker.model.bloodtest.scan

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BloodReportScanTest {
    private fun report(vararg results: ScannedResult, collectedAt: LocalDateTime? = LocalDateTime.of(2026, 8, 18, 7, 23)) =
        ScannedReport(collectedAt, results.toList())

    @Test
    fun keeps_one_usable_result_per_analyte_for_review() {
        val outcome = BloodReportScan.read(
            report(
                ScannedResult("prl", 16.89, "ng/mL"),
                ScannedResult("lh", null, "mIU/mL"), // printed as <0.2
                ScannedResult("e2", 206.0, "pmol/L"),
                ScannedResult("e2", 206.0, "pmol/L"),
                ScannedResult("prl", 16.89, "IU/L"),
                ScannedResult("prog", 1.98, "nmol/L"),
            ),
        )

        assertEquals(LocalDateTime.of(2026, 8, 18, 7, 23), outcome.collectedAt)
        assertEquals(listOf(BloodAnalyteKey.PRL, BloodAnalyteKey.E2, BloodAnalyteKey.PROG), outcome.results.map { it.analyteKey })
        assertEquals(listOf(BloodUnitKey.NG_ML, BloodUnitKey.PMOL_L, BloodUnitKey.NMOL_L), outcome.results.map { it.unit })
        assertEquals(listOf(16.89, 206.0, 1.98), outcome.results.map { it.value })
        assertEquals(
            listOf(
                ScanSkipReason.OUT_OF_RANGE,
                ScanSkipReason.UNIT_NOT_ACCEPTED,
                ScanSkipReason.LISTED_TWICE,
            ),
            outcome.skipped,
        )
        // PRL in IU/L is not one: PRL was read in ng/mL.
        assertEquals(setOf(BloodAnalyteKey.LH), outcome.unread)
    }

    @Test
    fun drops_conflicting_readings_of_one_analyte_on_the_same_page_regardless_of_order() {
        val forward = BloodReportScan.read(
            report(
                ScannedResult("e2", 56.0, "pg/mL"),
                ScannedResult("e2", 150.0, "pg/mL"),
                ScannedResult("t", 0.5, "nmol/L"),
            ),
        )
        val reversed = BloodReportScan.read(
            report(
                ScannedResult("e2", 150.0, "pg/mL"),
                ScannedResult("e2", 56.0, "pg/mL"),
                ScannedResult("t", 0.5, "nmol/L"),
            ),
        )

        for (outcome in listOf(forward, reversed)) {
            assertEquals(listOf(BloodAnalyteKey.T), outcome.results.map { it.analyteKey })
            assertEquals(List(2) { ScanSkipReason.CONFLICTING_VALUES }, outcome.skipped)
            assertEquals(setOf(BloodAnalyteKey.E2), outcome.unread)
        }

        // Another page with one reading of E2 must not override a same-page conflict.
        val otherPage = BloodReportScan.read(report(ScannedResult("e2", 56.0, "pg/mL")))
        val merged = BloodReportScan.merge(listOf(forward, otherPage))!!
        assertEquals(listOf(BloodAnalyteKey.T), merged.results.map { it.analyteKey })
        assertEquals(setOf(BloodAnalyteKey.E2), merged.unread)
    }

    @Test
    fun keeps_same_page_duplicates_that_agree_across_units() {
        val outcome = BloodReportScan.read(
            report(
                ScannedResult("e2", 56.0, "pg/mL"),
                ScannedResult("e2", 206.0, "pmol/L"),
            ),
        )

        assertEquals(listOf(56.0), outcome.results.map { it.value })
        assertEquals(listOf(ScanSkipReason.LISTED_TWICE), outcome.skipped)
        assertTrue(outcome.unread.isEmpty())
    }

    @Test
    fun refuses_a_page_past_the_limit_and_never_cuts_one() {
        assertTrue(BloodReportScan.prompt("x".repeat(3000)).endsWith("x".repeat(3000)))
        assertThrows(IllegalArgumentException::class.java) { BloodReportScan.prompt("x".repeat(3001)) }
    }

    @Test
    fun takes_a_unit_that_names_the_same_amount_and_refuses_one_that_does_not() {
        val outcome = BloodReportScan.read(
            report(
                ScannedResult("e2", 56.1, "ng/L"),
                ScannedResult("prog", 0.62, "µg/L"),
                ScannedResult("prl", 358.2, "µIU/mL"),
                ScannedResult("fsh", 3.21, "U/L"),
                ScannedResult("lh", 2.45, "mU/L"), // mIU/L: not a unit LH takes
                ScannedResult("t", 24.5, ""), // the row printed no unit
            ),
        )

        assertEquals(
            listOf(BloodUnitKey.PG_ML, BloodUnitKey.NG_ML, BloodUnitKey.MIU_L, BloodUnitKey.IU_L),
            outcome.results.map { it.unit },
        )
        assertEquals(listOf(56.1, 0.62, 358.2, 3.21), outcome.results.map { it.value })
        assertEquals(setOf(BloodAnalyteKey.LH, BloodAnalyteKey.T), outcome.unread)
    }

    @Test
    fun keeps_the_models_decimal_value_for_review() {
        val outcome = BloodReportScan.read(report(ScannedResult("e2", 0.65, "pmol/L")))

        assertEquals(0.65, outcome.results.single().value, 0.0)
        assertEquals(emptyList<ScanSkipReason>(), outcome.skipped)
    }

    @Test
    fun skips_unknown_analytes_unsupported_units_and_invalid_numbers() {
        val outcome = BloodReportScan.read(
            report(
                ScannedResult("tsh", 206.0, "pmol/L"),
                ScannedResult("e2", 206.0, "furlongs"),
                ScannedResult("e2", 0.0, "pmol/L"),
                ScannedResult("e2", Double.NaN, "pmol/L"),
            ),
        )
        assertEquals(emptyList<Any>(), outcome.results)
        assertEquals(
            listOf(
                ScanSkipReason.INVALID_RESULT,
                ScanSkipReason.UNIT_NOT_ACCEPTED,
                ScanSkipReason.INVALID_RESULT,
                ScanSkipReason.INVALID_RESULT,
            ),
            outcome.skipped,
        )
        assertEquals(setOf(BloodAnalyteKey.E2), outcome.unread)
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
