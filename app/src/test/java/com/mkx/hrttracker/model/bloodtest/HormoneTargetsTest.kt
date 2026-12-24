package com.mkx.hrttracker.model.bloodtest

import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkTrendResult
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.calibration.CalibrationRangeStatus
import com.mkx.hrttracker.ui.calibration.calibrationRangeStatus
import com.mkx.hrttracker.ui.calibration.calibrationRangeStatusForCanonical
import com.mkx.hrttracker.ui.main.buildMainE2Hero
import com.mkx.hrttracker.ui.main.mainHeroRangeStatus
import com.mkx.hrttracker.util.formatMainConcentrationValueForRangeBadge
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
            calibrationRangeStatusForCanonical(BloodAnalyteKey.T, 500.0, HrtMode.MASCULINIZING),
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

        // Feminizing: 500 ng/dL is ABOVE (< 50) on both surfaces.
        assertEquals(
            CalibrationRangeStatus.ABOVE,
            calibrationRangeStatusForCanonical(BloodAnalyteKey.T, 500.0, HrtMode.FEMINIZING),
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
            calibrationRangeStatusForCanonical(BloodAnalyteKey.E2, 150.0, HrtMode.MASCULINIZING),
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
    fun rangeBadgeIsUnitInvariantAndAddsBoundaryDisplayPrecision() {
        val units = listOf(BloodUnitKey.NG_DL, BloodUnitKey.NG_ML, BloodUnitKey.NMOL_L)
        val cases = listOf(
            // actual T (ng/dL), expected canonical status, expected displayed text per unit
            Triple(296.0, HormoneRangeStatus.BELOW, mapOf(BloodUnitKey.NG_DL to "296", BloodUnitKey.NG_ML to "2.96", BloodUnitKey.NMOL_L to "10.3")),
            Triple(299.0, HormoneRangeStatus.BELOW, mapOf(BloodUnitKey.NG_DL to "299", BloodUnitKey.NG_ML to "2.99", BloodUnitKey.NMOL_L to "10.38")),
            Triple(299.6, HormoneRangeStatus.BELOW, mapOf(BloodUnitKey.NG_DL to "299.6", BloodUnitKey.NG_ML to "2.996", BloodUnitKey.NMOL_L to "10.396")),
            Triple(1004.0, HormoneRangeStatus.ABOVE, mapOf(BloodUnitKey.NG_DL to "1004", BloodUnitKey.NG_ML to "10.04", BloodUnitKey.NMOL_L to "34.8")),
            Triple(500.0, HormoneRangeStatus.IN_RANGE, mapOf(BloodUnitKey.NG_DL to "500", BloodUnitKey.NG_ML to "5.0", BloodUnitKey.NMOL_L to "17.4")),
        )
        cases.forEach { (actualNgDl, expectedStatus, expectedLabels) ->
            units.forEach { unit ->
                val hero = buildMainE2Hero(
                    entries = emptyList(),
                    trendResult = PkTrendResult(
                        currentConcentration = actualNgDl,
                        previousDayConcentration = actualNgDl,
                        dailyConcentrations = listOf(actualNgDl, actualNgDl),
                        concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                    ),
                    displayUnit = unit,
                    hormone = PkHormone.TESTOSTERONE,
                    hrtMode = HrtMode.MASCULINIZING,
                )
                val status = mainHeroRangeStatus(
                    currentValue = hero.currentValue,
                    targetMin = hero.targetMin,
                    targetMax = hero.targetMax,
                    canonicalCurrentValue = hero.canonicalCurrentValue,
                    canonicalTarget = hero.canonicalTarget,
                )
                assertEquals("actual=$actualNgDl unit=$unit", expectedStatus, status)
                val displayed = formatMainConcentrationValueForRangeBadge(
                    value = hero.currentValue,
                    displayUnit = unit,
                    hormone = PkHormone.TESTOSTERONE,
                    targetMin = hero.targetMin,
                    targetMax = hero.targetMax,
                    rangeStatus = status,
                    isUpperBoundOnly = hero.canonicalTarget is HormoneCanonicalTarget.UpperBound,
                )
                assertEquals("actual=$actualNgDl unit=$unit", expectedLabels.getValue(unit), displayed)
            }
        }
    }

    @Test
    fun feminizingTestosteroneUpperBoundIsStrictlyLessThan50() {
        // Target reads "< 50 ng/dL": exactly 50 must be ABOVE, 49.9 must be IN_RANGE.
        assertEquals(
            CalibrationRangeStatus.ABOVE,
            calibrationRangeStatusForCanonical(BloodAnalyteKey.T, 50.0, HrtMode.FEMINIZING),
        )
        assertEquals(
            CalibrationRangeStatus.ABOVE,
            calibrationRangeStatus(BloodAnalyteKey.T, "50", BloodUnitKey.NG_DL, HrtMode.FEMINIZING),
        )
        assertEquals(
            CalibrationRangeStatus.IN_RANGE,
            calibrationRangeStatusForCanonical(BloodAnalyteKey.T, 49.9, HrtMode.FEMINIZING),
        )
        assertEquals(
            CalibrationRangeStatus.IN_RANGE,
            calibrationRangeStatus(BloodAnalyteKey.T, "49.9", BloodUnitKey.NG_DL, HrtMode.FEMINIZING),
        )

        val heroAt50 = buildMainE2Hero(
            entries = emptyList(),
            trendResult = PkTrendResult(
                currentConcentration = 50.0,
                previousDayConcentration = 50.0,
                dailyConcentrations = listOf(50.0, 50.0),
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
            ),
            displayUnit = BloodUnitKey.NG_DL,
            hormone = PkHormone.TESTOSTERONE,
            hrtMode = HrtMode.FEMINIZING,
        )
        assertEquals(
            HormoneRangeStatus.ABOVE,
            mainHeroRangeStatus(
                currentValue = heroAt50.currentValue,
                targetMin = heroAt50.targetMin,
                targetMax = heroAt50.targetMax,
                canonicalCurrentValue = heroAt50.canonicalCurrentValue,
                canonicalTarget = heroAt50.canonicalTarget,
            ),
        )
        val heroAt49Point9 = buildMainE2Hero(
            entries = emptyList(),
            trendResult = PkTrendResult(
                currentConcentration = 49.9,
                previousDayConcentration = 49.9,
                dailyConcentrations = listOf(49.9, 49.9),
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
            ),
            displayUnit = BloodUnitKey.NG_DL,
            hormone = PkHormone.TESTOSTERONE,
            hrtMode = HrtMode.FEMINIZING,
        )
        val status49Point9 = mainHeroRangeStatus(
            currentValue = heroAt49Point9.currentValue,
            targetMin = heroAt49Point9.targetMin,
            targetMax = heroAt49Point9.targetMax,
            canonicalCurrentValue = heroAt49Point9.canonicalCurrentValue,
            canonicalTarget = heroAt49Point9.canonicalTarget,
        )
        assertEquals(HormoneRangeStatus.IN_RANGE, status49Point9)
        assertEquals(
            "49.9",
            formatMainConcentrationValueForRangeBadge(
                value = heroAt49Point9.currentValue,
                displayUnit = BloodUnitKey.NG_DL,
                hormone = PkHormone.TESTOSTERONE,
                targetMin = heroAt49Point9.targetMin,
                targetMax = heroAt49Point9.targetMax,
                rangeStatus = status49Point9,
                isUpperBoundOnly = true,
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
