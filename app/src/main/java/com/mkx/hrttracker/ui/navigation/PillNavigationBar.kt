package com.mkx.hrttracker.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.LocalHazeBlurEnabled
import com.mkx.hrttracker.ui.components.hazeChrome
import com.mkx.hrttracker.ui.components.redrawWhilePagesMove
import com.mkx.hrttracker.ui.theme.isAppInDarkTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The floating navigation bar: an expanded capsule along the bottom edge (icons + labels always
 * visible), or a compact icon-only capsule upright along the start edge when [vertical], its items
 * sharing the span evenly with a selection pill covering the selected item.
 *
 * When [vertical], labels stay hidden at rest and items sit at compact dimensions
 * ([VerticalCompactItemWidth] × [VerticalCompactItemHeight]). On touch-and-hold (past
 * [HoldExpandDelayMs]) or when dragging across items, the upright capsule blooms open on an
 * asymmetric spring (bouncy [ExpandSpec] open, damped [CollapseSpec] close, tuned after iOS's
 * iPhone Duo floating platter), grows to full size ([VerticalExpandedItemWidth]), and fades in
 * each tab's label while the icons stay crisp at full size and glide upward. Its outer layout
 * always reports the compact resting size so the page behind it never reflows, anchoring the
 * expanding capsule to the start-center.
 *
 * On touch down the pill slides to the item under the finger, follows the finger once it drags,
 * and on release settles on the nearest item and selects it (when [vertical], holding on the
 * already-selected tab to peek at the labels cancels cleanly on release instead of scrolling to
 * top). While the user swipes [pagerState], as reported to [pagerDragInteractions] (the pager's
 * own interactions see no drags with pagerSwipe), the pill tracks the pages.
 *
 * The items are drawn twice: outlined everywhere but under the pill, and filled only under it.
 * The pill is the mask between the two, so while it slides, every item it passes reads as
 * selected exactly where it covers it.
 *
 * With [hazeState] and blur on, the capsule blurs the page scrolling beneath it; otherwise it is
 * an opaque container, so it never turns transparent with no blur behind it.
 *
 * While [askBeforeSwitching] (an editor's unsaved changes, asked about before leaving), a touch
 * picks its tab at once, for the question to show on it, and the pill stays put: it moves only
 * once the selection does, after the user discards.
 */
@Composable
internal fun PillNavigationBar(
    items: List<NavigationItemContent>,
    selectedScreen: Screen,
    onItemClick: (Screen) -> Unit,
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    pagerState: PagerState? = null,
    pagerDragInteractions: InteractionSource? = null,
    askBeforeSwitching: Boolean = false,
) {
    val selectedIndex = items.indexOfFirst { item -> item.screen == selectedScreen }.coerceAtLeast(0)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnItemClick by rememberUpdatedState(onItemClick)
    val currentAskBeforeSwitching by rememberUpdatedState(askBeforeSwitching)
    val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val indicator = remember { Animatable(selectedIndex.toFloat()) }
    LaunchedEffect(selectedIndex) { indicator.animateTo(selectedIndex.toFloat(), settleSpec) }
    // Only the upright (vertical) bar collapses to icon-only at rest; the horizontal bottom bar
    // stays expanded (1f) so its labels are always visible.
    val collapsible = vertical
    val expansion = remember(collapsible) { Animatable(if (collapsible) 0f else 1f) }
    val layoutMetrics = remember { PillLayoutMetrics() }
    // The widest tab name at the current locale and font scale; the bar makes room for it.
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = LocalTextStyle.current.merge(MaterialTheme.typography.labelMedium)
    val labels = items.map { item -> stringResource(item.screen.label) }
    val widestLabelPx = remember(labels, labelStyle, textMeasurer) {
        labels.maxOfOrNull { label -> textMeasurer.measure(label, labelStyle, maxLines = 1).size.width } ?: 0
    }
    val haptic = LocalHapticFeedback.current
    // From a swipe's start until the pages settle or the pill is touched; a scroll the pill
    // started keeps the pill's own settle instead.
    var following by remember { mutableStateOf(false) }
    if (pagerState != null && pagerDragInteractions != null) {
        val pagerDragged by pagerDragInteractions.collectIsDraggedAsState()
        LaunchedEffect(pagerState) {
            snapshotFlow {
                Triple(
                    pagerState.currentPage + pagerState.currentPageOffsetFraction,
                    pagerDragged,
                    pagerState.isScrollInProgress,
                )
            }.collect { (position, dragged, scrolling) ->
                if (dragged) following = true
                if (!scrolling) following = false
                if (following) indicator.snapTo(position)
            }
        }
    }
    val scope = rememberCoroutineScope()
    // The finger's travel along the items since a drag on the pill began; nudges the pill
    // toward it.
    val nudge = remember { Animatable(0f) }
    val layoutDirection = LocalLayoutDirection.current
    // After Kyant0/AndroidLiquidGlass's bottom tabs: the theme background tinted at 40% over
    // the blur and a faint neutral indicator. In dark the background all but vanished into the
    // page, and the shadow can't show there, so it takes surfaceContainer instead.
    val dark = isAppInDarkTheme()
    val containerColor = if (dark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background
    val indicatorColor = if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.1f)
    val blurStyle = remember(containerColor) {
        HazeBlurStyle {
            backgroundColor(containerColor)
            colorEffects(listOf(HazeColorEffect.tint(containerColor.copy(alpha = 0.4f))))
        }
    }
    // The opaque container stays under the blur: Haze draws nothing on an effect's first frame
    // (its source starts capturing only once the effect asks), so turning blur on left the
    // capsule empty for a frame. The blur samples the opaque page, so it covers this fully.
    val containerModifier = Modifier
        .background(containerColor)
        .then(if (LocalHazeBlurEnabled.current && hazeState != null) Modifier.hazeChrome(hazeState, style = blurStyle) else Modifier)
    fun overlapFraction(): Float {
        return if (vertical) {
            lerp(CompactVerticalOverlapFraction, ExpandedVerticalOverlapFraction, expansion.value.coerceIn(0f, 1f))
        } else {
            layoutMetrics.horizontalOverlap
        }
    }
    // Rebuilt at draw time from the animated position, so the slide only redraws.
    val pillPath = remember { Path() }
    fun DrawScope.pill(): Path {
        val overlap = overlapFraction()
        val divisor = 1f + (items.size - 1) * (1f - overlap)
        if (vertical) {
            val pillHeight = size.height / divisor
            val step = if (items.size > 1) (size.height - pillHeight) / (items.size - 1) else 0f
            val top = indicator.value * step
            val radius = minOf(size.width, pillHeight) / 2f
            pillPath.reset()
            pillPath.addRoundRect(RoundRect(0f, top, size.width, top + pillHeight, CornerRadius(radius)))
            return pillPath
        }
        val pillWidth = size.width / divisor
        val step = if (items.size > 1) (size.width - pillWidth) / (items.size - 1) else 0f
        val ltrLeft = indicator.value * step
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - pillWidth - ltrLeft else ltrLeft
        val radius = minOf(pillWidth, size.height) / 2f
        pillPath.reset()
        pillPath.addRoundRect(
            RoundRect(left, 0f, left + pillWidth, size.height, CornerRadius(radius))
        )
        return pillPath
    }
    val pagePadding = dimensionResource(R.dimen.padding_medium)

    // Sits right on the gesture area or the 3-button bar; without either it keeps 16dp off the
    // screen edge.
    // Upright, it keeps pagePadding off the window's start edge instead, past a cutout there.
    val edgeModifier = if (vertical) {
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
            .padding(start = pagePadding)
    } else {
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(bottom = if (WindowInsets.navigationBars.getBottom(LocalDensity.current) == 0) NoBarEdge else 0.dp)
            .padding(horizontal = pagePadding)
    }
    // When vertical (collapsible), reports the compact resting size to EdgeToEdgeNavigationSuiteScaffold
    // so expanding on hold never reflows the page behind it, anchoring the expanding capsule to
    // the start-center. Horizontally, the bar stays expanded and reports its full size to
    // BottomBarOverPage.
    val sizeModifier = Modifier.layout { measurable, constraints ->
        val compactInset = CompactBarInset.roundToPx() * 2
        val expandedInset = ExpandedBarInset.roundToPx() * 2
        val progress = expansion.value
        if (vertical) {
            val compactWidth = (VerticalCompactItemWidth.roundToPx() + compactInset)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            val compactHeight = (items.size * VerticalCompactItemHeight.roundToPx() + compactInset)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            // Wide enough for the widest label; it opens over the page, so nothing reflows.
            val expandedItemWidth = maxOf(
                VerticalExpandedItemWidth.roundToPx(),
                widestLabelPx + ItemHorizontalPadding.roundToPx() * 2,
            )
            val expandedWidth = (expandedItemWidth + expandedInset)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            val expandedHeight = maxOf(compactHeight, measurable.minIntrinsicHeight(expandedWidth))
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            val innerExpandedW = (expandedWidth - expandedInset).coerceAtLeast(1)
            layoutMetrics.expandedSlotWidthPx = innerExpandedW
            layoutMetrics.maxLabelWidthPx = (innerExpandedW - ItemHorizontalPadding.roundToPx() * 2).coerceAtLeast(0)

            val currentWidth = lerp(compactWidth.toFloat(), expandedWidth.toFloat(), progress)
                .roundToInt()
                .coerceIn(1, constraints.maxWidth)
            val currentHeight = lerp(compactHeight.toFloat(), expandedHeight.toFloat(), progress)
                .roundToInt()
                .coerceIn(1, constraints.maxHeight)
            val placeable = measurable.measure(Constraints.fixed(currentWidth, currentHeight))
            layout(compactWidth, compactHeight) {
                placeable.placeRelative(
                    x = 0,
                    y = (compactHeight - placeable.height) / 2,
                )
            }
        } else {
            val expandedHeight = maxOf(
                ExpandedMinItemHeight.roundToPx() + expandedInset,
                measurable.minIntrinsicHeight(constraints.maxWidth),
            )
            val expandedItemHeight = expandedHeight - expandedInset
            val count = items.size
            val labelPad = ItemHorizontalPadding.toPx()
            // A pill's middle 1 - 2 * overlap is clear of both neighbours' resting pills; the
            // widest label must fit there (see the cap below), so the pill grows to give it room.
            val expandedDesiredPillWidth = maxOf(
                expandedItemHeight * ExpandedPillAspectRatio,
                (widestLabelPx + labelPad) / (1f - 2f * ExpandedHorizontalOverlapFraction),
            )
            val desiredDivisor = 1f + (count - 1) * (1f - ExpandedHorizontalOverlapFraction)
            // Rounded up: a pixel short and the label would ellipsize after all.
            val desiredWidth = ceil(expandedDesiredPillWidth * desiredDivisor + expandedInset).toInt()
            val expandedWidth = desiredWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
            val expandedInnerWidth = (expandedWidth - expandedInset).coerceAtLeast(1)
            // Too wide for the screen: fill it and overlap the pills less, down to an even split
            // (no overlap, never narrower than that), until the label fits. Solves
            // innerWidth * (1 - 2o) / (1 + (count - 1)(1 - o)) = room for o, with room keeping
            // labelPad on both sides so the per-slot cap holds too.
            val overlap = if (desiredWidth <= constraints.maxWidth) {
                ExpandedHorizontalOverlapFraction
            } else {
                val room = widestLabelPx + 2f * labelPad
                val spare = expandedInnerWidth - count * room
                if (spare <= 0f) 0f else (spare / (2f * expandedInnerWidth - (count - 1) * room))
                    .coerceAtMost(ExpandedHorizontalOverlapFraction)
            }
            layoutMetrics.horizontalOverlap = overlap
            val expandedDivisor = 1f + (count - 1) * (1f - overlap)
            val expandedPillWidth = expandedInnerWidth / expandedDivisor
            val expandedStep = if (items.size > 1) (expandedInnerWidth - expandedPillWidth) / (items.size - 1) else expandedPillWidth
            layoutMetrics.expandedSlotWidthPx = expandedPillWidth.roundToInt().coerceAtLeast(1)
            // Keep labels narrower than the non-overlapping center window (2 * step - pillWidth)
            // so a resting pill on tab i never clips onto tab i±1's label text.
            val nonOverlappingWidth = (2f * expandedStep - expandedPillWidth - ItemHorizontalPadding.toPx()).roundToInt()
            val slotInnerWidth = (expandedStep - ItemHorizontalPadding.toPx() * 2).roundToInt()
            layoutMetrics.maxLabelWidthPx = minOf(nonOverlappingWidth, slotInnerWidth).coerceAtLeast(0)

            val placeable = measurable.measure(Constraints.fixed(expandedWidth, expandedHeight))
            layout(expandedWidth, expandedHeight) {
                placeable.placeRelative(0, 0)
            }
        }
    }
    Box(
        modifier = modifier.then(edgeModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(sizeModifier)
                // As in Kyant0/AndroidLiquidGlass's bottom tabs: a drag nudges the whole pill up
                // to MaxNudge its way, easing out over the pill's length, and it springs back on
                // release.
                .graphicsLayer {
                    if (vertical) {
                        translationY = nudgeOffset(nudge.value, size.height)
                    } else {
                        translationX = nudgeOffset(nudge.value, size.width)
                    }
                }
                // Lifts the capsule off the content behind it; outside the clip so it shows.
                .dropShadow(CircleShape, PillShadow)
                .clip(CircleShape)
                .then(containerModifier)
                .animatedBarInset { expansion.value }
                .redrawWhilePagesMove(pagerState)
                .drawBehind {
                    selectedScreen
                    drawPath(pill(), indicatorColor)
                }
                // Touch drives the pill directly, taken in the Initial pass so the items'
                // selectable (kept for accessibility and keys) never sees it.
                .pointerInput(items.size, layoutDirection, vertical) {
                    // The touch's coordinate along the items.
                    fun Offset.along(): Float = if (vertical) y else x
                    fun innerLength(): Float = (if (vertical) size.height else size.width).toFloat()
                    // The nudge's graphicsLayer sits above this, so positions arrive shifted
                    // by it; adding it back keeps the drag from feeding on its own nudge.
                    // Expressing the coordinate relative to the capsule's center along its item
                    // axis also makes it invariant while the capsule expands/collapses
                    // symmetrically under a stationary finger.
                    fun unNudgedCenterOffset(rawAlong: Float): Float {
                        val length = innerLength()
                        val insetPx = lerp(
                            CompactBarInset.toPx(),
                            ExpandedBarInset.toPx(),
                            expansion.value.coerceIn(0f, 1f),
                        )
                        val layerLength = length + insetPx * 2f
                        return rawAlong - length / 2f + nudgeOffset(nudge.value, layerLength)
                    }
                    fun positionAt(centerOffset: Float): Float {
                        val length = innerLength().coerceAtLeast(1f)
                        val xInCapsule = centerOffset + length / 2f
                        val coord = if (!vertical && layoutDirection == LayoutDirection.Rtl) {
                            length - xInCapsule
                        } else {
                            xInCapsule
                        }
                        val overlap = overlapFraction()
                        val divisor = 1f + (items.size - 1) * (1f - overlap)
                        val pillLength = length / divisor
                        val step = if (items.size > 1) (length - pillLength) / (items.size - 1) else return 0f
                        return ((coord - pillLength / 2f) / step).coerceIn(0f, items.lastIndex.toFloat())
                    }
                    fun follow(centerOffset: Float) {
                        scope.launch { indicator.animateTo(positionAt(centerOffset), FollowSpec) }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        down.consume()
                        following = false
                        val downOffset = unNudgedCenterOffset(down.position.along())
                        // A touch picks the tab under it, so the pill goes to that tab, not
                        // to the finger; only a drag past the slop has it follow the finger.
                        val downSlot = positionAt(downOffset).roundToInt().toFloat()
                        if (currentAskBeforeSwitching) {
                            // Asked on the touch, the pill held where it is; the rest of the
                            // gesture, now under the question, does nothing.
                            currentOnItemClick(items[downSlot.toInt()].screen)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change -> change.consume() }
                            } while (event.changes.any { change -> change.pressed })
                            return@awaitEachGesture
                        }
                        scope.launch { indicator.animateTo(downSlot, settleSpec) }
                        var expanded = false
                        fun expandBar(withHaptic: Boolean) {
                            if (!collapsible || expanded) return
                            expanded = true
                            if (withHaptic) {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            scope.launch { expansion.animateTo(1f, ExpandSpec) }
                        }
                        val holdJob = if (collapsible) {
                            scope.launch {
                                delay(HoldExpandDelayMs)
                                expandBar(withHaptic = true)
                            }
                        } else {
                            null
                        }
                        var lastOffset = downOffset
                        var dragging = false
                        var dragStartOffset = 0f
                        var released = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                    .firstOrNull { it.id == down.id }
                                if (change == null || change.isConsumed) break
                                change.consume()
                                // The lift too: a quick drag can cross into the next tab with it.
                                lastOffset = unNudgedCenterOffset(change.position.along())
                                if (!change.pressed) {
                                    released = true
                                    break
                                }
                                if (!dragging && abs(lastOffset - downOffset) > viewConfiguration.touchSlop) {
                                    dragging = true
                                    dragStartOffset = lastOffset
                                    holdJob?.cancel()
                                    expandBar(withHaptic = false)
                                }
                                if (dragging) {
                                    follow(lastOffset)
                                    val travel = lastOffset - dragStartOffset
                                    scope.launch { nudge.snapTo(travel) }
                                }
                            }
                        } finally {
                            // Also when the gesture is cancelled mid-drag (pointerInput restart).
                            holdJob?.cancel()
                            scope.launch { nudge.animateTo(0f, NudgeReleaseSpec) }
                            if (collapsible && (expanded || expansion.value != 0f || expansion.isRunning)) {
                                scope.launch { expansion.animateTo(0f, CollapseSpec) }
                            }
                        }
                        // From the touch itself: the pill's animation may not have caught up.
                        val target = if (dragging) positionAt(lastOffset).roundToInt() else downSlot.toInt()
                        // Dragged back to the selected tab, or held on it just to peek at the
                        // labels: called off, not a tap on the selected tab (which scrolls to top).
                        val cancelled = (dragging || expanded) && target == currentSelectedIndex
                        if (released && !cancelled) {
                            scope.launch {
                                indicator.animateTo(target.toFloat(), settleSpec)
                                // Back to the real selection if the click did not change it.
                                indicator.animateTo(currentSelectedIndex.toFloat(), settleSpec)
                            }
                            currentOnItemClick(items[target].screen)
                        } else {
                            scope.launch { indicator.animateTo(currentSelectedIndex.toFloat(), settleSpec) }
                        }
                    }
                },
        ) {
            // The tabs themselves, with their selection and clicks; outlined, outside the pill.
            PillNavigationBarItems(
                vertical = vertical,
                overlapFractionProvider = { overlapFraction() },
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipPath(pill(), ClipOp.Difference) { this@drawWithContent.drawContent() }
                    }
                    .selectableGroup(),
            ) { itemModifier ->
                items.forEach { item ->
                    PillNavigationBarItem(
                        item = item,
                        filled = false,
                        expansionProvider = { expansion.value },
                        layoutMetrics = layoutMetrics,
                        modifier = itemModifier,
                        selected = item.screen == selectedScreen,
                        onClick = { onItemClick(item.screen) },
                    )
                }
            }
            // The same items filled, shown only under the pill.
            PillNavigationBarItems(
                vertical = vertical,
                overlapFractionProvider = { overlapFraction() },
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics { }
                    .drawWithContent {
                        clipPath(pill()) { this@drawWithContent.drawContent() }
                    },
            ) { itemModifier ->
                items.forEach { item ->
                    PillNavigationBarItem(
                        item = item,
                        filled = true,
                        expansionProvider = { expansion.value },
                        layoutMetrics = layoutMetrics,
                        modifier = itemModifier,
                    )
                }
            }
        }
    }
}

