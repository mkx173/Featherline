package com.mkx.hrttracker.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity

/**
 * The rounded-corner shape for a row at [index] of [count], with its four corners
 * animated so an index/count change morphs smoothly instead of snapping.
 *
 * A row inside an [HrtSection] gets a new [index]/[count] the instant a sibling
 * animates in or out, which previously swapped the static shape mid-transition and
 * made the corners blink to their final state before the expand/collapse finished.
 * Animating each corner (with Material's `fastSpatial` shape spec, the same one
 * SegmentedListItem uses for its interaction morph) lets the corners round/square in
 * lockstep with the height animation.
 *
 * Per corner: a standalone row (count <= 1) is fully [cornerShape]; the first row
 * rounds its top corners and the last row its bottom corners, with the remaining
 * corners falling back to [middleShape]; middle rows use [middleShape] throughout.
 *
 * [fullyRounded] overrides the segment math and rounds all four corners to
 * [cornerShape] regardless of position -- e.g. an editable list that detaches its
 * rows into standalone cards. Toggling it re-targets the same per-corner springs,
 * so rows morph between grouped and detached in lockstep.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun animatedSegmentedCornerShape(
    index: Int,
    count: Int,
    cornerShape: CornerBasedShape,
    middleShape: CornerBasedShape,
    fullyRounded: Boolean = false,
): Shape {
    val isTop = fullyRounded || count <= 1 || index == 0
    val isBottom = fullyRounded || count <= 1 || index == count - 1
    val topCorners = if (isTop) cornerShape else middleShape
    val bottomCorners = if (isBottom) cornerShape else middleShape
    return animatedCornerShape(
        topStart = topCorners.topStart,
        topEnd = topCorners.topEnd,
        bottomEnd = bottomCorners.bottomEnd,
        bottomStart = bottomCorners.bottomStart,
    )
}

/** Four corners, each on Material's `fastSpatial` spring, so a change morphs instead of snapping. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun animatedCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
): Shape {
    val density = LocalDensity.current

    // List-item corners are dp-based (shapes.large = 16.dp, the middle shape = 4.dp),
    // so corner px is size-independent and Size.Zero resolves them correctly.
    fun px(corner: CornerSize) = corner.toPx(Size.Zero, density)

    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val topStartPx by animateFloatAsState(px(topStart), spec, label = "segTopStart")
    val topEndPx by animateFloatAsState(px(topEnd), spec, label = "segTopEnd")
    val bottomStartPx by animateFloatAsState(px(bottomStart), spec, label = "segBottomStart")
    val bottomEndPx by animateFloatAsState(px(bottomEnd), spec, label = "segBottomEnd")

    return RoundedCornerShape(
        topStart = topStartPx,
        topEnd = topEndPx,
        bottomEnd = bottomEndPx,
        bottomStart = bottomStartPx,
    )
}

/**
 * A segment of a group laid out in two dimensions, as [HrtDateTimeGroup]'s: a corner that is the
 * group's outer corner is large (shapes.large), the others M3's small list-item corner, and all
 * four go large while [pressed], as a SegmentedListItem's do.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun segmentCornerShape(
    pressed: Boolean,
    topStart: Boolean = false,
    topEnd: Boolean = false,
    bottomEnd: Boolean = false,
    bottomStart: Boolean = false,
): Shape {
    val large = MaterialTheme.shapes.large
    val small = ListItemDefaults.shapes().shape as? CornerBasedShape ?: MaterialTheme.shapes.extraSmall
    fun pick(outer: Boolean) = if (pressed || outer) large else small
    return animatedCornerShape(
        topStart = pick(topStart).topStart,
        topEnd = pick(topEnd).topEnd,
        bottomEnd = pick(bottomEnd).bottomEnd,
        bottomStart = pick(bottomStart).bottomStart,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun segmentedListItemShape(
    index: Int,
    count: Int,
    cornerShape: CornerBasedShape = MaterialTheme.shapes.large,
    fullyRounded: Boolean = false,
): Shape {
    val defaultShape = ListItemDefaults.shapes().shape
    if (defaultShape !is CornerBasedShape) return defaultShape
    return animatedSegmentedCornerShape(index, count, cornerShape, defaultShape, fullyRounded)
}

/**
 * The interaction shapes SegmentedListItem morphs between: M3's own, which never change. The
 * segment corners are a clip around the item ([segmentedListItemShape]) instead of its base
 * shape: SegmentedListItem keys its shape animation and its ripple on these shapes, so animating
 * corners through them dropped the ripple of a row whose tap shows or hides a sibling.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun segmentedListItemShapes(pressedShape: Shape? = null): ListItemShapes =
    if (pressedShape != null) ListItemDefaults.shapes(pressedShape = pressedShape) else ListItemDefaults.shapes()
