package com.mkx.hrttracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import com.mkx.hrttracker.util.UPDATING_MIN_HOLD_MILLIS
import kotlinx.coroutines.delay

/**
 * [active], held on screen for at least [minimumMillis] once it turns true: work
 * often ends in a few ms, and a spinner or a "Syncing…" line that flashes for one
 * frame reads as a glitch. UI timing only; the work itself isn't held, so a caller
 * that guards taps on the work should guard on this value too.
 */
@Composable
fun rememberShownAtLeast(active: Boolean, minimumMillis: Long = UPDATING_MIN_HOLD_MILLIS): Boolean {
    var shown by remember { mutableStateOf(false) }
    var startedAtMillis by remember { mutableLongStateOf(-1L) }
    // Set during composition too: the effect may be cancelled before its first frame.
    if (active) shown = true
    LaunchedEffect(active) {
        // Frame time, which the test clock drives together with delay().
        if (active) {
            startedAtMillis = -1L
            startedAtMillis = withFrameMillis { it }
        } else if (shown) {
            val nowMillis = withFrameMillis { it }
            val elapsed = if (startedAtMillis < 0L) 0L else nowMillis - startedAtMillis
            delay(minimumMillis - elapsed)
            shown = false
        }
    }
    return shown
}