// Holds the expanded slot width and safe non-overlapping label width computed during the capsule's
// measure pass so each item measures its label at final width without ellipsis popping or clipping
// into an adjacent tab's overlapping pill.
// The horizontal bar's overlap is kept here too: it drops below ExpandedHorizontalOverlapFraction
// when the labels need more room than the screen has.
private class PillLayoutMetrics {
    var expandedSlotWidthPx: Int = 0
    var maxLabelWidthPx: Int = 0
    var horizontalOverlap: Float = ExpandedHorizontalOverlapFraction
}

// Animates the capsule's inner inset from CompactBarInset to ExpandedBarInset during the layout
// pass (no recompositions), while reporting the expanded inset for intrinsic sizing.
private fun Modifier.animatedBarInset(progressProvider: () -> Float): Modifier =
    this then AnimatedBarInsetElement(progressProvider)

private class AnimatedBarInsetElement(
    private val progressProvider: () -> Float,
) : ModifierNodeElement<AnimatedBarInsetNode>() {
    override fun create(): AnimatedBarInsetNode = AnimatedBarInsetNode(progressProvider)
    override fun update(node: AnimatedBarInsetNode) {
        node.progressProvider = progressProvider
        node.invalidateMeasurement()
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "animatedBarInset"
    }
    override fun equals(other: Any?): Boolean =
        other is AnimatedBarInsetElement && progressProvider === other.progressProvider
    override fun hashCode(): Int = progressProvider.hashCode()
}

