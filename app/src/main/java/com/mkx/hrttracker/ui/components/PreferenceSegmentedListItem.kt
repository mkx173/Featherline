package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun PreferenceSegmentedListItem(
    title: String,
    index: Int? = null,
    count: Int? = null,
    // Null onClick renders a non-clickable static row (no ripple), matching
    // the static path EditorSegmentedListItem supports.
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = segmentedRowContainerColor(),
    disabledContainerColor: Color = containerColor,
    supportingText: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    contentModifier: Modifier = Modifier,
    titleTextStyle: TextStyle? = null,
    supportingTextStyle: TextStyle? = null,
    titleColor: Color? = null,
    supportingTextColor: Color? = null,
) {
    val resolvedTitleTextStyle = titleTextStyle ?: MaterialTheme.typography.titleMedium
    val resolvedSupportingTextStyle = supportingTextStyle ?: MaterialTheme.typography.bodyMedium
    val resolvedTitleColor = titleColor ?: Color.Unspecified
    val resolvedSupportingTextColor =
        supportingTextColor ?: MaterialTheme.colorScheme.onSurfaceVariant

    EditorSegmentedListItem(
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        onLongClick = onLongClick,
        containerColor = containerColor,
        disabledContainerColor = disabledContainerColor,
    ) {
        Row(
            modifier = contentModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingContent != null) {
                leadingContent()
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = resolvedTitleTextStyle,
                    color = resolvedTitleColor,
                    fontWeight = FontWeight.Normal
                )
                supportingText?.let { supporting ->
                    Text(
                        text = supporting,
                        style = resolvedSupportingTextStyle,
                        color = resolvedSupportingTextColor,
                    )
                }
            }
            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(12.dp))
                trailingContent()
            }
        }
    }
}

/**
 * A preference row that picks one of a few options from a menu: the chosen option at its end,
 * with a down chevron, and the menu hanging from the row's end.
 */
@Composable
fun PreferenceMenuListItem(
    title: String,
    value: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<HrtDropdownMenuItem>,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null,
    // See HrtDropdownMenu: for a pick that redraws the page, held until the menu has gone.
    onExitFinished: () -> Unit = {},
) {
    Box(modifier = modifier) {
        PreferenceSegmentedListItem(
            title = title,
            onClick = { onExpandedChange(true) },
            leadingContent = leadingContent,
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
        // Anchored to a sliver at the row's end, as tall as the row: the menu can't start there
        // without leaving the screen, so Material ends it there instead, below the row or above.
        Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.TopEnd) {
            Box(modifier = Modifier.fillMaxHeight().width(0.dp)) {
                HrtDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { onExpandedChange(false) },
                    modifier = Modifier.width(IntrinsicSize.Min),
                    items = items,
                    onExitFinished = onExitFinished,
                )
            }
        }
    }
}
