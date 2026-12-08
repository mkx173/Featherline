package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * While HrtSheetScaffold saves, its sheet holds still: no Back, swipe, Cancel, confirm or touch
 * on the content gets through. Once the save is over it answers them again.
 */
@OptIn(ExperimentalMaterial3Api::class)
class HrtSheetScaffoldLockTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun whileSavingTheSheetHoldsStill_andAfterItAnswersAgain() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val save = context.getString(R.string.save)
        val cancel = context.getString(R.string.cancel)
        var saving by mutableStateOf(true)
        var dismissed = 0
        var cancelled = 0
        var confirmed = 0
        var contentTaps = 0

        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtSheetScaffold(
                    title = "Edit",
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    confirmButtonText = save,
                    onDismissRequest = { dismissed++ },
                    onCloseClick = { cancelled++ },
                    fillAvailableHeight = false,
                    isSaving = saving,
                    onConfirm = { confirmed++ },
                ) {
                    Text(CONTENT, modifier = Modifier.clickable { contentTaps++ })
                }
            }
        }
        composeRule.awaitDisplayed(save)

        composeRule.onNodeWithText(cancel).performClick()
        composeRule.onNodeWithText(save).performClick()
        composeRule.onNodeWithText(CONTENT).performClick()
        Espresso.pressBackUnconditionally()
        composeRule.onNodeWithText(CONTENT).performTouchInput { swipeDown() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(CONTENT).assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(listOf(0, 0, 0, 0), listOf(dismissed, cancelled, confirmed, contentTaps))
        }

        saving = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText(CONTENT).performClick()
        composeRule.onNodeWithText(save).performClick()
        composeRule.onNodeWithText(cancel).performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(1, 1, 1), listOf(contentTaps, confirmed, cancelled))
        }
        Espresso.pressBackUnconditionally()
        composeRule.waitUntil(timeoutMillis = 5_000) { dismissed == 1 }
    }

    private companion object {
        const val CONTENT = "Sheet content row"
    }
}

// The sheet lives in its own window that attaches outside the test clock: poll for it.
private fun ComposeContentTestRule.awaitDisplayed(text: String) {
    waitUntil(timeoutMillis = 5_000) {
        try {
            onNodeWithText(text).assertIsDisplayed()
            true
        } catch (_: AssertionError) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }
}