private class AnimatedBarInsetNode(
    var progressProvider: () -> Float,
) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val pad = lerp(
            CompactBarInset.toPx(),
            ExpandedBarInset.toPx(),
            progressProvider().coerceIn(0f, 1f),
        ).roundToInt()
        val inset = pad * 2
        val placeable = measurable.measure(constraints.offset(-inset, -inset))
        return layout(
            width = constraints.constrainWidth(placeable.width + inset),
            height = constraints.constrainHeight(placeable.height + inset),
        ) {
            placeable.place(pad, pad)
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurable: IntrinsicMeasurable,
        width: Int,
    ): Int {
        val inset = ExpandedBarInset.roundToPx() * 2
        return measurable.minIntrinsicHeight((width - inset).coerceAtLeast(0)) + inset
    }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurable: IntrinsicMeasurable,
        width: Int,
    ): Int {
        val inset = ExpandedBarInset.roundToPx() * 2
        return measurable.maxIntrinsicHeight((width - inset).coerceAtLeast(0)) + inset
    }
}

// One layer's items laid out along the bar axis, allowing adjacent selection-pill slots to overlap
// by [overlapFractionProvider] so icons stay tightly grouped while the selection pill stays wide
// (horizontally) or tall enough to remain concentric with the circular ends (vertically).
@Composable
private fun PillNavigationBarItems(
    vertical: Boolean,
    overlapFractionProvider: () -> Float,
    modifier: Modifier,
    content: @Composable (itemModifier: Modifier) -> Unit,
) {
    val measurePolicy = remember(vertical, overlapFractionProvider) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val count = measurables.size
                if (count == 0) return layout(width, height) {}
                val overlap = overlapFractionProvider()
                val divisor = 1f + (count - 1) * (1f - overlap)
                if (vertical) {
                    val pillHeight = height / divisor
                    val step = if (count > 1) (height - pillHeight) / (count - 1) else 0f
                    val itemConstraints = Constraints.fixed(width, pillHeight.roundToInt().coerceAtLeast(1))
                    val placeables = measurables.map { it.measure(itemConstraints) }
                    return layout(width, height) {
                        placeables.forEachIndexed { index, placeable ->
                            placeable.placeRelative(x = 0, y = (index * step).roundToInt())
                        }
                    }
                }
                val pillWidth = width / divisor
                val step = if (count > 1) (width - pillWidth) / (count - 1) else 0f
                val itemConstraints = Constraints.fixed(pillWidth.roundToInt().coerceAtLeast(1), height)
                val placeables = measurables.map { it.measure(itemConstraints) }
                return layout(width, height) {
                    placeables.forEachIndexed { index, placeable ->
                        placeable.placeRelative(x = (index * step).roundToInt(), y = 0)
                    }
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int {
                if (measurables.isEmpty()) return 0
                if (vertical) {
                    // Each vertical expanded pill must be at least as tall as its width so its
                    // rounded corners stay concentric with the outer CircleShape capsule ends.
                    val itemMinH = measurables.maxOf { it.minIntrinsicHeight(width) }
                    val pillHeight = if (width == Constraints.Infinity) itemMinH else maxOf(itemMinH, width)
                    val divisor = 1f + (measurables.size - 1) * (1f - ExpandedVerticalOverlapFraction)
                    return (pillHeight * divisor).roundToInt()
                }
                val slotWidth = if (width == Constraints.Infinity) {
                    Constraints.Infinity
                } else {
                    val divisor = 1f + (measurables.size - 1) * (1f - ExpandedHorizontalOverlapFraction)
                    (width / divisor).roundToInt().coerceAtLeast(0)
                }
                return measurables.maxOf { it.minIntrinsicHeight(slotWidth) }
            }
        }
    }
    Layout(
        content = { content(Modifier) },
        modifier = modifier,
        measurePolicy = measurePolicy,
    )
}

