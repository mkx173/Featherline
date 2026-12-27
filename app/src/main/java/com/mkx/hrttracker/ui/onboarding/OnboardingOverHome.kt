package com.mkx.hrttracker.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.createChildTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.mkx.hrttracker.ui.components.SeekableBack
import com.mkx.hrttracker.ui.components.follow
import com.mkx.hrttracker.ui.components.rememberSeekableBack
import com.mkx.hrttracker.ui.navigation.sharedAxisXEnterFadeEasing
import com.mkx.hrttracker.ui.navigation.sharedAxisXEnterTransition
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitFadeEasing
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitOffset
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitTransition
import com.mkx.hrttracker.ui.navigation.sharedAxisXSlideDistancePx
import com.mkx.hrttracker.ui.navigation.sharedAxisXSlideEasing
import com.mkx.hrttracker.ui.navigation.sharedAxisXTransitionDurationMillis

private const val ONBOARDING_STATE_KEY = "onboarding"

/** Onboarding leaving for Home. [motion] is whether onboarding shows, which a back gesture seeks. */
@Stable
internal class OnboardingLeave(val motion: SeekableBack<Boolean>) {
    // Doesn't wait for the write: a released gesture has to land, not come back until it's done.
    var isLeaving by mutableStateOf(false)
        private set
    // On to Home by the button, or back to it; a gesture always goes back. Changed only while
    // onboarding is in place or gone: partway, the page would stop short of its place.
    var isForward by mutableStateOf(false)
        private set

    /** Leaves once, storing it by [complete], whose write failing brings onboarding back. */
    fun start(forward: Boolean, complete: (onFailure: () -> Unit) -> Unit) {
        if (isLeaving) return
        isLeaving = true
        isForward = forward
        complete(::stay)
    }

    fun stay() {
        isLeaving = false
        // Failed before the first frame, it never moved, so it won't come back in place either.
        resetDirectionInPlace()
    }

    fun resetDirectionInPlace() {
        if (motion.isSettledAt(true)) isForward = false
    }

    fun reset() {
        isLeaving = false
        isForward = false
    }
}

/**
 * [home], and [onboarding] over it while [visible], one sliding out and fading as the other comes
 * in: forward as a page opens, or back as one pops, a back gesture's included ([OnboardingLeave]).
 */
@Composable
internal fun OnboardingOverHome(
    visible: Boolean,
    home: @Composable (Modifier) -> Unit,
    onboarding: @Composable (OnboardingLeave) -> Unit,
) {
    val motion = rememberSeekableBack(visible, label = "onboarding-overlay")
    val leave = remember(motion) { OnboardingLeave(motion) }
    // Its step, for when a write fails after it has slid out.
    val savedState = rememberSaveableStateHolder()
    // Stored as completed, it is over; a restored backup can bring it back, from the start.
    LaunchedEffect(visible) { if (visible) leave.stay() else savedState.removeState(ONBOARDING_STATE_KEY) }
    motion.follow(visible && !leave.isLeaving)
    val isInPlace = motion.isSettledAt(true)
    LaunchedEffect(isInPlace) { leave.resetDirectionInPlace() }
    // Over and out of sight, so it can come back as new. Out of sight with the write still going,
    // it keeps its direction: a failure brings it back the way it left.
    val isGone = !visible && motion.isSettledAt(false)
    LaunchedEffect(isGone) { if (isGone) leave.reset() }

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    home(Modifier.pageUnder(motion.transition, forward = !leave.isForward))
    motion.transition.AnimatedVisibility(
        visible = { it },
        modifier = Modifier.fillMaxSize(),
        enter = sharedAxisXEnterTransition(density, layoutDirection, forward = !leave.isForward),
        exit = sharedAxisXExitTransition(density, layoutDirection, forward = leave.isForward),
    ) {
        Box {
            savedState.SaveableStateProvider(ONBOARDING_STATE_KEY) { onboarding(leave) }
            if (leave.isLeaving) {
                // Over the page: a tap lands nowhere.
                Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
            }
        }
    }
}

/**
 * A page that stays composed under another, moving as the NavHost moves the one it leaves: it
 * slides out and fades as [over] shows the other, [forward] as under a page that opens, and comes
 * back as that one goes, a back gesture's seek included.
 */
@Composable
internal fun Modifier.pageUnder(over: Transition<Boolean>, forward: Boolean = true): Modifier {
    // A child transition: the seekable one's own animations can go back to their start once it ends.
    val shown = over.createChildTransition(label = "page-under") { !it }
    val offset by shown.animateFloat(
        transitionSpec = { tween(sharedAxisXTransitionDurationMillis, easing = sharedAxisXSlideEasing) },
        label = "page-under-offset",
    ) { if (it) 0f else 1f }
    val fade by shown.animateFloat(
        transitionSpec = {
            tween(
                durationMillis = sharedAxisXTransitionDurationMillis,
                easing = if (targetState) sharedAxisXEnterFadeEasing else sharedAxisXExitFadeEasing,
            )
        },
        label = "page-under-alpha",
    ) { if (it) 1f else 0f }
    val hiddenOffsetPx = sharedAxisXExitOffset(
        slideDistancePx = sharedAxisXSlideDistancePx(LocalDensity.current),
        forward = forward,
        layoutDirection = LocalLayoutDirection.current,
    )
    return graphicsLayer {
        translationX = offset * hiddenOffsetPx
        alpha = fade
    }
}
