package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class BackupRestorePasswordPageTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aTypedPassword_isReportedAsEdited_andRestoresWithIt() {
        var restored: String? = null
        var edits = 0
        composeRule.setContent {
            BackupRestorePasswordPage(
                displayName = null,
                isInProgress = false,
                minimumPasswordLength = 6,
                onRestore = { restored = it },
                onCancel = {},
                onPasswordEdited = { edits++ },
            )
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("correct horse")
        composeRule.waitForIdle()
        assertTrue(edits > 0)

        composeRule.onNodeWithText("Restore").performClick()
        assertEquals("correct horse", restored)
    }

    @Test
    fun restoreIsDisabled_andDoneDoesNothing_untilThePasswordIsLongEnough() {
        val restored = mutableListOf<String>()
        composeRule.setContent {
            BackupRestorePasswordPage(
                displayName = null,
                isInProgress = false,
                minimumPasswordLength = 6,
                onRestore = { restored += it },
                onCancel = {},
            )
        }
        composeRule.onNodeWithText("Restore").assertIsNotEnabled()

        composeRule.onNode(hasSetTextAction()).performTextInput("12345")
        composeRule.onNodeWithText("Restore").assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performImeAction()
        assertEquals(emptyList<String>(), restored)

        composeRule.onNode(hasSetTextAction()).performTextInput("6")
        composeRule.onNodeWithText("Restore").assertIsEnabled()
    }

    @Test
    fun doneRightAfterTyping_restoresWithAllOfIt() {
        var restored: String? = null
        composeRule.setContent {
            BackupRestorePasswordPage(
                displayName = null,
                isInProgress = false,
                minimumPasswordLength = 6,
                onRestore = { restored = it },
                onCancel = {},
            )
        }
        composeRule.waitForIdle()

        // No frame between the typing and Done: the page hasn't composed what was typed.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNode(hasSetTextAction()).performTextInput("12345678")
        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertEquals("12345678", restored)
    }
}
