package com.mkx.hrttracker.ui.components

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
class ScrollFieldTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // Two options leave no steps between the ends, so Android's scroll moves a twentieth of the
    // range: forward and back each still move one option.
    @Test
    fun aTwoOptionWheel_movesOneOptionOnEachAccessibilityScroll() {
        val labels = listOf("Feb", "Mar")
        composeRule.setContent {
            ScrollField(
                state = rememberScrollFieldState(itemCount = 2),
                contentDescription = "Month",
                optionDescription = labels::get,
            ) { option -> Text(labels[option]) }
        }
        composeRule.waitForIdle()
        assertEquals("Feb", state())

        assertTrue(platformAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
        composeRule.waitForIdle()
        assertEquals("Mar", state())

        assertTrue(platformAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD))
        composeRule.waitForIdle()
        assertEquals("Feb", state())
    }

    // Being typed into, the wheel is shown only: TalkBack skips it and can't move it.
    @Test
    fun aWheelNotInteractive_isHiddenFromAccessibility() {
        composeRule.setContent {
            ScrollField(
                state = rememberScrollFieldState(itemCount = 2),
                contentDescription = "Month",
                optionDescription = { "$it" },
                interactive = false,
            ) { option -> Text("$option") }
        }
        composeRule.onNodeWithContentDescription("Month")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Focused))
    }

    private fun state(): String? = composeRule.onNodeWithContentDescription("Month")
        .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    /** The action as Android delivers it: through the compose view's accessibility node provider. */
    private fun platformAction(action: Int): Boolean {
        val id = composeRule.onNodeWithContentDescription("Month").fetchSemanticsNode().id
        var result = false
        composeRule.runOnUiThread {
            val content = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val composeView = generateSequence(content as View) { (it as? ViewGroup)?.getChildAt(0) }
                .first { it.accessibilityNodeProvider != null }
            result = composeView.accessibilityNodeProvider.performAction(id, action, null)
        }
        return result
    }
}