// One item of either layer; only the outlined layer's items take [onClick]. The label stays
// composed (so semantics and accessibility always know the tab's name) while fading in smoothly
// as [expansionProvider] goes from 0f (compact) to 1f (expanded); the icon stays at full size and
// glides upward to make room for it.
@Composable
private fun PillNavigationBarItem(
    item: NavigationItemContent,
    filled: Boolean,
    expansionProvider: () -> Float,
    layoutMetrics: PillLayoutMetrics,
    modifier: Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val contentColor = if (filled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val selectableModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier.selectable(
            selected = selected,
            interactionSource = null,
            indication = null,
            role = Role.Tab,
            onClick = onClick,
        )
    }
    val label = stringResource(item.screen.label)
    val measurePolicy = remember(layoutMetrics) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val iconPlaceable = measurables[0].measure(Constraints())
                val labelMeasurable = measurables[1]
                val horizontalPad = ItemHorizontalPadding.roundToPx()
                val expandedSlotWidth = layoutMetrics.expandedSlotWidthPx.coerceAtLeast(width)
                val maxLabelWidth = layoutMetrics.maxLabelWidthPx
                    .takeIf { it > 0 }
                    ?: (expandedSlotWidth - horizontalPad * 2).coerceAtLeast(0)
                val labelPlaceable = labelMeasurable.measure(
                    Constraints(maxWidth = maxLabelWidth)
                )
                val gap = ItemLabelGap.roundToPx()
                return layout(width, height) {
                    val progress = expansionProvider().coerceIn(0f, 1f)
                    val totalContentHeight = iconPlaceable.height + (gap + labelPlaceable.height) * progress
                    val iconY = ((height - totalContentHeight) / 2f).roundToInt()
                    iconPlaceable.placeRelative(
                        x = (width - iconPlaceable.width) / 2,
                        y = iconY,
                    )
                    // Stagger the label reveal so it fades in once the capsule has opened space
                    // below the icon, and fades out before the capsule finishes shrinking shut.
                    val labelProgress = ((progress - 0.25f) / 0.65f).coerceIn(0f, 1f)
                    val widthRatio = (width.toFloat() / expandedSlotWidth.coerceAtLeast(1)).coerceIn(0.75f, 1f)
                    val labelScale = minOf(lerp(0.88f, 1f, labelProgress), widthRatio)
                    labelPlaceable.placeWithLayer(
                        x = (width - labelPlaceable.width) / 2,
                        y = iconY + iconPlaceable.height + gap,
                    ) {
                        alpha = labelProgress
                        scaleX = labelScale
                        scaleY = labelScale
                    }
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int {
                val iconHeight = measurables[0].minIntrinsicHeight(width)
                val labelHeight = measurables[1].minIntrinsicHeight(width)
                val verticalPadding = ExpandedVerticalPadding.roundToPx() * 2
                val contentHeight = iconHeight + ItemLabelGap.roundToPx() + labelHeight + verticalPadding
                return maxOf(ExpandedMinItemHeight.roundToPx(), contentHeight)
            }
        }
    }
    Layout(
        content = {
            Icon(
                painter = painterResource(if (filled) item.icon else item.iconAlt),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(IconSize),
            )
            Text(
                text = label,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier.then(selectableModifier),
        measurePolicy = measurePolicy,
    )
}

// Capsule inner inset: 5dp collapsed (vertical Roomy Pill) -> 4dp expanded (48dp+ Touch Targets).
private val CompactBarInset = 5.dp
private val ExpandedBarInset = 4.dp

// Off the screen's bottom edge where there is neither a gesture area nor a 3-button bar.
private val NoBarEdge = 16.dp

private val IconSize = 26.dp

// Horizontal (always expanded, icon + label) sizing (48dp+ Touch Targets: 66dp outer capsule,
// 87x58dp selection pill) with 16% overlap between adjacent pill slots so icons stay tightly
// grouped (~73dp pitch, ~314dp capsule width for 4 tabs). The pill widens for longer labels
// (another locale, a larger font), and the overlap shrinks once the capsule fills the screen.
private val ExpandedMinItemHeight = 58.dp
private const val ExpandedPillAspectRatio = 1.50f
private const val ExpandedHorizontalOverlapFraction = 0.16f

// Upright (side) pill compact (Roomy Pill: 62dp outer width, 52x54dp concentric pill) and
// expanded (48dp+: 76dp outer width, 68x68dp concentric pill with 12% vertical overlap so
// item pitch stays ~60dp), wider (and so taller) when a label needs it.
private val VerticalCompactItemWidth = 52.dp
private val VerticalCompactItemHeight = 54.dp
private val VerticalExpandedItemWidth = 68.dp
private const val CompactVerticalOverlapFraction = 0f
private const val ExpandedVerticalOverlapFraction = 0.12f

private val ItemHorizontalPadding = 4.dp
private val ExpandedVerticalPadding = 6.dp
private val ItemLabelGap = 2.dp

// The upright pill's resting width, edge to edge.
internal val VerticalPillNavigationBarWidth = VerticalCompactItemWidth + CompactBarInset * 2

// Hold duration and asymmetric springs matched to iOS 27.2 (iPhone Duo) _UITabBarAnimationSettings:
// minimumPressDuration = 0.22s, response = 0.4s (stiffness = (2*pi / 0.4)^2 ~= 246.74),
// dampingRatio = 0.5 on expand (lively pop) and 0.75 on collapse (crisp settle).
private const val HoldExpandDelayMs = 220L
private val ExpandSpec = spring<Float>(dampingRatio = 0.5f, stiffness = 246.74f)
private val CollapseSpec = spring<Float>(dampingRatio = 0.75f, stiffness = 246.74f)

// Stiff enough that the pill reads as stuck to the finger, with a frame or two of give.
private val FollowSpec = spring<Float>(stiffness = Spring.StiffnessMedium)

// How far a drag nudges the pill, and how it settles back: the reference's values.
private val MaxNudge = 4.dp
private val NudgeReleaseSpec = spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = 0.5f)

// The soft shadow under the reference's bars: 24dp blur, 4dp down, black at 10%.
private val PillShadow = Shadow(radius = 24.dp, color = Color.Black.copy(alpha = 0.1f), offset = DpOffset(0.dp, 4.dp))

// The nudge's translation for a drag [travel] across a pill [width] wide, easing out to MaxNudge.
private fun Density.nudgeOffset(travel: Float, width: Float): Float {
    val fraction = (travel / width).coerceIn(-1f, 1f)
    return MaxNudge.toPx() * sign(fraction) * EaseOut.transform(abs(fraction))
}
