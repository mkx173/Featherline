package com.mkx.hrttracker.util

import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.HormoneRangeStatus
import com.mkx.hrttracker.model.pk.PkHormone
import java.util.Locale
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToLong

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
    else -> 1
}

private fun roundToDecimals(value: Double, decimals: Int): Double {
    if (decimals <= 0) return value.roundToLong().toDouble()
    val scale = 10.0.pow(decimals)
    return (value * scale).roundToLong() / scale
}

private fun formatFixedDecimals(value: Double, decimals: Int): String {
    val rounded = roundToDecimals(value, decimals)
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
 * An estimated level as Home and the widget print it, their targets and changes included: whole
 * numbers where levels run to hundreds, else one decimal, always shown. ng/dL is both: estradiol's
 * target is 10.0–20.0 in it, testosterone's 300–1000.
 */
fun formatMainE2ConcentrationValue(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): String = formatFixedDecimals(value, mainConcentrationBaseDecimals(displayUnit, hormone))

/**
 * Formats [value] for display alongside a canonical [rangeStatus] badge. Uses the standard
 * display precision unless rounding would land on or across the printed target boundary and
 * visually contradict [rangeStatus] (for example, `299.6 ng/dL` marked Below beside a `300`
 * lower bound, or `2.96 ng/mL` beside `3.0`), in which case extra decimal places are added
 * so the printed number agrees with the canonical badge.
 */
fun formatMainConcentrationValueForRangeBadge(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
    targetMin: Double?,
    targetMax: Double?,
    rangeStatus: HormoneRangeStatus?,
    isUpperBoundOnly: Boolean = false,
): String {
    val baseDecimals = mainConcentrationBaseDecimals(displayUnit, hormone)
    if (rangeStatus == null || (targetMin == null && targetMax == null)) {
        return formatFixedDecimals(value, baseDecimals)
    }
    val printedMin = targetMin?.let { roundToDecimals(it, baseDecimals) }
    val printedMax = targetMax?.let { roundToDecimals(it, baseDecimals) }
    fun contradicts(rounded: Double): Boolean = when (rangeStatus) {
        HormoneRangeStatus.BELOW -> printedMin != null && rounded >= printedMin
        HormoneRangeStatus.ABOVE -> if (isUpperBoundOnly) {
            printedMax != null && rounded < printedMax
        } else {
            printedMax != null && rounded <= printedMax
        }

        HormoneRangeStatus.IN_RANGE ->
            (printedMin != null && rounded < printedMin) ||
                (printedMax != null && if (isUpperBoundOnly) rounded >= printedMax else rounded > printedMax)
    }
    for (extra in 0..2) {
        val decimals = baseDecimals + extra
        val rounded = roundToDecimals(value, decimals)
        if (!contradicts(rounded)) {
            return formatFixedDecimals(rounded, decimals)
        }
    }
    // If the rounded printed target bound itself crossed the value (e.g. exact 10.41 rounded
    // down to 10.4 while value is 10.403), show one extra decimal instead of noisy trailing digits.
    return formatFixedDecimals(value, baseDecimals + 1)
}

/**
 * Formats a converted lab reading in [preferredUnit], adding precision (up to 3 decimals)
 * if the standard converted rounding would visually contradict [rangeStatus] against the
 * printed target bounds.
 */
fun formatCalibrationConvertedValueForRangeBadge(
    value: Double,
    preferredUnit: BloodUnitKey,
    hormone: PkHormone,
    targetMin: Double?,
    targetMax: Double?,
    rangeStatus: HormoneRangeStatus?,
    isUpperBoundOnly: Boolean = false,
): String {
    val baseRounded = roundCalibrationConvertedValue(value)
    if (rangeStatus == null || (targetMin == null && targetMax == null)) {
        return formatCalibrationNumericValue(baseRounded)
    }
    val targetDecimals = mainConcentrationBaseDecimals(preferredUnit, hormone)
    val printedMin = targetMin?.let { roundToDecimals(it, targetDecimals) }
    val printedMax = targetMax?.let { roundToDecimals(it, targetDecimals) }
    fun contradicts(rounded: Double): Boolean = when (rangeStatus) {
        HormoneRangeStatus.BELOW -> printedMin != null && rounded >= printedMin
        HormoneRangeStatus.ABOVE -> if (isUpperBoundOnly) {
            printedMax != null && rounded < printedMax
        } else {
            printedMax != null && rounded <= printedMax
        }

        HormoneRangeStatus.IN_RANGE ->
            (printedMin != null && rounded < printedMin) ||
                (printedMax != null && if (isUpperBoundOnly) rounded >= printedMax else rounded > printedMax)
    }
    if (!contradicts(baseRounded)) {
        return formatCalibrationNumericValue(baseRounded)
    }
    val baseDecimals = when {
        value >= 100.0 -> 1
        value >= 1.0 -> 2
        else -> 3
    }
    for (decimals in (baseDecimals + 1)..3) {
        val rounded = roundToDecimals(value, decimals)
        if (!contradicts(rounded)) {
            return formatCalibrationNumericValue(rounded)
        }
    }
    return formatCalibrationNumericValue(roundToDecimals(value, (baseDecimals + 1).coerceAtMost(3)))
}
