/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Forked from androidx.compose.material3 1.5.0 ScrollField.kt. Changes: a wheel stops at its
// ends unless it wraps, a fling carries over several items, a tapped item shows no ripple (as in
// 1.6.0-alpha02), and items scale and fade with their distance from the center instead of
// switching text styles.
package com.mkx.hrttracker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val WrappingPageCount = 100_000

/**
 * A wrapping wheel's cap on items per fling, only to keep page arithmetic in range; a wheel with
 * ends is capped by its ends. The fling itself decides how far to go.
 */
private const val WrappingFlingItems = 1_000

/** How hard the content resists a pull past a wheel's ends; iOS's rubber-band constant. */
private const val RubberBand = 0.55f

/**
 * A wheel's position. A wheel that wraps sits on a long run of pages and shows page % itemCount;
 * one that doesn't has a page per option, so page and option are the same number.
 */
@Stable
class ScrollFieldState internal constructor(
    internal val pagerState: PagerState,
    val itemCount: Int,
    val wraps: Boolean,
) {
    init {
        require(itemCount > 0) { "itemCount must be greater than 0" }
    }

    /** The option nearest the center right now. */
    val selectedOption: Int
        get() = pagerState.currentPage % itemCount

    /** The option a scroll in progress will settle on; [selectedOption] at rest. */
    val targetOption: Int
        get() = pagerState.targetPage % itemCount

    val isScrollInProgress: Boolean
        get() = pagerState.isScrollInProgress

    /** Set while code, not a finger, moves the wheel, so the move does not tick. */
    internal var isMovedByCode by mutableStateOf(false)
        private set

    suspend fun scrollToOption(option: Int) = movedByCode { pagerState.scrollToPage(pageFor(option)) }

    suspend fun animateScrollToOption(option: Int) = movedByCode { animateToPage(pageFor(option)) }

    internal suspend fun animateToPage(page: Int, spec: AnimationSpec<Float> = spring()) =
        movedByCode { pagerState.animateScrollToPage(page, animationSpec = spec) }

    private suspend fun movedByCode(move: suspend () -> Unit) {
        isMovedByCode = true
        try {
            move()
        } finally {
            isMovedByCode = false
        }
    }

    /** A wrapping wheel takes the short way round: 59 to 0 is one step forward. */
    private fun pageFor(option: Int): Int {
        val page = pagerState.currentPage
        var diff = option.coerceIn(0, itemCount - 1) - page % itemCount
        if (wraps) {
            if (diff > itemCount / 2) diff -= itemCount
            if (diff < -itemCount / 2) diff += itemCount
        }
        return page + diff
    }
}

@Composable
fun rememberScrollFieldState(
    itemCount: Int,
    initialOption: Int = 0,
    wraps: Boolean = false,
): ScrollFieldState {
    val option = initialOption.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    val initialPage = if (wraps) {
        WrappingPageCount / 2 - (WrappingPageCount / 2) % itemCount + option
    } else {
        option
    }
    val pagerState = rememberPagerState(initialPage = initialPage) {
        if (wraps) WrappingPageCount else itemCount
    }
    return remember(pagerState, itemCount, wraps) { ScrollFieldState(pagerState, itemCount, wraps) }
}

/** Material 3 1.5.0's ScrollField tokens. */
object ScrollFieldDefaults {
    /** The selected item with the ones above and below partly showing. */
    val FieldHeight: Dp = 120.dp

    /** An item's slot, and the distance between item centers. */
    val ItemHeight: Dp = 52.dp
}

/**
 * A vertical wheel of [ScrollFieldState.itemCount] options. [item] draws an option as selected,
 * in [LocalContentColor] (M3 sets it in displayLargeEmphasized). The field sets M3's colors and
 * scales the item toward M3's unselected size as it moves away from the center. Scaling one
 * style, where M3 switches between two, keeps a scroll from re-laying out the text every frame.
 *
 * @param optionDescription what TalkBack reads for an option; match the text [item] draws.
 */
