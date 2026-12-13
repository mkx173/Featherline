package com.mkx.hrttracker.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A sheet that moves on keeps its old buttons while they fade; a tap there does nothing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtStateSheetButtonsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun cancel_takes_no_tap_while_it_fades_out() {
        var cancels = 0
        var finished by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtStateSheet(
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    onDismiss = {},
                    icon = ImageVector.vectorResource(R.drawable.ic_check),
                    title = "Setting up",
                    detail = if (finished) "Finished" else null,
                    buttons = if (finished) {
                        null
                    } else {
                        { button { modifier -> HrtActionButton(text = "Cancel", onClick = { cancels++ }, modifier = modifier) } }
                    },
                )
            }
        }
        val title = composeRule.onNodeWithText("Setting up").fetchSemanticsNode().boundsInRoot
        val cancel = composeRule.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot

        composeRule.mainClock.autoAdvance = false
        finished = true
        // The sheet has moved on; its Cancel row is still drawn as it fades.
        composeRule.mainClock.advanceTimeUntil { composeRule.onAllNodesWithText("Finished").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(composeRule.onAllNodesWithText("Cancel", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        // TalkBack no longer finds it.
        composeRule.onNodeWithText("Cancel").assertDoesNotExist()
        // A touch where Cancel is, from the title that stays.
        composeRule.onNodeWithText("Setting up").performTouchInput { click(cancel.center - title.topLeft) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(0, cancels)
    }
}
