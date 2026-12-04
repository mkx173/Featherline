package com.mkx.hrttracker.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A section's rows stand out from what they sit on: a page, or a bottom sheet one tone higher. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SegmentedRowContainerColorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rowsDefaultToOneToneAboveASheet_andKeepTheirPageColorElsewhere() {
        var onPage = Color.Unspecified
        var onSheet = Color.Unspecified
        var sheet = Color.Unspecified
        var lifted = Color.Unspecified
        composeRule.setContent {
            MaterialTheme {
                sheet = MaterialTheme.colorScheme.surfaceContainerLow
                lifted = MaterialTheme.colorScheme.surfaceContainer
                onPage = segmentedRowContainerColor()
                CompositionLocalProvider(LocalHazeBottomSheet provides true) {
                    onSheet = segmentedRowContainerColor()
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(sheet, onPage)
        assertEquals(lifted, onSheet)
        assertNotEquals(sheet, onSheet)
    }
}
