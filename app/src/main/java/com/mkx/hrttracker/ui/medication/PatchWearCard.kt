package com.mkx.hrttracker.ui.medication

import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.PATCH_WEAR_MAX_HOURS
import com.mkx.hrttracker.model.medication.PATCH_WEAR_DEFAULT_HOURS
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.model.medication.TESTOSTERONE_PATCH_WEAR_DEFAULT_HOURS
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.medication.patchWearDaysAndHours
import com.mkx.hrttracker.model.medication.patchWearPickerDaysAndHours
import com.mkx.hrttracker.ui.components.LabeledScrollField
import com.mkx.hrttracker.ui.components.SplitSwitchListItem
import com.mkx.hrttracker.ui.components.keepsWheelTouches
import com.mkx.hrttracker.ui.components.rememberScrollFieldState
import kotlinx.coroutines.launch

/**
 * A patch's wear time: a split row, Remove automatically. The switch turns removal at the wear
 * time on or off; while on, the text side opens day and hour wheels in the card. Off is until
 * removed, and the whole row turns it on.
 */
@Composable
internal fun PatchWearCard(
    draft: PatchWearDraft,
    isSaving: Boolean,
    onDraftChange: (PatchWearDraft) -> Unit,
    modifier: Modifier = Modifier,
    onScrollingChange: (Boolean) -> Unit = {},
    // The patch sheet draws the label above its own block and joins this row under its status row.
    showsSectionLabel: Boolean = true,
    index: Int? = null,
    count: Int? = null,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var wheelsScrolling by remember { mutableStateOf(false) }
    // ponytail: by the HRT mode, not the patch's own hormone; the other mode's patches are hidden.
    val defaultHours = when (LocalHrtMode.current) {
        HrtMode.FEMINIZING -> PATCH_WEAR_DEFAULT_HOURS
        HrtMode.MASCULINIZING -> TESTOSTERONE_PATCH_WEAR_DEFAULT_HOURS
    }
    // A close request takes effect after the wheels commit their last turn.
    val wheelsVisible = draft.isOn && (isOpen || wheelsScrolling)
    Column(modifier = modifier) {
        if (showsSectionLabel) MedicationEditorSectionLabel(stringResource(R.string.patch_wear_time))
        SplitSwitchListItem(
            index = index,
            count = count,
            title = stringResource(R.string.patch_wear_remove_automatically),
            supportingText = if (draft.isOn) {
                stringResource(R.string.patch_wear_remove_after, patchWearDurationText(draft.pickedHours))
            } else {
                stringResource(R.string.patch_wear_off)
            },
            leadingContent = {
                Icon(
                    painter = painterResource(R.drawable.ic_timer),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            // Saving blocks both sides without greying them.
            checked = draft.isOn,
            onCheckedChange = { on ->
                if (!isSaving) {
                    onDraftChange(draft.switched(on, defaultHours))
                    // Off, there is nothing to set: the wheels close.
                    if (!on) isOpen = false
                }
            },
            onClick = { if (!isSaving) isOpen = !isOpen },
            belowContent = {
                AnimatedVisibility(
                    visible = wheelsVisible,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    PatchWearWheels(
                        draft = draft,
                        isSaving = isSaving,
                        onDraftChange = onDraftChange,
                        onScrollingChange = { scrolling ->
                            wheelsScrolling = scrolling
                            onScrollingChange(scrolling)
                        },
                        // The row's own bottom inset, so the card ends as it starts.
                        modifier = Modifier.padding(
                            bottom = ListItemDefaults.ContentPadding.calculateBottomPadding(),
                        ),
                    )
                }
            },
        )
    }
}

/** "3 days 12 hours", "7 days", "12 hours". */
@Composable
internal fun patchWearDurationText(hours: Double): String {
    val (days, rest) = patchWearDaysAndHours(hours)
    val daysText = pluralStringResource(R.plurals.patch_wear_days, days, days)
    val hoursText = pluralStringResource(R.plurals.patch_wear_hours, rest, rest)
    return when {
        days == 0 -> hoursText
        rest == 0 -> daysText
        else -> stringResource(R.string.patch_wear_days_hours, daysText, hoursText)
    }
}

/**
 * Day and hour wheels, 0–10 days and 0–23 hours, as the reminder repeats row: shown while removal
 * is on, nothing to confirm, once both rest after a turn the draft takes them.
 */
@Composable
internal fun PatchWearWheels(
    draft: PatchWearDraft,
    isSaving: Boolean,
    onDraftChange: (PatchWearDraft) -> Unit,
    modifier: Modifier = Modifier,
    onScrollingChange: (Boolean) -> Unit = {},
) {
    val maxDays = PATCH_WEAR_MAX_HOURS / 24
    val (seedDays, seedHours) = patchWearPickerDaysAndHours(draft.pickedHours)
    val daysState = rememberScrollFieldState(itemCount = maxDays + 1, initialOption = seedDays)
    val hoursState = rememberScrollFieldState(itemCount = 24, initialOption = seedHours)
    // At ten days the hours have nothing left to add: the wheel holds only 0. The hour picked
    // before stays in hoursState and comes back when the days go below ten.
    val zeroHourState = rememberScrollFieldState(itemCount = 1)
    val atMax = daysState.selectedOption == maxDays
    val shownHours = { shown: PatchWearDraft ->
        patchWearPickerDaysAndHours(shown.pickedHours).let { (days, hours) -> days * 24 + hours }
    }

    // Until the wheels change the draft, they follow it; after that they're the user's. Off,
    // there is nothing to show.
    var lastRequestedHours by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(draft.pickedHours) {
        if (lastRequestedHours > 0 || !draft.isOn) return@LaunchedEffect
        if (daysState.isScrollInProgress || hoursState.isScrollInProgress) return@LaunchedEffect
        val (days, hours) = patchWearPickerDaysAndHours(draft.pickedHours)
        daysState.scrollToOption(days)
        hoursState.scrollToOption(hours)
    }
    val currentDraft by rememberUpdatedState(draft)
    val currentIsSaving by rememberUpdatedState(isSaving)
    val currentOnDraftChange by rememberUpdatedState(onDraftChange)
    val currentOnScrollingChange by rememberUpdatedState(onScrollingChange)
    LaunchedEffect(daysState, hoursState) {
        snapshotFlow {
            if (!currentDraft.isOn) return@snapshotFlow null
            val isScrolling = daysState.isScrollInProgress || hoursState.isScrollInProgress
            val days = daysState.selectedOption
            val hours = if (days == maxDays) 0 else hoursState.selectedOption
            Triple(isScrolling, days, hours)
        }.collect { selection ->
            // The switch takes precedence over a wheel that is still turning.
            if (selection == null) {
                currentOnScrollingChange(false)
                return@collect
            }
            val (isScrolling, days, hours) = selection
            if (isScrolling) {
                currentOnScrollingChange(true)
                return@collect
            }
            if (days == 0 && hours == 0) {
                currentOnScrollingChange(true)
                // Wait for the correction in a child so a new turn can cancel just the animation.
                launch { hoursState.animateScrollToOption(1) }.join()
                return@collect
            }
            val total = days * 24 + hours
            val baselineHours = if (lastRequestedHours > 0) lastRequestedHours else shownHours(currentDraft)
            if (total != baselineHours && !currentIsSaving) {
                lastRequestedHours = total
                currentOnDraftChange(currentDraft.picked(total.toDouble()))
            }
            currentOnScrollingChange(false)
        }
    }
    DisposableEffect(Unit) {
        onDispose { currentOnScrollingChange(false) }
    }

    Row(
        modifier = modifier.keepsWheelTouches(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LabeledScrollField(
            state = daysState,
            labels = (0..maxDays).map(Int::toString),
            label = stringResource(R.string.patch_wear_picker_days),
            modifier = Modifier.weight(1f),
        )
        // Fades to the lone 0 as the days reach ten, and back to the hours as they leave it.
        Crossfade(
            targetState = atMax,
            modifier = Modifier.weight(1f),
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "patchWearHoursAtMax",
        ) { max ->
            LabeledScrollField(
                state = if (max) zeroHourState else hoursState,
                labels = if (max) listOf("0") else (0..23).map(Int::toString),
                label = stringResource(R.string.patch_wear_picker_hours),
            )
        }
    }
}
