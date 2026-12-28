package com.mkx.hrttracker.ui.components

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.mkx.hrttracker.ui.medication.MedicationLogAppliedAtFields
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** A date or time segment opens its picker from TalkBack's double-tap as from a tap, and reads as a button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtDateTimeGroupTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun group(timeErrorText: String? = null, onNow: (() -> Unit)? = null) = composeRule.setContent {
        HrtTrackerTheme(dynamicColor = false) {
            HrtDateTimeGroup(
                date = LocalDate.of(2026, 12, 9),
                time = LocalTime.of(8, 0),
                dateText = "Dec 9",
                timeText = "08:00",
                onDateChange = {},
                onTimeChange = {},
                timeErrorText = timeErrorText,
                onNow = onNow,
            )
        }
    }

    @Test
    fun aSegmentIsOneButtonNamingItsValueWithNoTextToEditOrSelect() {
        group()
        composeRule.onNodeWithContentDescription("Select date")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dec 9"))
        // No text field and no text of its own: nothing else answers TalkBack, nothing to select.
        assertEquals(0, composeRule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(
            0,
            composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun theTimesErrorIsSaidByItsSegment() {
        group(timeErrorText = "Enter a valid time")
        composeRule.onNodeWithContentDescription("Select time")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Enter a valid time"))
    }

    private fun appliedAtFields(
        date: LocalDate = LocalDate.of(2026, 12, 3),
        time: LocalTime = LocalTime.of(5, 23),
        zone: String = "UTC",
    ) = composeRule.setContent {
        HrtTrackerTheme(dynamicColor = false) {
            MedicationLogAppliedAtFields(
                appliedDate = date,
                appliedTime = time,
                appliedDateText = { "${it.monthValue}/${it.dayOfMonth}" },
                appliedTimeText = LocalTime::toString,
                appliedZoneId = ZoneId.of(zone),
                appliedOffset = null,
                onAppliedDateChange = {},
                onAppliedTimeChange = {},
            )
        }
    }

    // New York skips 02:00-03:00 on 2026-03-08: 02:30 is saved as 03:30.
    @Test
    fun aTimeTheClocksSkipReadsAsTheOneSaved() {
        appliedAtFields(LocalDate.of(2026, 3, 8), LocalTime.of(2, 30), "America/New_York")
        composeRule.onNodeWithContentDescription("Select date", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3/8"))
        composeRule.onNodeWithContentDescription("Select time", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "03:30"))
    }

    @Test
    fun theDateOfApplicationOpensItsPickerFromTheSemanticClick() {
        appliedAtFields()
        composeRule.onNodeWithContentDescription("Select date", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "12/3"))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNode(isDialog()).assertExists()
    }

    @Test
    fun theTimeOfApplicationOpensItsPickerFromTheSemanticClick() {
        appliedAtFields()
        composeRule.onNodeWithContentDescription("Select time", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "05:23"))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNode(isDialog()).assertExists()
    }

    @Test
    fun aTapOnTheDateOfApplicationOpensItsPicker() {
        appliedAtFields()
        composeRule.onNodeWithContentDescription("Select date", substring = true).performClick()
        composeRule.onNode(isDialog()).assertExists()
    }

    @Test
    fun theRemovalGroupsNowSegmentTakesItsTapAndTheSegmentsStillOpenTheirPickers() {
        var nows = 0
        group(onNow = { nows++ })
        composeRule.onNodeWithContentDescription("Now").performClick()
        composeRule.waitForIdle()
        assertEquals(1, nows)
        composeRule.onNodeWithContentDescription("Select time", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "08:00"))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNode(isDialog()).assertExists()
    }
}
