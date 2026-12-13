package com.mkx.hrttracker.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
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

/** A sheet that moves on keeps its old buttons while they fade; a tap or a key there does nothing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtStateSheetButtonsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var cancels = 0
    private var finished by mutableStateOf(false)
    private lateinit var inputMode: InputModeManager

    @OptIn(ExperimentalMaterial3Api::class)
    private fun showSheet() {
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
                ) {
                    // The sheet's own window's.
                    inputMode = LocalInputModeManager.current
                }
            }
        }
    }

    // The sheet has moved on; its Cancel row is still drawn as it fades.
    private fun finish() {
        composeRule.mainClock.autoAdvance = false
        finished = true
        composeRule.mainClock.advanceTimeUntil { composeRule.onAllNodesWithText("Finished").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(composeRule.onAllNodesWithText("Cancel", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun cancel_takes_no_tap_while_it_fades_out() {
        showSheet()
        val title = composeRule.onNodeWithText("Setting up").fetchSemanticsNode().boundsInRoot
        val cancel = composeRule.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot

        finish()
        // TalkBack no longer finds it.
        composeRule.onNodeWithText("Cancel").assertDoesNotExist()
        // A touch where Cancel is, from the title that stays.
        composeRule.onNodeWithText("Setting up").performTouchInput { click(cancel.center - title.topLeft) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(0, cancels)
    }

    @OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
    @Test
    fun cancel_takes_no_key_while_it_fades_out() {
        showSheet()
        composeRule.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        composeRule.onNodeWithText("Cancel").requestFocus().assertIsFocused()

        finish()
        // Enter goes to what has focus: Cancel, fading.
        composeRule.onNodeWithText("Setting up").performKeyInput { pressKey(Key.Enter) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(0, cancels)
    }
}
