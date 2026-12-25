package com.mkx.hrttracker.widget

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.canonicalTarget
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.util.calibrationUnitLabel
import com.mkx.hrttracker.util.formatMainConcentrationValueForTarget

internal fun formatWidgetE2Text(
    currentConcentration: Double,
    concentrationUnit: PkConcentrationUnit,
    displayUnit: BloodUnitKey,
    hideReferenceRanges: Boolean = false,
): String = formatWidgetHormoneText(
    currentConcentration = currentConcentration,
    concentrationUnit = concentrationUnit,
    displayUnit = displayUnit,
    hormone = PkHormone.ESTRADIOL,
    hideReferenceRanges = hideReferenceRanges,
)

internal fun formatWidgetHormoneText(
    currentConcentration: Double,
    concentrationUnit: PkConcentrationUnit,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
    hideReferenceRanges: Boolean = false,
    hrtMode: HrtMode = when (hormone) {
        PkHormone.ESTRADIOL -> HrtMode.FEMINIZING
        PkHormone.TESTOSTERONE -> HrtMode.MASCULINIZING
    },
): String {
    val analyte = when (hormone) {
        PkHormone.ESTRADIOL -> BloodAnalyteKey.E2
        PkHormone.TESTOSTERONE -> BloodAnalyteKey.T
    }
    val prefix = when (hormone) {
        PkHormone.ESTRADIOL -> "E2"
        PkHormone.TESTOSTERONE -> "T"
    }
    val canonical = when (hormone) {
        PkHormone.ESTRADIOL -> when (concentrationUnit) {
            PkConcentrationUnit.PG_PER_ML -> currentConcentration
            PkConcentrationUnit.PMOL_PER_L -> BloodTestCatalog.toCanonical(
                BloodAnalyteKey.E2,
                currentConcentration,
                BloodUnitKey.PMOL_L,
            )

            PkConcentrationUnit.NG_PER_DL -> BloodTestCatalog.toCanonical(
                BloodAnalyteKey.E2,
                currentConcentration,
                BloodUnitKey.NG_DL,
            )

            PkConcentrationUnit.NG_PER_ML -> currentConcentration * 1_000.0
            PkConcentrationUnit.NMOL_PER_L -> BloodTestCatalog.toCanonical(
                BloodAnalyteKey.E2,
                currentConcentration * 1_000.0,
                BloodUnitKey.PMOL_L,
            )
        }

        PkHormone.TESTOSTERONE -> when (concentrationUnit) {
            PkConcentrationUnit.NG_PER_DL -> currentConcentration
            PkConcentrationUnit.NG_PER_ML -> BloodTestCatalog.toCanonical(
                BloodAnalyteKey.T,
                currentConcentration,
                BloodUnitKey.NG_ML,
            )

            PkConcentrationUnit.NMOL_PER_L -> BloodTestCatalog.toCanonical(
                BloodAnalyteKey.T,
                currentConcentration,
                BloodUnitKey.NMOL_L,
            )

            PkConcentrationUnit.PG_PER_ML -> currentConcentration / 10.0
            PkConcentrationUnit.PMOL_PER_L -> BloodTestCatalog.toCanonical(
                BloodAnalyteKey.T,
                currentConcentration / 1_000.0,
                BloodUnitKey.NMOL_L,
            )
        }
    }
    val resolvedDisplayUnit = displayUnit.takeIf { BloodTestCatalog.isUnitAllowed(analyte, it) }
        ?: BloodTestCatalog.canonicalUnitFor(analyte)
    val target = if (hideReferenceRanges) {
        null
    } else {
        canonicalTarget(analyteKey = analyte, hrtMode = hrtMode)
    }
    val formatted = formatMainConcentrationValueForTarget(
        canonicalValue = canonical,
        displayUnit = resolvedDisplayUnit,
        hormone = hormone,
        canonicalTarget = target,
    )
    return "$prefix ~$formatted ${calibrationUnitLabel(resolvedDisplayUnit)}"
}

// The widest realistic E2 label for a unit — a 4-digit value. Rendered invisibly behind the
// live value to reserve a fixed-width slot, so the large widget's progress bar (which shares the
// top row) keeps a constant length instead of jumping as the live value shrinks/grows. The
// integer units (pg/mL, pmol/L) top out around 4 digits and the decimal units format shorter, so
// a 4-digit integer covers them; digits are equal-advance, so 8888 covers any such value. A value
// next to a target boundary carries extra decimals ("T ~1000.1 ng/dL") and can be wider: the slot
// then grows for it, and largeHeaderFitsRoomyGap measures the live text too.
// Keep the "E2 ~<n> <unit>" shape in sync with formatWidgetE2Text above.
internal fun widgetE2PlaceholderText(displayUnit: BloodUnitKey): String =
    "E2 ~8888 ${calibrationUnitLabel(displayUnit)}"

internal fun widgetHormonePlaceholderText(
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): String = when (hormone) {
    PkHormone.ESTRADIOL -> widgetE2PlaceholderText(displayUnit)
    PkHormone.TESTOSTERONE -> "T ~8888 ${calibrationUnitLabel(displayUnit)}"
}

