package com.mkx.hrttracker.model.bloodtest

import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkTrendResult
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.calibration.CalibrationRangeStatus
import com.mkx.hrttracker.ui.calibration.calibrationRangeStatus
import com.mkx.hrttracker.ui.calibration.calibrationRangeStatusForCanonical
import com.mkx.hrttracker.ui.main.buildMainE2Hero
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
}
