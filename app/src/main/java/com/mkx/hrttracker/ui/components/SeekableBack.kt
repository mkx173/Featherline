package com.mkx.hrttracker.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch

/**
 * A transition that a back gesture seeks, as the app's subpages do (NavHost's predictive back):
 * [follow] takes it to the state shown, and [BackHandler] toward where Back goes as it is drawn.
 */
internal class SeekableBack<S : Any>(val state: SeekableTransitionState<S>, val transition: Transition<S>) {
    // While a gesture is drawn: where it goes, and how far.
    var seekingTo by mutableStateOf<S?>(null)
    var progress by mutableFloatStateOf(0f)
    // Where a released gesture went: held until the transition has landed, whatever is shown meanwhile.
    var released by mutableStateOf<S?>(null)

    /** At [value] and going nowhere: turned back partway, a transition's current state alone is already it. */
    fun isSettledAt(value: S): Boolean = state.currentState == value && state.targetState == value
}

@Composable
internal fun <S : Any> rememberSeekableBack(initial: S, label: String): SeekableBack<S> {
    val state = remember { SeekableTransitionState(initial) }
    val transition = rememberTransition(state, label)
    return remember(transition) { SeekableBack(state, transition) }
}

/** To [target], or where a gesture says; returns where it is going. */
@Composable
internal fun <S : Any> SeekableBack<S>.follow(target: S): S {
    val seekingTo = seekingTo
    val to = released ?: target
    if (seekingTo != null) {
        LaunchedEffect(seekingTo) { snapshotFlow { progress }.collect { state.seekTo(it, seekingTo) } }
    } else {
        LaunchedEffect(to) {
            if (state.currentState == to && state.targetState != to) {
                // Let go of: back the way it came, then there, as NavHost does.
                val totalMillis = transition.totalDurationNanos / 1_000_000
                animate(state.fraction, 0f, animationSpec = tween((state.fraction * totalMillis).toInt())) { value, _ ->
                    if (value > 0f) launch { state.seekTo(value) }
                }
                state.snapTo(to)
            } else {
                state.animateTo(to)
            }
            released = null
        }
    }
    return to
}

/**
 * Back toward [backTo], the transition following the gesture as it is drawn; released, [onBack]
 * runs once and the transition finishes there. Null: no handler, so Back is the window's own.
 * Below Android 14, or from a Back key, the same with no progress.
 */
@Composable
internal fun <S : Any> SeekableBack<S>.BackHandler(backTo: S?, onBack: () -> Unit) {
    val isIdle = released == null && state.currentState == state.targetState
    PredictiveBackHandler(enabled = backTo != null && isIdle) { events ->
        // A second Back before this one turned off: it has gone already.
        if (backTo == null || released != null) return@PredictiveBackHandler events.collect {}
        try {
            events.collect { event ->
                progress = event.progress
                seekingTo = backTo
            }
        } finally {
            seekingTo = null
        }
        released = backTo
        onBack()
    }
}