@Composable
fun ScrollField(
    state: ScrollFieldState,
    contentDescription: String?,
    optionDescription: (option: Int) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    itemHeight: Dp = ScrollFieldDefaults.ItemHeight,
    // A step above a dialog's surfaceContainerHigh, where the wheels sit.
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    item: @Composable (option: Int) -> Unit,
) {
    val pagerState = state.pagerState
    val interactionSource = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val shape = MaterialTheme.shapes.large
    val lastPage = if (state.wraps) WrappingPageCount - 1 else state.itemCount - 1
    val haptic = LocalHapticFeedback.current
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // M3's unselected item is displayMedium, its selected one displayLargeEmphasized: 45 to 57 sp.
    val selectedColor = MaterialTheme.colorScheme.onSurface
    val unselectedColor = MaterialTheme.colorScheme.outline
    val neighborScale = MaterialTheme.typography.let {
        it.displayMedium.fontSize.value / it.displayLargeEmphasized.fontSize.value
    }
    val overscroll = if (state.wraps) null else rememberRubberBandOverscroll(spring)

    // A tick as each item reaches the center under a drag or the fling after it, as the
    // ruler in ActualAmountCard does; a move made by code stays quiet.
    LaunchedEffect(state, haptic) {
        snapshotFlow { pagerState.currentPage }
            .drop(1)
            .collect {
                if (pagerState.isScrollInProgress && !state.isMovedByCode) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                }
            }
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(containerColor, shape)
            .indication(interactionSource, ripple())
            .onKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = when (event.key) {
                    Key.DirectionDown -> 1
                    Key.DirectionUp -> -1
                    else -> return@onKeyEvent false
                }
                val next = (pagerState.targetPage + step).coerceIn(0, lastPage)
                scope.launch { state.animateToPage(next, spring) }
                true
            }
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .clearAndSetSemantics {
                contentDescription?.let { this.contentDescription = it }
                stateDescription = optionDescription(state.targetOption)
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = pagerState.targetPage.toFloat(),
                    range = 0f..lastPage.toFloat(),
                    steps = (lastPage - 1).coerceAtLeast(0),
                )
                if (enabled) {
                    setProgress { value ->
                        val page = value.roundToInt().coerceIn(0, lastPage)
                        if (page == pagerState.targetPage) return@setProgress false
                        scope.launch { state.animateToPage(page, spring) }
                        true
                    }
                }
            }
            .alpha(if (enabled) 1f else 0.38f),
    ) {
        // Padding of half the leftover height on each side puts any page, the first and last
        // included, in the middle when it snaps.
        val padding = ((maxHeight - itemHeight) / 2).coerceAtLeast(0.dp)
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = padding),
            pageSize = PageSize.Fixed(itemHeight),
            beyondViewportPageCount = 1,
            // The fling projects where it would stop and lands on the nearest item, with M3's
            // standard spring for the last stretch.
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(
                    if (state.wraps) WrappingFlingItems else state.itemCount
                ),
                snapAnimationSpec = spring,
            ),
            overscrollEffect = overscroll,
            userScrollEnabled = enabled,
            horizontalAlignment = Alignment.CenterHorizontally,
            snapPosition = SnapPosition.Center,
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = false }
                    .clickable(interactionSource = null, indication = null, enabled = enabled) {
                        scope.launch { state.animateToPage(page, spring) }
                    }
                    // Read in the layer, so a scroll redraws the items without recomposing them.
                    .graphicsLayer {
                        val distance = abs(
                            page - pagerState.currentPage - pagerState.currentPageOffsetFraction
                        )
                        val scale = lerp(1f, neighborScale, distance.coerceAtMost(1f))
                        scaleX = scale
                        scaleY = scale
                    }
                    // Last, so text taller than the slot stays centered instead of clipped.
                    .wrapContentHeight(unbounded = true),
                contentAlignment = Alignment.Center,
            ) {
                // M3's colors: onSurface when selected, outline otherwise, eased between.
                val color by animateColorAsState(
                    targetValue = if (pagerState.currentPage == page) selectedColor else unselectedColor,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                )
                CompositionLocalProvider(LocalContentColor provides color) {
                    item(page % state.itemCount)
                }
            }
        }
    }
}

@Composable
private fun rememberRubberBandOverscroll(springBack: AnimationSpec<Float>): RubberBandOverscroll =
    remember { RubberBandOverscroll() }.also { it.springBack = springBack }

/**
 * Past a wheel's end the content follows the finger less the further it goes, and on release it
 * springs back. The spring runs in the node's scope, not the fling's, so a tap that cancels the
 * fling does not leave the content stretched.
 */
private class RubberBandOverscroll : OverscrollEffect {
    var springBack: AnimationSpec<Float> = spring()
    private var shown by mutableFloatStateOf(0f)
    private var height = 0f
    private var springJob: Job? = null

    override val isInProgress: Boolean
        get() = shown != 0f

    /** Finger travel past the end to the distance the content is drawn, and back. */
    private fun band(pull: Float): Float =
        if (height <= 0f) 0f else pull * height * RubberBand / (height + RubberBand * abs(pull))

    private fun unband(drawn: Float): Float =
        if (height <= 0f) 0f else drawn * height / (RubberBand * (height - abs(drawn)))

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        if (source != NestedScrollSource.UserInput) return performScroll(delta)
        springJob?.cancel()
        var rest = delta.y
        var pull = unband(shown)
        // A drag back toward the content undoes the stretch before it scrolls anything.
        if (pull != 0f && sign(rest) != sign(pull)) {
            val undo = if (abs(rest) >= abs(pull)) -pull else rest
            pull += undo
            rest -= undo
        }
        val scrolled = if (rest != 0f) performScroll(Offset(0f, rest)).y else 0f
        shown = band(pull + rest - scrolled)
        return delta
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        if (shown == 0f) {
            performFling(velocity)
            return
        }
        // Stretched means the content already rests on its first or last item: nothing to fling.
        springJob = drawNode.coroutineScope.launch {
            animate(shown, 0f, animationSpec = springBack) { value, _ -> shown = value }
        }
    }

    private val drawNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            height = placeable.height.toFloat()
            return layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(0, 0) { translationY = shown }
            }
        }
    }

    override val node: DelegatableNode
        get() = drawNode
}
