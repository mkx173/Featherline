package com.mkx.hrttracker.widget

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultStylePreviewLayoutTest {
    @Test
    fun theDefaultGridMatchesThePixelLauncherAndEveryTypeSharesOneScale() {
        // Measured on a Pixel 11 Pro (427dp wide): 2×2 ≈ 186 × 208, 4×2 ≈ 387 × 208, 2×1 ≈ 186 × 98.
        val sizes = WidgetConfigType.entries.associateWith { defaultGridWidgetSizeDp(426.67f, it) }
        fun assertSize(type: WidgetConfigType, width: Float, height: Float) {
            assertEquals(width, sizes.getValue(type).width.value, 2f)
            assertEquals(height, sizes.getValue(type).height.value, 2f)
        }
        assertSize(WidgetConfigType.MEDIUM, 186f, 208f)
        assertSize(WidgetConfigType.LARGE, 387f, 208f)
        assertSize(WidgetConfigType.ANCHOR, 186f, 98f)

        // A 395dp-wide window: the Dose list sets the scale, (395 - 48) / its width.
        val layout = defaultStylePreviewLayout(sizes.values, windowWidth = 395.dp, maxWindowHeight = 314.dp)
        val list = sizes.getValue(WidgetConfigType.LARGE)
        assertEquals(347f / list.width.value, layout.scale, 0.001f)
        assertEquals(list.height.value * layout.scale + 48f, layout.windowHeight.value, 0.01f)
    }
}
