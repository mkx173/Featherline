package com.mkx.hrttracker.ui.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SplitSwitchListItemTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val switches = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    // Off, the row is one switch: TalkBack finds one, and the text side turns it on.
    @Test
    fun off_theRowIsOneSwitch_andItsTextTurnsItOn() {
        val changes = mutableListOf<Boolean>()
        var opened = 0
        composeRule.setContent {
            SplitSwitchListItem(title = "Repeat", checked = false, onCheckedChange = { changes += it }, onClick = { opened++ })
        }

        assertEquals(1, composeRule.onAllNodes(switches).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Repeat", useUnmergedTree = true).performClick()

        assertEquals(listOf(true), changes)
        assertEquals(0, opened)
    }

    // On, the text side opens and the switch side is the switch.
    @Test
    fun on_theTextOpens() {
        val changes = mutableListOf<Boolean>()
        var opened = 0
        composeRule.setContent {
            SplitSwitchListItem(title = "Repeat", checked = true, onCheckedChange = { changes += it }, onClick = { opened++ })
        }

        assertEquals(1, composeRule.onAllNodes(switches).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Repeat", useUnmergedTree = true).performClick()

        assertEquals(emptyList<Boolean>(), changes)
        assertEquals(1, opened)
    }

    // Off, Tab stops on the row alone: a second Tab finds nothing else and stays there.
    @OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
    @Test
    fun off_tabStopsOnTheRowOnly() {
        composeRule.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            SplitSwitchListItem(title = "Repeat", checked = false, onCheckedChange = {}, onClick = {})
        }
        composeRule.waitForIdle()

        composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
        composeRule.onNodeWithText("Repeat").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
        composeRule.onNodeWithText("Repeat").assertIsFocused()
    }

    // Toggling off -> on -> off keeps Role.Switch on the same SemanticsNode id so TalkBack keeps
    // accessibility focus and dispatches CONTENT_CHANGE_TYPE_CHECKED in both directions.
    @Test
    fun toggling_keepsTheSameSwitchSemanticsNodeId() {
        var checked by mutableStateOf(false)
        composeRule.setContent {
            SplitSwitchListItem(
                title = "Repeat",
                supportingText = if (checked) "3 × 15 min" else "Off",
                checked = checked,
                onCheckedChange = { checked = it },
                onClick = {},
            )
        }
        composeRule.waitForIdle()
        val offId = composeRule.onNode(switches).fetchSemanticsNode().id

        checked = true
        composeRule.waitForIdle()
        val onId = composeRule.onNode(switches).fetchSemanticsNode().id
        assertEquals(offId, onId)

        checked = false
        composeRule.waitForIdle()
        val offAgainId = composeRule.onNode(switches).fetchSemanticsNode().id
        assertEquals(offId, offAgainId)
    }
}
