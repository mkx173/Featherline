package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Onboarding's and the backup flows' step bar: [total] segments, those before
 * [current] done, [current] itself notched. [current] == [total] fills them all.
 */
@Composable
internal fun SegmentedProgress(
    total: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val pending = MaterialTheme.colorScheme.surfaceContainerHighest
    val notchInner = MaterialTheme.colorScheme.surfaceContainerLowest
    Row(
        modifier = modifier.height(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            val isDone = index < current
            val isActive = index == current
            val color = if (isDone || isActive) primary else pending
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(50))
                    .background(color),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(notchInner),
                    )
                }
            }
        }
    }
}
