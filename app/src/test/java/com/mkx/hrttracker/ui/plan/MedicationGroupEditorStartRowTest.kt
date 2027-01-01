package com.mkx.hrttracker.ui.plan

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.dateLabelFormatter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The editor's start rows, and whether it keeps showing a new plan as one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MedicationGroupEditorStartRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val date = LocalDate.of(2026, 11, 8)

    @Test
    fun editableStartUsesPlainDateWithoutWeekdayAndShortLabels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dateLabel = context.getString(R.string.group_schedule_since).uppercase()
        val timeLabel = context.getString(R.string.group_schedule_start_time).uppercase()
        val formatter = dateLabelFormatter(Locale.US, date)

        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                ScheduleStartEditor(
                    sinceDate = date,
                    startsNow = false,
                    start = date.atTime(9, 30),
                    effectiveFrom = null,
                    dateFormatter = formatter,
                    timeFormatter = DateTimeFormatter.ofPattern("HH:mm"),
                    onDateClick = {},
                    onTimeClick = {},
                )
            }
        }

        composeRule.onNodeWithText(dateLabel).assertExists()
        composeRule.onNodeWithText(timeLabel).assertExists()
        composeRule.onNodeWithText("Nov 8").assertExists()
        composeRule.onNodeWithText("Sun", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("09:30").assertExists()
    }

    @Test
    fun lockedStartMergesDateAndTime_hidesMidnight_andNotifiesOnLockClick() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dateLabel = context.getString(R.string.group_schedule_since).uppercase()
        val timeLabel = context.getString(R.string.group_schedule_start_time).uppercase()
        val lockMessage = context.getString(R.string.group_locked_banner)
        val formatter = dateLabelFormatter(Locale.US, date)
        var start by mutableStateOf(date.atTime(9, 30))
        var lockClicks = 0

        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                ScheduleStartEditor(
                    sinceDate = date,
                    startsNow = false,
                    start = start,
                    effectiveFrom = null,
                    dateFormatter = formatter,
                    timeFormatter = DateTimeFormatter.ofPattern("HH:mm"),
                    onDateClick = {},
                    onTimeClick = {},
                    enabled = false,
                    shapeLocked = true,
                    mergeLockedStart = true,
                    onLockedStartClick = { lockClicks++ },
                )
            }
        }

        composeRule.onNodeWithText(dateLabel).assertDoesNotExist()
        composeRule.onNodeWithText(timeLabel).assertExists()
        composeRule.onNodeWithText("Nov 8 09:30").assertExists()

        composeRule.onNodeWithContentDescription(lockMessage).performClick()
        composeRule.waitForIdle()
        assertEquals(1, lockClicks)

        // 00:00 is hidden, leaving only the date and switching the overline label to Date.
        start = date.atStartOfDay()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(dateLabel).assertExists()
        composeRule.onNodeWithText(timeLabel).assertDoesNotExist()
        composeRule.onNodeWithText("Nov 8").assertExists()
        composeRule.onNodeWithText("00:00", substring = true).assertDoesNotExist()
    }

    @Test
    fun aPlanInEffectFromLaterShowsThatInPlaceOfItsStartTime() {
        var shown by mutableStateOf(
            MedicationGroupEditorUiState(
                sinceDate = date,
                scheduleStart = ScheduleStart.At(LocalTime.of(1, 0)),
                medicationDayBoundary = MedicationDayBoundary.FourAm,
            )
        )
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                ScheduleStartEditor(
                    sinceDate = shown.sinceDate,
                    startsNow = shown.startsNow,
                    start = shown.scheduleStartAt(date.atTime(12, 0)),
                    effectiveFrom = shown.effectiveFrom,
                    dateFormatter = { it.toString() },
                    timeFormatter = DateTimeFormatter.ofPattern("HH:mm"),
                    onDateClick = {},
                    onTimeClick = {},
                )
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val effectiveFrom = context.getString(R.string.group_schedule_effective_from).uppercase()
        val startTime = context.getString(R.string.group_schedule_start_time).uppercase()
        val pastMidnight = context.getString(R.string.medication_day_past_midnight)

        // A night owl's picked 01:00 is that calendar date's 01:00: no date repeated, no moon.
        composeRule.onNodeWithText("01:00").assertExists()
        composeRule.onNodeWithText(effectiveFrom).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(pastMidnight).assertDoesNotExist()

        // A plan that hid its past is in effect from a later day: its own row, and not a field.
        shown = shown.copy(scheduleStart = ScheduleStart.Loaded(LocalDateTime.of(date.plusDays(2), LocalTime.of(14, 0)), date))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("01:00").assertDoesNotExist()
        composeRule.onNodeWithText(startTime).assertDoesNotExist()
        composeRule.onNodeWithText(effectiveFrom).assertIsNotEnabled()
        composeRule.onNodeWithText("${date.plusDays(2)}", substring = true).assertExists()
    }

    @Test
    fun aNewPlanStaysNewOnceItsSaveGivesItAnId() {
        var state by mutableStateOf(MedicationGroupEditorUiState(editingGroupId = "a", isLoadingGroupForEditing = false))
        var started = false
        composeRule.setContent { started = rememberStartedAsNewGroupCreationFlow(state) }
        assertEquals(false, started)

        // The archive shortcut's copy shown in place, then saved.
        state = MedicationGroupEditorUiState(editingGroupId = null)
        composeRule.waitForIdle()
        assertEquals(true, started)
        state = state.copy(editingGroupId = "b", isSaved = true, isFinishingAfterSave = true)
        composeRule.waitForIdle()
        assertEquals(true, started)
        assertEquals(
            false,
            shouldRenderMedicationGroupEditorAsEditing(
                uiState = state,
                isNewGroupCreationFlow = resolveMedicationGroupEditorIsNewGroupCreationFlow(state, started, false),
            ),
        )
    }
}
