package com.mkx.hrttracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.ui.components.ScrollField
import com.mkx.hrttracker.ui.components.ScrollFieldDefaults
import com.mkx.hrttracker.ui.components.ScrollFieldState
import com.mkx.hrttracker.ui.components.rememberScrollFieldState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

/** The Repeat reminders row's value: "Off", or "3 × 15 min". */
@Composable
internal fun reminderRepeatsLabel(repeats: ReminderRepeats): String =
    if (repeats.count == 0) {
        stringResource(R.string.settings_reminder_repeats_off)
    } else {
        stringResource(R.string.settings_reminder_repeats_value, repeats.count, repeats.intervalMinutes)
    }

/** The count wheel's options: the switch beside the row is Off, so the wheel has no 0. */
private val RepeatCounts = ReminderRepeats.COUNTS.filter { it > 0 }

/**
 * The Repeat reminders row's wheels, shown under it while it's open: how many repeats, and how
 * far apart, each labeled under its wheel. Nothing to confirm: once both wheels rest after a turn,
 * the setting takes what they show, which turns repeats on if they were off. While off, the count
 * wheel shows [countWhenOff], the count the switch turns them back on with.
 */
@Composable
internal fun ReminderRepeatsWheels(
    repeats: ReminderRepeats,
    countWhenOff: Int,
    onRepeatsChange: (ReminderRepeats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val intervals = ReminderRepeats.INTERVALS_MINUTES
    val shown = { stored: ReminderRepeats, offCount: Int ->
        if (stored.count == 0) stored.copy(count = offCount) else stored
    }
    val seed = shown(repeats, countWhenOff)
    val countState = rememberScrollFieldState(
        itemCount = RepeatCounts.size,
        initialOption = RepeatCounts.indexOf(seed.count).coerceAtLeast(0),
    )
    val intervalState = rememberScrollFieldState(
        itemCount = intervals.size,
        initialOption = intervals.indexOf(seed.intervalMinutes).coerceAtLeast(0),
    )
    val countLabels = RepeatCounts.map(Int::toString)
    // The unit is in the wheel's label; TalkBack still reads it with each value.
    val intervalLabels = intervals.map(Int::toString)
    val intervalDescriptions = intervals.map { minutes ->
        stringResource(R.string.settings_reminder_repeats_interval_value, minutes)
    }

    // Until the wheels save something, they show the stored repeats, which can arrive after the
    // first frame (Settings composes the default first). After that they're the user's; saved, so
    // a process death doesn't hand them back.
    var hasSaved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(repeats, countWhenOff) {
        if (hasSaved || countState.isScrollInProgress || intervalState.isScrollInProgress) return@LaunchedEffect
        val follow = shown(repeats, countWhenOff)
        countState.scrollToOption(RepeatCounts.indexOf(follow.count).coerceAtLeast(0))
        intervalState.scrollToOption(intervals.indexOf(follow.intervalMinutes).coerceAtLeast(0))
    }
    val currentRepeats by rememberUpdatedState(repeats)
    val currentCountWhenOff by rememberUpdatedState(countWhenOff)
    val currentOnRepeatsChange by rememberUpdatedState(onRepeatsChange)
    LaunchedEffect(countState, intervalState) {
        snapshotFlow {
            if (countState.isScrollInProgress || intervalState.isScrollInProgress) {
                null
            } else {
                ReminderRepeats(
                    count = RepeatCounts[countState.selectedOption],
                    intervalMinutes = intervals[intervalState.selectedOption],
                )
            }
        }
            .filterNotNull()
            .distinctUntilChanged()
            // Against what the wheels show for the stored value, so opening them while off
            // doesn't turn repeats on.
            .collect { picked ->
                if (picked != shown(currentRepeats, currentCountWhenOff)) {
                    hasSaved = true
                    currentOnRepeatsChange(picked)
                }
            }
    }

    Row(
        modifier = modifier.pointerInput(Unit) {
            // A touch here is the wheels': consumed after they have seen it, so a card around
            // them that is a button doesn't press.
            awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LabeledWheel(
            state = countState,
            labels = countLabels,
            label = stringResource(R.string.settings_reminder_repeats_count),
            modifier = Modifier.weight(1f),
        )
        LabeledWheel(
            state = intervalState,
            labels = intervalLabels,
            descriptions = intervalDescriptions,
            label = stringResource(R.string.settings_reminder_repeats_interval),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LabeledWheel(
    state: ScrollFieldState,
    labels: List<String>,
    label: String,
    modifier: Modifier = Modifier,
    descriptions: List<String> = labels,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ScrollField(
            state = state,
            contentDescription = label,
            optionDescription = descriptions::get,
            modifier = Modifier
                .fillMaxWidth()
                .height(ScrollFieldDefaults.ContainerMinHeight),
            // One step above the Settings segment it sits in, surfaceContainerLow.
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) { option ->
            Text(text = labels[option], style = MaterialTheme.typography.displayLargeEmphasized)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

