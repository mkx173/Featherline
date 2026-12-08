package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.semantics.error
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import java.util.Locale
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
    var activeIs24Hour by rememberSaveable { mutableStateOf(is24Hour) }
    // Typing: the wheels' time as two-digit fields, the keyboard open over them.
    var isTyping by rememberSaveable { mutableStateOf(false) }
    var typedHour by rememberSaveable { mutableStateOf("") }
    var typedMinute by rememberSaveable { mutableStateOf("") }
    // Counts the clock format's rewrites of typedHour (05 PM to 17), which the hour field takes.
    // Nothing else rewrites the hour while typing: every other change comes from the field.
    var typedHourRewrites by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // Preserve the selected hour of day when the system clock format changes while the dialog is
    // open: the wrapping pager keeps its raw page across itemCount changes, which would otherwise
    // drop the PM offset (or keep a stale isPm when switching from 24-hour to 12-hour).
    LaunchedEffect(is24Hour) {
        if (activeIs24Hour == is24Hour) return@LaunchedEffect
        val previousIs24Hour = activeIs24Hour
        val wheelHour24 = if (previousIs24Hour) {
            hourState.pagerState.targetPage % 24
        } else {
            (hourState.pagerState.targetPage % 12) + if (isPm) 12 else 0
        }
        val typedWasValid = isTyping && isValidTypedHour(typedHour, previousIs24Hour)
        val preservedHour24 = if (typedWasValid) {
            val h = typedHour.toInt()
            if (previousIs24Hour) h else (h % 12) + if (isPm) 12 else 0
        } else {
            wheelHour24
        }
        isPm = preservedHour24 >= 12
        if (typedWasValid) {
            val displayHour = if (is24Hour) {
                preservedHour24
            } else {
                (preservedHour24 % 12).takeIf { it != 0 } ?: 12
            }
            typedHour = "%02d".format(Locale.ROOT, displayHour)
            typedHourRewrites++
        }
        hourState.scrollToOption(if (is24Hour) preservedHour24 else preservedHour24 % 12)
        activeIs24Hour = is24Hour
    }
    // targetOption, so OK during a fling takes where the wheel is going to stop.
    val wheelHourOfDay = {
        if (activeIs24Hour) {
            hourState.pagerState.targetPage % 24
        } else {
            (hourState.pagerState.targetPage % 12) + if (isPm) 12 else 0
        }
    }
    val wheelTime = {
        LocalTime.of(wheelHourOfDay(), minuteState.targetOption)
    }
    // A typed time past the clock's (29:75) is refused, with its error under the fields: neither
    // OK nor the wheels round it to one it isn't.
    val typedInvalid = isTyping && !isValidTypedTime(typedHour, typedMinute, activeIs24Hour)
    val typedTime = { typedClockTime(typedHour, typedMinute, activeIs24Hour, isPm) }
    val pickedTime = { if (isTyping) typedTime() else wheelTime() }
    val toggleTyping = toggle@{
        if (typedInvalid) return@toggle
        if (isTyping) {
            // Back to the wheels, on the time typed.
            val time = typedTime()
            scope.launch {
                hourState.scrollToOption(if (is24Hour) time.hour else time.hour % 12)
                minuteState.scrollToOption(time.minute)
            }
            isTyping = false
        } else {
            val time = wheelTime()
            typedHour = "%02d".format(Locale.ROOT, if (is24Hour) time.hour else (time.hour % 12).takeIf { it != 0 } ?: 12)
            typedMinute = "%02d".format(Locale.ROOT, time.minute)
            isTyping = true
        }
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
                isTyping = isTyping,
                hourInvalid = isTyping && !isValidTypedHour(typedHour, activeIs24Hour),
                minuteInvalid = isTyping && !isValidTypedMinute(typedMinute),
                typedHour = typedHour,
                typedHourRewrites = typedHourRewrites,
                typedMinute = typedMinute,
                onTypedHourChange = { typedHour = it },
                onTypedMinuteChange = { typedMinute = it },
                onToggleTyping = toggleTyping,
                modifier = Modifier.testTag("time_picker"),
            )
        },
        confirmButton = {
            val confirmTime = {
                if (!typedInvalid && onTimeSelected(pickedTime())) {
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
                    TextButton(onClick = confirmTime, enabled = !typedInvalid) {
                        Text(stringResource(R.string.confirm))
                    }
                }
            } else {
                TextButton(onClick = confirmTime, enabled = !typedInvalid) {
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

/**
 * Hour : minute wheels and, to their right, a column: in 12-hour time AM above PM, then a button
 * that turns the wheels into fields to type into and back. Typing keeps each wheel where and as
 * tall as it is: the rows around its value fade out and the value takes the cursor. With large
 * text the column widens and the wheels narrow to leave it room.
 */
@Composable
private fun TimeScroll(
    hourState: ScrollFieldState,
    minuteState: ScrollFieldState,
    is24Hour: Boolean,
    isPm: Boolean,
    onIsPmChange: (Boolean) -> Unit,
    isTyping: Boolean,
    // A field typed past the clock (29 hours) reads in the error colour.
    hourInvalid: Boolean,
    minuteInvalid: Boolean,
    typedHour: String,
    typedHourRewrites: Int,
    typedMinute: String,
    onTypedHourChange: (String) -> Unit,
    onTypedMinuteChange: (String) -> Unit,
    onToggleTyping: () -> Unit,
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
    // M3 TimeScroll's tokens: fields 100 dp wide at most and 120 dp tall, a 16 dp colon slot.
    val fieldHeight = ScrollFieldDefaults.ContainerMinHeight
    val periodLabels = remember(locale) { DateFormatSymbols.getInstance(locale).amPmStrings.toList() }
    val periodStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // The side column: the AM/PM labels' width, at least 56 dp, so they never wrap; the keyboard
    // button alone in 24-hour time.
    val sideWidth = if (is24Hour) {
        48.dp
    } else {
        val label = periodLabels.maxOf { measurer.measure(it, periodStyle, softWrap = false).size.width }
        maxOf(56.dp, with(density) { label.toDp() } + 24.dp)
    }
    val othersAlpha = animateFloatAsState(
        targetValue = if (isTyping) 0f else 1f,
        // Slow: the keyboard and the dialog move at the same time, and a quicker fade reads as a cut.
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "timeOthersAlpha",
    )
    // Fresh from the wheels each time typing starts.
    val typing = if (isTyping) {
        rememberTimeTyping(typedHour, typedHourRewrites, typedMinute, is24Hour, onTypedHourChange, onTypedMinuteChange)
    } else {
        null
    }

    // Digits read left to right in every locale.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val wheelWidth = minOf(
                ScrollFieldDefaults.ContainerMinWidth2Digits,
                (maxWidth - 16.dp - 8.dp - sideWidth) / 2,
            ).coerceAtLeast(48.dp)
            val wheelDensity = density.clampedForWheel()
            val twoDigitsWidth = measurer.measure("00", digitStyle, softWrap = false, density = wheelDensity).size.width
            val availableDigitPx = with(density) { (wheelWidth - 12.dp).coerceAtLeast(24.dp).toPx() }
            val fittedDigitStyle = if (twoDigitsWidth > availableDigitPx && twoDigitsWidth > 0) {
                val ratio = availableDigitPx / twoDigitsWidth
                digitStyle.copy(
                    fontSize = digitStyle.fontSize * ratio,
                    lineHeight = digitStyle.lineHeight * ratio,
                )
            } else {
                digitStyle
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypableWheel(
                        state = hourState,
                        label = hourLabel,
                        description = stringResource(R.string.time_scroll_hour),
                        width = wheelWidth,
                        height = fieldHeight,
                        digitStyle = fittedDigitStyle,
                        othersAlpha = { othersAlpha.value },
                        field = typing?.hour,
                        invalid = hourInvalid,
                    )
                    TimeColon(fittedDigitStyle)
                    TypableWheel(
                        state = minuteState,
                        label = minuteLabel,
                        description = stringResource(R.string.time_scroll_minute),
                        width = wheelWidth,
                        height = fieldHeight,
                        digitStyle = fittedDigitStyle,
                        othersAlpha = { othersAlpha.value },
                        field = typing?.minute,
                        invalid = minuteInvalid,
                    )
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Column(
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(width = sideWidth, height = fieldHeight),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (is24Hour) {
                                Spacer(modifier = Modifier.weight(1f))
                            } else {
                                PeriodToggle(
                                    isPm = isPm,
                                    onIsPmChange = onIsPmChange,
                                    labels = periodLabels,
                                    labelStyle = periodStyle,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                )
                            }
                            IconButton(
                                onClick = onToggleTyping,
                                enabled = !(hourInvalid || minuteInvalid),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (isTyping) R.drawable.ic_schedule_filled else R.drawable.ic_keyboard
                                    ),
                                    contentDescription = stringResource(
                                        if (isTyping) R.string.time_input_wheels else R.string.time_input_keyboard
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeColon(digitStyle: TextStyle) {
    val wheelDensity = LocalDensity.current.clampedForWheel()
    Box(
        modifier = Modifier
            .width(16.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalDensity provides wheelDensity) {
            Text(
                text = ":",
                style = digitStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.wrapContentWidth(unbounded = true),
            )
        }
    }
}

/**
 * A wheel that can be typed into: given a [field], it holds still, the rows around its value
 * fade by [othersAlpha], and the field takes the value's place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TypableWheel(
    state: ScrollFieldState,
    label: (Int) -> String,
    description: String,
    width: Dp,
    height: Dp,
    digitStyle: TextStyle,
    othersAlpha: () -> Float,
    field: TypingField?,
    invalid: Boolean = false,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    // [othersAlpha] 1 with the wheels, 0 typing.
    val valueColor = { fade: Float -> lerp(onSurfaceVariant, onSurface, fade) }
    Box(modifier = Modifier.size(width = width, height = height), contentAlignment = Alignment.Center) {
        ScrollField(
            state = state,
            contentDescription = description,
            optionDescription = label,
            modifier = Modifier.fillMaxSize(),
            interactive = field == null,
            othersAlpha = othersAlpha,
            selectedAlpha = { if (field == null) 1f else 0f },
        ) { option ->
            // The value fades with the rows around it, from onSurface to the field's placeholder;
            // settled on the wheels, it keeps the wheel's own easing between options.
            val fade = if (option == state.selectedOption) othersAlpha() else 1f
            val color = if (fade < 1f) valueColor(fade) else Color.Unspecified
            Text(text = label(option), style = digitStyle, color = color, maxLines = 1, softWrap = false)
        }
        if (field != null) {
            // The time it starts from reads as a placeholder; each digit typed over it as typed.
            // The field's own text is clear, over a coloured copy, as a field can't colour digits.
            // Typed past the clock, the whole value is in the error colour: OK refuses it.
            val error = MaterialTheme.colorScheme.error
            val typedColor = if (invalid) error else MaterialTheme.colorScheme.onSurface
            val placeholderColor = if (invalid) error else valueColor(othersAlpha())
            val errorDescription = stringResource(R.string.validation_time_required)
            val shown = buildAnnotatedString {
                field.state.text.forEachIndexed { index, digit ->
                    val isDigitTyped = (field.typed.intValue and (1 shl index)) != 0
                    withStyle(SpanStyle(color = if (isDigitTyped) typedColor else placeholderColor)) {
                        append(digit)
                    }
                }
            }
            val wheelDensity = LocalDensity.current.clampedForWheel()
            CompositionLocalProvider(
                LocalDensity provides wheelDensity,
                LocalTextToolbar provides NoOpTextToolbar,
                LocalTextContextMenuToolbarProvider provides NoOpTextContextMenuProvider,
                LocalTextContextMenuDropdownProvider provides NoOpTextContextMenuProvider,
            ) {
                BasicTextField(
                    state = field.state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(field.focus)
                        .filterTextContextMenuComponents { false }
                        .contentReceiver { null }
                        .onPreviewKeyEvent { event ->
                            val isClipboardOrSelectAll =
                                event.key == Key.Paste ||
                                    event.key == Key.Copy ||
                                    event.key == Key.Cut ||
                                    ((event.isCtrlPressed || event.isMetaPressed) &&
                                        (event.key == Key.V || event.key == Key.C || event.key == Key.X || event.key == Key.A)) ||
                                    (event.isShiftPressed && event.key == Key.Insert)
                            if (isClipboardOrSelectAll) return@onPreviewKeyEvent true
                            val atStart = field.state.selection == TextRange(0)
                            if (field.back == null || !atStart || event.key != Key.Backspace) return@onPreviewKeyEvent false
                            if (event.type == KeyEventType.KeyDown) field.back.invoke()
                            true
                        }
                        .semantics {
                            contentDescription = description
                            if (invalid) error(errorDescription)
                        },
                    inputTransformation = field.input,
                    textStyle = digitStyle.copy(color = Color.Transparent),
                    decorator = { innerTextField ->
                        Box(contentAlignment = Alignment.Center) {
                            // The field itself is what TalkBack reads.
                            Text(
                                text = shown,
                                style = digitStyle,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                            )
                            innerTextField()
                        }
                    },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    // Number, not NumberPassword: that makes it a password field for autofill.
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = if (field.next != null) ImeAction.Next else ImeAction.Done,
                    ),
                    onKeyboardAction = field.next?.let { next -> KeyboardActionHandler { next.requestFocus() } },
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

/** A typed field; [typed] is a 2-bit mask of which digits were typed over the starting placeholder. */
private class TypingField(
    val state: TextFieldState,
    val input: InputTransformation,
    val focus: FocusRequester,
    val typed: MutableIntState,
    // The field the keyboard's Next goes to; none for the last, whose action is Done.
    val next: FocusRequester? = null,
    // A backspace with the cursor at the start, where the field has nothing to delete.
    val back: (() -> Unit)? = null,
)

private class TimeTypingFields(val hour: TypingField, val minute: TypingField)

/**
 * The time as two two-digit fields. The cursor starts before the hour with the keyboard open; a
 * digit replaces the one after the cursor ([overtypeTimeDigits]), the hour's last carries on to
 * the minute, and backspace steps back without deleting.
 */
@Composable
private fun rememberTimeTyping(
    hour: String,
    // Bumped when [hour] is rewritten from outside (the clock format changed): the field takes it.
    hourRewrites: Int,
    minute: String,
    is24Hour: Boolean,
    onHourChange: (String) -> Unit,
    onMinuteChange: (String) -> Unit,
): TimeTypingFields {
    // TextFieldState with an input transformation, so the keyboard stays in step with the
    // overtyping: rewriting each edit in onValueChange left Gboard's own copy behind, and a digit
    // of the old hour came through into the minute.
    val hourField = remember { TextFieldState(hour, TextRange(0)) }
    val minuteField = remember { TextFieldState(minute, TextRange(0)) }
    val hourFocus = remember { FocusRequester() }
    val minuteFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Set by the hour as it fills, with the digits it couldn't hold; and by a backspace at the
    // minute's start, which deletes nothing in the minute, so comes as a key (back).
    var toMinute by remember { mutableStateOf<String?>(null) }
    var toHour by remember { mutableStateOf(false) }
    val hourTyped = remember { mutableIntStateOf(0) }
    val minuteTyped = remember { mutableIntStateOf(0) }
    // What typing started from: a deleted digit goes back to it.
    var hourPlaceholder by remember { mutableStateOf(hour) }
    val minutePlaceholder = remember { minute }
    val hourInput = remember(is24Hour, hourPlaceholder) {
        overtypeInput(
            firstDigitMax = if (is24Hour) 2 else 1,
            placeholder = hourPlaceholder,
            typed = hourTyped,
            onFull = { carry -> toMinute = carry },
        )
    }
    val minuteInput = remember {
        overtypeInput(
            firstDigitMax = 5,
            placeholder = minutePlaceholder,
            typed = minuteTyped,
        )
    }
    LaunchedEffect(Unit) {
        hourFocus.requestFocus()
        keyboard?.show()
    }
    // Keyed on the rewrites, not on [hour]: [hour] also changes as the field's own edits come back,
    // a frame late, and two digits typed within that frame would find the field already past it
    // and set it back.
    LaunchedEffect(hourRewrites) {
        if (hour != hourField.text.toString()) {
            hourPlaceholder = hour
            hourField.edit {
                replace(0, length, hour)
                selection = TextRange(selection.start.coerceIn(0, length))
            }
        }
    }
    LaunchedEffect(toMinute) {
        val carry = toMinute ?: return@LaunchedEffect
        toMinute = null
        minuteField.edit {
            if (carry.isNotEmpty()) {
                val result = overtypeTimeDigits(
                    oldText = toString(),
                    oldSelection = TextRange(0),
                    replacedRange = TextRange(0, 0),
                    insertedText = carry,
                    firstDigitMax = 5,
                    placeholder = minutePlaceholder,
                    typedMask = minuteTyped.intValue,
                )
                replace(0, length, result.value.text)
                selection = result.value.selection
                minuteTyped.intValue = result.typedMask
            } else {
                selection = TextRange(0)
            }
        }
        minuteFocus.requestFocus()
    }
    LaunchedEffect(toHour) {
        if (!toHour) return@LaunchedEffect
        toHour = false
        // On into the hour, deleting its last digit as a backspace there would.
        hourField.edit {
            replace(1, 2, hourPlaceholder.padEnd(2, '0').substring(1, 2))
            selection = TextRange(1)
        }
        hourTyped.intValue = hourTyped.intValue and (1 shl 1).inv()
        hourFocus.requestFocus()
    }
    val currentOnHourChange by rememberUpdatedState(onHourChange)
    val currentOnMinuteChange by rememberUpdatedState(onMinuteChange)
    LaunchedEffect(hourField) { snapshotFlow { hourField.text.toString() }.collect { currentOnHourChange(it) } }
    LaunchedEffect(minuteField) { snapshotFlow { minuteField.text.toString() }.collect { currentOnMinuteChange(it) } }
    return remember(hourInput) {
        TimeTypingFields(
            hour = TypingField(hourField, hourInput, hourFocus, hourTyped, next = minuteFocus),
            minute = TypingField(minuteField, minuteInput, minuteFocus, minuteTyped, back = { toHour = true }),
        )
    }
}

private object NoOpTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) = Unit

    override fun hide() = Unit
}

private object NoOpTextContextMenuProvider : TextContextMenuProvider {
    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) = Unit
}

internal data class TimeOvertypeResult(
    val value: TextFieldValue,
    val carry: String,
    val typedMask: Int,
)

/**
 * Edits as overtyping ([overtypeTimeDigits]) over [placeholder], tracking typed slots in [typed]
 * and calling [onFull] with any overflow digits once typing fills both slots.
 */
private fun overtypeInput(
    firstDigitMax: Int,
    placeholder: String,
    typed: MutableIntState,
    onFull: (carry: String) -> Unit = {},
) = InputTransformation {
    if (changes.changeCount == 0) {
        val cursor = if (selection.collapsed) selection.start else originalSelection.start
        selection = TextRange(cursor.coerceIn(0, length))
        return@InputTransformation
    }
    val old = originalText.toString()
    val current = toString()
    val replacedRange = if (changes.changeCount == 1) {
        changes.getOriginalRange(0)
    } else {
        TextRange(0, old.length)
    }
    val insertedRange = if (changes.changeCount == 1) {
        changes.getRange(0)
    } else {
        TextRange(0, current.length)
    }
    val insertedText = current.substring(insertedRange.min, insertedRange.max)
    val result = overtypeTimeDigits(
        oldText = old,
        oldSelection = originalSelection,
        replacedRange = replacedRange,
        insertedText = insertedText,
        firstDigitMax = firstDigitMax,
        placeholder = placeholder,
        typedMask = typed.intValue,
    )
    if (result.value.text != current) replace(0, length, result.value.text)
    selection = result.value.selection
    typed.intValue = result.typedMask
    val wasAccepted = result.value != TextFieldValue(old, originalSelection) || result.carry.isNotEmpty()
    if (wasAccepted && insertedText.isNotEmpty() && insertedText.all(Char::isDigit) && result.value.selection.start == 2) {
        onFull(result.carry)
    }
}

/**
 * Applies an edit that replaced [replacedRange] in [oldText] (whose prior selection was
 * [oldSelection]) with [insertedText], overtyping a two-digit time field seeded with
 * [placeholder] and returning the updated text/cursor, any overflow digit [carry] for the next
 * field, and the updated per-digit [typedMask] (bit 0 = first digit typed, bit 1 = second).
 */
internal fun overtypeTimeDigits(
    oldText: String,
    oldSelection: TextRange,
    replacedRange: TextRange,
    insertedText: String,
    firstDigitMax: Int,
    placeholder: String,
    typedMask: Int = 0,
): TimeOvertypeResult {
    val oldChars = oldText.padEnd(2, '0').take(2)
    val placeholderChars = placeholder.padEnd(2, '0')
    val clampedReplaced = TextRange(
        replacedRange.min.coerceIn(0, 2),
        replacedRange.max.coerceIn(0, 2),
    )
    val isSetText = clampedReplaced == TextRange(0, 2) && oldSelection.collapsed

    // Paste and non-digit input (e.g. "1:05", "1430", or letters) are rejected intact: only
    // single-digit typing (or 1–2 digit accessibility ACTION_SET_TEXT) is accepted.
    if (insertedText.isNotEmpty()) {
        val maxInserted = if (isSetText) 2 else 1
        if (insertedText.length > maxInserted || !insertedText.all(Char::isDigit)) {
            val cursor = oldSelection.min.coerceIn(0, 2)
            return TimeOvertypeResult(TextFieldValue(oldChars, TextRange(cursor)), "", typedMask)
        }
    }

    val chars = oldChars.toCharArray()
    var mask = typedMask

    // Pure deletion (Backspace, Forward-Delete, or SetText("")):
    // restore placeholder digits across the deleted span and clear their typed bits.
    if (insertedText.isEmpty()) {
        if (clampedReplaced.collapsed) {
            return TimeOvertypeResult(
                TextFieldValue(oldChars, TextRange(oldSelection.min.coerceIn(0, 2))),
                "",
                mask,
            )
        }
        for (i in clampedReplaced.min until clampedReplaced.max) {
            chars[i] = placeholderChars[i]
            mask = mask and (1 shl i).inv()
        }
        return TimeOvertypeResult(
            TextFieldValue(String(chars), TextRange(clampedReplaced.min)),
            "",
            mask,
        )
    }

    // Semantics SetText("1") calls replaceAll("1") while oldSelection was collapsed: pad a
    // single digit to "01" rather than leaving placeholder[1] behind.
    val effectiveDigits = if (isSetText && insertedText.length == 1) {
        "0$insertedText"
    } else {
        insertedText
    }

    // Reset any explicitly replaced selection slots to placeholder before overtyping.
    for (i in clampedReplaced.min until clampedReplaced.max) {
        chars[i] = placeholderChars[i]
        mask = mask and (1 shl i).inv()
    }

    var cursor = clampedReplaced.min
    var used = 0
    for (digit in effectiveDigits) {
        if (cursor >= 2) break
        if (cursor == 0 && digit.digitToInt() > firstDigitMax) {
            chars[0] = '0'
            chars[1] = digit
            mask = mask or 0b11
            cursor = 2
        } else {
            chars[cursor] = digit
            mask = mask or (1 shl cursor)
            cursor++
        }
        used++
    }
    return TimeOvertypeResult(
        value = TextFieldValue(String(chars), TextRange(cursor)),
        carry = effectiveDigits.drop(used),
        typedMask = mask,
    )
}

/** Whether the typed fields are a time on the clock: 0–23 or 1–12 hours, 0–59 minutes. */
internal fun isValidTypedTime(hour: String, minute: String, is24Hour: Boolean): Boolean =
    isValidTypedHour(hour, is24Hour) && isValidTypedMinute(minute)

internal fun isValidTypedHour(hour: String, is24Hour: Boolean): Boolean =
    hour.toIntOrNull()?.let { it in (if (is24Hour) 0..23 else 1..12) } ?: false

internal fun isValidTypedMinute(minute: String): Boolean = minute.toIntOrNull()?.let { it in 0..59 } ?: false

/** Valid typed fields ([isValidTypedTime]) as a time; in 12-hour time 12 is the hour before 1. */
internal fun typedClockTime(hour: String, minute: String, is24Hour: Boolean, isPm: Boolean): LocalTime {
    val hours = hour.toInt()
    return LocalTime.of(if (is24Hour) hours else hours % 12 + if (isPm) 12 else 0, minute.toInt())
}

/** M3's AM/PM toggle from its time scroll: AM above PM, the chosen one squared off. Labels never wrap. */
@Composable
private fun PeriodToggle(
    isPm: Boolean,
    onIsPmChange: (Boolean) -> Unit,
    labels: List<String>,
    labelStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val groupDescription = stringResource(R.string.time_scroll_period)
    // Unchecked matches the wheels beside it, a step above the dialog's surfaceContainerHigh.
    val colors = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondary,
        checkedContentColor = MaterialTheme.colorScheme.onSecondary,
    )
    // The selected one round, the other squarer (M3's are the other way round); a press squares more.
    val shapes = ToggleButtonShapes(
        shape = RoundedCornerShape(12.dp),
        pressedShape = RoundedCornerShape(8.dp),
        checkedShape = CircleShape,
    )
    Column(
        modifier = modifier
            .semantics { contentDescription = groupDescription }
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    text = labels[if (pm) 1 else 0],
                    style = labelStyle.copy(fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal),
                    maxLines = 1,
                    softWrap = false,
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
