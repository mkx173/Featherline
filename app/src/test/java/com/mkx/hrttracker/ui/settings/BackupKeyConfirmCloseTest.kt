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

/** Confirm's X asks to discard the key; its Back and system Back step back to the key page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class BackupKeyConfirmCloseTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun confirm_xAsksToDiscard_backAndSystemBackGoToTheKey() {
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
                    onCancelSetup = { calls += "cancel" },
                    onDiscardRequest = { calls += "discard" },
                    onKeepKey = {},
                    onSaved = {},
                    onConfirmInputChange = {},
                    onConfirm = {},
                    onConfirmBack = { calls += "back" },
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

        composeRule.onNodeWithContentDescription(context.getString(R.string.cancel)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.settings_backup_key_confirm_back)).performClick()
        // System Back, in the page's own window.
        composeRule.runOnIdle { ShadowDialog.getLatestDialog().onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(listOf("discard", "back", "back"), calls)
    }
}
