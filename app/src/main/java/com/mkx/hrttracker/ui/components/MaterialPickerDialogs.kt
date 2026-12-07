package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.datepicker.HazeDatePicker
import java.text.DateFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerModal(
    onDateSelected: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    initialSelectedDate: LocalDate,
    minimumDate: LocalDate? = null,
    maximumDate: LocalDate? = null,
    // When provided, a left-aligned reset button (e.g. "Reset to now") clears the
    // caller's selection and dismisses, matching the weight sheet's clear pattern.
    onReset: (() -> Unit)? = null,
    resetButtonText: String? = null,
) {
    val selectableDates = remember(minimumDate, maximumDate) {
        datePickerSelectableDates(
            minimumDate = minimumDate,
            maximumDate = maximumDate,
        )
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDate = initialSelectedDate,
        selectableDates = selectableDates,
    )

    HazeDatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (onReset != null && resetButtonText != null) {
                    TextButton(
                        onClick = {
                            onReset()
                            onDismiss()
                        },
                        modifier = Modifier.padding(start = 6.dp)
                    ) {
                        Text(resetButtonText)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { selectedDateMillis ->
                            // Material 3 returns selectedDateMillis as UTC-midnight. Decoding it
                            // with the system zone in non-UTC offsets would shift to the previous
                            // (or next) calendar day on confirm.
                            onDateSelected(
                                materialPickerDateMillisToLocalDate(
                                    selectedDateMillis,
                                    ZoneOffset.UTC
                                )
                            )
                        }
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.confirm))
                }
            }
        },
    ) {
        HazeDatePicker(
            state = datePickerState,
            modifier = Modifier.verticalScroll(
                rememberScrollState()
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun datePickerSelectableDates(
    minimumDate: LocalDate? = null,
    maximumDate: LocalDate? = null,
): SelectableDates {
    return object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long): Boolean {
            val date = materialPickerDateMillisToLocalDate(utcTimeMillis, ZoneOffset.UTC)
            return (minimumDate == null || !date.isBefore(minimumDate)) &&
                    (maximumDate == null || !date.isAfter(maximumDate))
        }

        override fun isSelectableYear(year: Int): Boolean {
            return (minimumDate == null || year >= minimumDate.year) &&
                    (maximumDate == null || year <= maximumDate.year)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerModal(
    onTimeSelected: (LocalTime) -> Boolean,
    onDismiss: () -> Unit,
    initialTime: LocalTime,
    is24Hour: Boolean,
    onRemove: (() -> Unit)? = null,
    // Like DatePickerModal's: a left-aligned button that clears the caller's
    // selection and dismisses. Ignored when onRemove is set.
    onReset: (() -> Unit)? = null,
    resetButtonText: String? = null,
) {
    val leadingButton: (@Composable () -> Unit)? = when {
        onRemove != null -> {
            {
                TextButton(
                    onClick = {
                        onRemove()
                        onDismiss()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                ) {
                    Text(stringResource(R.string.remove_time))
                }
            }
        }

        onReset != null && resetButtonText != null -> {
            {
                TextButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    },
                ) {
                    Text(resetButtonText)
                }
            }
        }

        else -> null
    }
    // A 12-hour wheel's options are 12, 1, … 11, so option + 12 × PM is the hour of the day.
    val hourState = rememberScrollFieldState(
        itemCount = if (is24Hour) 24 else 12,
        initialOption = if (is24Hour) initialTime.hour else initialTime.hour % 12,
        wraps = true,
    )
    val minuteState = rememberScrollFieldState(itemCount = 60, initialOption = initialTime.minute, wraps = true)
    var isPm by rememberSaveable { mutableStateOf(initialTime.hour >= 12) }
    // targetOption, so OK during a fling takes where the wheel is going to stop.
    val pickedTime = {
        val hour = hourState.targetOption + if (is24Hour) 0 else if (isPm) 12 else 0
        LocalTime.of(hour, minuteState.targetOption)
    }

    HazeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_time)) },
        text = {
            TimeScroll(
                hourState = hourState,
                minuteState = minuteState,
                is24Hour = is24Hour,
                isPm = isPm,
                onIsPmChange = { isPm = it },
                modifier = Modifier.testTag("time_picker"),
            )
        },
        confirmButton = {
            val confirmTime = {
                if (onTimeSelected(pickedTime())) {
                    onDismiss()
                }
            }
            if (leadingButton != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    leadingButton()
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel))
                    }
                    TextButton(onClick = confirmTime) {
                        Text(stringResource(R.string.confirm))
                    }
                }
            } else {
                TextButton(onClick = confirmTime) {
                    Text(stringResource(R.string.confirm))
                }
            }
        },
        dismissButton = if (leadingButton == null) {
            {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        } else {
            null
        },
    )
}

