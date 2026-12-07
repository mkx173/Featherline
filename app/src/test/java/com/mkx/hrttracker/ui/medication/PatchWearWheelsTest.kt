package com.mkx.hrttracker.ui.medication

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.PatchWearDraft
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
class PatchWearWheelsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val daysWheel get() = wheel(R.string.patch_wear_picker_days)
    private val hoursWheel get() = wheel(R.string.patch_wear_picker_hours)

    // Removal switched off while the hours wheel is still turning: the wheel's settling changes
    // nothing, and the switch's Off stands.
    @Test
    fun aWheelSettlingAfterRemovalTurnedOff_changesNothing() {
        var draft by mutableStateOf(PatchWearDraft(isOn = true, pickedHours = 24.0))
        val drafts = mutableListOf<PatchWearDraft>()
        composeRule.setContent {
            PatchWearWheels(draft = draft, isSaving = false, onDraftChange = { drafts += it })
        }
        composeRule.waitForIdle()
        val row = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        hoursWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
        }
        composeRule.waitForIdle()

        draft = draft.switched(false)
        composeRule.waitForIdle()
        hoursWheel.performTouchInput { up() }
        composeRule.waitForIdle()

        assertEquals(emptyList<PatchWearDraft>(), drafts)
    }

    // 0 days 0 hours is no wear time: the hours wheel turns back to 1, and nothing changes.
    @Test
    fun zeroHours_turnsBackToOneHour() {
        val drafts = mutableListOf<PatchWearDraft>()
        composeRule.setContent {
            PatchWearWheels(draft = PatchWearDraft(isOn = true, pickedHours = 1.0), isSaving = false, onDraftChange = { drafts += it })
        }
        composeRule.waitForIdle()

        hoursWheel.tapRow(-1)
        composeRule.waitForIdle()

        assertEquals("1", hoursWheel.state())
        assertEquals(emptyList<PatchWearDraft>(), drafts)
    }

    // Ten days is the most: the hours wheel holds only 0, ten days is taken, and the hour picked
    // before comes back when the days go below ten.
    @Test
    fun tenDays_holdTheHoursAtZero() {
        var draft by mutableStateOf(PatchWearDraft(isOn = true, pickedHours = 9 * 24.0 + 5))
        val drafts = mutableListOf<PatchWearDraft>()
        composeRule.setContent {
            PatchWearWheels(draft = draft, isSaving = false, onDraftChange = { drafts += it; draft = it })
        }
        composeRule.waitForIdle()

        daysWheel.tapRow(1)
        composeRule.waitForIdle()
        assertEquals("0", hoursWheel.state())
        assertEquals(PatchWearDraft(isOn = true, pickedHours = 240.0), drafts.last())

        hoursWheel.tapRow(1)
        composeRule.waitForIdle()
        assertEquals("0", hoursWheel.state())
        assertEquals(PatchWearDraft(isOn = true, pickedHours = 240.0), drafts.last())

        daysWheel.tapRow(-1)
        composeRule.waitForIdle()
        assertEquals("5", hoursWheel.state())
        assertEquals(PatchWearDraft(isOn = true, pickedHours = 9 * 24.0 + 5), drafts.last())
    }

    // Saving blocks the change, as it does the switch.
    @Test
    fun whileSaving_aTurnChangesNothing() {
        val drafts = mutableListOf<PatchWearDraft>()
        composeRule.setContent {
            PatchWearWheels(draft = PatchWearDraft(isOn = true, pickedHours = 24.0), isSaving = true, onDraftChange = { drafts += it })
        }
        composeRule.waitForIdle()

        hoursWheel.tapRow(1)
        composeRule.waitForIdle()

        assertEquals(emptyList<PatchWearDraft>(), drafts)
    }

    private fun wheel(label: Int): SemanticsNodeInteraction =
        composeRule.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(label))

    private fun SemanticsNodeInteraction.state(): String? =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    /** Taps the row [rows] below the center, or above it when negative. */
    private fun SemanticsNodeInteraction.tapRow(rows: Int) = performTouchInput {
        val row = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        click(center + Offset(0f, row * rows))
    }
}
