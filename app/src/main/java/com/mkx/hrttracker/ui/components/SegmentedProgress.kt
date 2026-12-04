package com.mkx.hrttracker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Onboarding's and the backup flows' step bar: [total] segments, those before
 * [current] done, [current] itself notched. [current] == [total] fills them all.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SegmentedProgress(
    total: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val pending = MaterialTheme.colorScheme.surfaceContainerHighest
    val notchInner = MaterialTheme.colorScheme.surfaceContainerLowest
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val effectsFloat = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Row(
        modifier = modifier.height(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            val isDone = index < current
            val isActive = index == current
            // Fades to its new colour as the page slides, the notch with it.
            val color by animateColorAsState(if (isDone || isActive) primary else pending, effects, label = "segment")
            val notchAlpha by animateFloatAsState(if (isActive) 1f else 0f, effectsFloat, label = "notch")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(50))
                    .background(color),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (notchAlpha > 0f) {
                    Box(
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(4.dp)
                            .alpha(notchAlpha)
                            .clip(RoundedCornerShape(50))
                            .background(notchInner),
                    )
                }
            }
        }
    }
}
