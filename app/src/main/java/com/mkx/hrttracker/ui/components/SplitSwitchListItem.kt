package com.mkx.hrttracker.ui.components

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
 * A segmented row split in two: the text side opens something ([onClick]), the switch side only
 * toggles. A hairline divides them. Blocked by another action, the caller drops the taps and the
 * row keeps its look; [enabled] false is for a row that can't be used at all. [belowContent] goes
 * under both, inside the card, at the row's side insets: for a row that opens in place.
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
    // A static container; each side is its own target, so the row itself takes no tap.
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
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(enabled = enabled, onClick = onClick)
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
            VerticalDivider(modifier = Modifier.height(32.dp))
            // A tap anywhere on this side presses the switch itself: its thumb shows the press,
            // not a ripple over the side's background.
            val switchInteractions = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .toggleable(
                        value = checked,
                        interactionSource = switchInteractions,
                        indication = null,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                    // Read out on its own, the switch needs the row's name.
                    .semantics { contentDescription = title }
                    // The row's end inset on both sides, so the switch sits centred in its half.
                    .padding(horizontal = end),
                contentAlignment = Alignment.Center,
            ) {
                // The side's toggleable holds the click and the semantics; the switch only draws.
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
