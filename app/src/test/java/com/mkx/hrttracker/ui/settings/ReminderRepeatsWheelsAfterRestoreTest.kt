package com.mkx.hrttracker.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.ui.components.ScrollFieldDefaults
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ReminderRepeatsWheelsAfterRestoreTest {
    @get:Rule
    val composeRule = createComposeRule()

    // The wheels were turned and saved; then a backup restore stores other repeats. The row's label
    // shows the restored ones, and the open wheels must too.
    @Test
    fun wheelsTurnedEarlier_followRepeatsARestoreStored() {
        var repeats by mutableStateOf(ReminderRepeats(count = 3, intervalMinutes = 15))
        composeRule.setContent {
            // As Settings: the write lands and comes back as the stored value.
            ReminderRepeatsWheels(repeats = repeats, onRepeatsChange = { repeats = it })
        }
        composeRule.waitForIdle()
        val label = RuntimeEnvironment.getApplication().getString(R.string.settings_reminder_repeats_count)
        val countWheel = composeRule.onNodeWithContentDescription(label)
        val rowPx = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        countWheel.performTouchInput { click(center + Offset(0f, rowPx)) }
        composeRule.waitForIdle()
        assertEquals(ReminderRepeats(count = 4, intervalMinutes = 15), repeats)

        repeats = ReminderRepeats(count = 2, intervalMinutes = 30)
        composeRule.waitForIdle()

        assertEquals(
            "2",
            countWheel.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
        )
        assertEquals("and nothing is written over the restore", ReminderRepeats(count = 2, intervalMinutes = 30), repeats)
    }
}
