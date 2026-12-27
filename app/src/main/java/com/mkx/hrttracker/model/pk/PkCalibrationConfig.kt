package com.mkx.hrttracker.model.pk

import kotlin.math.sqrt

/**
 * Open evidence constants for route calibration, per hormone: the
 * informative-signal floor (a lab whose modeled drug-attributable level is
 * below it has no usable log-residual), the log-observation-noise anchor and
 * the prior SD of a route's log scale. The floor is in the hormone's default
 * unit (pg/mL for estradiol, ng/dL for testosterone); its name stays.
 */
data class PkCalibrationConfig(
    val drugMinInformativePgml: Double,
    val rLog: Double,
    val routeLogScalePriorSd: Double = PkCalibrationDefaults.ROUTE_LOG_SCALE_PRIOR_SD,
) {
    init {
        require(drugMinInformativePgml.isFinite() && drugMinInformativePgml > 0.0)
        require(rLog.isFinite() && rLog > 0.0)
        require(routeLogScalePriorSd.isFinite() && routeLogScalePriorSd > 0.0)
    }

    companion object {
        /**
         * R_LOG = 0.0225 is ~15% log-SD from published assay CV plus the
         * collection-timing budget; D_min = 5 pg/mL of population
         * drug-attributable E2 for a lab to count as informative.
         */
        val Default = PkCalibrationConfig(drugMinInformativePgml = 5.0, rLog = 0.0225)

        /**
         * Provisional (2026-12-26), not fitted to data. R_LOG = 0.039 puts
         * the 20% within-person CV of total testosterone on the Student-t
         * scale, sqrt(R_LOG), as estradiol's 15% is; with nu = 4 the
         * likelihood's own log-SD is sqrt(2) times that, 28% (estradiol's
         * 21%). The prior SD 0.36 is the 37% between-person CV. The engine has no term for
         * a person's own testosterone, so a fitted scale absorbs it; the floor
         * of 100 ng/dL keeps out the results where it would be most of the
         * modeled level.
         */
        val Testosterone = PkCalibrationConfig(
            drugMinInformativePgml = 100.0,
            rLog = 0.039,
            routeLogScalePriorSd = 0.36,
        )

        /** Every fit of [hormone] is solved and rendered with this one. */
        fun forHormone(hormone: PkHormone): PkCalibrationConfig = when (hormone) {
            PkHormone.ESTRADIOL -> Default
            PkHormone.TESTOSTERONE -> Testosterone
        }
    }
}

/** Solver and warning constants that do not depend on open field evidence. */
object PkCalibrationDefaults {
    const val STUDENT_T_NU = 4.0

    /** Estradiol's; testosterone's is on its [PkCalibrationConfig]. */
    const val ROUTE_LOG_SCALE_PRIOR_SD = 0.30

    /**
     * A lab supports route r when its population share d_ir/D_i is at least
     * this value. Only routes with a supporting lab are fitted and applied;
     * the rest stay at population.
     */
    const val PROMOTION_SUPPORT_SHARE_MIN = 0.2

    /** Warn-only thresholds: each adds a warning reason to the route row. */
    const val MIN_SUPPORTING_LABS_FOR_EXTREME_SCALE = 3
    const val EXTREME_SCALE_CORE_MIN = 0.5
    const val EXTREME_SCALE_CORE_MAX = 2.0
    const val DRUG_SIGNAL_LOG_RANGE_MIN = 0.6931471805599453
    const val ROUTE_LOG_SCALE_POSTERIOR_SD_MAX_FOR_FULL_CALIBRATION = 0.20
    const val ROBUST_RMSE_GATE_FACTOR = 2.0
    const val OUTLIER_WEIGHT_MIN = 0.25

    /** The RMSE warning threshold scales with the observation-noise model. */
    fun robustRmseLogMaxForPromotion(rLog: Double): Double =
        ROBUST_RMSE_GATE_FACTOR * sqrt(rLog)

    const val GLOBAL_SEARCH_NUMERIC_GUARD_ABS_BETA = 20.0

    /**
     * 1-D stationary-point scan step in log scale. The scan only brackets
     * sign changes of the restricted gradient (bisection refines each to
     * 1e-12), and the Student-t features it must resolve are at least
     * sqrt(R_LOG) ~ 0.15 wide, so 0.01 loses nothing. At 1e-3 the scan was
     * the whole solve: 5 s for 20 labs on five routes on a Galaxy S20.
     */
    const val GRID_STEP_LOG = 1e-2
    const val GRID_MIN_NODES = 16
    const val STATIONARY_ROOT_BETA_ABS_TOL = 1e-12
    const val STATIONARY_ROOT_MAX_EVAL = 200

    /** Joint multi-start damped Newton. */
    const val JOINT_GRAD_TOL = 1e-10
    const val JOINT_STEP_TOL = 1e-12
    const val JOINT_MAX_ITER = 100
    const val JOINT_MODE_DISTINCT_TOL = 1e-6
    const val JOINT_MODE_NUMERIC_TOL = 1e-9
    const val JOINT_STEP_EXIT_GRAD_TOL = 1e-6

    const val BAND_GH_NODES = 32
    const val BAND_ROOT_X_ABS_TOL = 1e-8
    const val BAND_ROOT_CDF_TOL = 1e-8
    const val BAND_ROOT_MAX_EVAL = 200
    const val BAND_ROOT_INITIAL_HALF_WIDTH_LOG = 1.0
    const val BAND_ROOT_MAX_HALF_WIDTH_LOG = 64.0

    /** Usual multiplicative range per route; outside it the row warns. */
    val DISPLAY_SCALE_CAP_BY_ROUTE: Map<PkCalibrationRoute, ClosedFloatingPointRange<Double>> =
        mapOf(
            PkCalibrationRoute.INJECTION to 0.5..2.0,
            PkCalibrationRoute.PATCH to 0.5..2.0,
            PkCalibrationRoute.GEL to 0.25..3.0,
            PkCalibrationRoute.ORAL to 0.5..2.0,
            PkCalibrationRoute.SUBLINGUAL to 0.25..3.0,
        )
}
