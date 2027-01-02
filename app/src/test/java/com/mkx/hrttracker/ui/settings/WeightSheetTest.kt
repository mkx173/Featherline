package com.mkx.hrttracker.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityState
import com.mkx.hrttracker.healthconnect.ReadingProblem
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.personalization.WeightUnit
import com.mkx.hrttracker.ui.components.AccessDenial
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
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
class WeightSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val access = HealthConnectCapabilityState(sdkAvailable = true, hasAccess = true)

    private fun weight(value: Double?, measuredAt: Instant? = null) = UserProfile(
        weightKg = value,
        weightOriginalValue = value,
        weightOriginalUnit = WeightUnit.KILOGRAMS,
        weightMeasuredAt = measuredAt,
    )

    private fun setSheet(
        profile: () -> UserProfile,
        syncEnabled: Boolean,
        onSave: (Double, WeightUnit) -> Unit = { _, _ -> },
        onClear: () -> Unit = {},
        onUnitChange: (WeightUnit) -> Unit = {},
    ) {
        composeRule.setContent {
            WeightSheetContent(
                profile = profile(),
                syncEnabled = syncEnabled,
                healthConnect = access,
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = onSave,
                onClearRequest = {},
                onClear = onClear,
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
                onUnitChange = onUnitChange,
            )
        }
    }

    @Test
    fun syncOn_isReadOnlyWithOkOnly_andUpdatesWhenASyncLands() {
        var profile by mutableStateOf(weight(62.4, Instant.parse("2026-10-14T07:12:00Z")))
        setSheet(profile = { profile }, syncEnabled = true)

        composeRule.onNodeWithText("62.4").assertIsNotEnabled()
        composeRule.onNodeWithText("kg").assertExists()
        composeRule.onNodeWithText("OK").assertExists()
        composeRule.onNodeWithText("Clear").assertDoesNotExist()
        composeRule.onNodeWithText("Cancel").assertDoesNotExist()
        composeRule.onNodeWithText("Save").assertDoesNotExist()

        profile = weight(61.8, Instant.parse("2026-10-15T07:00:00Z"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("61.8").assertExists()
    }

    @Test
    fun syncOff_showsTheWeightsDate() {
        setSheet(profile = { weight(62.4, Instant.parse("2026-10-14T07:12:00Z")) }, syncEnabled = false)

        composeRule.onNodeWithText(
            "Used to improve plasma concentration estimates · recorded",
            substring = true,
        ).assertExists()
    }

    @Test
    fun syncOn_unitSwitchConvertsTheStoredWeight_andTheFieldFollowsIt() {
        var profile by mutableStateOf(weight(61.8, Instant.parse("2026-10-14T07:12:00Z")))
        var changedTo: WeightUnit? = null
        setSheet(profile = { profile }, syncEnabled = true, onUnitChange = { changedTo = it })

        composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb").assertIsEnabled().performClick()
        assertEquals(WeightUnit.POUNDS, changedTo)
        // The field waits for the stored weight, not its own conversion.
        composeRule.onNodeWithText("61.8").assertExists()

        profile = profile.copy(weightOriginalValue = 136.2, weightOriginalUnit = WeightUnit.POUNDS)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("136.2").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Unit: lb. Switch to kg").performClick()
        assertEquals(WeightUnit.KILOGRAMS, changedTo)
    }

    @Test
    fun syncOff_unitSwitch_keepsACursorAtTheEndAtTheEnd() {
        setSheet(profile = { weight(null) }, syncEnabled = false)

        composeRule.onNode(hasSetTextAction()).performTextInput("60")
        composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb").performClick()

        val converted = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals("132.3", converted[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(5), converted[SemanticsProperties.TextSelectionRange])
    }

    @Test
    fun syncOn_withNoWeight_theUnitSwitchIsOff() {
        setSheet(profile = { weight(null) }, syncEnabled = true)

        composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb").assertIsNotEnabled()
    }

    @Test
    fun syncOn_theUnitSwitchIsOff_unlessTheWeightIsTheLastSyncsReading() {
        // A typed weight kept with sync on, or one no sync has confirmed.
        var readingProblem by mutableStateOf<ReadingProblem?>(ReadingProblem.NONE_FOUND)
        var healthConnect by mutableStateOf(access)
        composeRule.setContent {
            WeightSheetContent(
                profile = weight(62.4, Instant.parse("2026-10-14T07:12:00Z")),
                syncEnabled = true,
                healthConnect = healthConnect,
                isSyncing = false,
                readingProblem = readingProblem,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
            )
        }
        val switch = composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb")

        // Health Connect empty.
        switch.assertIsNotEnabled()
        // Its latest reading invalid.
        readingProblem = ReadingProblem.INVALID
        composeRule.waitForIdle()
        switch.assertIsNotEnabled()
        // No sync since sync was turned on, or the last one failed.
        readingProblem = null
        healthConnect = access.copy(syncPending = true)
        composeRule.waitForIdle()
        switch.assertIsNotEnabled()
        healthConnect = access.copy(syncFailed = true)
        composeRule.waitForIdle()
        switch.assertIsNotEnabled()

        healthConnect = access
        composeRule.waitForIdle()
        switch.assertIsEnabled()
    }

    @Test
    fun syncOn_withNoReadingYet_saysSyncing_untilASyncFindsNone() {
        // Turning sync on keeps a typed weight's date.
        var profile by mutableStateOf(weight(62.4, Instant.parse("2026-10-14T07:12:00Z")))
        var readingProblem by mutableStateOf<ReadingProblem?>(null)
        var healthConnect by mutableStateOf(access.copy(syncPending = true))
        composeRule.setContent {
            WeightSheetContent(
                profile = profile,
                syncEnabled = true,
                healthConnect = healthConnect,
                isSyncing = false,
                readingProblem = readingProblem,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
            )
        }

        // Sync just turned on: no sync has finished yet.
        composeRule.onNodeWithText("Syncing…").assertExists()

        // That sync threw: nothing is running any more.
        healthConnect = access.copy(syncFailed = true, syncPending = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Unable to sync").assertExists()
        healthConnect = access

        // None found: the kept weight's date sits under the field, as with sync
        // off, and the switch's line says there are no records.
        readingProblem = ReadingProblem.NONE_FOUND
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            "Used to improve plasma concentration estimates · recorded",
            substring = true,
        ).assertExists()
        composeRule.onNodeWithText("No records").assertExists()
        composeRule.onNodeWithText("Synced").assertDoesNotExist()
        composeRule.onNodeWithText("Syncing…").assertDoesNotExist()

        readingProblem = ReadingProblem.INVALID
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            "Used to improve plasma concentration estimates · latest record is invalid"
        ).assertExists()
        composeRule.onNodeWithText("Synced").assertExists()

        readingProblem = null
        profile = weight(61.8, Instant.parse("2026-10-15T07:00:00Z"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Synced").assertExists()
    }

    @Test
    fun aFastSync_showsSyncingForOneWholeTurn() {
        var isSyncing by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            WeightSheetContent(
                profile = weight(62.4, Instant.parse("2026-10-14T07:12:00Z")),
                syncEnabled = true,
                healthConnect = access,
                isSyncing = isSyncing,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
            )
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("Synced").assertExists()

        // The coordinator flips back before the next frame after recomposition; the sheet still holds.
        composeRule.runOnUiThread { isSyncing = true }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.runOnUiThread { isSyncing = false }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(50)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Syncing…").assertExists()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Syncing…").assertExists()

        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Synced").assertExists()
    }

    @Test
    fun aDenial_disablesTheSwitch_andShowsAMessageThatOpensHealthConnect() {
        var opened = false
        composeRule.setContent {
            WeightSheetContent(
                profile = weight(62.4),
                syncEnabled = false,
                healthConnect = HealthConnectCapabilityState(sdkAvailable = true, hasAccess = false),
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
                showPermissionDenied = true,
                onOpenHealthConnect = { opened = true },
            )
        }

        composeRule.onNodeWithContentDescription("Sync with Health Connect").assertIsNotEnabled()
        composeRule.onNodeWithText(
            "Access denied. Tap to grant access in Health Connect."
        ).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun providerUpdateRequired_showsAMessageThatOpensPlay() {
        var opened = false
        composeRule.setContent {
            WeightSheetContent(
                profile = weight(62.4),
                syncEnabled = false,
                healthConnect = HealthConnectCapabilityState(providerUpdateRequired = true),
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
                onOpenHealthConnect = { opened = true },
            )
        }

        composeRule.onNodeWithText("Installation or update required").assertExists()
        composeRule.onNodeWithContentDescription("Sync with Health Connect").assertIsNotEnabled()
        composeRule.onNodeWithText(
            "Health Connect must be installed or updated. Tap to open Google Play."
        ).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun syncOnWhileAnUpdateIsNeeded_keepsTheWeightReadOnly_andTheSwitchUsable() {
        var disabled = false
        composeRule.setContent {
            WeightSheetContent(
                profile = weight(62.4),
                syncEnabled = true,
                healthConnect = HealthConnectCapabilityState(providerUpdateRequired = true),
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = { disabled = !it },
                onSyncNow = {},
                onClose = {},
            )
        }

        composeRule.onNodeWithText("62.4").assertIsNotEnabled()
        composeRule.onNodeWithText("Installation or update required").assertExists()
        composeRule.onNodeWithContentDescription("Sync now").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Sync with Health Connect").assertIsEnabled().performClick()
        assertEquals(true, disabled)
    }

    @Test
    fun syncOnWhileAccessIsPending_keepsTheWeightReadOnly() {
        composeRule.setContent {
            WeightSheetContent(
                profile = weight(62.4),
                syncEnabled = true,
                healthConnect = HealthConnectCapabilityState(
                    sdkAvailable = true,
                    accessPending = true,
                    syncFailed = true,
                ),
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> },
                onClearRequest = {},
                onClear = {},
                onSyncEnabledChange = {},
                onSyncNow = {},
                onClose = {},
            )
        }

        composeRule.onNodeWithText("62.4").assertIsNotEnabled()
        composeRule.onNodeWithText("Unable to sync").assertExists()
    }

    @Test
    fun syncOff_reseedsToRealProfile_whenItArrivesAfterPlaceholder() {
        // uiState starts at UserProfile() (weight unset, KILOGRAMS); a sheet restored
        // before the profile loads must pick up the real weight and unit.
        var profile by mutableStateOf(UserProfile())
        var saved: Pair<Double, WeightUnit>? = null
        setSheet(profile = { profile }, syncEnabled = false, onSave = { v, u -> saved = v to u })

        profile = UserProfile(weightOriginalValue = 115.0, weightOriginalUnit = WeightUnit.POUNDS)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("115").assertExists()
        composeRule.onNodeWithText("Save").performClick()
        assertEquals(115.0 to WeightUnit.POUNDS, saved)
    }

    @Test
    fun syncOffWithWeight_isEditableWithClearAndSave() {
        setSheet(profile = { weight(62.4) }, syncEnabled = false)

        composeRule.onNodeWithText(
            "Access denied. Tap to grant access in Health Connect."
        ).assertDoesNotExist()
        composeRule.onNodeWithText("62.4").assertIsEnabled()
        composeRule.onNodeWithText("Clear").assertExists()
        composeRule.onNodeWithText("Save").assertExists()
        composeRule.onNodeWithText("Sync off").assertExists()
        composeRule.onNodeWithContentDescription("Sync now").assertDoesNotExist()
    }

    @Test
    fun syncOff_savingAnEmptyField_clearsTheWeightWithoutAsking() {
        var cleared = false
        var saved = false
        setSheet(
            profile = { weight(62.4) },
            syncEnabled = false,
            onSave = { _, _ -> saved = true },
            onClear = { cleared = true },
        )

        composeRule.onNodeWithText("62.4").performTextClearance()
        composeRule.onNodeWithText("Save").performClick()

        assertEquals(true, cleared)
        assertEquals(false, saved)
        composeRule.onNodeWithText("Enter a valid weight").assertDoesNotExist()
    }

    @Test
    fun syncOffWithoutWeight_showsCancelAndSave() {
        setSheet(profile = { weight(null) }, syncEnabled = false)

        composeRule.onNodeWithText("Cancel").assertExists()
        composeRule.onNodeWithText("Save").assertExists()
        composeRule.onNodeWithText("Clear").assertDoesNotExist()
    }

    @Test
    fun unitSwitchInsideFieldConvertsAndRounds_andSaveUsesNewUnit() {
        var saved: Pair<Double, WeightUnit>? = null
        setSheet(profile = { weight(62.4) }, syncEnabled = false, onSave = { v, u -> saved = v to u })

        composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb").performClick()
        composeRule.onNodeWithText("137.6").assertExists()
        composeRule.onNodeWithText("lb").assertExists()
        composeRule.onNodeWithContentDescription("Unit: lb. Switch to kg").assertExists()
        composeRule.onNodeWithText("Save").performClick()
        assertEquals(137.6 to WeightUnit.POUNDS, saved)
    }

    @Test
    fun parseWeightText_rejectsNonPositiveAndNonFinite() {
        assertEquals(62.4, parseWeightText(" 62.4 "))
        assertEquals(null, parseWeightText("0"))
        assertEquals(null, parseWeightText("-1"))
        assertEquals(null, parseWeightText("Infinity"))
        assertEquals(null, parseWeightText("1e400"))
        assertEquals(null, parseWeightText("NaN"))
    }

    @Test
    fun convertWeightText_convertsRoundsAndLeavesInvalidTextAlone() {
        assertEquals("137.6", convertWeightText("62.4", WeightUnit.KILOGRAMS, WeightUnit.POUNDS))
        assertEquals("62.4", convertWeightText("137.6", WeightUnit.POUNDS, WeightUnit.KILOGRAMS))
        assertEquals("", convertWeightText("", WeightUnit.KILOGRAMS, WeightUnit.POUNDS))
        assertEquals("abc", convertWeightText("abc", WeightUnit.KILOGRAMS, WeightUnit.POUNDS))
    }

    @Test
    fun syncOff_unitSwitchedAndBack_keepsATypedWeight() {
        var saved: Pair<Double, WeightUnit>? = null
        val stored = UserProfile(weightOriginalValue = 140.0, weightOriginalUnit = WeightUnit.POUNDS)
        setSheet(profile = { stored }, syncEnabled = false, onSave = { v, u -> saved = v to u })

        composeRule.onNode(hasSetTextAction()).performTextReplacement("150")
        composeRule.onNodeWithContentDescription("Unit: lb. Switch to kg").performClick()
        composeRule.onNodeWithText("68").assertExists()
        composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb").performClick()
        composeRule.onNodeWithText("Save").performClick()

        assertEquals(150.0 to WeightUnit.POUNDS, saved)
    }

    // Two inputs handled in one frame, as after a stall: Save takes what was entered, not what was last drawn.
    @Test
    fun syncOff_unitSwitchedThenSavedInOneFrame_savesTheConvertedWeight() {
        var saved: Pair<Double, WeightUnit>? = null
        setSheet(profile = { weight(60.0) }, syncEnabled = false, onSave = { v, u -> saved = v to u })
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        // Not performClick: its touches advance the clock by a frame.
        composeRule.onNodeWithContentDescription("Unit: kg. Switch to lb")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(132.3 to WeightUnit.POUNDS, saved)
    }

    @Test
    fun syncOff_typedThenDoneInOneFrame_savesTheTypedWeight() {
        var saved: Pair<Double, WeightUnit>? = null
        setSheet(profile = { weight(60.0) }, syncEnabled = false, onSave = { v, u -> saved = v to u })
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNode(hasSetTextAction()).performTextReplacement("65")
        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertEquals(65.0 to WeightUnit.KILOGRAMS, saved)
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test
    fun savedBeforeTheDatabaseIsOpen_holdsTheSheetUntilTheWriteIsOver() {
        val write = CompletableDeferred<Boolean>()
        var saves = 0
        var dismissals = 0
        composeRule.setContent {
            WeightSheet(
                profile = weight(62.0),
                syncEnabled = false,
                healthConnect = access,
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> saves++; write.await() },
                onClear = { true },
                onSyncEnable = {},
                onSyncDisable = {},
                onSyncNow = {},
                onDismissRequest = { dismissals++ },
                healthConnectDenial = remember { AccessDenial() },
            )
        }
        composeRule.onNodeWithText("62").performTextReplacement("70")
        repeat(2) { composeRule.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("70").assertExists()
        composeRule.onNodeWithText("Save").assertIsEnabled()
        assertEquals(1, saves)
        assertEquals(0, dismissals)

        write.complete(true)
        composeRule.waitForIdle()
        assertEquals(1, dismissals)
    }

    // A first weight turns Cancel into Clear and adds its date: not in a sheet about to close.
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test
    fun theSavedWeightArrivingDuringTheSave_changesNothingInTheSheet_untilTheSaveFails() {
        val write = CompletableDeferred<Boolean>()
        var profile by mutableStateOf(weight(null))
        composeRule.setContent {
            WeightSheet(
                profile = profile,
                syncEnabled = false,
                healthConnect = access,
                isSyncing = false,
                readingProblem = null,
                isInProgress = false,
                onSave = { _, _ -> write.await() },
                onClear = { true },
                onSyncEnable = {},
                onSyncDisable = {},
                onSyncNow = {},
                onDismissRequest = {},
                healthConnectDenial = remember { AccessDenial() },
            )
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("70")
        composeRule.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        profile = weight(70.0, Instant.parse("2026-10-14T07:12:00Z"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cancel").assertExists()
        composeRule.onNodeWithText("Clear").assertDoesNotExist()
        composeRule.onNodeWithText("recorded", substring = true).assertDoesNotExist()

        write.complete(false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Clear").assertExists()
    }
}
