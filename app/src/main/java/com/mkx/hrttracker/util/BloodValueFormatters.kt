package com.mkx.hrttracker.util

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.HormoneCanonicalTarget
import com.mkx.hrttracker.model.bloodtest.HormoneRangeStatus
import com.mkx.hrttracker.model.bloodtest.classify
import com.mkx.hrttracker.model.pk.PkHormone
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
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

private const val TARGET_PRECISION_EPSILON = 1e-6
private const val TARGET_MAX_DECIMALS = 4
private const val RANGE_BADGE_MAX_DECIMALS = 4

private fun roundToDecimals(value: Double, decimals: Int): Double {
    if (decimals <= 0) return value.roundToLong().toDouble()
    val scale = 10.0.pow(decimals)
    return (value * scale).roundToLong() / scale
}

private fun floorToDecimals(value: Double, decimals: Int): Double {
    if (decimals <= 0) return floor(value)
    val scale = 10.0.pow(decimals)
    return floor(value * scale) / scale
}

private fun ceilToDecimals(value: Double, decimals: Int): Double {
    if (decimals <= 0) return ceil(value)
    val scale = 10.0.pow(decimals)
    return ceil(value * scale) / scale
}

private fun formatFixedDecimals(value: Double, decimals: Int): String {
    val rounded = roundToDecimals(value, decimals).let { if (it == 0.0) 0.0 else it }
    return if (decimals <= 0) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.${decimals}f", rounded)
    }
}

internal fun targetConcentrationDecimals(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): Int {
    val baseDecimals = mainConcentrationBaseDecimals(displayUnit, hormone)
    for (decimals in baseDecimals..TARGET_MAX_DECIMALS) {
        if (abs(value - roundToDecimals(value, decimals)) <= TARGET_PRECISION_EPSILON) {
            return decimals
        }
    }
    return TARGET_MAX_DECIMALS
}

/**
 * Rounds a converted reference-target boundary to the exact decimal value printed by
 * [formatTargetConcentrationValue], preserving enough precision so the displayed bound
 * matches the canonical target (for example `10.41`, `1.735`, `367.1`, `734.2`).
 */
fun roundTargetConcentrationValue(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): Double = roundToDecimals(value, targetConcentrationDecimals(value, displayUnit, hormone))

/**
 * Formats one end of a reference target in [displayUnit]. Uses at least the base display
 * precision of [formatMainE2ConcentrationValue] and preserves additional significant
 * decimals when unit conversion produces an exact fractional boundary such as `10.41`
 * or `<1.735` nmol/L or `367.1–734.2` pmol/L.
 */
fun formatTargetConcentrationValue(
    value: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): String = formatFixedDecimals(value, targetConcentrationDecimals(value, displayUnit, hormone))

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

