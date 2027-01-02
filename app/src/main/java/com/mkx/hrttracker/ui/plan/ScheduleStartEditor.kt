package com.mkx.hrttracker.ui.plan

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.LocalDateFormatter
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.localizedShortTimeFormatter
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ScheduleStartEditor(
    sinceDate: LocalDate,
    startsNow: Boolean,
    start: LocalDateTime,
    effectiveFrom: LocalDateTime?,
    dateFormatter: LocalDateFormatter,
    timeFormatter: DateTimeFormatter,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    pastScheduleSelectorState: PastScheduleSelectorUiState? = null,
    onPastScheduleOptionSelected: (PastScheduleOption) -> Unit = {},
    enabled: Boolean = true,
    shapeLocked: Boolean = false,
    mergeLockedStart: Boolean = false,
    /** Why the merged start is locked, which its lock says and a tap on it tells; null for no lock. */
    startLockReason: String? = null,
    onStartLockClick: () -> Unit = {},
) {
    // Keep the last selector state rendered so the card can animate out when the
    // start leaves no past doses — visibility, not the state's presence, drives it.
    var retainedPastScheduleSelectorState by remember {
        mutableStateOf(pastScheduleSelectorState)
    }
    if (pastScheduleSelectorState != null) {
        retainedPastScheduleSelectorState = pastScheduleSelectorState
    }
    HrtSection(title = null) {
        if (mergeLockedStart) {
            item {
                val showTime = effectiveFrom == null &&
                        !startsNow &&
                        start.toLocalTime() != LocalTime.MIDNIGHT
                val mergedValue = if (showTime) {
                    "${dateFormatter(sinceDate)} ${start.format(timeFormatter)}"
                } else {
                    dateFormatter(sinceDate)
                }
                LockedStartRow(
                    label = stringResource(
                        if (showTime) R.string.group_schedule_start_time else R.string.group_schedule_since
                    ),
                    value = mergedValue,
                    icon = painterResource(
                        if (showTime) R.drawable.ic_calendar_clock else R.drawable.ic_event
                    ),
                    lockReason = startLockReason,
                    onLockClick = onStartLockClick,
                )
            }
            if (effectiveFrom != null) {
                item {
                    // Not a field: from when a plan that hid its past has doses.
                    EditorFieldRow(
                        label = stringResource(R.string.group_schedule_effective_from),
                        value = "${dateFormatter(effectiveFrom.toLocalDate())} ${effectiveFrom.format(timeFormatter)}",
                        icon = painterResource(R.drawable.ic_calendar_clock),
                        onClick = {},
                        enabled = false,
                    )
                }
            }
        } else {
            item {
                EditorFieldRow(
                    label = stringResource(R.string.group_schedule_since),
                    value = dateFormatter(sinceDate),
                    icon = painterResource(R.drawable.ic_event),
                    onClick = onDateClick,
                    enabled = enabled,
                    locked = shapeLocked,
                )
            }
            item {
                if (effectiveFrom != null) {
                    // Not a field: from when a plan that hid its past has doses.
                    EditorFieldRow(
                        label = stringResource(R.string.group_schedule_effective_from),
                        value = "${dateFormatter(effectiveFrom.toLocalDate())} ${effectiveFrom.format(timeFormatter)}",
                        icon = painterResource(R.drawable.ic_calendar_clock),
                        onClick = {},
                        enabled = false,
                    )
                } else {
                    // A picked start is a calendar date and time, so it gets no night-owl moon.
                    EditorFieldRow(
                        label = stringResource(R.string.group_schedule_start_time),
                        value = if (startsNow) {
                            stringResource(R.string.group_schedule_start_now)
                        } else {
                            start.format(timeFormatter)
                        },
                        icon = painterResource(R.drawable.ic_calendar_clock),
                        onClick = onTimeClick,
                        enabled = enabled,
                        locked = shapeLocked,
                    )
                }
            }
        }
        animatedItem(visible = pastScheduleSelectorState != null) {
            retainedPastScheduleSelectorState?.let { selectorState ->
                PastScheduleSelectorCard(
                    state = selectorState,
                    // The editor drops taps once the live state is gone, so the
                    // retained card can't change the past choice mid-exit.
                    onOptionSelected = onPastScheduleOptionSelected,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LockedStartRow(
    label: String,
    value: String,
    icon: Painter,
    lockReason: String?,
    onLockClick: () -> Unit,
) {
    EditorSegmentedListItem(
        onClick = null,
        enabled = true,
        leadingContent = {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        },
        overlineContent = {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = lockReason?.let { reason ->
            {
                CompositionLocalProvider(
                    LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
                ) {
                    IconButton(onClick = onLockClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lock),
                            contentDescription = reason,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        },
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun ScheduleStartEditorPreview() {
    val previewLocale = Locale.US
    HrtTrackerTheme(dynamicColor = false) {
        ScheduleStartEditor(
            sinceDate = LocalDate.of(2026, 4, 20),
            startsNow = false,
            start = LocalDate.of(2026, 4, 20).atStartOfDay(),
            effectiveFrom = null,
            dateFormatter = dateLabelFormatter(
                locale = previewLocale,
                today = LocalDate.of(2026, 4, 22),
            ),
            timeFormatter = localizedShortTimeFormatter(
                previewLocale,
                uses24HourFormat = false,
            ),
            onDateClick = {},
            onTimeClick = {},
            pastScheduleSelectorState = PastScheduleSelectorUiState(
                selectedOption = PastScheduleOption.SHOW,
                showGeneratePastRecordsOption = true,
                enabled = true,
            ),
        )
    }
}
