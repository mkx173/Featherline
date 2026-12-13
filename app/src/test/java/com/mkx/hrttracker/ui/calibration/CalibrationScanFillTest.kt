package com.mkx.hrttracker.ui.calibration

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.scan.BloodReportScanOutcome
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.ui.components.ScanMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class CalibrationScanFillTest {
    private val form = CalibrationEditorUiState(
        collectedDate = LocalDate.of(2026, 12, 11),
        collectedTime = LocalTime.of(16, 0),
        collectedOffset = ZoneOffset.ofHours(9),
        // The new form's E2 and T rows, with T typed by the user and E2 marked invalid.
        drafts = defaultCalibrationDrafts().map { draft ->
            if (draft.analyteKey == BloodAnalyteKey.T) draft.copy(valueText = "1.2") else draft
        },
        invalidDraftKeys = setOf(BloodAnalyteKey.E2.storageValue),
    )

    private fun result(analyte: BloodAnalyteKey, value: Double, unit: BloodUnitKey) =
        BloodTestResultInput.Builtin(analyteKey = analyte, unit = unit, value = value)

    @Test
    fun fills_values_units_and_the_collected_time() {
        val outcome = BloodReportScanOutcome(
            collectedAt = LocalDateTime.of(2026, 8, 18, 7, 23),
            results = listOf(
                result(BloodAnalyteKey.LH, 0.3, BloodUnitKey.MIU_ML),
                result(BloodAnalyteKey.E2, 206.0, BloodUnitKey.PMOL_L),
                result(BloodAnalyteKey.PRL, 16.89, BloodUnitKey.NG_ML),
            ),
            skipped = emptyList(),
        )

        val filled = form.withScannedResults(outcome, SettingsState())

        assertEquals(
            listOf("e2" to "206", "t" to "1.2", "prl" to "16.89", "lh" to "0.3"),
            filled.drafts.map { it.draftKey to it.valueText },
        )
        assertEquals(BloodUnitKey.PMOL_L, filled.drafts.first().unit)
        assertEquals(true, filled.drafts.first().isUnitUserSelected)
        assertEquals(emptySet<String>(), filled.invalidDraftKeys)
        assertEquals(LocalDate.of(2026, 8, 18), filled.collectedDate)
        assertEquals(LocalTime.of(7, 23), filled.collectedTime)
        assertNull(filled.collectedOffset)
        assertEquals(listOf(ScanMark.READ, null, ScanMark.READ, ScanMark.READ), filled.drafts.map { it.scanMark })
        assertEquals(ScanMark.READ to ScanMark.READ, filled.collectedDateMark to filled.collectedTimeMark)
    }

    @Test
    fun keeps_a_value_the_user_typed_and_the_time_when_it_fills_nothing() {
        val outcome = BloodReportScanOutcome(
            collectedAt = LocalDateTime.of(2026, 8, 18, 7, 23),
            results = listOf(result(BloodAnalyteKey.T, 0.5, BloodUnitKey.NMOL_L)),
            skipped = emptyList(),
        )

        val filled = form.withScannedResults(outcome, SettingsState())

        val t = filled.drafts.single { it.analyteKey == BloodAnalyteKey.T }
        assertEquals("1.2", t.valueText)
        assertEquals(form.drafts.single { it.analyteKey == BloodAnalyteKey.T }.unit, t.unit)
        assertEquals(form.collectedDate, filled.collectedDate)
        assertEquals(form.collectedTime, filled.collectedTime)
        assertEquals(form.collectedOffset, filled.collectedOffset)
    }

    @Test
    fun drops_blank_rows_it_did_not_fill_and_empties_the_time_it_did_not_read() {
        val blankForm = form.copy(drafts = defaultCalibrationDrafts())
        val outcome = BloodReportScanOutcome(
            collectedAt = null,
            results = listOf(result(BloodAnalyteKey.PROG, 1.98, BloodUnitKey.NMOL_L)),
            skipped = emptyList(),
        )

        val filled = blankForm.withScannedResults(outcome, SettingsState())

        assertEquals(listOf("prog" to "1.98"), filled.drafts.map { it.draftKey to it.valueText })
        assertEquals(form.collectedOffset, filled.collectedOffset)
        assertEquals(ScanMark.MISSING to ScanMark.MISSING, filled.collectedDateMark to filled.collectedTimeMark)
        assertFalse(canSaveCalibrationEditorState(filled))
        // A process death keeps them empty.
        val restored = filled.toDraftSnapshot().applyTo(CalibrationEditorUiState(), SettingsState())
        assertEquals(ScanMark.MISSING to ScanMark.MISSING, restored.collectedDateMark to restored.collectedTimeMark)

        // A time the user chose stays, unmarked.
        val picked = blankForm.copy(isCollectedAtPicked = true).withScannedResults(outcome, SettingsState())
        assertEquals(null to null, picked.collectedDateMark to picked.collectedTimeMark)
        assertTrue(canSaveCalibrationEditorState(picked))
    }

    @Test
    fun leaves_an_empty_marked_row_for_a_test_it_could_not_read() {
        val blankForm = form.copy(drafts = defaultCalibrationDrafts())
        val outcome = BloodReportScanOutcome(
            collectedAt = LocalDateTime.of(2026, 8, 18, 7, 23),
            results = listOf(result(BloodAnalyteKey.PROG, 1.98, BloodUnitKey.NMOL_L)),
            skipped = emptyList(),
            unread = setOf(BloodAnalyteKey.LH, BloodAnalyteKey.T),
        )

        val filled = blankForm.withScannedResults(outcome, SettingsState())

        // T keeps the form's row; LH gets one in its default unit; E2, not on the report, goes.
        assertEquals(
            listOf(Triple("t", "", ScanMark.MISSING), Triple("prog", "1.98", ScanMark.READ), Triple("lh", "", ScanMark.MISSING)),
            filled.drafts.map { Triple(it.draftKey, it.valueText, it.scanMark) },
        )
        assertEquals(defaultCalibrationUnitFor(BloodAnalyteKey.LH, SettingsState()), filled.drafts.last().unit)
        assertFalse(canSaveCalibrationEditorState(filled))
        // A value the user typed is not marked.
        assertNull(form.withScannedResults(outcome, SettingsState()).drafts.single { it.analyteKey == BloodAnalyteKey.T }.scanMark)
    }
}
