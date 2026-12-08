package com.mkx.hrttracker.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * A predictive back swipe on any HrtSheetScaffold while it saves never reaches the sheet: Material3
 * would shrink it with the swipe and not grow it back after a refused hide. The scaffold holds
 * still on its own, with a plain sheet state; once the save is over the swipe dismisses it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtSheetScaffoldBusyBackTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun swipeBack() {
        composeRule.runOnIdle {
            val window = (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher
            window.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT))
            window.dispatchOnBackProgressed(BackEventCompat(200f, 800f, 0.5f, BackEventCompat.EDGE_LEFT))
            window.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun aBackSwipeWhileSavingNeverReachesTheSheet_andAfterItDismisses() {
        var saving by mutableStateOf(false)
        var dismissed = 0
        val hideAsks = mutableListOf<SheetValue>()
        lateinit var sheetState: SheetState
        composeRule.setContent {
            sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
                // Records a hide, vetoes nothing: holding still is the scaffold's job.
                confirmValueChange = { value ->
                    if (value == SheetValue.Hidden) hideAsks += value
                    true
                },
            )
            HrtSheetScaffold(
                title = "Edit",
                sheetState = sheetState,
                confirmButtonText = "Save",
                onDismissRequest = { dismissed++ },
                onCloseClick = { },
                fillAvailableHeight = false,
                isSaving = saving,
            ) {
                Text("Content")
            }
        }
        composeRule.onNodeWithText("Content").assertIsDisplayed()

        saving = true
        composeRule.waitForIdle()
        swipeBack()
        assertEquals("A swipe while saving reached the sheet", emptyList<SheetValue>(), hideAsks)
        assertEquals(SheetValue.Expanded, sheetState.currentValue)
        assertEquals(0, dismissed)

        saving = false
        composeRule.waitForIdle()
        swipeBack()
        composeRule.waitUntil(timeoutMillis = 5_000) { dismissed == 1 }
    }
}
