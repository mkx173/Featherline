package com.mkx.hrttracker.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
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
import androidx.compose.ui.test.performClick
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
import org.robolectric.shadows.ShadowDialog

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

    @Test
    fun slidesAwayOnConfirm_ignoresDismissWhileSlidingAway_andStillConfirms() {
        var shown by mutableStateOf(true)
        var confirms = 0
        var dismissals = 0
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (shown) {
                    HrtConfirmSheet(
                        icon = ImageVector.vectorResource(R.drawable.ic_delete),
                        title = "Remove passkey?",
                        confirmLabel = "Remove",
                        slidesAwayOnConfirm = true,
                        onConfirm = {
                            confirms++
                            shown = false
                        },
                        onDismiss = {
                            dismissals++
                            shown = false
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Remove").performClick()
        composeRule.mainClock.advanceTimeBy(50L)

        // Mid-slide: neither Back nor Cancel can turn the confirmed removal into a cancel.
        ShadowDialog.getLatestDialog().onBackPressed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(0, dismissals)
        assertEquals(0, confirms)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, dismissals)
        assertEquals(1, confirms)
    }

    @Test
    fun sheetInItsHost_slidesAwayWhenItsWorkEnds_andTakesNoTapMeanwhile() {
        var pending by mutableStateOf<Boolean?>(false)
        var dismissals = 0
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtSheetHost(pending) { isInProgress ->
                    HrtConfirmSheet(
                        icon = ImageVector.vectorResource(R.drawable.ic_check),
                        title = "Restore backup?",
                        confirmLabel = "Restore",
                        isInProgress = isInProgress,
                        onConfirm = {},
                        onDismiss = { dismissals++ },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        fun top() = composeRule.onNodeWithText("Restore backup?").fetchSemanticsNode().positionOnScreen.y
        val open = top()

        composeRule.mainClock.autoAdvance = false
        pending = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500L)
        pending = null
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(100L)

        // Still there, on its way down, and Cancel does nothing.
        assertTrue(top() > open)
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.onNodeWithText("Restore backup?").assertDoesNotExist()
        assertEquals(0, dismissals)
    }

    @Test
    fun outgoingButtonInGroup_takesNoTapImmediatelyOnFirstFrame() {
        var hasClose by mutableStateOf(true)
        var closes = 0
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtSheetButtons(isSheetOpen = true) {
                    button { modifier ->
                        HrtActionButton(text = "Retry", onClick = { hasClose = false }, modifier = modifier)
                    }
                    if (hasClose) {
                        button { modifier ->
                            HrtActionButton(text = "Close", onClick = { closes++ }, tonal = true, modifier = modifier)
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val retryBounds = composeRule.onNodeWithText("Retry").fetchSemanticsNode().boundsInRoot
        val closeBounds = composeRule.onNodeWithText("Close").fetchSemanticsNode().boundsInRoot

        composeRule.mainClock.autoAdvance = false
        hasClose = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()

        // Still drawn at weight 1f on frame 0 of exit, yet cleared from semantics and taking no tap.
        assertTrue(composeRule.onAllNodesWithText("Close", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        composeRule.onNodeWithText("Retry").performTouchInput { click(closeBounds.center - retryBounds.topLeft) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(0, closes)
    }

    // Opened with what its view model still held from the last one, a new record with Save alone;
    // the record to edit comes a frame later, and Delete with it.
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun aButtonThatComesAsTheSheetOpens_isJustThere_andOneThatComesLaterGrows() {
        var canDelete by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtSheetScaffold(
                    title = "Edit record",
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    confirmButtonText = "Save",
                    onDismissRequest = {},
                    onCloseClick = null,
                    fillAvailableHeight = false,
                    isSaving = false,
                    destructiveButtonText = if (canDelete) "Delete" else null,
                    onDestructiveAction = if (canDelete) ({}) else null,
                ) {}
            }
        }
        fun width(text: String) = composeRule.onNodeWithText(text).fetchSemanticsNode().size.width
        fun setCanDelete(value: Boolean) {
            canDelete = value
            Snapshot.sendApplyNotifications()
            repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        }
        composeRule.mainClock.advanceTimeByFrame()
        val alone = width("Save")

        setCanDelete(true)
        val half = width("Save")
        assertEquals(half, width("Delete"))
        assertTrue("$half of $alone", half < alone / 2)

        setCanDelete(false)
        assertEquals(alone, width("Save"))
        composeRule.onNodeWithText("Delete").assertDoesNotExist()

        // Open: it grows in.
        composeRule.mainClock.advanceTimeBy(2_000)
        setCanDelete(true)
        assertTrue(width("Save") in (half + 1) until alone)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(half, width("Save"))
    }
}
