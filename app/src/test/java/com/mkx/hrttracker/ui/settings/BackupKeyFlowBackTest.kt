package com.mkx.hrttracker.ui.settings

import android.content.Context
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    // FLAG_SECURE only while the key is on screen: the intro and Choose take the activity's flag.
    @Test
    fun theWindowIsSecureOnlyOnTheKeyPages() {
        var setup by mutableStateOf(BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true))
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupKeyFlow(
                    keySetup = setup,
                    isPasskeyInProgress = false,
                    setupDone = null,
                    newKeyActive = null,
                    passkeyVerify = null,
                    keyCreatedLabel = null,
                    onIntroContinue = {},
                    onBack = {},
                    onCancelSetup = {},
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
        fun isSecure(): Boolean {
            composeRule.waitForIdle()
            val flags = ShadowDialog.getLatestDialog().window!!.attributes.flags
            return flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        }

        assertFalse(isSecure())
        setup = setup.copy(isIntroShown = false)
        assertTrue(isSecure())
        setup = setup.copy(confirm = BackupKeyConfirmUiState())
        assertTrue(isSecure())
        // Once Confirm has slid out.
        setup = setup.copy(isChoosing = true)
        assertFalse(isSecure())
    }

    // Closed on the key page, the window slides out first: still secure, and Back does nothing meanwhile.
    @Test
    fun aClosingWindowStaysSecure_andTakesNoBack_untilItHasSlidOut() {
        var setup by mutableStateOf<BackupKeySetupUiState?>(
            BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = false),
        )
        val calls = mutableListOf<String>()
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupKeyFlow(
                    keySetup = setup,
                    isPasskeyInProgress = false,
                    setupDone = null,
                    newKeyActive = null,
                    passkeyVerify = null,
                    keyCreatedLabel = null,
                    onIntroContinue = {},
                    onBack = { calls += "back" },
                    onCancelSetup = {},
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
        composeRule.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog()
        assertEquals(0, dialog.window!!.attributes.windowAnimations)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            setup = null
            Snapshot.sendApplyNotifications()
        }
        // Two frames: the recomposition that starts the slide, then its first step.
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithContentDescription(context.getString(R.string.navigate_back)).assertExists()
        assertTrue(dialog.isShowing)
        assertTrue(dialog.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        composeRule.runOnIdle { dialog.onBackPressed() }
        assertEquals(emptyList<String>(), calls)

        composeRule.mainClock.advanceTimeBy(500)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse(dialog.isShowing)
    }
}
