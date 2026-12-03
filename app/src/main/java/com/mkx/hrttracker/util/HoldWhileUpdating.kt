package com.mkx.hrttracker.util

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A held [value], whether its screen shows the updating indicator, and the
 * [latest] value, newer than [value] only through a hold.
 */
data class Held<T>(val value: T, val isUpdating: Boolean, val latest: T = value)

/** Long enough for the indicator to slide fully in before it leaves. */
const val UPDATING_MIN_HOLD_MILLIS = 400L

// A read or write of a picked folder or file that is still running after this long shows
// its sheet, with Cancel: local storage answers well inside it, a cloud provider may not.
const val SLOW_IO_SHEET_DELAY_MILLIS = 1_000L

// A button's spinner shows only once its work has run this long: the same second.
const val SLOW_SPINNER_DELAY_MILLIS = SLOW_IO_SHEET_DELAY_MILLIS

/**
 * Keeps the last settled value on screen while [isUpdating] says a newer one
 * is being worked out, then releases the newest value once it settles, no
 * sooner than [minHoldMillis] after the screen was [visible] with the hold.
 * The values in between never show, and the content changes together with
 * the indicator leaving.
 *
 * Through a hold [Held.latest] carries the newest value, so a screen can hold
 * only the part that is re-solving (an estimate) and show the rest (a dose
 * list, a lab list) at once.
 *
 * The consumers collect while their screen is covered, and a save from a
 * pushed screen starts the hold before the pop back. Timed from the start of
 * the hold, it would be spent by the time the screen shows the indicator. A
 * value that settles while the screen is hidden is released at once: the
 * screen comes back to it without an indicator.
 *
 * [settled] is what the consumer already shows, so an update in flight when
 * collection starts holds that instead of passing intermediate values
 * through. Without one there is nothing to hold, so updating values are
 * dropped and the consumer keeps its loading state until the first settled
 * value.
 */
fun <T : Any> Flow<T>.holdWhileUpdating(
    visible: StateFlow<Boolean>,
    minHoldMillis: Long = UPDATING_MIN_HOLD_MILLIS,
    settled: T? = null,
    isUpdating: (T) -> Boolean,
): Flow<Held<T>> = channelFlow {
    var settled: T? = settled
    var minHold: Job? = null
    collectLatest { value ->
        val shown = settled
        if (isUpdating(value)) {
            if (shown != null) {
                if (minHold == null) minHold = launch {
                    visible.first { it }
                    delay(minHoldMillis)
                }
                send(Held(shown, isUpdating = true, latest = value))
            }
        } else {
            if (!visible.value) {
                // Nobody saw it. Dropped before the join, so a newer update that
                // cancels the join starts a hold of its own.
                minHold?.cancel()
                minHold = null
            }
            // A newer value cancels this wait and waits out the same hold.
            minHold?.join()
            minHold = null
            settled = value
            send(Held(value, isUpdating = false))
        }
    }
}
