package com.mkx.hrttracker.util

import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.HormoneRangeStatus
import com.mkx.hrttracker.model.pk.PkHormone
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.round

fun calibrationUnitLabel(unit: BloodUnitKey): String {
    return formatCalibrationUnitLabel(unit.storageValue)
}

fun formatCalibrationUnitLabel(unitSnapshot: String): String {
    return when (BloodUnitKey.fromStorageValue(unitSnapshot)) {
        BloodUnitKey.PG_ML -> "pg/mL"
        BloodUnitKey.PMOL_L -> "pmol/L"
        BloodUnitKey.NG_DL -> "ng/dL"
        BloodUnitKey.NMOL_L -> "nmol/L"
        BloodUnitKey.NG_ML -> "ng/mL"
        BloodUnitKey.MIU_L -> "mIU/L"
        BloodUnitKey.MIU_ML -> "mIU/mL"
        BloodUnitKey.IU_L -> "IU/L"
        null -> unitSnapshot
    }
}

fun formatCalibrationNumericValue(value: Double): String {
    return if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        value.toString()
    }
}

fun roundCalibrationConvertedValue(value: Double): Double = when {
    value >= 100.0 -> round(value * 10.0) / 10.0
    value >= 1.0 -> round(value * 100.0) / 100.0
    else -> round(value * 1000.0) / 1000.0
}

fun formatCalibrationConvertedValue(value: Double): String {
    return formatCalibrationNumericValue(roundCalibrationConvertedValue(value))
}

internal fun mainConcentrationBaseDecimals(
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): Int = when (displayUnit) {
    BloodUnitKey.PG_ML, BloodUnitKey.PMOL_L -> 0
    BloodUnitKey.NG_DL -> if (hormone == PkHormone.TESTOSTERONE) 0 else 1
    // Testosterone only: 5.54 ng/mL keeps the three digits 554 ng/dL has.
    BloodUnitKey.NG_ML -> 2
    else -> 1
}

// Half up on the decimal the number reads as, not on its binary value: 4.015 (401.5 ng/dL in
// ng/mL) is stored as 4.01499… and would round down where 401.5 rounds up.
private fun roundToDecimals(value: Double, decimals: Int): Double {
    if (!value.isFinite()) return value
    return BigDecimal(value.toString()).setScale(maxOf(decimals, 0), RoundingMode.HALF_UP).toDouble()
}

private fun formatFixedDecimals(value: Double, decimals: Int): String {
    val rounded = roundToDecimals(value, decimals).let { if (it == 0.0) 0.0 else it }
    return if (decimals <= 0) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.${decimals}f", rounded)
    }
}

/**
 * Rounds [value] to the base display precision used by [formatMainE2ConcentrationValue]
 * (whole numbers where levels run to hundreds, else one decimal).
 */
fun roundMainConcentrationValue(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): Double = roundToDecimals(value, mainConcentrationBaseDecimals(displayUnit, hormone))

/**
 * An estimated level as Home and the widget print it, their changes included: whole
 * numbers where levels run to hundreds, else one decimal, always shown. ng/dL is both: estradiol's
 * target is 10.0–20.0 in it, testosterone's 300–1000.
 */
fun formatMainE2ConcentrationValue(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): String = formatFixedDecimals(value, mainConcentrationBaseDecimals(displayUnit, hormone))

/**
 * The range badge for a number as it is printed. Round first, then compare: the target's ends are
 * rounded to the unit's decimals ([formatMainE2ConcentrationValue] prints them so), and the badge
 * is decided from those and [printedValue], so it always agrees with the numbers on screen. A value
 * within half a display step of an end takes the printed number's side: 299.6 ng/dL prints as 300
 * and is in range.
 */
fun printedRangeStatus(
    printedValue: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
    targetMin: Double?,
    targetMax: Double?,
): HormoneRangeStatus {
    val min = targetMin?.let { roundMainConcentrationValue(it, displayUnit, hormone) }
    val max = targetMax?.let { roundMainConcentrationValue(it, displayUnit, hormone) }
    return when {
        // A target with no lower end reads "< max", so max itself is above.
        max != null && (printedValue > max || (min == null && printedValue >= max)) -> HormoneRangeStatus.ABOVE
        min != null && printedValue < min -> HormoneRangeStatus.BELOW
        else -> HormoneRangeStatus.IN_RANGE
    }
}
