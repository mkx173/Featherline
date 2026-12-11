package com.mkx.hrttracker.ui.calibration

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.scan.BloodReportScanOutcome
import com.mkx.hrttracker.model.settings.SettingsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    }

    @Test
    fun drops_blank_rows_it_did_not_fill_and_keeps_the_time_it_did_not_read() {
        val blankForm = form.copy(drafts = defaultCalibrationDrafts())
        val outcome = BloodReportScanOutcome(
            collectedAt = null,
            results = listOf(result(BloodAnalyteKey.PROG, 1.98, BloodUnitKey.NMOL_L)),
            skipped = emptyList(),
        )

        val filled = blankForm.withScannedResults(outcome, SettingsState())

        assertEquals(listOf("prog" to "1.98"), filled.drafts.map { it.draftKey to it.valueText })
        assertEquals(form.collectedDate, filled.collectedDate)
        assertEquals(form.collectedTime, filled.collectedTime)
        assertEquals(form.collectedOffset, filled.collectedOffset)
    }
}
