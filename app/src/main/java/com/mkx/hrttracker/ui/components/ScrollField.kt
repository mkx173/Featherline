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

import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.CornerBasedShape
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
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

/** selection-transition: the color change as an item reaches the center. */
private val SelectionTransition = spring<Color>(dampingRatio = 0.9f, stiffness = 1400f)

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

/** The M3 scroll field tokens, md.comp.scroll-field.* (m3.material.io, scroll fields › specs). */
object ScrollFieldDefaults {
    /** container.height */
    val ContainerHeight: Dp = 200.dp

    /** container.min-height; M3's time picker sets its fields to it. */
    val ContainerMinHeight: Dp = 120.dp

    /** container.2-digits-min-width; 3 digits are 120 dp, 4 digits 186 dp. */
    val ContainerMinWidth2Digits: Dp = 100.dp
    val ContainerMinWidth3Digits: Dp = 120.dp
    val ContainerMinWidth4Digits: Dp = 186.dp

    /**
     * An item's slot, and the distance between item centers: the unselected item's 52 sp line,
     * which with the selected item's larger text leaves about items.gap (16 dp) between them.
     */
    val ItemHeight: Dp = 52.dp

    /** focus-indicator: thickness, and outline offset outside the container. */
    val FocusIndicatorThickness: Dp = 3.dp
    val FocusIndicatorOffset: Dp = 2.dp

    /** Cap on font scaling inside fixed-height wheel slots so display-sized items never overlap neighbors. */
    const val MaxFontScale: Float = 1.15f
}

internal fun Density.clampedForWheel(): Density =
    if (fontScale <= ScrollFieldDefaults.MaxFontScale) this else Density(density, fontScale = ScrollFieldDefaults.MaxFontScale)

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
    // One step above what the field sits on (a dialog, a segmented row), as HrtTextField, rather
    // than M3's surfaceContainerLowest.
    containerColor: Color = MaterialTheme.colorScheme.toneAbove(LocalContainerTone.current),
    // False: shown only, without the disabled look, for a wheel being typed into: no drags, taps,
    // keys or focus, and hidden from TalkBack, as the field over it takes its place.
    interactive: Boolean = true,
    // The items around the centre, and the centred one, faded by these (read while drawing).
    othersAlpha: () -> Float = { 1f },
    selectedAlpha: () -> Float = { 1f },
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
    val rubberBand = rememberRubberBand(pagerState, spring)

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
            .focusIndicator(interactionSource, shape)
            .clip(shape)
            .background(containerColor, shape)
            .indication(interactionSource, ripple())
            .onKeyEvent { event ->
                if (!enabled || !interactive || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = when (event.key) {
                    Key.DirectionDown -> 1
                    Key.DirectionUp -> -1
                    else -> return@onKeyEvent false
                }
                val next = (pagerState.targetPage + step).coerceIn(0, lastPage)
                scope.launch { state.animateToPage(next, spring) }
                true
            }
            .focusable(enabled = enabled && interactive, interactionSource = interactionSource)
            // Its own stop for TalkBack, even in a card that merges what it holds.
            .semantics(mergeDescendants = true) {}
            .clearAndSetSemantics {
                if (!interactive) hideFromAccessibility()
                contentDescription?.let { this.contentDescription = it }
                stateDescription = optionDescription(state.targetOption)
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = pagerState.targetPage.toFloat(),
                    range = 0f..lastPage.toFloat(),
                    steps = (lastPage - 1).coerceAtLeast(0),
                )
                if (enabled && interactive) {
                    setProgress { value ->
                        val current = pagerState.targetPage
                        // With no options between the ends (two options), Android's scroll steps
                        // by a twentieth of the range, which rounds back to where it was: a step
                        // that falls short of a page still moves one, its way.
                        var page = value.roundToInt()
                        if (page == current && value != current.toFloat()) {
                            page = current + if (value > current) 1 else -1
                        }
                        page = page.coerceIn(0, lastPage)
                        if (page == current) return@setProgress false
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
        rubberBand.height = constraints.maxHeight.toFloat()
        VerticalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(rubberBand)
                .graphicsLayer { translationY = rubberBand.shown },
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
            // The rubber band above stands in for it, and keeps the page behind still.
            overscrollEffect = null,
            userScrollEnabled = enabled && interactive,
            horizontalAlignment = Alignment.CenterHorizontally,
            snapPosition = SnapPosition.Center,
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = false }
                    .clickable(interactionSource = null, indication = null, enabled = enabled && interactive) {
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
                        alpha = if (page == pagerState.currentPage) selectedAlpha() else othersAlpha()
                    }
                    // Last, so text taller than the slot stays centered instead of clipped.
                    .wrapContentHeight(unbounded = true),
                contentAlignment = Alignment.Center,
            ) {
                // M3's colors: onSurface when selected, outline otherwise, eased between.
                val color by animateColorAsState(
                    targetValue = if (pagerState.currentPage == page) selectedColor else unselectedColor,
                    animationSpec = SelectionTransition,
                )
                val wheelDensity = LocalDensity.current.clampedForWheel()
                CompositionLocalProvider(
                    LocalContentColor provides color,
                    LocalDensity provides wheelDensity,
                ) {
                    item(page % state.itemCount)
                }
            }
        }
    }
}

