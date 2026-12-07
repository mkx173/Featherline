package com.mkx.hrttracker.ui.medication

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

    // Off, the wheels show the time the switch brings back and opening them changes nothing; a
    // turn takes the time and turns removal on.
    @Test
    fun whileOff_aTurnTurnsRemovalOn() {
        val drafts = mutableListOf<PatchWearDraft>()
        composeRule.setContent {
            PatchWearWheels(draft = PatchWearDraft(isOn = false, pickedHours = 3 * 24.0 + 12), isSaving = false, onDraftChange = { drafts += it })
        }
        composeRule.waitForIdle()
        assertEquals("3", daysWheel.state())
        assertEquals("12", hoursWheel.state())
        assertEquals(emptyList<PatchWearDraft>(), drafts)

        hoursWheel.tapRow(1)
        composeRule.waitForIdle()

        assertEquals(listOf(PatchWearDraft(isOn = true, pickedHours = 3 * 24.0 + 13)), drafts)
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

    // Ten days is the most: the hours wheel turns to 0 and ten days is taken.
    @Test
    fun tenDays_turnsTheHoursToZero() {
        val drafts = mutableListOf<PatchWearDraft>()
        composeRule.setContent {
            PatchWearWheels(draft = PatchWearDraft(isOn = true, pickedHours = 9 * 24.0 + 5), isSaving = false, onDraftChange = { drafts += it })
        }
        composeRule.waitForIdle()

        daysWheel.tapRow(1)
        composeRule.waitForIdle()

        assertEquals("0", hoursWheel.state())
        assertEquals(PatchWearDraft(isOn = true, pickedHours = 240.0), drafts.last())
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
