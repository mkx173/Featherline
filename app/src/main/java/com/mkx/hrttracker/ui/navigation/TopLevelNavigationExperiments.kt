package com.mkx.hrttracker.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Runtime A/B switch for top-level tab navigation experiments.
 * Surfaced under the debug-only Diagnostics section in Settings.
 */
internal object TopLevelNavigationExperiments {
    /** Enables body swipe and horizontal slide transitions between top-level pages. */
    var bodySwipeAndSlideEnabled by mutableStateOf(false)
}
