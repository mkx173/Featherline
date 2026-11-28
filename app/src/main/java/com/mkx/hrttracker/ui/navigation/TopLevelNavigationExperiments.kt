package com.mkx.hrttracker.ui.navigation

/**
 * A/B switches for top-level navigation, set in code only (no in-app switch). Off is the shipped
 * behavior; flip one here to try its variant in a build.
 */
internal object TopLevelNavigationExperiments {
    /** Body swipe and horizontal slide transitions between top-level pages. */
    const val bodySwipeAndSlideEnabled = false
}
