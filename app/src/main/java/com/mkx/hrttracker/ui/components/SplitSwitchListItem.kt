package com.mkx.hrttracker.ui.components

import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.indication
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.material3.ripple
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A segmented row split in two while [checked]: the text side opens something ([onClick]), the
 * switch side only toggles, and a hairline divides them. Off, there is nothing to open: the
 * hairline fades out and the whole row is the switch. Blocked by another action, the caller drops
 * the taps and the row keeps its look; [enabled] false is for a row that can't be used at all.
 * [belowContent] goes under both, inside the card, at the row's side insets: for a row that opens
 * in place.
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
    leadingContent: (@Composable () -> Unit)? = null,
    belowContent: (@Composable () -> Unit)? = null,
) {
    val layoutDirection = LocalLayoutDirection.current
    val padding = ListItemDefaults.ContentPadding
    val start = padding.calculateStartPadding(layoutDirection)
    val end = padding.calculateEndPadding(layoutDirection)
    val vertical = Modifier.padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
    // A tap anywhere on the switch's target presses the switch itself: its thumb shows the press.
    val switchInteractions = remember { MutableInteractionSource() }
    // Off, the text side's tap is the row's: its ripple is drawn by an indication that stays when
    // the tap turns the row on and the toggle around it goes, so the ripple plays out.
    val rowInteractions = remember { MutableInteractionSource() }
    val dividerAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "splitDividerAlpha",
    )
    // A static container: on, each side is its own target; off, the row inside it is the switch.
    EditorSegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        contentPadding = PaddingValues(0.dp),
    ) {
        Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .indication(rowInteractions, ripple())
                .then(
                    if (checked) {
                        Modifier
                    } else {
                        Modifier.toggleable(
                            value = false,
                            interactionSource = rowInteractions,
                            indication = null,
                            enabled = enabled,
                            role = Role.Switch,
                            onValueChange = onCheckedChange,
                        )
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // Off, no clickable at all, even a disabled one: it would hold the tap from the
                    // row's toggle around it.
                    .then(if (checked) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
                    .padding(start = start, end = 12.dp)
                    .then(vertical),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingContent != null) {
                    leadingContent()
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
                    supportingText?.let { supporting ->
                        Text(
                            text = supporting,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            VerticalDivider(modifier = Modifier.height(32.dp).graphicsLayer { alpha = dividerAlpha })
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    // Off, the row is the switch for TalkBack; this side only takes the tap, so
                    // it presses the switch alone and the row doesn't ripple.
                    .then(if (checked) Modifier.semantics { contentDescription = title } else Modifier.clearAndSetSemantics {})
                    // Off, the row owns keyboard focus too: this side is no second stop.
                    .focusProperties { canFocus = checked }
                    .toggleable(
                        value = checked,
                        interactionSource = switchInteractions,
                        indication = null,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                    // The row's end inset on both sides, so the switch sits centred in its half.
                    .padding(horizontal = end),
                contentAlignment = Alignment.Center,
            ) {
                // The toggleable around it holds the click and the semantics; the switch only draws.
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    interactionSource = switchInteractions,
                )
            }
        }
        belowContent?.let { below ->
            Box(modifier = Modifier.padding(start = start, end = end)) { below() }
        }
        }
    }
}
