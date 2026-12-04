package com.mkx.hrttracker.ui.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Until the key is installed the flow's top button is a Back arrow, which does what system Back does; Confirm has no second Back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class BackupKeyFlowBackTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun confirm_theArrowAndSystemBackStepBack_andNoOtherBackIsShown() {
        val calls = mutableListOf<String>()
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupKeyFlow(
                    keySetup = BackupKeySetupUiState(
                        recoveryKey = "K7QM3XRT9F2BHW4D",
                        isIntroShown = false,
                        confirm = BackupKeyConfirmUiState(),
                    ),
                    isPasskeyInProgress = false,
                    setupDone = null,
                    newKeyActive = null,
                    passkeyVerify = null,
                    keyCreatedLabel = null,
                    onIntroContinue = {},
                    onBack = { calls += "back" },
                    onCancelSetup = { calls += "cancel" },
                    onKeepKey = {},
                    onSaved = {},
                    onConfirmInputChange = {},
                    onConfirm = {},
                    onChoose = {},
                    onNotNowRequest = {},
                    onDismissNotNow = {},
                    onNotNow = {},
                    onSetupDone = {},
                    onUsePasskey = {},
                    onLeavePasskeyVerify = {},
                    onStopPasskeyVerify = {},
                    onDismissLeavePasskeyVerify = {},
                    onKeep = {},
                    onLeaveNewKeyActive = {},
                    onConfirmLeave = {},
                    onDismissLeave = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.navigate_back)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.cancel)).assertDoesNotExist()
        composeRule.onNodeWithText("Back").assertDoesNotExist()
        // System Back, in the page's own window.
        composeRule.runOnIdle { ShadowDialog.getLatestDialog().onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(listOf("back", "back"), calls)
    }
}
