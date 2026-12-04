package com.mkx.hrttracker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.mkx.hrttracker.R

@Composable
fun AddChip(
    onClick: () -> Unit,
    label: String = stringResource(R.string.add),
    @DrawableRes painterResourceId: Int = R.drawable.ic_add,
    enabled: Boolean = true,
) {
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }
    // Inline in a section header: no 48dp touch-target growth.
    CompositionLocalProvider(
        LocalMinimumInteractiveComponentSize provides Dp.Unspecified
    ) {
        HrtPill(
            label = label,
            containerColor = containerColor,
            contentColor = contentColor,
            icon = { Icon(painterResource(painterResourceId), contentDescription = null, modifier = iconModifier) },
            onClick = onClick,
            enabled = enabled,
        )
    }
}
