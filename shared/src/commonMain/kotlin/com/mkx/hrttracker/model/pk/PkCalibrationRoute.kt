package com.mkx.hrttracker.model.pk

import kotlin.math.exp

/**
 * Stable calibration route identity. Declaration order is the canonical order
 * used by every calibration map, result, and deterministic accumulation.
 *
 * This is deliberately separate from [PkRoute], which describes dose events
 * and also contains the mass-free PATCH_REMOVE event.
 */
enum class PkCalibrationRoute(val stableId: String) {
    INJECTION("injection"),
    PATCH("patch"),
    GEL("gel"),
    ORAL("oral"),
    SUBLINGUAL("sublingual");

    companion object {
        private val byStableId = entries.associateBy(PkCalibrationRoute::stableId)

        fun fromStableId(stableId: String): PkCalibrationRoute? = byStableId[stableId]
    }
}

/** Canonical contribution mapping shared by forward evaluation and calibration. */
fun PkRoute.calibrationRoute(): PkCalibrationRoute? {
    return when (this) {
        PkRoute.INJECTION -> PkCalibrationRoute.INJECTION
        PkRoute.PATCH_APPLY -> PkCalibrationRoute.PATCH
        PkRoute.PATCH_REMOVE -> null
        PkRoute.GEL -> PkCalibrationRoute.GEL
        PkRoute.ORAL -> PkCalibrationRoute.ORAL
        PkRoute.SUBLINGUAL -> PkCalibrationRoute.SUBLINGUAL
    }
}

fun PkDoseEvent.calibrationRoute(): PkCalibrationRoute? = route.calibrationRoute()

/**
 * Route-isolated exposure parameters. Values are log scales (beta), never raw
 * multiplicative scales. Exact zero entries are omitted canonically.
 */
@ConsistentCopyVisibility
data class PkPersonalParams private constructor(
    val routeLogScale: Map<PkCalibrationRoute, Double>,
) {
    fun logScaleFor(route: PkCalibrationRoute): Double = routeLogScale[route] ?: 0.0

    fun scaleFor(route: PkCalibrationRoute): Double {
        val beta = routeLogScale[route] ?: return 1.0
        return exp(beta)
    }

    companion object {
        private val Population = PkPersonalParams(routeLogScale = emptyMap())

        fun population(): PkPersonalParams = Population

        /** Canonical route order; exact-zero and absent entries are omitted. Null on a non-finite beta. */
        fun create(
            routeLogScale: Map<PkCalibrationRoute, Double> = emptyMap(),
        ): PkPersonalParams? {
            val canonical = linkedMapOf<PkCalibrationRoute, Double>()
            for (route in PkCalibrationRoute.entries) {
                val beta = routeLogScale[route] ?: continue
                if (!beta.isFinite()) return null
                if (beta == 0.0) continue
                val scale = exp(beta)
                if (!scale.isFinite() || scale <= 0.0) return null
                canonical[route] = beta
            }
            if (canonical.isEmpty()) return Population
            return PkPersonalParams(routeLogScale = canonical.toMap())
        }
    }
}
