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

/** A picker field opens its picker from TalkBack's double-tap as from a tap, once, and reads as a button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtPickerFieldTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theSemanticClickAndATapEachOpenThePickerOnce() {
        var opens = 0
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtPickerField(value = "Dec 9", description = "Select date", onOpen = { opens++ })
            }
        }
        val field = composeRule.onNodeWithContentDescription("Select date")
        // One node, a button naming its value; the text field's own semantics (its focusing
        // click, its text) are gone, so nothing else answers TalkBack.
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dec 9"))
        composeRule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().let {
            assertEquals(0, it.size)
        }

        field.performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, opens)

        // A tap, as before: once, not also through the semantic click.
        field.performClick()
        composeRule.waitForIdle()
        assertEquals(2, opens)
    }

    private fun appliedAtFields() = composeRule.setContent {
        HrtTrackerTheme(dynamicColor = false) {
            MedicationLogAppliedAtFields(
                appliedDate = LocalDate.of(2026, 12, 3),
                appliedTime = LocalTime.of(5, 23),
                appliedDateText = "Dec 3",
                appliedTimeText = "05:23",
                appliedZoneId = ZoneId.of("UTC"),
                appliedOffset = null,
                onAppliedDateChange = {},
                onAppliedTimeChange = {},
            )
        }
    }

    @Test
    fun theDateOfApplicationOpensItsPickerFromTheSemanticClick() {
        appliedAtFields()
        composeRule.onNodeWithContentDescription("Select date", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dec 3"))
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
    fun aTapOnTheDateOfApplicationStillOpensItsPicker() {
        appliedAtFields()
        composeRule.onNodeWithContentDescription("Select date", substring = true).performClick()
        composeRule.onNode(isDialog()).assertExists()
    }
}
