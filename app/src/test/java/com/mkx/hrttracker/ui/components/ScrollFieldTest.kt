package com.mkx.hrttracker.ui.components

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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

    // The caption below LabeledScrollField is hidden from semantics so it neither duplicates the
    // wheel's contentDescription nor merges into a disabled parent card in SplitSwitchListItem.
    @Test
    fun labeledScrollField_captionDoesNotLeakIntoSemantics() {
        composeRule.setContent {
            SplitSwitchListItem(
                title = "Repeat reminders",
                checked = true,
                onCheckedChange = {},
                onClick = {},
                belowContent = {
                    LabeledScrollField(
                        state = rememberScrollFieldState(itemCount = 3, initialOption = 1),
                        labels = listOf("1", "2", "3"),
                        label = "Repeats",
                    )
                },
            )
        }
        composeRule.waitForIdle()

        assertEquals(1, composeRule.onAllNodesWithContentDescription("Repeats").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Repeats").fetchSemanticsNodes().size)
    }

    // At 200% accessibility font scale, wheel items stay clamped so they do not grow past the slot.
    @Test
    fun scrollField_clampsItemFontScaleAtLargeFontScale() {
        var observedFontScale = 0f
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                ScrollField(
                    state = rememberScrollFieldState(itemCount = 3, initialOption = 1),
                    contentDescription = "Hour",
                    optionDescription = { "%02d".format(it) },
                    modifier = Modifier
                        .width(ScrollFieldDefaults.ContainerMinWidth2Digits)
                        .height(ScrollFieldDefaults.ContainerMinHeight),
                ) { option ->
                    observedFontScale = LocalDensity.current.fontScale
                    Text(
                        text = "%02d".format(option),
                        style = MaterialTheme.typography.displayLargeEmphasized,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        assertTrue("wheel fontScale should be clamped (was $observedFontScale)", observedFontScale <= ScrollFieldDefaults.MaxFontScale)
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
