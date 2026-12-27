package com.mkx.hrttracker.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.ui.components.follow
import com.mkx.hrttracker.ui.components.rememberSeekableBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingOverHomeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // Under the plan editor or the stock page, onboarding leaves to the left and comes back.
    @Test
    fun thePageUnder_leavesToTheLeftAsAnotherOpens_andComesBack() {
        var isOpen by mutableStateOf(false)
        composeRule.setContent {
            val motion = rememberSeekableBack(isOpen, label = "over")
            motion.follow(isOpen)
            Text("Under", Modifier.pageUnder(motion.transition))
        }
        fun left() = composeRule.onNodeWithText("Under").getUnclippedBoundsInRoot().left

        assertEquals(0.dp, left())
        isOpen = true
        composeRule.waitForIdle()
        assertEquals((-30).dp, left())
        isOpen = false
        composeRule.waitForIdle()
        assertEquals(0.dp, left())
    }

    private var isVisible by mutableStateOf(true)
    private var taps = 0
    private var failWrite: () -> Unit = {}

    // A tap anywhere on onboarding finishes it, as Open Featherline does.
    private fun setOnboarding() = composeRule.setContent {
        OnboardingOverHome(
            visible = isVisible,
            home = { Text("Home", it) },
            onboarding = { leave ->
                Box(
                    Modifier.fillMaxSize().clickable {
                        taps++
                        leave.start(forward = true) { failWrite = it }
                    },
                ) { Text("Onboarding") }
            },
        )
    }

    private fun tap() = composeRule.onRoot().performTouchInput { click() }

    private fun left(text: String) = composeRule.onNodeWithText(text).getUnclippedBoundsInRoot().left

    // A restored backup shows it again in the same session.
    @Test
    fun onboardingFinishedByItsButton_comesBackFromTheRight() {
        setOnboarding()
        tap()
        composeRule.waitForIdle()
        isVisible = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Onboarding").assertDoesNotExist()

        composeRule.mainClock.autoAdvance = false
        isVisible = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(150)
        assertTrue(left("Onboarding") > 0.dp)
        assertTrue(left("Home") < 0.dp)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0.dp, left("Onboarding"))
    }

    @Test
    fun onboardingTakesNoTaps_whileItLeaves() {
        setOnboarding()
        composeRule.mainClock.autoAdvance = false
        tap()
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(150)
        assertTrue(left("Onboarding") < 0.dp)
        tap()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(1, taps)

        // Back in place after a failed write, it takes them again.
        composeRule.runOnUiThread { failWrite() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        tap()
        composeRule.waitForIdle()
        assertEquals(2, taps)
    }
}
