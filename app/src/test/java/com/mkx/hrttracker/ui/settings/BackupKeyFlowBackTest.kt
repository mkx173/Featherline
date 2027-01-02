package com.mkx.hrttracker.ui.settings

import android.content.Context
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.unit.Dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.DoneMessageVisuals
import com.mkx.hrttracker.ui.components.PageSnackbarHosts
import com.mkx.hrttracker.ui.components.showOnOpenPage
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    // System Back's gesture, in the latest window: started, drawn to each of [progress].
    private fun backGesture(vararg progress: Float): ComponentDialog {
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        composeRule.runOnIdle {
            dialog.onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        progress.forEach { p ->
            composeRule.runOnIdle {
                dialog.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, p, BackEventCompat.EDGE_LEFT))
            }
        }
        composeRule.waitForIdle()
        return dialog
    }

    // The window slides out as the gesture is drawn; let go of, it comes back and nothing ran; released, Done runs once.
    @Test
    fun aBackGesture_slidesTheWindowOut_cancelledNothingRuns_releasedItClosesOnce() {
        var key by mutableStateOf<String?>("K7QM3XRT9F2BHW4D")
        val calls = mutableListOf<String>()
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupWindow(key) { shown ->
                    BackupRecoveryKeyPage(recoveryKey = shown, createdLabel = null, onDone = { calls += "done"; key = null })
                }
            }
        }
        val done = composeRule.onNodeWithContentDescription(context.getString(R.string.settings_backup_key_done))
        composeRule.waitForIdle()
        val shownAt = done.getUnclippedBoundsInRoot().left

        val dialog = backGesture(0.2f, 0.5f)
        assertTrue(done.getUnclippedBoundsInRoot().left > shownAt)
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(shownAt, done.getUnclippedBoundsInRoot().left)
        assertTrue(dialog.isShowing)
        assertEquals(emptyList<String>(), calls)

        backGesture(0.5f)
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(listOf("done"), calls)
        assertFalse(dialog.isShowing)
    }

    // Closed for good it leaves to the right, as a page popped; with another page after it, to the left.
    @Test
    fun aWindowClosing_leavesToTheRight_orToTheLeftWhenAnotherComesNext() {
        var key by mutableStateOf<String?>("K7QM3XRT9F2BHW4D")
        var hasNext by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupWindow(key, hasNext = hasNext) { shown ->
                    BackupRecoveryKeyPage(recoveryKey = shown, createdLabel = null, onDone = {})
                }
            }
        }
        val done = composeRule.onNodeWithContentDescription(context.getString(R.string.settings_backup_key_done))
        composeRule.waitForIdle()
        val shownAt = done.getUnclippedBoundsInRoot().left

        fun leftWhileClosing(next: Boolean): Dp {
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnIdle { hasNext = next; key = null }
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeBy(150L)
            val left = done.getUnclippedBoundsInRoot().left
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            done.assertDoesNotExist()
            return left
        }
        assertTrue(leftWhileClosing(next = false) > shownAt)
        composeRule.runOnIdle { key = "K7QM3XRT9F2BHW4D" }
        composeRule.waitForIdle()
        assertTrue(leftWhileClosing(next = true) < shownAt)
    }

    @Composable
    private fun Flow(setup: BackupKeySetupUiState, onBack: () -> Unit) {
        BackupKeyFlow(
            keySetup = setup,
            isPasskeyInProgress = false,
            setupDone = null,
            newKeyActive = null,
            passkeyVerify = null,
            keyCreatedLabel = null,
            onIntroContinue = {},
            onBack = onBack,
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

    // In the flow, the step before slides in as the gesture is drawn: let go of, the key page stays; released, one step back.
    @Test
    fun aBackGestureInTheFlow_bringsTheStepBefore_cancelledNothingRuns_releasedItStepsBackOnce() {
        var setup by mutableStateOf(BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true))
        val calls = mutableListOf<String>()
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                Flow(setup) {
                    calls += "back"
                    setup = setup.copy(isIntroShown = true)
                }
            }
        }
        val introTitle = composeRule.onNodeWithText(context.getString(R.string.settings_backup_intro_title))
        composeRule.waitForIdle()
        setup = setup.copy(isIntroShown = false, isKeyShown = true)
        composeRule.waitForIdle()
        introTitle.assertDoesNotExist()

        val dialog = backGesture(0.2f, 0.5f)
        introTitle.assertExists()
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        introTitle.assertDoesNotExist()
        assertTrue(dialog.isShowing)
        assertEquals(emptyList<String>(), calls)

        backGesture(0.5f)
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(listOf("back"), calls)
        introTitle.assertExists()
        assertTrue(dialog.isShowing)
    }

    // The step before comes in without the message, which goes with the step it is on: drawn on both,
    // it would fade out with one and then again on the other.
    @Test
    fun aBackGestureInTheFlow_takesTheSnackbarWithTheStepLeft() {
        val appHost = SnackbarHostState()
        var setup by mutableStateOf(BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true))
        var postMessage by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (postMessage) LaunchedEffect(Unit) { appHost.showOnOpenPage(DoneMessageVisuals("Nothing to paste")) }
                Flow(setup) { setup = setup.copy(isIntroShown = true) }
            }
        }
        composeRule.waitForIdle()
        setup = setup.copy(isIntroShown = false, isKeyShown = true)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        postMessage = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(2_200)
        val message = composeRule.onAllNodesWithText("Nothing to paste")
        message.assertCountEquals(1)

        val dialog = backGesture(0.2f, 0.5f)
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithText(context.getString(R.string.settings_backup_intro_title)).assertExists()
        message.assertCountEquals(1)
        // Let go of: still on its step.
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.dispatchOnBackCancelled() }
        composeRule.mainClock.advanceTimeBy(1_000)
        message.assertCountEquals(1)

        backGesture(0.5f)
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.onBackPressed() }
        Snapshot.sendApplyNotifications()
        repeat(60) {
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue(message.fetchSemanticsNodes().size <= 1)
        }
        message.assertCountEquals(0)
    }

    // Not read yet, it stays on its step through the gesture: never on both.
    @Test
    fun aBackGestureInTheFlow_drawsASnackbarNotReadYetOnce() {
        val appHost = SnackbarHostState()
        var setup by mutableStateOf(BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true))
        var postMessage by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (postMessage) LaunchedEffect(Unit) { appHost.showOnOpenPage(DoneMessageVisuals("Nothing to paste")) }
                Flow(setup) { setup = setup.copy(isIntroShown = true) }
            }
        }
        composeRule.waitForIdle()
        setup = setup.copy(isIntroShown = false, isKeyShown = true)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        postMessage = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        val message = composeRule.onAllNodesWithText("Nothing to paste")

        backGesture(0.2f, 0.5f)
        repeat(30) {
            composeRule.mainClock.advanceTimeByFrame()
            message.assertCountEquals(1)
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_backup_intro_title)).assertExists()
    }

    // Released near its end, the step before is gone sooner than the message it was read with has
    // faded out: the step that comes doesn't show what is left of it.
    @Test
    fun aBackGestureReleasedNearItsEnd_leavesNothingOfAReadSnackbar() {
        val appHost = SnackbarHostState()
        var setup by mutableStateOf(BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true))
        var postMessage by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (postMessage) LaunchedEffect(Unit) { appHost.showOnOpenPage(DoneMessageVisuals("Nothing to paste")) }
                Flow(setup) { setup = setup.copy(isIntroShown = true) }
            }
        }
        composeRule.waitForIdle()
        setup = setup.copy(isIntroShown = false, isKeyShown = true)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        postMessage = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(2_200)
        val message = composeRule.onAllNodesWithText("Nothing to paste")
        val keyPage = composeRule.onAllNodesWithText(context.getString(R.string.settings_backup_key_reveal_title))
        keyPage.assertCountEquals(1)
        message.assertCountEquals(1)

        val dialog = backGesture(0.5f, 0.99f)
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.runOnIdle { dialog.onBackPressedDispatcher.onBackPressed() }
        Snapshot.sendApplyNotifications()
        repeat(40) {
            composeRule.mainClock.advanceTimeByFrame()
            if (keyPage.fetchSemanticsNodes().isEmpty()) message.assertCountEquals(0)
        }
        keyPage.assertCountEquals(0)
    }

    // Not read yet as the step changes: it stays, on the step that comes once the one before has gone.
    @Test
    fun aBackInTheFlow_leavesASnackbarNotReadYet() {
        val appHost = SnackbarHostState()
        var setup by mutableStateOf(BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true))
        var postMessage by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (postMessage) LaunchedEffect(Unit) { appHost.showOnOpenPage(DoneMessageVisuals("Nothing to paste")) }
                Flow(setup) { setup = setup.copy(isIntroShown = true) }
            }
        }
        composeRule.waitForIdle()
        setup = setup.copy(isIntroShown = false, isKeyShown = true)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        postMessage = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)

        setup = setup.copy(isIntroShown = true, isKeyShown = false)
        Snapshot.sendApplyNotifications()
        repeat(94) {
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue(composeRule.onAllNodesWithText("Nothing to paste").fetchSemanticsNodes().size <= 1)
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_backup_intro_title)).assertExists()
        composeRule.onAllNodesWithText("Nothing to paste").assertCountEquals(1)
        // Closed there, it fades out there.
        composeRule.onNodeWithContentDescription(context.getString(R.string.stock_snackbar_action_dismiss)).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onAllNodesWithText("Nothing to paste").assertCountEquals(1)
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onAllNodesWithText("Nothing to paste").assertCountEquals(0)
    }

    // A message posted on the flow goes to the flow window's own queue: not behind the app's snackbar
    // under it, on the step it was posted with and no other, never onto the window underneath, and
    // gone when the flow closes.
    // One still waiting its turn then is reported as not shown, for its poster to show on the page left.
    @Test
    fun aFlowSnackbar_isNotBehindTheAppsSnackbar_goesWithItsStep_andWhenTheFlowCloses() {
        val hadItsTurn = mutableMapOf<String, Boolean>()
        val appHost = SnackbarHostState()
        var showRecoveryKey by mutableStateOf(true)
        var setup by mutableStateOf<BackupKeySetupUiState?>(
            BackupKeySetupUiState(
                recoveryKey = "K7QM3XRT9F2BHW4D",
                isReplace = true,
                isIntroShown = false,
                isKeyShown = true,
                choices = listOf(SetupChoice.PASSKEY),
                hasLastStep = true,
                isChoosing = true,
            )
        )
        var verify by mutableStateOf<PasskeyVerifyUiState?>(PasskeyVerifyUiState(isSetup = true))
        var postMessage by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                // The app's snackbar, up since before the windows opened and held under them.
                LaunchedEffect(Unit) {
                    appHost.showSnackbar("Stock is low", actionLabel = "View", duration = SnackbarDuration.Indefinite)
                }
                if (postMessage) {
                    LaunchedEffect(Unit) {
                        // Each waits behind the one before.
                        listOf("Unable to set up encryption", "Renamed", "Deleted 2 backups").forEach { text ->
                            launch { hadItsTurn[text] = appHost.showOnOpenPage(DoneMessageVisuals(text)) }
                        }
                    }
                }
                BackupWindow( "K7QM3XRT9F2BHW4D".takeIf { showRecoveryKey }) { shown ->
                    BackupRecoveryKeyPage(recoveryKey = shown, createdLabel = null, onDone = { showRecoveryKey = false })
                }
                BackupKeyFlow(
                    keySetup = setup,
                    isPasskeyInProgress = false,
                    setupDone = null,
                    newKeyActive = null,
                    passkeyVerify = verify,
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
        composeRule.waitForIdle()

        // PasskeyVerify fails install and returns to Choose while posting the snackbar at the same time.
        // From here the clock is stepped by hand: a shown snackbar's time bar asks for every frame,
        // so waiting for idle would run out its five seconds.
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            verify = null
            postMessage = true
        }
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)

        // The Recovery key window's queue, then the flow's above it.
        assertEquals(2, PageSnackbarHosts.size)
        val (keyHost, flowHost) = PageSnackbarHosts.toList()
        assertEquals("Unable to set up encryption", flowHost.currentSnackbarData?.visuals?.message)
        assertEquals("Stock is low", appHost.currentSnackbarData?.visuals?.message)
        // Drawn only on the topmost flow window, never duplicated onto the Recovery key window underneath.
        composeRule.onAllNodesWithText("Unable to set up encryption").assertCountEquals(1)

        // Another step: the one in sight, read by now, goes with the step left.
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.runOnIdle { setup = setup?.copy(isChoosing = false) }
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals("Renamed", flowHost.currentSnackbarData?.visuals?.message)

        // Closing the flow window ends its message: it moves to no queue below.
        composeRule.runOnIdle { setup = null }
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(keyHost), PageSnackbarHosts.toList())
        assertNull(flowHost.currentSnackbarData)
        assertNull(keyHost.currentSnackbarData)
        assertEquals("Stock is low", appHost.currentSnackbarData?.visuals?.message)
        assertEquals(
            mapOf("Unable to set up encryption" to true, "Renamed" to true, "Deleted 2 backups" to false),
            hadItsTurn,
        )
    }

    // A message that reaches a key page while one of its sheets is open (a delete's result, say)
    // waits under the sheet's scrim, then gets its full time once the sheet closes.
    @Test
    fun aPageSnackbar_waitsWhileASheetIsOverThePage_thenGetsItsTime() {
        val appHost = SnackbarHostState()
        var setup by mutableStateOf(
            BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true, isDiscardShown = true)
        )
        var postMessage by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (postMessage) {
                    LaunchedEffect(Unit) { appHost.showOnOpenPage(DoneMessageVisuals("Deleted 2 backups")) }
                }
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
        composeRule.waitForIdle()
        val pageHost = PageSnackbarHosts.single()

        composeRule.mainClock.autoAdvance = false
        postMessage = true
        Snapshot.sendApplyNotifications()
        // Far past its five seconds, under the Discard sheet.
        composeRule.mainClock.advanceTimeBy(30_000)
        assertEquals("Deleted 2 backups", pageHost.currentSnackbarData?.visuals?.message)

        setup = setup.copy(isDiscardShown = false)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(2_000)
        assertEquals("Deleted 2 backups", pageHost.currentSnackbarData?.visuals?.message)
        composeRule.mainClock.advanceTimeBy(30_000)
        assertNull(pageHost.currentSnackbarData)
    }

    // Discard closes its sheet and the key page at once: a delete's result held under the sheet the
    // whole time was never seen, so it is not counted as shown and comes back on the page left.
    @Test
    fun aPageSnackbar_heldUnderTheDiscardSheet_isNotCountedAsShownWhenDiscardClosesThePage() {
        val appHost = SnackbarHostState()
        var setup by mutableStateOf<BackupKeySetupUiState?>(
            BackupKeySetupUiState(recoveryKey = "K7QM3XRT9F2BHW4D", isIntroShown = true, isDiscardShown = true)
        )
        var postMessage by mutableStateOf(false)
        var hadItsTurn: Boolean? = null
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (postMessage) {
                    LaunchedEffect(Unit) { hadItsTurn = appHost.showOnOpenPage(DoneMessageVisuals("Deleted 2 backups")) }
                }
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
        composeRule.waitForIdle()
        val pageHost = PageSnackbarHosts.single()

        composeRule.runOnIdle { postMessage = true }
        composeRule.waitForIdle()
        assertEquals("Deleted 2 backups", pageHost.currentSnackbarData?.visuals?.message)

        // Discard: the sheet and the page close together.
        composeRule.runOnIdle { setup = null }
        composeRule.waitForIdle()
        assertTrue(PageSnackbarHosts.isEmpty())
        assertEquals(false, hadItsTurn)
    }
}
