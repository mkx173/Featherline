package com.mkx.hrttracker.widget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.model.journal.AnchorIcon
import com.mkx.hrttracker.model.journal.PrideFlag
import com.mkx.hrttracker.model.journal.TrackedDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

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
        val layout = previewWindowLayout(sizes.values, windowWidth = 395.dp, maxWindowHeight = 314.dp)
        val list = sizes.getValue(WidgetConfigType.LARGE)
        assertEquals(347f / list.width.value, layout.scale, 0.001f)
        assertEquals(list.height.value * layout.scale + 48f, layout.windowHeight.value, 0.01f)
    }

    @Test
    fun previewWindowLayout_scalesByWidthAloneWhenHeightIsUnbounded() {
        val sizes = WidgetConfigType.entries.associateWith { defaultGridWidgetSizeDp(426.67f, it) }
        val list = sizes.getValue(WidgetConfigType.LARGE)
        val layout = previewWindowLayout(
            sizesDp = sizes.values,
            windowWidth = 608.dp,
            maxWindowHeight = Dp.Infinity,
        )
        assertEquals(1f, layout.scale, 0.001f)
        assertEquals(list.height.value + 48f, layout.windowHeight.value, 0.01f)
    }

    @Test
    fun previewWindowLayout_clampsScaleAndHeightWhenWindowIsSmallerThanInset() {
        val sizes = WidgetConfigType.entries.associateWith { defaultGridWidgetSizeDp(426.67f, it) }
        val layout = previewWindowLayout(
            sizesDp = sizes.values,
            windowWidth = 395.dp,
            maxWindowHeight = 32.dp,
        )
        assertEquals(0f, layout.scale, 0f)
        assertEquals(32f, layout.windowHeight.value, 0.01f)
    }

    @Test
    fun hasWidgetConfigChanges_tracksSnappedAppearanceResetAndAnchorSelection() {
        val initial = WidgetAppearance.Default.copy(
            contentScale = 0.704f,
            backgroundAlpha = 0.802f,
        )
        val snapped = initial.copy(contentScale = 0.70f, backgroundAlpha = 0.80f)
        assertFalse(
            hasWidgetConfigChanges(
                liveAppearance = snapped,
                initialAppearance = initial,
                configType = WidgetConfigType.MEDIUM,
            ),
        )
        // Resetting a customized style to Default counts as an unsaved change.
        assertTrue(
            hasWidgetConfigChanges(
                liveAppearance = WidgetAppearance.Default,
                initialAppearance = initial,
                configType = WidgetConfigType.MEDIUM,
            ),
        )

        val onlyAnchor = TrackedDate(
            id = "a1",
            name = "Start",
            icon = AnchorIcon.entries.first(),
            date = LocalDate.of(2026, 6, 1),
            palette = null,
            pinnedOrder = null,
        )
        // Auto-selecting the sole date does not count as an unsaved change.
        assertFalse(
            hasWidgetConfigChanges(
                liveAppearance = WidgetAppearance.Default,
                initialAppearance = WidgetAppearance.Default,
                configType = WidgetConfigType.ANCHOR,
                anchors = listOf(onlyAnchor),
                initialAnchorId = null,
                selectedAnchorId = "a1",
                initialBackgroundFlag = null,
                selectedFlagName = null,
            ),
        )
        // Picking a gradient flag counts as an unsaved change.
        assertTrue(
            hasWidgetConfigChanges(
                liveAppearance = WidgetAppearance.Default,
                initialAppearance = WidgetAppearance.Default,
                configType = WidgetConfigType.ANCHOR,
                anchors = listOf(onlyAnchor),
                initialAnchorId = null,
                selectedAnchorId = "a1",
                initialBackgroundFlag = null,
                selectedFlagName = PrideFlag.entries.first().name,
            ),
        )
    }
}