private fun contradictsRangeBadge(
    rounded: Double,
    printedMin: Double?,
    printedMax: Double?,
    rangeStatus: HormoneRangeStatus,
    isUpperBoundOnly: Boolean,
): Boolean = when (rangeStatus) {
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

private fun adjustTowardRangeBadge(
    value: Double,
    decimals: Int,
    printedMin: Double?,
    printedMax: Double?,
    rangeStatus: HormoneRangeStatus,
    isUpperBoundOnly: Boolean,
): Double {
    val step = 10.0.pow(-decimals)
    return when (rangeStatus) {
        HormoneRangeStatus.BELOW -> {
            val floored = floorToDecimals(value, decimals)
            if (printedMin != null && floored >= printedMin) {
                roundToDecimals(printedMin - step, decimals)
            } else {
                floored
            }
        }

        HormoneRangeStatus.ABOVE -> {
            val ceiled = ceilToDecimals(value, decimals)
            when {
                printedMax == null -> ceiled
                isUpperBoundOnly && ceiled < printedMax -> printedMax
                !isUpperBoundOnly && ceiled <= printedMax -> roundToDecimals(printedMax + step, decimals)
                else -> ceiled
            }
        }

        HormoneRangeStatus.IN_RANGE -> {
            var adjusted = roundToDecimals(value, decimals)
            if (printedMin != null && adjusted < printedMin) {
                adjusted = ceilToDecimals(value, decimals)
                if (adjusted < printedMin) {
                    adjusted = printedMin
                }
            }
            if (printedMax != null) {
                if (isUpperBoundOnly && adjusted >= printedMax) {
                    adjusted = floorToDecimals(value, decimals)
                    if (adjusted >= printedMax) {
                        adjusted = roundToDecimals(printedMax - step, decimals)
                    }
                } else if (!isUpperBoundOnly && adjusted > printedMax) {
                    adjusted = floorToDecimals(value, decimals)
                    if (adjusted > printedMax) {
                        adjusted = printedMax
                    }
                }
            }
            adjusted
        }
    }
}

/**
 * Formats [value] for display alongside a canonical [rangeStatus] badge. Uses the standard
 * display precision unless rounding would land on or across the printed target boundary
 * ([formatTargetConcentrationValue]) and visually contradict [rangeStatus] (for example,
 * `299.6 ng/dL` marked Below beside `300`, or `300 ng/dL` marked In range beside `10.41`
 * nmol/L), in which case extra decimal places are added so the printed number agrees with
 * the canonical badge and target.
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
    val printedMin = targetMin?.let { roundTargetConcentrationValue(it, displayUnit, hormone) }
    val printedMax = targetMax?.let { roundTargetConcentrationValue(it, displayUnit, hormone) }
    for (decimals in baseDecimals..RANGE_BADGE_MAX_DECIMALS) {
        val rounded = roundToDecimals(value, decimals)
        if (!contradictsRangeBadge(rounded, printedMin, printedMax, rangeStatus, isUpperBoundOnly)) {
            return formatFixedDecimals(rounded, decimals)
        }
    }
    val adjusted = adjustTowardRangeBadge(
        value = value,
        decimals = RANGE_BADGE_MAX_DECIMALS,
        printedMin = printedMin,
        printedMax = printedMax,
        rangeStatus = rangeStatus,
        isUpperBoundOnly = isUpperBoundOnly,
    )
    return formatFixedDecimals(adjusted, RANGE_BADGE_MAX_DECIMALS)
}

/**
 * Formats a canonical concentration in [displayUnit] using the same boundary-aware
 * precision as Home when [canonicalTarget] is active, or base precision when null.
 */
fun formatMainConcentrationValueForTarget(
    canonicalValue: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
    canonicalTarget: HormoneCanonicalTarget?,
): String {
    val analyteKey = when (hormone) {
        PkHormone.ESTRADIOL -> BloodAnalyteKey.E2
        PkHormone.TESTOSTERONE -> BloodAnalyteKey.T
    }
    val displayValue = BloodTestCatalog.fromCanonical(analyteKey, canonicalValue, displayUnit)
    if (canonicalTarget == null) {
        return formatMainE2ConcentrationValue(displayValue, displayUnit, hormone)
    }
    val targetMin = when (canonicalTarget) {
        is HormoneCanonicalTarget.Range -> BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = canonicalTarget.low,
            unit = displayUnit,
        )

        is HormoneCanonicalTarget.UpperBound -> null
    }
    val targetMax = when (canonicalTarget) {
        is HormoneCanonicalTarget.Range -> BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = canonicalTarget.high,
            unit = displayUnit,
        )

        is HormoneCanonicalTarget.UpperBound -> BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = canonicalTarget.high,
            unit = displayUnit,
        )
    }
    return formatMainConcentrationValueForRangeBadge(
        value = displayValue,
        displayUnit = displayUnit,
        hormone = hormone,
        targetMin = targetMin,
        targetMax = targetMax,
        rangeStatus = canonicalTarget.classify(canonicalValue),
        isUpperBoundOnly = canonicalTarget is HormoneCanonicalTarget.UpperBound,
    )
}

/**
 * Formats a converted lab reading in [preferredUnit], adding precision (up to 4 decimals,
 * with directed rounding as a final safeguard) if standard converted rounding would
 * visually contradict [rangeStatus] against the printed target bounds.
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
    val printedMin = targetMin?.let { roundTargetConcentrationValue(it, preferredUnit, hormone) }
    val printedMax = targetMax?.let { roundTargetConcentrationValue(it, preferredUnit, hormone) }
    if (!contradictsRangeBadge(baseRounded, printedMin, printedMax, rangeStatus, isUpperBoundOnly)) {
        return formatCalibrationNumericValue(baseRounded)
    }
    val baseDecimals = when {
        value >= 100.0 -> 1
        value >= 1.0 -> 2
        else -> 3
    }
    for (decimals in (baseDecimals + 1)..RANGE_BADGE_MAX_DECIMALS) {
        val rounded = roundToDecimals(value, decimals)
        if (!contradictsRangeBadge(rounded, printedMin, printedMax, rangeStatus, isUpperBoundOnly)) {
            return formatCalibrationNumericValue(rounded)
        }
    }
    val adjusted = adjustTowardRangeBadge(
        value = value,
        decimals = RANGE_BADGE_MAX_DECIMALS,
        printedMin = printedMin,
        printedMax = printedMax,
        rangeStatus = rangeStatus,
        isUpperBoundOnly = isUpperBoundOnly,
    )
    return formatCalibrationNumericValue(adjusted)
}