@Composable
private fun rememberRubberBand(pagerState: PagerState, springBack: AnimationSpec<Float>): WheelRubberBand {
    val scope = rememberCoroutineScope()
    return remember(scope, pagerState) { WheelRubberBand(scope, pagerState) }.also { it.springBack = springBack }
}

/**
 * Keeps a wheel's drags and flings to itself. It takes each one before the pager does and moves
 * the pager itself, so nothing reaches the screen above as scrolled: the page behind stays still
 * and a top app bar that colors itself by how far its content scrolled doesn't change. Past an
 * end the drag becomes a stretch: the content follows the finger less the further it goes, and
 * springs back on release. The spring runs in the wheel's scope, not the fling's, so a tap that
 * cancels the fling does not leave the content stretched.
 */
private class WheelRubberBand(
    private val scope: CoroutineScope,
    private val pagerState: PagerState,
) : NestedScrollConnection {
    var springBack: AnimationSpec<Float> = spring()
    var height = 0f
    var shown by mutableFloatStateOf(0f)
        private set
    private var springJob: Job? = null

    /** Finger travel past the end to the distance the content is drawn, and back. */
    private fun band(pull: Float): Float =
        if (height <= 0f) 0f else pull * height * RubberBand / (height + RubberBand * abs(pull))

    private fun unband(drawn: Float): Float =
        if (height <= 0f) 0f else drawn * height / (RubberBand * (height - abs(drawn)))

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val byFinger = source == NestedScrollSource.UserInput
        var rest = available.y
        if (byFinger) {
            springJob?.cancel()
            // Back toward the content, the drag undoes the stretch before the wheel scrolls.
            val pull = unband(shown)
            if (pull != 0f && sign(rest) != sign(pull)) {
                val undo = if (abs(rest) >= abs(pull)) -pull else rest
                shown = band(pull + undo)
                rest -= undo
            }
        }
        // Deltas here run with the finger, down positive; the pager's scroll runs the other way.
        if (rest != 0f && shown == 0f) rest += pagerState.dispatchRawDelta(-rest)
        // What the wheel couldn't take, at an end, a finger turns into stretch; a fling drops.
        if (byFinger && rest != 0f) shown = band(unband(shown) + rest)
        return available
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        available

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (shown == 0f) return Velocity.Zero
        springJob = scope.launch {
            animate(shown, 0f, animationSpec = springBack) { value, _ -> shown = value }
        }
        // Stretched means the wheel rests on its end: nothing to fling.
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/**
 * focus-indicator: a secondary outline, 3 dp thick and 2 dp outside the container, while the field
 * has keyboard focus. Drawn before the clip, so it isn't cut off.
 */
@Composable
private fun Modifier.focusIndicator(interactionSource: MutableInteractionSource, shape: CornerBasedShape): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    val color = MaterialTheme.colorScheme.secondary
    return drawWithContent {
        drawContent()
        if (!focused) return@drawWithContent
        val thickness = ScrollFieldDefaults.FocusIndicatorThickness.toPx()
        val inset = ScrollFieldDefaults.FocusIndicatorOffset.toPx() + thickness / 2
        val radius = shape.topStart.toPx(size, this) + inset
        drawRoundRect(
            color = color,
            topLeft = Offset(-inset, -inset),
            size = Size(size.width + inset * 2, size.height + inset * 2),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = thickness),
        )
    }
}

/** A [ScrollField] with its label under the wheel, filling the width it's given. */
@Composable
fun LabeledScrollField(
    state: ScrollFieldState,
    labels: List<String>,
    label: String,
    modifier: Modifier = Modifier,
    descriptions: List<String> = labels,
    // M3's selected style: 57 sp, for numbers. Words or four digits in a dialog need smaller.
    textStyle: TextStyle = MaterialTheme.typography.displayLargeEmphasized,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ScrollField(
            state = state,
            contentDescription = label,
            optionDescription = descriptions::get,
            modifier = Modifier
                .fillMaxWidth()
                .height(ScrollFieldDefaults.ContainerMinHeight),
        ) { option ->
            Text(text = labels[option], style = textStyle, maxLines = 1, softWrap = false)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 8.dp)
                .clearAndSetSemantics {},
        )
    }
}

/**
 * Keeps touches on wheels to them: consumed after the wheels have seen them (Main pass, from the
 * inside out), so a card around them that is a button doesn't press.
 */
fun Modifier.keepsWheelTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
}
