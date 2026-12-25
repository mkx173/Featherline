package com.mkx.hrttracker.widget

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.HormoneCanonicalTarget
import com.mkx.hrttracker.model.bloodtest.canonicalTarget
import com.mkx.hrttracker.model.bloodtest.classify
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.util.formatMainConcentrationValueForRangeBadge
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetE2TextTest {

    @Test
    fun testosteroneNearTargetBoundariesMatchesHomeBoundaryAwarePrecision() {
        val cases = listOf(
            Triple(299.6, BloodUnitKey.NG_DL, "T ~299.6 ng/dL"),
            Triple(299.6, BloodUnitKey.NG_ML, "T ~2.996 ng/mL"),
            Triple(300.0, BloodUnitKey.NMOL_L, "T ~10.41 nmol/L"),
            Triple(301.0, BloodUnitKey.NMOL_L, "T ~10.44 nmol/L"),
            Triple(1000.1, BloodUnitKey.NG_DL, "T ~1000.1 ng/dL"),
        )
        val target = canonicalTarget(BloodAnalyteKey.T, HrtMode.MASCULINIZING) as HormoneCanonicalTarget.Range

        for ((canonicalNgDl, unit, expected) in cases) {
            val widgetText = formatWidgetHormoneText(
                currentConcentration = canonicalNgDl,
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                displayUnit = unit,
                hormone = PkHormone.TESTOSTERONE,
                hideReferenceRanges = false,
            )
            assertEquals("canonical=$canonicalNgDl unit=$unit", expected, widgetText)

            val homeValue = formatMainConcentrationValueForRangeBadge(
                value = BloodTestCatalog.fromCanonical(BloodAnalyteKey.T, canonicalNgDl, unit),
                displayUnit = unit,
                hormone = PkHormone.TESTOSTERONE,
                targetMin = BloodTestCatalog.fromCanonical(BloodAnalyteKey.T, target.low, unit),
                targetMax = BloodTestCatalog.fromCanonical(BloodAnalyteKey.T, target.high, unit),
                rangeStatus = target.classify(canonicalNgDl),
            )
            val widgetNumeric = widgetText.substringAfter("~").substringBefore(" ")
            assertEquals("Home vs widget for $canonicalNgDl in $unit", homeValue, widgetNumeric)
        }
    }

    @Test
    fun hideReferenceRangesFallsBackToBasePrecisionLikeHome() {
        assertEquals(
            "T ~300 ng/dL",
            formatWidgetHormoneText(
                currentConcentration = 299.6,
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                displayUnit = BloodUnitKey.NG_DL,
                hormone = PkHormone.TESTOSTERONE,
                hideReferenceRanges = true,
            ),
        )
        assertEquals(
            "T ~10.4 nmol/L",
            formatWidgetHormoneText(
                currentConcentration = 300.0,
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                displayUnit = BloodUnitKey.NMOL_L,
                hormone = PkHormone.TESTOSTERONE,
                hideReferenceRanges = true,
            ),
        )
        assertEquals(
            "T ~1000 ng/dL",
            formatWidgetHormoneText(
                currentConcentration = 1000.1,
                concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                displayUnit = BloodUnitKey.NG_DL,
                hormone = PkHormone.TESTOSTERONE,
                hideReferenceRanges = true,
            ),
        )
    }

    @Test
    fun estradiolNearTargetBoundariesMatchesHomeBoundaryAwarePrecision() {
        assertEquals(
            "E2 ~99.6 pg/mL",
            formatWidgetE2Text(
                currentConcentration = 99.6,
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
                displayUnit = BloodUnitKey.PG_ML,
                hideReferenceRanges = false,
            ),
        )
        assertEquals(
            "E2 ~367.1 pmol/L",
            formatWidgetE2Text(
                currentConcentration = 100.0,
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
                displayUnit = BloodUnitKey.PMOL_L,
                hideReferenceRanges = false,
            ),
        )
        assertEquals(
            "E2 ~100 pg/mL",
            formatWidgetE2Text(
                currentConcentration = 99.6,
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
                displayUnit = BloodUnitKey.PG_ML,
                hideReferenceRanges = true,
            ),
        )
    }
}
