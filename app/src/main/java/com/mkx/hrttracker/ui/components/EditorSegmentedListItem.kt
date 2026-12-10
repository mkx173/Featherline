package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse

/**
 * A segmented row's default container: surfaceContainerLow on a page, one step
 * up on a bottom sheet, whose own background is already surfaceContainerLow and
 * would swallow the row. Rows of an [HrtSection] on a sheet need nothing passed.
 */
@Composable
fun segmentedRowContainerColor(): Color = if (LocalHazeBottomSheet.current) {
    MaterialTheme.colorScheme.surfaceContainer
} else {
    MaterialTheme.colorScheme.surfaceContainerLow
}

/**
 * The tone the content sits on, as a [HrtTextField] reads it to go one step up: a sheet's
 * surfaceContainerLow, a dialog's container, a row's. Unspecified is a page, whose tone is surface.
 */
val LocalContainerTone = staticCompositionLocalOf { Color.Unspecified }

/**
 * One step up the surface ladder from [tone]: surface → surfaceContainerLow → surfaceContainer
 * → surfaceContainerHigh → surfaceContainerHighest. Unspecified reads as surface; a tone off the
 * ladder, or the top of it, gets the top.
 */
fun ColorScheme.toneAbove(tone: Color): Color = when (tone.takeOrElse { surface }) {
    surface, background, surfaceContainerLowest -> surfaceContainerLow
    surfaceContainerLow -> surfaceContainer
    surfaceContainer -> surfaceContainerHigh
    else -> surfaceContainerHighest
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorSegmentedListItem(
    index: Int? = null,
    count: Int? = null,
    modifier: Modifier = Modifier,
    // Null onClick renders a non-clickable static card with the same segmented
    // shape and container color — used for purely informational rows that
    // shouldn't show a ripple. Non-null delegates to the standard
    // SegmentedListItem, which is always clickable and rippled.
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = segmentedRowContainerColor(),
    disabledContainerColor: Color = containerColor,
    cornerShape: CornerBasedShape = MaterialTheme.shapes.large,
    pressedShape: Shape? = null,
    // Detaches the row into a standalone card with all four corners rounded to
    // [cornerShape], ignoring its segment position. Toggling it animates the
    // corners (via segmentedListItemShape's per-corner springs) between grouped
    // and detached -- e.g. an editable list that separates its rows in edit mode.
    fullyRounded: Boolean = false,
    // For a static row (null onClick) whose content takes its own tap: that tap's source, so a
    // press rounds the card's corners as a clickable row's press does.
    pressInteractions: InteractionSource? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    // The inset applied around the content slot. Defaults to SegmentedListItem's standard
    // padding; callers can zero it to draw content (e.g. a bleeding corner overlay) flush to
    // the card edge and re-apply the inset to their own content.
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    content: @Composable () -> Unit,
) {
    val position = currentSegmentPosition(explicitSegmentPosition(index, count))
    val shapes = segmentedListItemShapes(pressedShape)
    val pressed = pressInteractions?.collectIsPressedAsState()?.value == true
    // Clipped from outside, so the item's own shapes stay put while these corners animate.
    val segmentShape = segmentedListItemShape(
        index = position.index,
        count = position.count,
        cornerShape = cornerShape,
        fullyRounded = fullyRounded || pressed,
    )
    val taggedModifier = modifier.segmentPositionSemantics(position).clip(segmentShape)

    // A null onClick is a static, non-interactive row. Route it through the same
    // SegmentedListItem as clickable rows — but disabled, so it never ripples —
    // with its disabled colors pinned to the enabled defaults so it keeps
    // full-strength colors. Using one composable for both keeps static and
    // clickable rows the same height and avoids resetting animated slot content
    // (e.g. a fading trailing icon) when a row toggles between the two.
    val isClickable = onClick != null
    val colors = if (isClickable) {
        ListItemDefaults.colors(
            containerColor = containerColor,
            disabledContainerColor = disabledContainerColor,
        )
    } else {
        ListItemDefaults.colors(
            containerColor = containerColor,
            disabledContainerColor = containerColor,
            disabledContentColor = MaterialTheme.colorScheme.onSurface,
            disabledLeadingContentColor = MaterialTheme.colorScheme.onSurface,
            disabledTrailingContentColor = MaterialTheme.colorScheme.onSurface,
            disabledOverlineContentColor = MaterialTheme.colorScheme.onSurface,
            // As a clickable row's supporting line: onSurfaceVariant.
            disabledSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // A field in the row goes one step above the row.
    CompositionLocalProvider(LocalContainerTone provides containerColor) {
        SegmentedListItem(
            modifier = taggedModifier,
            enabled = isClickable && enabled,
            onClick = onClick ?: {},
            onLongClick = onLongClick,
            colors = colors,
            shapes = shapes,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            overlineContent = overlineContent,
            contentPadding = contentPadding,
            content = content,
        )
    }
}
