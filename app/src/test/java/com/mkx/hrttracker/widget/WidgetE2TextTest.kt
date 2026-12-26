package com.mkx.hrttracker.widget

import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetE2TextTest {

    @Test
    fun valuesNearATargetEndPrintAtTheUnitsOwnDecimals() {
        val cases = listOf(
            Triple(299.6, BloodUnitKey.NG_DL, "T ~300 ng/dL"),
            Triple(299.6, BloodUnitKey.NG_ML, "T ~3.00 ng/mL"),
            Triple(300.0, BloodUnitKey.NMOL_L, "T ~10.4 nmol/L"),
            Triple(1000.1, BloodUnitKey.NG_DL, "T ~1000 ng/dL"),
        )
        for ((canonicalNgDl, unit, expected) in cases) {
            assertEquals(
                expected,
                formatWidgetHormoneText(
                    currentConcentration = canonicalNgDl,
                    concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                    displayUnit = unit,
                    hormone = PkHormone.TESTOSTERONE,
                ),
            )
        }
        assertEquals(
            "E2 ~100 pg/mL",
            formatWidgetE2Text(
                currentConcentration = 99.6,
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
                displayUnit = BloodUnitKey.PG_ML,
            ),
        )
        assertEquals(
            "E2 ~367 pmol/L",
            formatWidgetE2Text(
                currentConcentration = 100.0,
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
                displayUnit = BloodUnitKey.PMOL_L,
            ),
        )
    }
}