/** Hour : minute, and in 12-hour time an AM/PM toggle to their right, as Material 3 lays it out. */
@Composable
private fun TimeScroll(
    hourState: ScrollFieldState,
    minuteState: ScrollFieldState,
    is24Hour: Boolean,
    isPm: Boolean,
    onIsPmChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val digitStyle = MaterialTheme.typography.displayLargeEmphasized.copy(
        fontFeatureSettings = "tnum",
        textAlign = TextAlign.Center,
    )
    val hourLabel = { option: Int ->
        when {
            is24Hour -> "%02d".format(locale, option)
            option == 0 -> 12.toString()
            else -> option.toString()
        }
    }
    val minuteLabel = { option: Int -> "%02d".format(locale, option) }
    // M3 TimeScroll's tokens: 100 × 120 dp fields, a 16 dp colon slot, a 56 dp toggle 8 dp away.
    val fieldSize = Modifier.size(
        width = ScrollFieldDefaults.ContainerMinWidth2Digits,
        height = ScrollFieldDefaults.ContainerMinHeight,
    )

    // Digits read left to right in every locale.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScrollField(
                state = hourState,
                contentDescription = stringResource(R.string.time_scroll_hour),
                optionDescription = hourLabel,
                modifier = fieldSize,
            ) { option ->
                Text(text = hourLabel(option), style = digitStyle)
            }
            Box(modifier = Modifier.width(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = ":",
                    style = digitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.wrapContentWidth(unbounded = true),
                )
            }
            ScrollField(
                state = minuteState,
                contentDescription = stringResource(R.string.time_scroll_minute),
                optionDescription = minuteLabel,
                modifier = fieldSize,
            ) { option ->
                Text(text = minuteLabel(option), style = digitStyle)
            }
            if (!is24Hour) {
                PeriodToggle(
                    isPm = isPm,
                    onIsPmChange = onIsPmChange,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(width = 56.dp, height = ScrollFieldDefaults.ContainerMinHeight),
                )
            }
        }
    }
}

/** M3's vertical AM/PM toggle from its time scroll: AM above PM, the chosen one squared off. */
@Composable
private fun PeriodToggle(
    isPm: Boolean,
    onIsPmChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val labels = remember(locale) { DateFormatSymbols.getInstance(locale).amPmStrings.toList() }
    val groupDescription = stringResource(R.string.time_scroll_period)
    // Unchecked matches the wheels beside it, a step above the dialog's surfaceContainerHigh.
    val colors = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondary,
        checkedContentColor = MaterialTheme.colorScheme.onSecondary,
    )
    val shapes = ToggleButtonShapes(
        shape = CircleShape,
        pressedShape = RoundedCornerShape(12.dp),
        checkedShape = RoundedCornerShape(12.dp),
    )
    Column(
        modifier = modifier
            .semantics { contentDescription = groupDescription }
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(false, true).forEach { pm ->
            val checked = isPm == pm
            ToggleButton(
                checked = checked,
                onCheckedChange = { onIsPmChange(pm) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .semantics { selected = checked },
                shapes = shapes,
                colors = colors,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = labels[if (pm) 1 else 0],
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (checked) FontWeight.Bold else null,
                    ),
                )
            }
        }
    }
}

internal fun materialPickerDateMillisToLocalDate(
    selectedDateMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDate {
    return Instant.ofEpochMilli(selectedDateMillis)
        .atZone(zoneId)
        .toLocalDate()
}
