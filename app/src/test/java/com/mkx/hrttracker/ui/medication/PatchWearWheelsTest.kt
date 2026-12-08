package com.mkx.hrttracker.ui.medication

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.ui.components.ScrollFieldDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        var saveBlocked = false
        composeRule.setContent {
            PatchWearWheels(
                draft = draft,
                isSaving = false,
                onDraftChange = { drafts += it },
                onScrollingChange = { saveBlocked = it },
            )
        }
        composeRule.waitForIdle()
        val row = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        hoursWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
        }
        composeRule.waitForIdle()

        assertTrue(saveBlocked)
        draft = draft.switched(false)
        composeRule.waitForIdle()
        assertFalse(saveBlocked)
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

    // While a wheel is turning, onScrollingChange stays true until the settled draft commits so
    // Save taps wait for the new duration instead of persisting the previous one.
    @Test
    fun scrollBlockedSignal_staysTrueWhileTurning_andClearsOnlyAfterDraftCommits() {
        var draft by mutableStateOf(PatchWearDraft(isOn = true, pickedHours = 24.0))
        val events = mutableListOf<String>()
        var isScrolling = false
        composeRule.setContent {
            PatchWearWheels(
                draft = draft,
                isSaving = false,
                onDraftChange = {
                    events += "commit:${it.pickedHours}"
                    draft = it
                },
                onScrollingChange = { scrolling ->
                    isScrolling = scrolling
                    events += if (scrolling) "block" else "unblock"
                },
            )
        }
        composeRule.waitForIdle()
        events.clear()

        val row = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        hoursWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
        }
        composeRule.waitForIdle()
        assertTrue("Expected scroll-blocked signal while wheel is turning: $events", isScrolling)

        hoursWheel.performTouchInput { up() }
        composeRule.waitForIdle()

        val commitIndex = events.indexOf("commit:25.0")
        val lastUnblockIndex = events.lastIndexOf("unblock")
        assertTrue("Expected a draft commit on settle: $events", commitIndex >= 0)
        assertTrue("Expected an unblock after settle: $events", lastUnblockIndex >= 0)
        assertTrue("Scroll-blocked signal cleared before draft committed: $events", commitIndex < lastUnblockIndex)
        assertFalse(isScrolling)
    }

    // A small drag that snaps back to the same option unblocks Save, and leaving composition
    // mid-scroll resets the blocked signal so Save is never wedged.
    @Test
    fun scrollBlockedSignal_clearsOnSnapBack_andOnDispose() {
        var mounted by mutableStateOf(true)
        var isScrolling = false
        composeRule.setContent {
            if (mounted) {
                PatchWearWheels(
                    draft = PatchWearDraft(isOn = true, pickedHours = 24.0),
                    isSaving = false,
                    onDraftChange = {},
                    onScrollingChange = { isScrolling = it },
                )
            }
        }
        composeRule.waitForIdle()
        val row = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }
        hoursWheel.performTouchInput {
            down(center)
            moveBy(Offset(0f, -row * 0.2f))
            up()
        }
        composeRule.waitForIdle()
        assertFalse("Snap-back to the same option must unblock Save", isScrolling)

        hoursWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
        }
        composeRule.waitForIdle()
        assertTrue(isScrolling)

        mounted = false
        composeRule.waitForIdle()
        assertFalse("Dispose mid-scroll must reset Save scroll guard", isScrolling)
    }

    @Test
    fun closingDuringScroll_commitsDurationBeforeUnblockingSave() {
        var draft by mutableStateOf(PatchWearDraft(isOn = true, pickedHours = 24.0))
        var saveBlocked = false
        val draftHoursWhenSaveEnabled = mutableListOf<Double>()
        composeRule.setContent {
            PatchWearCard(
                draft = draft,
                isSaving = false,
                onDraftChange = { draft = it },
                onScrollingChange = { scrolling ->
                    if (saveBlocked && !scrolling) draftHoursWhenSaveEnabled += draft.pickedHours
                    saveBlocked = scrolling
                },
            )
        }
        val card = composeRule.onNodeWithText(
            RuntimeEnvironment.getApplication().getString(R.string.patch_wear_remove_automatically),
        )
        card.performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        hoursWheel.performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        composeRule.mainClock.advanceTimeBy(96)
        assertTrue(saveBlocked)

        card.performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(listOf(36.0), draftHoursWhenSaveEnabled)
        assertEquals(36.0, draft.hours)
        assertFalse(saveBlocked)
        hoursWheel.assertDoesNotExist()
    }

    @Test
    fun interruptingZeroHourCorrection_commitsNewSelectionAndUnblocksSave() {
        var draft by mutableStateOf(PatchWearDraft(isOn = true, pickedHours = 1.0))
        var saveBlocked = false
        composeRule.setContent {
            PatchWearWheels(
                draft = draft,
                isSaving = false,
                onDraftChange = { draft = it },
                onScrollingChange = { saveBlocked = it },
            )
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        hoursWheel.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        composeRule.mainClock.advanceTimeUntil { hoursWheel.state() == "0" }
        composeRule.mainClock.advanceTimeUntil { saveBlocked && hoursWheel.state() == "1" }

        hoursWheel.performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals("5", hoursWheel.state())
        assertEquals(5.0, draft.hours)
        assertFalse(saveBlocked)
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
