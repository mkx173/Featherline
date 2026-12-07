package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * A month + year wheel picker dialog whose options are restricted to [availableMonths] — i.e. only
 * months (and years) that actually carry data are offered, so the wheels never show an empty
 * period. The year wheel lists the distinct years present; selecting a year narrows the month wheel
 * to that year's available months, snapping the selection to the closest one.
 *
 * [availableMonths] may be in any order and need not be contiguous; an empty list renders nothing.
 */
@Composable
fun MonthPickerDialog(
    availableMonths: List<YearMonth>,
    selectedMonth: YearMonth,
    title: String,
    appLocale: Locale,
    onDismiss: () -> Unit,
    onConfirm: (YearMonth) -> Unit,
) {
    if (availableMonths.isEmpty()) return

    var pickerMonth by remember(selectedMonth, availableMonths) {
        mutableStateOf(coerceMonthPickerSelection(availableMonths, selectedMonth))
    }
    val wheelState = remember(pickerMonth, availableMonths) {
        monthPickerWheelState(available = availableMonths, selectedMonth = pickerMonth)
    }
    val yearWheelState = rememberScrollFieldState(
        itemCount = wheelState.yearOptions.size,
        initialOption = wheelState.selectedYearIndex,
    )
    // A year with other months on offer starts its month wheel over, on the month kept.
    val monthWheelState = key(wheelState.monthOptions) {
        rememberScrollFieldState(
            itemCount = wheelState.monthOptions.size,
            initialOption = wheelState.selectedMonthIndex,
        )
    }

    LaunchedEffect(selectedMonth, availableMonths) {
        if (!yearWheelState.isScrollInProgress && yearWheelState.selectedOption != wheelState.selectedYearIndex) {
            yearWheelState.scrollToOption(wheelState.selectedYearIndex)
        }
        if (!monthWheelState.isScrollInProgress && monthWheelState.selectedOption != wheelState.selectedMonthIndex) {
            monthWheelState.scrollToOption(wheelState.selectedMonthIndex)
        }
    }
    LaunchedEffect(yearWheelState, selectedMonth, availableMonths) {
        snapshotFlow { yearWheelState.selectedOption }
            .distinctUntilChanged()
            .collect { selectedYearIndex ->
                pickerMonth = monthPickerSelectionForYearIndex(
                    available = availableMonths,
                    selectedYearIndex = selectedYearIndex,
                    currentMonthValue = pickerMonth.monthValue,
                )
            }
    }
    LaunchedEffect(monthWheelState, wheelState.selectedMonth.year, selectedMonth, availableMonths) {
        val year = wheelState.selectedMonth.year
        snapshotFlow { monthWheelState.selectedOption }
            .distinctUntilChanged()
            .collect { selectedMonthIndex ->
                pickerMonth = monthPickerSelectionForMonthIndex(
                    available = availableMonths,
                    selectedYear = year,
                    selectedMonthIndex = selectedMonthIndex,
                )
            }
    }

    HazeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .keepsWheelTouches(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LabeledScrollField(
                    state = yearWheelState,
                    labels = wheelState.yearOptions.map(Int::toString),
                    label = stringResource(R.string.month_picker_year),
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.displaySmall,
                )
                LabeledScrollField(
                    state = monthWheelState,
                    labels = wheelState.monthOptions.map { monthPickerMonthLabel(it, appLocale) },
                    label = stringResource(R.string.month_picker_month),
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.displaySmall,
                )
            }
        },
        confirmButton = {
            // targetOption, so OK during a fling takes where the wheels are going to stop.
            val confirmedMonth = {
                val targetYear = wheelState.yearOptions.getOrElse(yearWheelState.targetOption) {
                    wheelState.selectedMonth.year
                }
                if (targetYear == wheelState.selectedMonth.year) {
                    monthPickerSelectionForMonthIndex(
                        available = availableMonths,
                        selectedYear = targetYear,
                        selectedMonthIndex = monthWheelState.targetOption,
                    )
                } else {
                    val targetMonthValue = wheelState.monthOptions.getOrElse(monthWheelState.targetOption) {
                        pickerMonth.monthValue
                    }
                    monthPickerSelectionForYearIndex(
                        available = availableMonths,
                        selectedYearIndex = yearWheelState.targetOption,
                        currentMonthValue = targetMonthValue,
                    )
                }
            }
            TextButton(onClick = { onConfirm(confirmedMonth()) }) {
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

private fun monthPickerMonthLabel(
    monthValue: Int,
    locale: Locale,
): String {
    return Month.of(monthValue).getDisplayName(TextStyle.SHORT_STANDALONE, locale)
}

// ---- Wheel option model (pure, unit-tested in MonthPickerTest) ----

internal data class MonthPickerWheelState(
    val selectedMonth: YearMonth,
    val yearOptions: List<Int>,
    val selectedYearIndex: Int,
    val monthOptions: List<Int>,
    val selectedMonthIndex: Int,
)

internal fun monthPickerYearOptions(available: List<YearMonth>): List<Int> {
    return available.map { it.year }.distinct().sorted()
}

internal fun monthPickerMonthOptions(
    available: List<YearMonth>,
    year: Int,
): List<Int> {
    return available.filter { it.year == year }.map { it.monthValue }.distinct().sorted()
}

// Snap an arbitrary target onto the closest available month so a selection always lands on data.
internal fun coerceMonthPickerSelection(
    available: List<YearMonth>,
    target: YearMonth,
): YearMonth {
    if (target in available) return target
    return available.minByOrNull { abs(it.monthOrdinal() - target.monthOrdinal()) } ?: target
}

internal fun monthPickerWheelState(
    available: List<YearMonth>,
    selectedMonth: YearMonth,
): MonthPickerWheelState {
    val coerced = coerceMonthPickerSelection(available, selectedMonth)
    val yearOptions = monthPickerYearOptions(available)
    val monthOptions = monthPickerMonthOptions(available, coerced.year)
    return MonthPickerWheelState(
        selectedMonth = coerced,
        yearOptions = yearOptions,
        selectedYearIndex = yearOptions.indexOf(coerced.year).coerceAtLeast(0),
        monthOptions = monthOptions,
        selectedMonthIndex = monthOptions.indexOf(coerced.monthValue).coerceAtLeast(0),
    )
}

internal fun monthPickerSelectionForYearIndex(
    available: List<YearMonth>,
    selectedYearIndex: Int,
    currentMonthValue: Int,
): YearMonth {
    val yearOptions = monthPickerYearOptions(available)
    val year = yearOptions.getOrElse(selectedYearIndex) { yearOptions.first() }
    val monthsInYear = monthPickerMonthOptions(available, year)
    // Keep the same month if that year has it, otherwise snap to the nearest available one.
    val month = monthsInYear.minByOrNull { abs(it - currentMonthValue) } ?: monthsInYear.first()
    return YearMonth.of(year, month)
}

internal fun monthPickerSelectionForMonthIndex(
    available: List<YearMonth>,
    selectedYear: Int,
    selectedMonthIndex: Int,
): YearMonth {
    val monthsInYear = monthPickerMonthOptions(available, selectedYear)
    val month = monthsInYear.getOrElse(selectedMonthIndex) { monthsInYear.first() }
    return YearMonth.of(selectedYear, month)
}
