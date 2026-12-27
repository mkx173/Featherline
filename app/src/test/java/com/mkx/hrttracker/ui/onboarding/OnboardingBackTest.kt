package com.mkx.hrttracker.ui.onboarding

import android.content.Context
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityState
import com.mkx.hrttracker.reminder.ReminderCapabilityReconciler
import com.mkx.hrttracker.reminder.ReminderCapabilityReconcilerEntryPoint
import com.mkx.hrttracker.reminder.ReminderCapabilityState
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Back steps back through onboarding, following the gesture; on the last step it opens the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class OnboardingBackTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val finished = mutableListOf<String>()
    private var failWrite: () -> Unit = {}
    private var writeFailsAtOnce = false
    private val uiState = MutableStateFlow(OnboardingUiState(isLoaded = true))
    private val capability = MutableStateFlow(ReminderCapabilityState())

    @Before
    fun setUp() {
        val reconciler = mockk<ReminderCapabilityReconciler>(relaxed = true)
        every { reconciler.state } returns capability
        val entryPoint = mockk<ReminderCapabilityReconcilerEntryPoint>()
        every { entryPoint.reminderCapabilityReconciler() } returns reconciler
        mockkStatic(EntryPointAccessors::class)
        every {
            EntryPointAccessors.fromApplication(any(), ReminderCapabilityReconcilerEntryPoint::class.java)
        } returns entryPoint

        val viewModel = mockk<OnboardingViewModel>(relaxed = true)
        every { viewModel.uiState } returns uiState
        every { viewModel.healthConnectState } returns MutableStateFlow(HealthConnectCapabilityState())
        every { viewModel.isWeightSyncing } returns MutableStateFlow(false)
        every { viewModel.healthConnectReadingProblem } returns MutableStateFlow(null)
        every { viewModel.onboardingMutationEvents } returns MutableSharedFlow()
        coEvery { viewModel.setRemindersEnabledDuringOnboarding(any()) } returns true
        coEvery { viewModel.setHrtModeDuringOnboarding(any()) } returns true
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                // As MainActivity hosts it. It never turns invisible: the write is still going.
                OnboardingOverHome(
                    visible = true,
                    home = { modifier -> Text("Home", modifier) },
                    onboarding = { leave ->
                        OnboardingScreen(
                            leave = leave,
                            onOpenPrivacyPolicy = {},
                            onCompleteEnabled = { finished += "enabled" },
                            onCompleteDeclined = {
                                finished += "declined"
                                failWrite = it
                                if (writeFailsAtOnce) it()
                            },
                            viewModel = viewModel,
                        )
                    },
                )
            }
        }
    }

    @After
    fun tearDown() = unmockkStatic(EntryPointAccessors::class)

    @Test
    fun aBackGesture_drawsTheStepBefore_cancelledItStays_releasedItGoesThere() {
        goToReminders()
        val reminders = node(R.string.onboarding_notifications_title)
        val shownAt = reminders.getUnclippedBoundsInRoot().left

        backGesture()
        assertTrue(reminders.getUnclippedBoundsInRoot().left > shownAt)
        node(R.string.onboarding_disclaimer_title).assertExists()
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(shownAt, reminders.getUnclippedBoundsInRoot().left)
        node(R.string.onboarding_disclaimer_title).assertDoesNotExist()

        backGesture()
        back()
        node(R.string.onboarding_disclaimer_title).assertExists()
        reminders.assertDoesNotExist()
    }

    @Test
    fun aBackGestureOnTheLastStep_slidesItOutToTheRight_cancelledItStays_releasedItOpensTheApp() {
        goToLastStep()
        val lastStep = node(R.string.onboarding_useful_title)
        val home = composeRule.onNodeWithText("Home")
        val shownAt = lastStep.getUnclippedBoundsInRoot().left

        backGesture()
        assertTrue(lastStep.getUnclippedBoundsInRoot().left > shownAt)
        assertTrue(home.getUnclippedBoundsInRoot().left < 0.dp)
        node(R.string.onboarding_hrt_mode_title).assertDoesNotExist()
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(shownAt, lastStep.getUnclippedBoundsInRoot().left)
        assertEquals(emptyList<String>(), finished)

        backGesture()
        back()
        assertEquals(listOf("declined"), finished)
        lastStep.assertDoesNotExist()
        assertEquals(0.dp, home.getUnclippedBoundsInRoot().left)
    }

    @Test
    fun theLastStepsButton_slidesItOutToTheLeft_andAFailedWriteBringsItBack() {
        goToLastStep()
        val lastStep = node(R.string.onboarding_useful_title)
        val shownAt = lastStep.getUnclippedBoundsInRoot().left

        composeRule.mainClock.autoAdvance = false
        node(R.string.onboarding_open_app).performClick()
        composeRule.mainClock.advanceTimeBy(150)
        assertTrue(lastStep.getUnclippedBoundsInRoot().left < shownAt)
        assertTrue(composeRule.onNodeWithText("Home").getUnclippedBoundsInRoot().left > 0.dp)
        // A Back as it leaves finishes nothing twice.
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(listOf("declined"), finished)
        lastStep.assertDoesNotExist()

        composeRule.runOnIdle { failWrite() }
        composeRule.waitForIdle()
        assertEquals(shownAt, lastStep.getUnclippedBoundsInRoot().left)
    }

    // The plan editor's write can land while the gesture is drawn: declining would turn it off again.
    // In the frame of the release, so nothing has recomposed with it.
    @Test
    fun remindersTurnedOnAsTheGestureIsReleased_stayOn() {
        goToLastStep()
        backGesture()
        composeRule.runOnUiThread {
            uiState.value = uiState.value.copy(remindersEnabled = true)
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertEquals(listOf("enabled"), finished)
    }

    @Test
    fun notificationAccessLostAsTheGestureIsReleased_leavesRemindersOff() {
        uiState.value = uiState.value.copy(remindersEnabled = true)
        goToLastStep()
        backGesture()
        composeRule.runOnUiThread {
            capability.value = ReminderCapabilityState(hasNotificationAccess = false)
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertEquals(listOf("declined"), finished)
    }

    @Test
    fun aWriteFailingBeforeTheFirstFrame_leavesTheNextGestureGoingRight() {
        writeFailsAtOnce = true
        goToLastStep()
        val lastStep = node(R.string.onboarding_useful_title)
        val shownAt = lastStep.getUnclippedBoundsInRoot().left
        click(R.string.onboarding_open_app)
        assertEquals(shownAt, lastStep.getUnclippedBoundsInRoot().left)

        backGesture()
        assertTrue(lastStep.getUnclippedBoundsInRoot().left > shownAt)
    }

    @Test
    fun aBackWhileTheLastStepSlidesIn_finishesNothing() {
        goToReminders()
        click(R.string.onboarding_continue)
        click(R.string.settings_hrt_mode_masculinizing)
        composeRule.mainClock.autoAdvance = false
        node(R.string.onboarding_continue).performClick()
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), finished)
        node(R.string.onboarding_useful_title).assertExists()
    }

    // The slide's direction holds until the page is back, or it stops short of its place.
    @Test
    fun aWriteFailingAsTheLastStepLeaves_bringsItBackToItsPlace() {
        goToLastStep()
        val lastStep = node(R.string.onboarding_useful_title)
        val shownAt = lastStep.getUnclippedBoundsInRoot().left

        composeRule.mainClock.autoAdvance = false
        node(R.string.onboarding_open_app).performClick()
        composeRule.mainClock.advanceTimeBy(160)
        composeRule.runOnUiThread { failWrite() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(shownAt, lastStep.getUnclippedBoundsInRoot().left)

        backGesture()
        assertTrue(lastStep.getUnclippedBoundsInRoot().left > shownAt)
    }

    @Test
    fun theProgressBar_staysShown_whileTheStepsChange() {
        assertFalse(isBarShown())
        click(R.string.onboarding_start_cta)
        assertTrue(isBarShown())
        repeat(2) { click(R.string.onboarding_disclaimer_acknowledge_read) }
        composeRule.mainClock.autoAdvance = false
        node(R.string.onboarding_continue).performClick()
        val shown = List(40) {
            composeRule.mainClock.advanceTimeByFrame()
            isBarShown()
        }
        assertEquals(List(40) { true }, shown)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTrue(isBarShown())
        backGesture()
        assertTrue(isBarShown())
        back()
        assertTrue(isBarShown())
    }

    // The first segment's pixels, done or current on every step that has the bar.
    private fun isBarShown(): Boolean {
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val x = with(composeRule.density) { 60.dp.roundToPx() }
        val background = image[2, image.height / 2]
        // Its middle: 24 dp down, 8 dp tall. The step's own header starts below it.
        return image[x, with(composeRule.density) { 28.dp.roundToPx() }] != background
    }

    private fun goToLastStep() {
        goToReminders()
        click(R.string.onboarding_continue)
        click(R.string.settings_hrt_mode_masculinizing)
        click(R.string.onboarding_continue)
        node(R.string.onboarding_useful_title).assertExists()
    }

    private fun goToReminders() {
        click(R.string.onboarding_start_cta)
        // The first tap scrolls to the bottom, which unlocks it.
        repeat(2) { click(R.string.onboarding_disclaimer_acknowledge_read) }
        click(R.string.onboarding_continue)
        node(R.string.onboarding_notifications_title).assertExists()
    }

    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher

    private fun backGesture() {
        composeRule.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT)) }
        composeRule.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT)) }
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun node(@StringRes text: Int) =
        composeRule.onNodeWithText(ApplicationProvider.getApplicationContext<Context>().getString(text))

    private fun click(@StringRes text: Int) {
        node(text).performClick()
        composeRule.waitForIdle()
    }
}
