package com.mkx.hrttracker.ui.log

import android.content.Context
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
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
class PatchSheetButtonsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    // Until its record lands a patch counts as worn, with Remove now; one taken off by hand has Save.
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theRecordLandingAsTheSheetOpens_changesTheButtonsAtOnce() {
        val applied = Instant.now().minus(Duration.ofDays(3)).atZone(ZoneId.systemDefault())
        val record = MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = testMedicine(
                key = MedicationKey.ESTRADIOL_PATCH,
                preparation = MedicinePreparation.Patch(
                    MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0),
                ),
            ),
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAt = applied.toInstant(),
            appliedAtTimeZoneId = applied.zone.id,
            patchRemovedAt = applied.toInstant().plus(Duration.ofDays(1)),
        )
        var sheetPatch by mutableStateOf<PatchSheetFacts?>(null)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                PatchSheet(
                    uiState = MedicationLogEntryUiState(
                        appliedDate = applied.toLocalDate(),
                        appliedTime = LocalTime.of(applied.hour, applied.minute),
                        appliedZoneId = applied.zone,
                        appliedOffset = null,
                    ),
                    sheetPatch = sheetPatch,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    sourceGroupScheduleOffsetOutsideFulfillmentWindow = false,
                    onDismissRequest = {},
                    onCloseClick = {},
                    onAppliedDateChange = {},
                    onAppliedTimeChange = {},
                    onPatchWearChange = {},
                    onRemoveNow = {},
                    onConfirm = {},
                    onDeleteClick = {},
                    onSaveClick = {},
                    onStillWearing = {},
                    onRemovedAtChange = {},
                    onRemovedNow = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText(context.getString(R.string.patch_remove_now)).assertExists()

        sheetPatch = PatchSheetFacts(PatchFacts(record))
        Snapshot.sendApplyNotifications()
        repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
        fun saveWidth() = composeRule.onNodeWithText(context.getString(R.string.save)).fetchSemanticsNode().size.width
        composeRule.onNodeWithText(context.getString(R.string.patch_remove_now)).assertDoesNotExist()
        val opening = saveWidth()
        composeRule.mainClock.advanceTimeBy(2_000)
        assertEquals(saveWidth(), opening)
    }
}
