package com.mkx.hrttracker.ui.medication

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.PickerWheel
import com.mkx.hrttracker.ui.components.SplitSwitchListItem
import com.swmansion.kmpwheelpicker.rememberWheelPickerState

/**
 * A patch's wear time: a split row, Remove automatically. The switch turns removal at the wear
 * time on or off; the text side opens day and hour wheels, and a time picked there turns it on.
 * Off is until removed.
 */
@Composable
internal fun PatchWearCard(
    draft: PatchWearDraft,
    isSaving: Boolean,
    onDraftChange: (PatchWearDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isPickerOpen by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier) {
        MedicationEditorSectionLabel(stringResource(R.string.patch_wear_time))
        SplitSwitchListItem(
            title = stringResource(R.string.patch_wear_remove_automatically),
            supportingText = if (draft.isOn) {
                stringResource(R.string.patch_wear_remove_after, patchWearDurationText(draft.pickedHours))
            } else {
                stringResource(R.string.patch_wear_until_manually_removed)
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
            onCheckedChange = { on -> if (!isSaving) onDraftChange(draft.switched(on)) },
            onClick = { if (!isSaving) isPickerOpen = true },
        )
    }
    if (isPickerOpen) {
        PatchWearPickerDialog(
            hours = draft.pickedHours,
            onDismiss = { isPickerOpen = false },
            onConfirm = { hours ->
                isPickerOpen = false
                if (!isSaving) onDraftChange(draft.picked(hours))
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

/** Two wheels, as the reminder repeats picker: days 0–10, hours 0–23, together 1 h to 10 days. */
@Composable
private fun PatchWearPickerDialog(
    hours: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
) {
    val maxDays = PATCH_WEAR_MAX_HOURS / 24
    val (seedDays, seedHours) = patchWearPickerDaysAndHours(hours)
    val daysState = rememberWheelPickerState(itemCount = maxDays + 1, initialIndex = seedDays)
    val hoursState = rememberWheelPickerState(itemCount = 24, initialIndex = seedHours)
    // At ten days the hours wheel has nothing left to add: it holds only 0. The hour
    // picked before stays in hoursState and comes back when the days go below ten.
    val atMax = daysState.index == maxDays
    val zeroHourState = rememberWheelPickerState(itemCount = 1, initialIndex = 0)
    val total = daysState.index * 24 + if (atMax) 0 else hoursState.index

    HazeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.patch_wear_time)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    listOf(R.string.patch_wear_picker_days, R.string.patch_wear_picker_hours).forEach { label ->
                        Text(
                            text = stringResource(label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PickerWheel(
                        options = (0..maxDays).map(Int::toString),
                        state = daysState,
                        modifier = Modifier.weight(1f),
                    )
                    if (atMax) {
                        PickerWheel(
                            options = listOf("0"),
                            state = zeroHourState,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        PickerWheel(
                            options = (0..23).map(Int::toString),
                            state = hoursState,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            // 0 days 0 hours is no wear time: the switch is how to turn it off.
            TextButton(onClick = { onConfirm(total.toDouble()) }, enabled = total > 0) {
                Text(text = stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}
