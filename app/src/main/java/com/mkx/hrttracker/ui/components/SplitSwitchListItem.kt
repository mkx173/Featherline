package com.mkx.hrttracker.ui.components

import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.indication
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.ripple
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse

/** The hairline between a split row's two sides: this row's, and the patch sheet's removed status row's. */
@Composable
fun SplitRowDivider(modifier: Modifier = Modifier) {
    VerticalDivider(modifier = modifier.height(32.dp))
}

/**
 * A segmented row split in two while [checked]: the text side opens something ([onClick]), the
 * switch side only toggles, and a hairline divides them. Off, there is nothing to open: the
 * hairline goes and the whole row is the switch. Blocked by another action, the caller drops
 * the taps and the row keeps its look; [enabled] false is for a row that can't be used at all.
 * [belowContent] goes under both, inside the card, at the row's side insets: for a row that opens
 * in place. A tap on the text side ripples the row, not [belowContent]: a ripple keeps the size
 * it had at the press on some phones (Samsung's), so one over a card that opens under it would
 * cover only the closed card. [checkbox] draws a checkbox in the switch's place, for a row that
 * has one.
 */
@Composable
fun SplitSwitchListItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    count: Int? = null,
    enabled: Boolean = true,
    supportingText: String? = null,
    supportingTextStyle: TextStyle? = null,
    supportingTextColor: Color? = null,
    checkbox: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    belowContent: (@Composable () -> Unit)? = null,
) {
    val layoutDirection = LocalLayoutDirection.current
    val padding = ListItemDefaults.ContentPadding
    val start = padding.calculateStartPadding(layoutDirection)
    val end = padding.calculateEndPadding(layoutDirection)
    val vertical = Modifier.padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
    // A plain switch row's switch takes taps, so Material sizes it to this touch target (48dp)
    // and the row grows to fit; this one only draws, so the row counts the target itself, or it
    // is 4dp shorter than the rows around it (12dp less for one line).
    val touchTarget = LocalMinimumInteractiveComponentSize.current.takeOrElse { 0.dp }
    // A tap anywhere on the switch's target presses the switch itself: its thumb shows the press.
    val switchInteractions = remember { MutableInteractionSource() }
    // The text side's tap, on or off, is the whole row's: its ripple is drawn by an indication on
    // the row that stays when an off tap turns the row on and the toggle around it goes, so the
    // ripple plays out. Its press rounds the card's corners, as a clickable row's does.
    val rowInteractions = remember { MutableInteractionSource() }
    // A static container: on, each side is its own target; off, the row inside it is the switch.
    EditorSegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        pressInteractions = rowInteractions,
        contentPadding = PaddingValues(0.dp),
    ) {
        // ponytail: in RTL the text side starts after the switch, so an on tap's ripple starts
        // that far off its finger; translate the press if it shows.
        Column {
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .indication(rowInteractions, ripple()),
            content = {
                // 0: Text half — clickable only when checked; semantics cleared on its own text
                //    nodes when off so the persistent switch node carries the row as one stop.
                Row(
                    modifier = Modifier
                        .then(
                            if (checked) {
                                Modifier.clickable(
                                    interactionSource = rowInteractions,
                                    indication = null,
                                    enabled = enabled,
                                    onClick = onClick,
                                )
                            } else {
                                Modifier
                            }
                        )
                        .padding(start = start, end = 12.dp)
                        .then(vertical),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingContent != null) {
                        Box(if (checked) Modifier else Modifier.clearAndSetSemantics {}) { leadingContent() }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Normal,
                            modifier = if (checked) Modifier else Modifier.clearAndSetSemantics {},
                        )
                        supportingText?.let { supporting ->
                            Text(
                                text = supporting,
                                style = supportingTextStyle ?: MaterialTheme.typography.bodyMedium,
                                color = supportingTextColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = if (checked) Modifier else Modifier.clearAndSetSemantics {},
                            )
                        }
                    }
                }
                // 1: Hairline divider
                SplitRowDivider(modifier = Modifier.graphicsLayer { alpha = if (checked) 1f else 0f })
                // 2: Persistent Switch target & SemanticsNode (same LayoutNode across checked =
                //    false <-> true so TalkBack keeps focus and announces checked-state changes).
                Box(
                    modifier = Modifier
                        .semantics {
                            if (checked) {
                                contentDescription = title
                            } else {
                                this[SemanticsProperties.Text] = listOfNotNull(
                                    AnnotatedString(title),
                                    supportingText?.let(::AnnotatedString),
                                )
                            }
                        }
                        .toggleable(
                            value = checked,
                            interactionSource = if (checked) switchInteractions else rowInteractions,
                            indication = null,
                            enabled = enabled,
                            role = if (checkbox) Role.Checkbox else Role.Switch,
                            onValueChange = onCheckedChange,
                        ),
                )
                // 3: Visual Switch (semantics cleared; only draws).
                Box(modifier = Modifier.clearAndSetSemantics {}) {
                    if (checkbox) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            enabled = enabled,
                            interactionSource = switchInteractions,
                        )
                    } else {
                        Switch(
                            checked = checked,
                            onCheckedChange = null,
                            enabled = enabled,
                            interactionSource = switchInteractions,
                        )
                    }
                }
                // 4: When off, taps on the switch half press the switch thumb alone without
                //    rippling the full row.
                Box(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .focusProperties { canFocus = false }
                        .then(
                            if (!checked) {
                                Modifier.toggleable(
                                    value = false,
                                    interactionSource = switchInteractions,
                                    indication = null,
                                    enabled = enabled,
                                    onValueChange = onCheckedChange,
                                )
                            } else {
                                Modifier
                            }
                        ),
                )
            },
        ) { measurables, constraints ->
            val endPx = end.roundToPx()
            val verticalPadPx = (padding.calculateTopPadding() + padding.calculateBottomPadding()).roundToPx()
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val dividerPlaceable = measurables[1].measure(loose)
            val switchPlaceable = measurables[3].measure(loose)
            val switchSlotWidth = (switchPlaceable.width + endPx * 2).coerceAtMost(constraints.maxWidth)
            val leftWidth = (constraints.maxWidth - dividerPlaceable.width - switchSlotWidth).coerceAtLeast(0)
            val switchHeight = maxOf(switchPlaceable.height, touchTarget.roundToPx())
            val minRowHeight = maxOf(constraints.minHeight, switchHeight + verticalPadPx, dividerPlaceable.height)
            val leftPlaceable = measurables[0].measure(
                constraints.copy(minWidth = leftWidth, maxWidth = leftWidth, minHeight = minRowHeight)
            )
            val rowHeight = maxOf(minRowHeight, leftPlaceable.height)
            val totalWidth = leftWidth + dividerPlaceable.width + switchSlotWidth
            val targetWidth = if (checked) switchSlotWidth else totalWidth
            val switchTargetPlaceable = measurables[2].measure(Constraints.fixed(targetWidth, rowHeight))
            val thumbOverlayPlaceable = measurables[4].measure(
                Constraints.fixed(if (checked) 0 else switchSlotWidth, rowHeight)
            )

            layout(totalWidth, rowHeight) {
                val isRtl = layoutDirection == LayoutDirection.Rtl
                val leftX = if (isRtl) switchSlotWidth + dividerPlaceable.width else 0
                val dividerX = if (isRtl) switchSlotWidth else leftWidth
                val switchSlotX = if (isRtl) 0 else leftWidth + dividerPlaceable.width
                leftPlaceable.place(leftX, 0)
                dividerPlaceable.place(dividerX, (rowHeight - dividerPlaceable.height) / 2)
                switchTargetPlaceable.place(if (checked) switchSlotX else 0, 0)
                switchPlaceable.place(
                    switchSlotX + (switchSlotWidth - switchPlaceable.width) / 2,
                    (rowHeight - switchPlaceable.height) / 2,
                )
                if (!checked) {
                    thumbOverlayPlaceable.place(switchSlotX, 0)
                }
            }
        }
        belowContent?.let { below ->
            Box(modifier = Modifier.padding(start = start, end = end)) { below() }
        }
        }
    }
}
