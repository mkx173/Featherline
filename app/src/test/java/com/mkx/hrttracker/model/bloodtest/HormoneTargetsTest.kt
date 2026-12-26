package com.mkx.hrttracker.model.bloodtest

import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkTrendResult
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.calibration.CalibrationRangeStatus
import com.mkx.hrttracker.ui.calibration.calibrationRangeStatus
import com.mkx.hrttracker.ui.calibration.calibrationValueInPreferredUnitLabel
import com.mkx.hrttracker.ui.calibration.formatCalibrationTargetValue
import com.mkx.hrttracker.ui.calibration.printedCalibrationRangeStatus
import com.mkx.hrttracker.ui.main.buildMainE2Hero
import com.mkx.hrttracker.util.formatMainE2ConcentrationValue
import com.mkx.hrttracker.util.printedRangeStatus
import com.mkx.hrttracker.util.roundMainConcentrationValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HormoneTargetsTest {
    @Test
    fun canonicalTarget_matchesFeminizingAndMasculinizingModes() {
        assertEquals(
            HormoneCanonicalTarget.Range(low = 100.0, high = 200.0),
            canonicalTarget(BloodAnalyteKey.E2, HrtMode.FEMINIZING),
        )
        assertEquals(
            HormoneCanonicalTarget.UpperBound(high = 50.0),
            canonicalTarget(BloodAnalyteKey.T, HrtMode.FEMINIZING),
        )
        assertEquals(
            HormoneCanonicalTarget.Range(low = 300.0, high = 1000.0),
            canonicalTarget(BloodAnalyteKey.T, HrtMode.MASCULINIZING),
        )
        assertNull(canonicalTarget(BloodAnalyteKey.E2, HrtMode.MASCULINIZING))
    }

    @Test
    fun testosterone500NgDl_agreesBetweenHomeAndBloodTestsInBothModes() {
        // Masculinizing: 500 ng/dL is IN_RANGE (300..1000) on both surfaces.
        assertEquals(
            CalibrationRangeStatus.IN_RANGE,
            printedCalibrationRangeStatus(BloodAnalyteKey.T, 500.0, BloodUnitKey.NG_DL, HrtMode.MASCULINIZING),
        )
        assertEquals(
            CalibrationRangeStatus.IN_RANGE,
            calibrationRangeStatus(BloodAnalyteKey.T, "500", BloodUnitKey.NG_DL, HrtMode.MASCULINIZING),
        )
        val mascTHero = buildMainE2Hero(
            entries = emptyList(),
            trendResult = PkTrendResult(
                currentConcentration = 500.0,
                previousDayConcentration = 480.0,
                dailyConcentrations = listOf(480.0, 500.0),
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
            ),
            displayUnit = BloodUnitKey.NG_DL,
            hormone = PkHormone.TESTOSTERONE,
            hrtMode = HrtMode.MASCULINIZING,
        )
        assertEquals(300.0, mascTHero.targetMin!!, 1e-9)
        assertEquals(1000.0, mascTHero.targetMax!!, 1e-9)

        // Feminizing: 500 ng/dL is ABOVE (≤ 50) on both surfaces.
        assertEquals(
            CalibrationRangeStatus.ABOVE,
            printedCalibrationRangeStatus(BloodAnalyteKey.T, 500.0, BloodUnitKey.NG_DL, HrtMode.FEMINIZING),
        )
        assertEquals(
            CalibrationRangeStatus.ABOVE,
            calibrationRangeStatus(BloodAnalyteKey.T, "500", BloodUnitKey.NG_DL, HrtMode.FEMINIZING),
        )
        val femTHero = buildMainE2Hero(
            entries = emptyList(),
            trendResult = PkTrendResult(
                currentConcentration = 500.0,
                previousDayConcentration = 480.0,
                dailyConcentrations = listOf(480.0, 500.0),
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
            ),
            displayUnit = BloodUnitKey.NG_DL,
            hormone = PkHormone.TESTOSTERONE,
            hrtMode = HrtMode.FEMINIZING,
        )
        assertNull(femTHero.targetMin)
        assertEquals(50.0, femTHero.targetMax!!, 1e-9)

        // Masculinizing E2 has no feminizing target on either surface.
        assertNull(
            printedCalibrationRangeStatus(BloodAnalyteKey.E2, 150.0, BloodUnitKey.PG_ML, HrtMode.MASCULINIZING),
        )
        val mascE2Hero = buildMainE2Hero(
            entries = emptyList(),
            displayUnit = BloodUnitKey.PG_ML,
            hormone = PkHormone.ESTRADIOL,
            hrtMode = HrtMode.MASCULINIZING,
        )
        assertNull(mascE2Hero.targetMin)
        assertNull(mascE2Hero.targetMax)
    }

    @Test
    fun badgeIsDecidedFromThePrintedNumbers() {
        // Home: the value and both ends of the target are rounded to the unit's decimals, then compared.
        fun home(canonicalNgDl: Double, unit: BloodUnitKey, hrtMode: HrtMode): Pair<String, HormoneRangeStatus> {
            val hero = buildMainE2Hero(
                entries = emptyList(),
                trendResult = PkTrendResult(
                    currentConcentration = canonicalNgDl,
                    previousDayConcentration = canonicalNgDl,
                    dailyConcentrations = listOf(canonicalNgDl, canonicalNgDl),
                    concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                ),
                displayUnit = unit,
                hormone = PkHormone.TESTOSTERONE,
                hrtMode = hrtMode,
            )
            return formatMainE2ConcentrationValue(hero.currentValue, unit, PkHormone.TESTOSTERONE) to printedRangeStatus(
                printedValue = roundMainConcentrationValue(hero.currentValue, unit, PkHormone.TESTOSTERONE),
                displayUnit = unit,
                hormone = PkHormone.TESTOSTERONE,
                targetMin = hero.targetMin,
                targetMax = hero.targetMax,
            )
        }
        val masc = HrtMode.MASCULINIZING
        val fem = HrtMode.FEMINIZING
        assertEquals("299" to HormoneRangeStatus.BELOW, home(299.4, BloodUnitKey.NG_DL, masc))
        // Prints as 300 beside "300–1000", so it is in range.
        assertEquals("300" to HormoneRangeStatus.IN_RANGE, home(299.6, BloodUnitKey.NG_DL, masc))
        assertEquals("1000" to HormoneRangeStatus.IN_RANGE, home(1000.4, BloodUnitKey.NG_DL, masc))
        assertEquals("1001" to HormoneRangeStatus.ABOVE, home(1000.6, BloodUnitKey.NG_DL, masc))
        assertEquals("10.3" to HormoneRangeStatus.BELOW, home(296.0, BloodUnitKey.NMOL_L, masc))
        assertEquals("10.4" to HormoneRangeStatus.IN_RANGE, home(299.0, BloodUnitKey.NMOL_L, masc))
        assertEquals("2.99" to HormoneRangeStatus.BELOW, home(299.4, BloodUnitKey.NG_ML, masc))
        // "≤ 50": both ends are in range, so 50 is, and so is anything that prints as 50.
        assertEquals("49" to HormoneRangeStatus.IN_RANGE, home(49.4, BloodUnitKey.NG_DL, fem))
        assertEquals("50" to HormoneRangeStatus.IN_RANGE, home(50.4, BloodUnitKey.NG_DL, fem))
        assertEquals("51" to HormoneRangeStatus.ABOVE, home(50.6, BloodUnitKey.NG_DL, fem))

        // The target prints at the same decimals as the value.
        assertEquals("10.4", formatCalibrationTargetValue(BloodAnalyteKey.T, 300.0, BloodUnitKey.NMOL_L))
        assertEquals("34.7", formatCalibrationTargetValue(BloodAnalyteKey.T, 1000.0, BloodUnitKey.NMOL_L))
        assertEquals("1.7", formatCalibrationTargetValue(BloodAnalyteKey.T, 50.0, BloodUnitKey.NMOL_L))
        assertEquals("367", formatCalibrationTargetValue(BloodAnalyteKey.E2, 100.0, BloodUnitKey.PMOL_L))

        // Blood tests: the number typed, or the converted number shown, against the same printed ends.
        fun lab(analyteKey: BloodAnalyteKey, text: String, unit: BloodUnitKey, hrtMode: HrtMode) =
            calibrationRangeStatus(analyteKey, text, unit, hrtMode)
        assertEquals(CalibrationRangeStatus.IN_RANGE, lab(BloodAnalyteKey.E2, "367", BloodUnitKey.PMOL_L, fem))
        assertEquals(CalibrationRangeStatus.BELOW, lab(BloodAnalyteKey.E2, "366.9", BloodUnitKey.PMOL_L, fem))
        assertEquals(CalibrationRangeStatus.IN_RANGE, lab(BloodAnalyteKey.E2, "734", BloodUnitKey.PMOL_L, fem))
        assertEquals(CalibrationRangeStatus.BELOW, lab(BloodAnalyteKey.T, "10.39", BloodUnitKey.NMOL_L, masc))
        assertEquals(CalibrationRangeStatus.IN_RANGE, lab(BloodAnalyteKey.T, "10.4", BloodUnitKey.NMOL_L, masc))
        assertEquals(CalibrationRangeStatus.BELOW, lab(BloodAnalyteKey.T, "299.9", BloodUnitKey.NG_DL, masc))
        assertEquals(CalibrationRangeStatus.IN_RANGE, lab(BloodAnalyteKey.T, "1.69", BloodUnitKey.NMOL_L, fem))
        assertEquals(CalibrationRangeStatus.IN_RANGE, lab(BloodAnalyteKey.T, "1.7", BloodUnitKey.NMOL_L, fem))
        assertEquals(CalibrationRangeStatus.ABOVE, lab(BloodAnalyteKey.T, "1.71", BloodUnitKey.NMOL_L, fem))
        assertEquals(CalibrationRangeStatus.IN_RANGE, lab(BloodAnalyteKey.T, "50", BloodUnitKey.NG_DL, fem))
        assertEquals(CalibrationRangeStatus.ABOVE, lab(BloodAnalyteKey.T, "50.1", BloodUnitKey.NG_DL, fem))
        // A converted lab value keeps its own two decimals; no extra ones are added near an end.
        assertEquals(
            "10.41 nmol/L",
            calibrationValueInPreferredUnitLabel(
                analyteKey = BloodAnalyteKey.T,
                valueText = "299.9",
                unit = BloodUnitKey.NG_DL,
                preferredUnit = BloodUnitKey.NMOL_L,
            ),
        )
    }

    @Test
    fun buildMainE2Hero_ignoresPatchOffAsLastDoseForBothHormones() {
        val t0 = java.time.Instant.parse("2026-05-15T08:00:00Z")
        val t1 = java.time.Instant.parse("2026-05-15T12:00:00Z")
        val e2PatchOn = com.mkx.hrttracker.model.medication.testMedicationLogEntry(
            medicine = com.mkx.hrttracker.model.medication.testMedicine(
                key = com.mkx.hrttracker.model.medication.MedicationKey.ESTRADIOL_PATCH,
                preparation = com.mkx.hrttracker.model.medication.MedicinePreparation.Patch(
                    com.mkx.hrttracker.model.medication.MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0),
                ),
            ),
            applicationType = com.mkx.hrttracker.model.medication.MedicationApplicationType.PATCH_ON,
            doseInstruction = com.mkx.hrttracker.model.medication.DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = t0,
        )
        val e2PatchOff = e2PatchOn.copy(
            uuid = java.util.UUID.randomUUID(),
            medicine = null,
            applicationType = com.mkx.hrttracker.model.medication.MedicationApplicationType.PATCH_OFF,
            doseInstruction = com.mkx.hrttracker.model.medication.DoseInstruction.Noop,
            appliedAt = t1,
        )
        val e2Hero = buildMainE2Hero(
            entries = listOf(e2PatchOn, e2PatchOff),
            hormone = PkHormone.ESTRADIOL,
            zoneId = java.time.ZoneOffset.UTC,
        )
        assertEquals(
            com.mkx.hrttracker.model.medication.MedicationApplicationType.PATCH_ON,
            e2Hero.lastDose?.applicationType,
        )
        assertEquals(java.time.LocalDateTime.ofInstant(t0, java.time.ZoneOffset.UTC), e2Hero.lastDoseAt)

        val tPatchOn = com.mkx.hrttracker.model.medication.testMedicationLogEntry(
            medicine = com.mkx.hrttracker.model.medication.testMedicine(
                key = com.mkx.hrttracker.model.medication.MedicationKey.TESTOSTERONE_PATCH,
                preparation = com.mkx.hrttracker.model.medication.MedicinePreparation.Patch(
                    com.mkx.hrttracker.model.medication.MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(4000.0),
                ),
            ),
            applicationType = com.mkx.hrttracker.model.medication.MedicationApplicationType.PATCH_ON,
            doseInstruction = com.mkx.hrttracker.model.medication.DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = t0,
        )
        val tPatchOff = tPatchOn.copy(
            uuid = java.util.UUID.randomUUID(),
            medicine = null,
            applicationType = com.mkx.hrttracker.model.medication.MedicationApplicationType.PATCH_OFF,
            doseInstruction = com.mkx.hrttracker.model.medication.DoseInstruction.Noop,
            appliedAt = t1,
        )
        val tHero = buildMainE2Hero(
            entries = listOf(tPatchOn, tPatchOff),
            hormone = PkHormone.TESTOSTERONE,
            displayUnit = BloodUnitKey.NG_DL,
            zoneId = java.time.ZoneOffset.UTC,
        )
        assertEquals(
            com.mkx.hrttracker.model.medication.MedicationApplicationType.PATCH_ON,
            tHero.lastDose?.applicationType,
        )
        assertEquals(java.time.LocalDateTime.ofInstant(t0, java.time.ZoneOffset.UTC), tHero.lastDoseAt)
    }
}
