package com.mkx.hrttracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.ui.components.LabeledScrollField
import com.mkx.hrttracker.ui.components.keepsWheelTouches
import com.mkx.hrttracker.ui.components.rememberScrollFieldState
import com.mkx.hrttracker.util.rememberAppLocale
import kotlinx.coroutines.flow.distinctUntilChanged

/** The Repeat reminders row's value: "Off", "3 × 15 min", or "Every 15 min until logged". */
@Composable
internal fun reminderRepeatsLabel(repeats: ReminderRepeats): String =
    if (repeats.count == 0) {
        stringResource(R.string.settings_reminder_repeats_off)
    } else if (repeats.untilLogged) {
        stringResource(R.string.settings_reminder_repeats_value_until_logged, repeats.intervalMinutes)
    } else {
        stringResource(R.string.settings_reminder_repeats_value, repeats.count, repeats.intervalMinutes)
    }

/** The count wheel's options: the switch beside the row is Off, so the wheel has no 0. */
private val RepeatCounts = ReminderRepeats.COUNTS.filter { it > 0 }

/**
 * The Repeat reminders row's wheels, shown under it while it's on and open: how many repeats, and
 * how far apart, each labeled under its wheel. Nothing to confirm: once both wheels rest after a
 * turn, the setting takes what they show. [onScrollingChange] is true from a turn until the wheels
 * rest and what they show is saved, so the row keeps them open until then.
 */
@Composable
internal fun ReminderRepeatsWheels(
    repeats: ReminderRepeats,
    onRepeatsChange: (ReminderRepeats) -> Unit,
    modifier: Modifier = Modifier,
    onScrollingChange: (Boolean) -> Unit = {},
) {
    val intervals = ReminderRepeats.INTERVALS_MINUTES
    val countState = rememberScrollFieldState(
        itemCount = RepeatCounts.size,
        initialOption = RepeatCounts.indexOf(repeats.count).coerceAtLeast(0),
    )
    val intervalState = rememberScrollFieldState(
        itemCount = intervals.size,
        initialOption = intervals.indexOf(repeats.intervalMinutes).coerceAtLeast(0),
    )
    // The sign for no end, as the words don't fit a wheel; TalkBack reads them.
    val countLabels = RepeatCounts.map { if (it == ReminderRepeats.UNTIL_LOGGED) "∞" else it.toString() }
    val untilLogged = stringResource(R.string.settings_reminder_repeats_until_logged)
    val countDescriptions = RepeatCounts.map { if (it == ReminderRepeats.UNTIL_LOGGED) untilLogged else it.toString() }
    val intervalDescriptions = intervals.map { minutes ->
        stringResource(R.string.settings_reminder_repeats_interval_value, minutes)
    }
    // The unit is in the interval wheel's label, so its options are bare numbers; TalkBack still
    // reads the unit with each. Spanish and Czech still label it "Every", so there each option
    // keeps its unit.
    // ponytail: drop the check once those two translate the label with its unit.
    val unitInLabel = rememberAppLocale().language !in setOf("es", "cs")
    val intervalLabels = if (unitInLabel) intervals.map(Int::toString) else intervalDescriptions

    // Until the wheels save something, they show the stored repeats, which can arrive after the
    // first frame (Settings composes the default first). After that they're the user's; track the
    // last requested value (saved across process death) so returning to the previous stored value
    // while an earlier write is still pending still emits the latest selection.
    var lastRequestedCount by rememberSaveable { mutableIntStateOf(-1) }
    var lastRequestedInterval by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(repeats) {
        if (lastRequestedCount > 0 || repeats.count == 0) return@LaunchedEffect
        if (countState.isScrollInProgress || intervalState.isScrollInProgress) return@LaunchedEffect
        countState.scrollToOption(RepeatCounts.indexOf(repeats.count).coerceAtLeast(0))
        intervalState.scrollToOption(intervals.indexOf(repeats.intervalMinutes).coerceAtLeast(0))
    }
    val currentRepeats by rememberUpdatedState(repeats)
    val currentOnRepeatsChange by rememberUpdatedState(onRepeatsChange)
    val currentOnScrollingChange by rememberUpdatedState(onScrollingChange)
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
            .distinctUntilChanged()
            .collect { picked ->
                if (picked == null) {
                    currentOnScrollingChange(true)
                    return@collect
                }
                val baseline = if (lastRequestedCount > 0) {
                    ReminderRepeats(count = lastRequestedCount, intervalMinutes = lastRequestedInterval)
                } else {
                    currentRepeats
                }
                // Switched off while a wheel was still turning: the switch has the last word.
                if (currentRepeats.count != 0 && picked != baseline) {
                    lastRequestedCount = picked.count
                    lastRequestedInterval = picked.intervalMinutes
                    currentOnRepeatsChange(picked)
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
            state = countState,
            labels = countLabels,
            descriptions = countDescriptions,
            label = stringResource(R.string.settings_reminder_repeats_count),
            modifier = Modifier.weight(1f),
        )
        LabeledScrollField(
            state = intervalState,
            labels = intervalLabels,
            descriptions = intervalDescriptions,
            label = stringResource(R.string.settings_reminder_repeats_interval),
            modifier = Modifier.weight(1f),
            // "15 min" needs a smaller size than a number alone to fit half the row.
            textStyle = if (unitInLabel) {
                MaterialTheme.typography.displayLargeEmphasized
            } else {
                MaterialTheme.typography.displaySmall
            },
        )
    }
}
