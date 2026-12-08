package com.mkx.hrttracker.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.text.DateFormatSymbols
import java.time.LocalTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TimePickerModalTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun string(resId: Int): String = RuntimeEnvironment.getApplication().getString(resId)

    private fun hourNode(): SemanticsNodeInteraction =
        composeRule.onNodeWithContentDescription(string(R.string.time_scroll_hour))

    // Pasting "1:05" (via clipboard PasteText or direct text input) and selecting ranges are
    // disabled on the typing fields, so 08:00 stays 08:00 instead of becoming 10:50.
    @Test
    fun typingFields_disablePasteAndSelection() {
        var selected: LocalTime? = null
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                TimePickerModal(
                    onTimeSelected = { selected = it; true },
                    onDismiss = {},
                    initialTime = LocalTime.of(8, 0),
                    is24Hour = true,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(string(R.string.time_input_keyboard)).performClick()
        composeRule.waitForIdle()

        val clipboard = RuntimeEnvironment.getApplication()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("time", "1:05"))

        val hourField = composeRule.onNode(
            hasContentDescription(string(R.string.time_scroll_hour)) and hasSetTextAction(),
        )
        hourField.performSemanticsAction(SemanticsActions.PasteText)
        composeRule.waitForIdle()

        hourField.performTextInput("1:05")
        composeRule.waitForIdle()

        hourField.performSemanticsAction(SemanticsActions.SetSelection) { action ->
            action(0, 2, false)
        }
        composeRule.waitForIdle()

        val selection = hourField.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange)
        assertTrue("Selection must stay collapsed, was $selection", selection == null || selection.collapsed)

        composeRule.onNodeWithText(string(R.string.confirm)).performClick()
        composeRule.waitForIdle()

        assertEquals(LocalTime.of(8, 0), selected)
    }

    // Switching from 12-hour (5:00 PM) to 24-hour preserves 17:00 instead of dropping PM to 05:00.
    @Test
    fun switchingFrom12HourPmTo24Hour_preservesSelectedHour() {
        var is24Hour by mutableStateOf(false)
        var selected: LocalTime? = null
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                TimePickerModal(
                    onTimeSelected = { selected = it; true },
                    onDismiss = {},
                    initialTime = LocalTime.of(17, 0),
                    is24Hour = is24Hour,
                )
            }
        }
        composeRule.waitForIdle()

        is24Hour = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.confirm)).performClick()
        composeRule.waitForIdle()

        assertEquals(LocalTime.of(17, 0), selected)
    }

    // Switching from 24-hour to 12-hour preserves the selected AM/PM hour even after scrolling
    // from an afternoon hour into a morning hour.
    @Test
    fun switchingFrom24HourTo12Hour_preservesScrolledHourAndPeriod() {
        var is24Hour by mutableStateOf(true)
        var selected: LocalTime? = null
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                TimePickerModal(
                    onTimeSelected = { selected = it; true },
                    onDismiss = {},
                    initialTime = LocalTime.of(12, 30),
                    is24Hour = is24Hour,
                )
            }
        }
        composeRule.waitForIdle()

        // Step up one row from 12:30 to 11:30 (crosses PM -> AM in 24-hour mode).
        val row = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        hourNode().performTouchInput { click(center + Offset(0f, -row)) }
        composeRule.waitForIdle()

        is24Hour = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.confirm)).performClick()
        composeRule.waitForIdle()

        assertEquals(LocalTime.of(11, 30), selected)
    }

    // Switching from 12-hour to 24-hour while typing converts 05 PM to 17, in the hour field too,
    // so OK saves 17:00.
    @Test
    fun switchingFrom12HourTo24Hour_whileTyping_preservesHour() {
        var is24Hour by mutableStateOf(false)
        var selected: LocalTime? = null
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                TimePickerModal(
                    onTimeSelected = { selected = it; true },
                    onDismiss = {},
                    initialTime = LocalTime.of(17, 0),
                    is24Hour = is24Hour,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(string(R.string.time_input_keyboard)).performClick()
        composeRule.waitForIdle()

        is24Hour = true
        composeRule.waitForIdle()

        val hourField = composeRule.onNode(
            hasContentDescription(string(R.string.time_scroll_hour)) and hasSetTextAction(),
        )
        assertEquals(
            "17",
            hourField.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text,
        )

        composeRule.onNodeWithText(string(R.string.confirm)).performClick()
        composeRule.waitForIdle()

        assertEquals(LocalTime.of(17, 0), selected)
    }

    // Disabling the 48dp minimum interactive space on the side column keeps the keyboard button
    // at 40dp and prevents AM/PM/keyboard from overlapping inside the 120dp wheel height.
    @Test
    fun sideColumnButtons_disable48dpMinimumSpace_andDoNotOverlap() {
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                TimePickerModal(
                    onTimeSelected = { true },
                    onDismiss = {},
                    initialTime = LocalTime.of(17, 0),
                    is24Hour = false,
                )
            }
        }
        composeRule.waitForIdle()

        val amPm = DateFormatSymbols.getInstance(Locale.getDefault()).amPmStrings
        val amBounds = composeRule.onNodeWithText(amPm[0]).fetchSemanticsNode().boundsInRoot
        val pmBounds = composeRule.onNodeWithText(amPm[1]).fetchSemanticsNode().boundsInRoot
        val keyboardBounds = composeRule
            .onNodeWithContentDescription(string(R.string.time_input_keyboard))
            .fetchSemanticsNode()
            .boundsInRoot

        val expectedKeyboardPx = with(composeRule.density) { 40.dp.toPx() }
        assertEquals(expectedKeyboardPx, keyboardBounds.height, 1f)
        assertTrue("AM ($amBounds) should sit above PM ($pmBounds)", amBounds.bottom < pmBounds.top)
        assertTrue("PM ($pmBounds) should sit above keyboard ($keyboardBounds)", pmBounds.bottom < keyboardBounds.top)
    }
}
