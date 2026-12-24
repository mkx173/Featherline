package com.mkx.hrttracker.model.bloodtest

import com.mkx.hrttracker.model.settings.HrtMode

enum class HormoneRangeStatus {
    BELOW,
    IN_RANGE,
    ABOVE,
}

/**
 * Reference target for a built-in hormone analyte, expressed in the analyte's
 * canonical unit (pg/mL for E2, ng/dL for T).
 */
sealed interface HormoneCanonicalTarget {
    data class Range(val low: Double, val high: Double) : HormoneCanonicalTarget
    data class UpperBound(val high: Double) : HormoneCanonicalTarget
}

private const val CANONICAL_BOUNDARY_EPSILON = 1e-9

/**
 * Classifies [canonicalValue] against this canonical target, independent of
 * display unit. [HormoneCanonicalTarget.Range] is inclusive (`[low, high]`);
 * [HormoneCanonicalTarget.UpperBound] is strictly less than (`< high`).
 *
 * Uses a tiny IEEE-754 epsilon so exact converted boundary values (such as
 * `734.2 pmol/L`, whose division by `3.671` yields `200.00000000000003 pg/mL`)
 * are not misclassified across the boundary.
 */
fun HormoneCanonicalTarget.classify(canonicalValue: Double): HormoneRangeStatus = when (this) {
    is HormoneCanonicalTarget.Range -> when {
        canonicalValue < low - CANONICAL_BOUNDARY_EPSILON -> HormoneRangeStatus.BELOW
        canonicalValue > high + CANONICAL_BOUNDARY_EPSILON -> HormoneRangeStatus.ABOVE
        else -> HormoneRangeStatus.IN_RANGE
    }

    is HormoneCanonicalTarget.UpperBound -> when {
        canonicalValue >= high - CANONICAL_BOUNDARY_EPSILON -> HormoneRangeStatus.ABOVE
        else -> HormoneRangeStatus.IN_RANGE
    }
}

/**
 * Mode-aware canonical hormone target shared by Home and blood tests so both
 * surfaces always agree on target labels and range status:
 * - [HrtMode.FEMINIZING]: E2 `100–200 pg/mL`, T `< 50 ng/dL`
 * - [HrtMode.MASCULINIZING]: T `300–1000 ng/dL`, E2 `null`
 */
fun canonicalTarget(
    analyteKey: BloodAnalyteKey,
    hrtMode: HrtMode,
): HormoneCanonicalTarget? = when (hrtMode) {
    HrtMode.FEMINIZING -> when (analyteKey) {
        BloodAnalyteKey.E2 -> HormoneCanonicalTarget.Range(low = 100.0, high = 200.0)
        BloodAnalyteKey.T -> HormoneCanonicalTarget.UpperBound(high = 50.0)
        else -> null
    }

    HrtMode.MASCULINIZING -> when (analyteKey) {
        BloodAnalyteKey.T -> HormoneCanonicalTarget.Range(low = 300.0, high = 1000.0)
        else -> null
    }
}
