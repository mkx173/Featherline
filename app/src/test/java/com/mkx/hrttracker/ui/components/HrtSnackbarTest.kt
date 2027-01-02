package com.mkx.hrttracker.ui.components

import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HrtSnackbarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Visuals(override val actionLabel: String?) : SnackbarVisuals {
        override val message = "Stock is low"
        override val withDismissAction = false
        override val duration = SnackbarDuration.Indefinite
    }

    private class Data(override val visuals: SnackbarVisuals) : SnackbarData {
        var dismissed = 0
        override fun performAction() = Unit
        override fun dismiss() {
            dismissed++
        }
    }

    // As Android does when "Time to take action" is set or TalkBack is on: longer with a button.
    private val slowerWithControls = object : AccessibilityManager {
        override fun calculateRecommendedTimeoutMillis(
            originalTimeoutMillis: Long,
            containsIcons: Boolean,
            containsText: Boolean,
            containsControls: Boolean,
        ): Long = if (containsControls) 20_000 else originalTimeoutMillis
    }

    // As TalkBack on Android 8 and 9, for one with controls: no end.
    private val withNoEnd = object : AccessibilityManager {
        override fun calculateRecommendedTimeoutMillis(
            originalTimeoutMillis: Long,
            containsIcons: Boolean,
            containsText: Boolean,
            containsControls: Boolean,
        ): Long = Long.MAX_VALUE
    }

    private val app = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private var isAppLocked by mutableStateOf(false)
    private var isHeld by mutableStateOf(false)

    private fun show(data: Data, accessibilityManager: AccessibilityManager = slowerWithControls) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAccessibilityManager provides accessibilityManager,
                LocalAppLocked provides isAppLocked,
                LocalLifecycleOwner provides app,
            ) {
                HrtSnackbar(data, isHeld = isHeld)
            }
        }
    }

    @Test
    fun withAnAction_staysAsLongAsTheSystemAsks() {
        val data = Data(Visuals(actionLabel = "View"))
        show(data)
        composeRule.mainClock.advanceTimeBy(6_000)
        assertEquals(0, data.dismissed)
        composeRule.mainClock.advanceTimeBy(15_000)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun withoutControls_closesAfterFiveSeconds() {
        val data = Data(Visuals(actionLabel = null))
        show(data)
        composeRule.mainClock.advanceTimeBy(5_500)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun underTheAppLock_waitsForTheUnlock_thenGetsItsFiveSeconds() {
        isAppLocked = true
        val data = Data(Visuals(actionLabel = null))
        show(data)
        composeRule.mainClock.advanceTimeBy(30_000)
        assertEquals(0, data.dismissed)

        isAppLocked = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(4_500)
        assertEquals(0, data.dismissed)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun whileHeld_waitsOutOfSight_thenGetsItsFiveSeconds() {
        isHeld = true
        val data = Data(Visuals(actionLabel = null))
        show(data)
        composeRule.mainClock.advanceTimeBy(30_000)
        assertEquals(0, data.dismissed)
        composeRule.onNodeWithText("Stock is low").assertDoesNotExist()

        isHeld = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Stock is low").assertExists()
        composeRule.mainClock.advanceTimeBy(4_000)
        assertEquals(0, data.dismissed)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun withAnAction_heldPartWay_goesOnWithTheTimeItHadLeft() {
        val data = Data(Visuals(actionLabel = "View"))
        show(data)
        composeRule.mainClock.advanceTimeBy(3_000)

        isHeld = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(30_000)
        assertEquals(0, data.dismissed)
        composeRule.onNodeWithText("Stock is low").assertExists()

        // 20 seconds with its button, 3 of them run.
        isHeld = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(16_500)
        assertEquals(0, data.dismissed)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun withoutAnAction_endsWhenSomethingOpensOverIt() {
        val data = Data(Visuals(actionLabel = null))
        show(data)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(0, data.dismissed)

        isHeld = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun inTheBackground_waits_thenGoesOnWithTheTimeItHadLeft() {
        val data = Data(Visuals(actionLabel = null))
        show(data)
        composeRule.mainClock.advanceTimeBy(2_000)

        app.registry.currentState = Lifecycle.State.CREATED
        composeRule.mainClock.advanceTimeBy(30_000)
        assertEquals(0, data.dismissed)

        app.registry.currentState = Lifecycle.State.RESUMED
        composeRule.mainClock.advanceTimeBy(2_500)
        assertEquals(0, data.dismissed)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun withNoEnd_staysAndAsksForNoFrames() {
        val data = Data(Visuals(actionLabel = "View"))
        show(data, accessibilityManager = withNoEnd)
        composeRule.mainClock.advanceTimeBy(60_000)
        assertEquals(0, data.dismissed)

        // Idle at once: no countdown is asking for every frame.
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, data.dismissed)
    }

    @Test
    fun drawnAnewByAnotherPage_goesOnWithTheTimeItHadLeft() {
        val data = Data(Visuals(actionLabel = null))
        var step by mutableStateOf(0)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides app) {
                key(step) { HrtSnackbar(data) }
            }
        }
        composeRule.mainClock.advanceTimeBy(3_000)

        step = 1
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_500)
        assertEquals(0, data.dismissed)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, data.dismissed)
    }

    @Test
    fun aPageChange_dismissesTheOneInSight_notOnePostedWithIt() {
        val host = SnackbarHostState()
        var page by mutableStateOf("Home")
        val posted = mutableStateListOf<String>()
        composeRule.setContent {
            DismissSnackbarOnPageChange(host, page)
            SnackbarHost(host) { HrtSnackbar(it) }
            posted.forEach { text ->
                key(text) { LaunchedEffect(Unit) { host.showSnackbar(ErrorMessageVisuals(text)) } }
            }
        }
        composeRule.mainClock.autoAdvance = false
        posted += "On Home"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.onNodeWithText("On Home").assertExists()

        page = "Plan"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("On Home").assertDoesNotExist()

        // Saved, and the editor closes with it.
        posted += "Posted leaving Plan"
        page = "Home"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("Posted leaving Plan").assertExists()
    }

    // Under two seconds in sight it can't have been read: it stays, for its five in all, and the
    // next page change takes it.
    @Test
    fun aPageChange_leavesOneNotReadYet_withTheTimeItHasLeft() {
        val host = SnackbarHostState()
        var page by mutableStateOf("Backup")
        showOnPages(host, ErrorMessageVisuals("Newer version")) { page }
        composeRule.mainClock.advanceTimeBy(1_500)

        page = "Settings"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("Newer version").assertExists()
        composeRule.mainClock.advanceTimeBy(3_500)
        composeRule.onNodeWithText("Newer version").assertDoesNotExist()
    }

    @Test
    fun aSecondPageChange_dismissesOneReadByThen() {
        val host = SnackbarHostState()
        var page by mutableStateOf("Backup")
        showOnPages(host, ErrorMessageVisuals("Newer version")) { page }
        composeRule.mainClock.advanceTimeBy(1_500)
        page = "Settings"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)

        page = "About"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Newer version").assertDoesNotExist()
    }

    @Test
    fun aPageChange_leavesOneWithAnAction() {
        val host = SnackbarHostState()
        var page by mutableStateOf("Home")
        showOnPages(host, Visuals(actionLabel = "View")) { page }
        composeRule.mainClock.advanceTimeBy(5_000)

        page = "Plan"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(4_000)
        composeRule.onNodeWithText("Stock is low").assertExists()
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.onNodeWithText("Stock is low").assertDoesNotExist()
    }

    private fun showOnPages(host: SnackbarHostState, visuals: SnackbarVisuals, page: () -> String) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            DismissSnackbarOnPageChange(host, page())
            SnackbarHost(host) { HrtSnackbar(it) }
            LaunchedEffect(Unit) { host.showSnackbar(visuals) }
        }
    }

    // TalkBack on Android 8 and 9: it never ends by itself, but it has been read all the same.
    @Test
    fun aPageChange_dismissesOneWithNoEnd() {
        val host = SnackbarHostState()
        var page by mutableStateOf("Home")
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides withNoEnd) {
                DismissSnackbarOnPageChange(host, page)
                SnackbarHost(host) { HrtSnackbar(it) }
                LaunchedEffect(Unit) { host.showSnackbar(ErrorMessageVisuals("On Home")) }
            }
        }
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.onNodeWithText("On Home").assertExists()

        page = "Plan"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("On Home").assertDoesNotExist()
    }

    // Time away is not time in sight, for one with no end either.
    @Test
    fun withNoEnd_isNotReadInTheBackground() {
        val data = Data(Visuals(actionLabel = null))
        show(data, accessibilityManager = withNoEnd)
        composeRule.mainClock.advanceTimeBy(500)

        app.registry.currentState = Lifecycle.State.CREATED
        composeRule.mainClock.advanceTimeBy(30_000)
        assertFalse(data.goesWithPage)

        app.registry.currentState = Lifecycle.State.RESUMED
        composeRule.mainClock.advanceTimeBy(1_500)
        assertFalse(data.goesWithPage)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertTrue(data.goesWithPage)
    }

    // On the app's queue, as the nav host posts: each of [posted] in turn, over pages.
    private fun postInTheApp(host: SnackbarHostState, posted: List<SnackbarVisuals>, page: () -> String) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            DismissSnackbarOnPageChange(host, page())
            SnackbarHost(host) { HrtSnackbar(it, isHeld = isHeld) }
            posted.forEach { visuals ->
                key(visuals) { LaunchedEffect(Unit) { host.showOnOpenPage(visuals) } }
            }
        }
    }

    // The plan editor's lock tapped again and again: no tap adds five more seconds.
    @Test
    fun inTheApp_theSameMessageAgain_doesNotQueueUp() {
        val posted = mutableStateListOf<SnackbarVisuals>()
        postInTheApp(SnackbarHostState(), posted) { "Editor" }
        repeat(4) {
            posted += InfoMessageVisuals("Locked")
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeBy(300)
        }
        composeRule.onNodeWithText("Locked").assertExists()
        composeRule.mainClock.advanceTimeBy(5_500)
        composeRule.onNodeWithText("Locked").assertDoesNotExist()

        // Behind one with an action, which stays: once, after it.
        posted += Visuals(actionLabel = "View")
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(300)
        repeat(4) {
            posted += InfoMessageVisuals("Locked")
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeBy(300)
        }
        composeRule.onNodeWithText("Stock is low").assertExists()
        composeRule.mainClock.advanceTimeBy(10_000)
        composeRule.onNodeWithText("Locked").assertExists()
        composeRule.mainClock.advanceTimeBy(5_500)
        composeRule.onNodeWithText("Locked").assertDoesNotExist()
    }

    // View from the page before doesn't keep an error waiting; on its own page, and for anything but
    // an error, it does.
    @Test
    fun inTheApp_anErrorTakesThePlaceOfAnActionFromThePageBefore() {
        var page by mutableStateOf("Home")
        val posted = mutableStateListOf<SnackbarVisuals>(Visuals(actionLabel = "View"))
        postInTheApp(SnackbarHostState(), posted) { page }
        composeRule.mainClock.advanceTimeBy(500)
        posted += ErrorMessageVisuals("Error on Home")
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("Stock is low").assertExists()
        composeRule.mainClock.advanceTimeBy(15_000)

        posted += Visuals(actionLabel = "View")
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        page = "Backup"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        posted += DoneMessageVisuals("Backup saved")
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Stock is low").assertExists()
        composeRule.mainClock.advanceTimeBy(15_000)

        posted += Visuals(actionLabel = "View")
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        page = "Settings"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        posted += ErrorMessageVisuals("Unable to save backup")
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Stock is low").assertDoesNotExist()
        composeRule.onNodeWithText("Unable to save backup").assertExists()
    }

    private fun SnapshotStateList<SnackbarVisuals>.post(vararg visuals: SnackbarVisuals) {
        this += visuals
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
    }

    private fun assertOnlyInSight(text: String, vararg others: String) {
        composeRule.onNodeWithText(text).assertExists()
        others.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
    }

    // What waits behind one with an action doesn't hold up an error, and comes after it with all its time.
    @Test
    fun inTheApp_anErrorGoesAheadOfTheOnesWaiting_andNoneIsLost() {
        var page by mutableStateOf("Editor")
        val posted = mutableStateListOf<SnackbarVisuals>()
        postInTheApp(SnackbarHostState(), posted) { page }
        posted.post(ActionMessageVisuals("Stock is low", "View"))
        posted.post(InfoMessageVisuals("Locked"), ActionMessageVisuals("Track stock", "Enable"))
        assertOnlyInSight("Stock is low", "Locked", "Track stock")
        page = "Plan"
        posted.post()

        posted.post(ErrorMessageVisuals("Unable to save"))
        assertOnlyInSight("Unable to save", "Stock is low", "Locked", "Track stock")
        composeRule.mainClock.advanceTimeBy(5_000)
        assertOnlyInSight("Locked", "Unable to save", "Track stock")
        composeRule.mainClock.advanceTimeBy(5_000)
        assertOnlyInSight("Track stock", "Unable to save", "Locked")
        composeRule.mainClock.advanceTimeBy(9_000)
        assertOnlyInSight("Track stock")
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.onNodeWithText("Track stock").assertDoesNotExist()
    }

    // On its own page one with an action stays, and the error is the next one.
    @Test
    fun inTheApp_anErrorIsNextAfterAnActionOnItsOwnPage() {
        val posted = mutableStateListOf<SnackbarVisuals>()
        postInTheApp(SnackbarHostState(), posted) { "Home" }
        posted.post(ActionMessageVisuals("Stock is low", "View"))
        posted.post(InfoMessageVisuals("Locked"))
        posted.post(ErrorMessageVisuals("Unable to save"))
        assertOnlyInSight("Stock is low", "Locked", "Unable to save")
        composeRule.mainClock.advanceTimeBy(9_500)
        assertOnlyInSight("Unable to save", "Stock is low", "Locked")
        composeRule.mainClock.advanceTimeBy(5_500)
        assertOnlyInSight("Locked", "Unable to save")
    }

    // View and Enable take the place of a message in sight, as any other does.
    @Test
    fun inTheApp_oneWithAnActionTakesThePlaceOfAMessageInSight() {
        val host = SnackbarHostState()
        var isLow by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SnackbarHost(host) { HrtSnackbar(it) }
            LaunchedEffect(Unit) { host.showOnOpenPage(DoneMessageVisuals("Backup saved")) }
            if (isLow) LaunchedEffect(Unit) { host.showInTurn(ActionMessageVisuals("Stock is low", "View")) }
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Backup saved").assertExists()

        isLow = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        assertOnlyInSight("Stock is low", "Backup saved")
    }

    // Twice before the first is seen, as both posted under a sheet: once is enough here too.
    @Test
    fun inTheApp_theSameMessageTwiceBeforeItIsSeen_showsOnce() {
        val posted = mutableStateListOf<SnackbarVisuals>()
        isHeld = true
        postInTheApp(SnackbarHostState(), posted) { "Home" }
        posted.post(DoneMessageVisuals("Patch removed"))
        posted.post(DoneMessageVisuals("Patch removed"))
        composeRule.onNodeWithText("Patch removed").assertDoesNotExist()

        isHeld = false
        posted.post()
        composeRule.onNodeWithText("Patch removed").assertExists()
        composeRule.mainClock.advanceTimeBy(5_500)
        composeRule.onNodeWithText("Patch removed").assertDoesNotExist()
    }

    // Posted together, the error isn't held up by the one that came first but hasn't been seen.
    @Test
    fun inTheApp_anErrorPostedWithAnother_showsFirst() {
        val posted = mutableStateListOf<SnackbarVisuals>()
        postInTheApp(SnackbarHostState(), posted) { "Home" }
        posted.post(InfoMessageVisuals("Locked"), ErrorMessageVisuals("Unable to save"))
        assertOnlyInSight("Unable to save", "Locked")
        composeRule.mainClock.advanceTimeBy(5_000)
        assertOnlyInSight("Locked", "Unable to save")
    }

    // Paste tapped again and again with an empty clipboard: each tap is answered, and none queue up.
    @Test
    fun onAPage_aNewMessageReplacesTheOneInSight() {
        val appHost = SnackbarHostState()
        val posted = mutableStateListOf<String>()
        composeRule.setContent {
            val pageHost = rememberPageSnackbarHostState(isOpen = true)
            SnackbarHost(pageHost) { HrtSnackbar(it) }
            posted.forEach { text ->
                key(text) { LaunchedEffect(Unit) { appHost.showOnOpenPage(ErrorMessageVisuals(text)) } }
            }
        }
        composeRule.mainClock.autoAdvance = false
        posted += "First"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("First").assertExists()

        posted += "Second"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)

        composeRule.onNodeWithText("First").assertDoesNotExist()
        composeRule.onNodeWithText("Second").assertExists()
    }
}
