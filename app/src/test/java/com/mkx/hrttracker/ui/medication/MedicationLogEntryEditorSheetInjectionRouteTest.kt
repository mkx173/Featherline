package com.mkx.hrttracker.ui.medication

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testMedicine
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MedicationLogEntryEditorSheetInjectionRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun testosteroneInjectionRecord_showsImScSelectorAndEmitsChanges() {
        val medicine = testMedicine(
            key = MedicationKey.TESTOSTERONE_CYPIONATE,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 200.0,
                vialVolumeMl = 10.0,
            ),
        )
        val medicineDraft = medicineDraftFromMedicine(medicine, MedicationApplicationType.INJECTION)
        val doseDraft = medicineDraft.toDoseInstructionDraft().copy(isSubcutaneous = true)
        val changes = mutableListOf<Boolean>()

        composeRule.setContent {
            MedicationLogEntryEditorSheet(
                title = "Edit record",
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                confirmButtonText = "Save",
                onDismissRequest = { },
                onCloseClick = { },
                medicineDraft = medicineDraft,
                doseInstructionDraft = doseDraft,
                lockedMedicine = medicine,
                countText = "1",
                appliedDate = LocalDate.of(2026, 12, 24),
                appliedTime = LocalTime.of(9, 0),
                appliedZoneId = ZoneId.of("UTC"),
                appliedOffset = null,
                onAppliedDateChange = { },
                onAppliedTimeChange = { },
                onSubcutaneousChange = { changes += it },
                onConfirm = { },
            )
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Injection route").assertExists()
        composeRule.onNodeWithText("SC").assertIsOn()
        composeRule.onNodeWithText("IM").assertIsOff()
        composeRule.onNodeWithText("IM").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(false), changes)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun estradiolInjectionRecord_doesNotShowImScSelector() {
        val medicine = testMedicine(
            key = MedicationKey.ESTRADIOL_VALERATE,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 20.0,
                vialVolumeMl = 5.0,
            ),
        )
        val medicineDraft = medicineDraftFromMedicine(medicine, MedicationApplicationType.INJECTION)
        val doseDraft = medicineDraft.toDoseInstructionDraft()

        composeRule.setContent {
            MedicationLogEntryEditorSheet(
                title = "Edit record",
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                confirmButtonText = "Save",
                onDismissRequest = { },
                onCloseClick = { },
                medicineDraft = medicineDraft,
                doseInstructionDraft = doseDraft,
                lockedMedicine = medicine,
                countText = "1",
                appliedDate = LocalDate.of(2026, 12, 24),
                appliedTime = LocalTime.of(9, 0),
                appliedZoneId = ZoneId.of("UTC"),
                appliedOffset = null,
                onAppliedDateChange = { },
                onAppliedTimeChange = { },
                onConfirm = { },
            )
        }

        composeRule.waitForIdle()
        assertEquals(
            0,
            composeRule.onAllNodesWithText("Injection route").fetchSemanticsNodes().size,
        )
    }
}
