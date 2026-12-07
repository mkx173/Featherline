package com.mkx.hrttracker.ui.medication

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.model.medication.patchWearDaysAndHours
import com.mkx.hrttracker.model.medication.patchWearPickerDaysAndHours
import com.mkx.hrttracker.ui.components.LabeledScrollField
import com.mkx.hrttracker.ui.components.SplitSwitchListItem
import com.mkx.hrttracker.ui.components.keepsWheelTouches
import com.mkx.hrttracker.ui.components.rememberScrollFieldState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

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
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier) {
        MedicationEditorSectionLabel(stringResource(R.string.patch_wear_time))
        SplitSwitchListItem(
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
                    onDraftChange(draft.switched(on))
                    // Off, there is nothing to set: the wheels close.
                    if (!on) isOpen = false
                }
            },
            onClick = { if (!isSaving) isOpen = !isOpen },
            belowContent = {
                AnimatedVisibility(
                    visible = isOpen && draft.isOn,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    PatchWearWheels(
                        draft = draft,
                        isSaving = isSaving,
                        onDraftChange = onDraftChange,
                        modifier = Modifier.padding(bottom = 16.dp),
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
 * Day and hour wheels, 0–10 days and 0–23 hours, as the reminder repeats row: nothing to confirm,
 * once both rest after a turn the draft takes them, which turns removal on if it was off. While
 * off they show the time the switch brings back.
 */
@Composable
internal fun PatchWearWheels(
    draft: PatchWearDraft,
    isSaving: Boolean,
    onDraftChange: (PatchWearDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxDays = PATCH_WEAR_MAX_HOURS / 24
    val (seedDays, seedHours) = patchWearPickerDaysAndHours(draft.pickedHours)
    val daysState = rememberScrollFieldState(itemCount = maxDays + 1, initialOption = seedDays)
    val hoursState = rememberScrollFieldState(itemCount = 24, initialOption = seedHours)
    val shownHours = { shown: PatchWearDraft ->
        patchWearPickerDaysAndHours(shown.pickedHours).let { (days, hours) -> days * 24 + hours }
    }

    // Until the wheels change the draft, they follow it; after that they're the user's.
    var hasChanged by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(draft.pickedHours) {
        if (hasChanged || daysState.isScrollInProgress || hoursState.isScrollInProgress) return@LaunchedEffect
        val (days, hours) = patchWearPickerDaysAndHours(draft.pickedHours)
        daysState.scrollToOption(days)
        hoursState.scrollToOption(hours)
    }
    val currentDraft by rememberUpdatedState(draft)
    val currentIsSaving by rememberUpdatedState(isSaving)
    val currentOnDraftChange by rememberUpdatedState(onDraftChange)
    LaunchedEffect(daysState, hoursState) {
        snapshotFlow {
            if (daysState.isScrollInProgress || hoursState.isScrollInProgress) {
                null
            } else {
                daysState.selectedOption to hoursState.selectedOption
            }
        }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { (days, hours) ->
                // 0 is no wear time, the switch's Off, and ten days is the most: a pair past
                // either turns to the nearest that isn't, and that's what's taken.
                val total = (days * 24 + hours).coerceIn(1, PATCH_WEAR_MAX_HOURS)
                if (total / 24 != days || total % 24 != hours) {
                    daysState.animateScrollToOption(total / 24)
                    hoursState.animateScrollToOption(total % 24)
                    return@collect
                }
                // Saving blocks the change, as it does the switch; the wheels show the turn.
                if (total != shownHours(currentDraft) && !currentIsSaving) {
                    hasChanged = true
                    currentOnDraftChange(currentDraft.picked(total.toDouble()))
                }
            }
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
        LabeledScrollField(
            state = hoursState,
            labels = (0..23).map(Int::toString),
            label = stringResource(R.string.patch_wear_picker_hours),
            modifier = Modifier.weight(1f),
        )
    }
}
