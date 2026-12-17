package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class BackupSecurityKeySheetPinTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun doneRightAfterTyping_sendsTheWholePin() {
        var sent: String? = null
        composeRule.setContent {
            BackupSecurityKeySheet(
                status = null,
                prompt = SecurityKeyPromptUiState(needsPin = true),
                onSubmitPin = { sent = it },
                onCancel = {},
            )
        }
        composeRule.waitForIdle()

        // No frame between the typing and Done: the sheet hasn't composed what was typed. A
        // short PIN would cost one of the key's retries.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNode(hasSetTextAction()).performTextInput("12345678")
        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertEquals("12345678", sent)
    }
}
