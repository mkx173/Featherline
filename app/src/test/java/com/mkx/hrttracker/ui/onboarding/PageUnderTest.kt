package com.mkx.hrttracker.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.ui.components.follow
import com.mkx.hrttracker.ui.components.rememberSeekableBack
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageUnderTest {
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
}
