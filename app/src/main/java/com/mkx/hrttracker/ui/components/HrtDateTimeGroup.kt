package com.mkx.hrttracker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.util.rememberUses24HourTimeFormat
import java.time.LocalDate
import java.time.LocalTime

/**
 * A date and a time as one segmented group, as an [HrtSection]'s rows: the date's segment, then
 * the time's, 2dp apart, the group's outer corners large and its inner ones small, and each
 * segment's corners rounding while it is pressed. Each segment is a pressable row that opens its
 * picker; a closed picker leaves nothing focused. [timeErrorText] is a line under the group.
 * With [onNow], a square Now segment ends the time's row and takes the group's last corner.
 * [dateMark] and [timeMark] end their segments; a [ScanMark.MISSING] one reads "Select date" in red.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HrtDateTimeGroup(
    date: LocalDate,
    time: LocalTime,
    dateText: String,
    timeText: String,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
    minimumDate: LocalDate? = null,
    maximumDate: LocalDate? = null,
    timeErrorText: String? = null,
    onNow: (() -> Unit)? = null,
    dateMark: ScanMark? = null,
    timeMark: ScanMark? = null,
) {
    val focusManager = LocalFocusManager.current
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    if (pickingDate) {
        DatePickerModal(
            onDateSelected = onDateChange,
            onDismiss = {
                pickingDate = false
                focusManager.clearFocus()
            },
            initialSelectedDate = date,
            minimumDate = minimumDate,
            maximumDate = maximumDate,
        )
    }
    if (pickingTime) {
        TimePickerModal(
            onTimeSelected = { selected ->
                onTimeChange(selected)
                true
            },
            onDismiss = {
                pickingTime = false
                focusManager.clearFocus()
            },
            initialTime = time,
            is24Hour = rememberUses24HourTimeFormat(),
        )
    }

    val gap = dimensionResource(R.dimen.list_segment_gap)
    val dateSource = remember { MutableInteractionSource() }
    val timeSource = remember { MutableInteractionSource() }
    val nowSource = remember { MutableInteractionSource() }
    Column(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            DateTimeSegment(
                value = dateText,
                description = stringResource(R.string.select_date),
                icon = R.drawable.ic_calendar_month,
                shape = segmentCornerShape(dateSource.collectIsPressedAsState().value, topStart = true, topEnd = true),
                interactionSource = dateSource,
                onClick = { pickingDate = true },
                modifier = Modifier.fillMaxWidth(),
                mark = dateMark,
            )
            // The Now segment as tall as the time's, which grows with the font.
            Row(
                modifier = if (onNow != null) Modifier.height(IntrinsicSize.Min) else Modifier,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                DateTimeSegment(
                    value = timeText,
                    description = stringResource(R.string.select_time),
                    icon = R.drawable.ic_schedule,
                    shape = segmentCornerShape(
                        timeSource.collectIsPressedAsState().value,
                        bottomStart = true,
                        bottomEnd = onNow == null,
                    ),
                    interactionSource = timeSource,
                    onClick = { pickingTime = true },
                    modifier = Modifier.weight(1f),
                    errorText = timeErrorText,
                    mark = timeMark,
                )
                if (onNow != null) {
                    val nowText = stringResource(R.string.patch_now)
                    // As the bottom row's icon buttons: a long press shows the label and takes no click.
                    HrtTooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = { PlainTooltip { Text(nowText) } },
                        state = rememberTooltipState(),
                    ) {
                        // The segments' plate and icon colour, so it reads as one of the group. Its
                        // corners clipped from outside, as a segment's, so its ripple stays.
                        FilledTonalIconButton(
                            onClick = onNow,
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .clip(segmentCornerShape(nowSource.collectIsPressedAsState().value, bottomEnd = true)),
                            shape = RectangleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.toneAbove(LocalContainerTone.current),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            interactionSource = nowSource,
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = nowText)
                        }
                    }
                }
            }
        }
        if (timeErrorText != null) {
            // A text field's error line, under the group so the segments keep their shapes. TalkBack
            // hears it from the time's segment.
            Text(
                text = timeErrorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/**
 * A segment: a pressable plate one step above what it sits on, as a text field's, as tall as one
 * (56dp, growing with the font), with its [icon] and [value]. It reads as a button,
 * "[description], [value]", with [errorText].
 */
@Composable
private fun DateTimeSegment(
    value: String,
    description: String,
    @DrawableRes icon: Int,
    shape: Shape,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    mark: ScanMark? = null,
) {
    val missing = mark == ScanMark.MISSING
    val error = errorText ?: if (missing) stringResource(R.string.scan_mark_missing) else null
    val readNote = if (mark == ScanMark.READ) stringResource(R.string.scan_mark_read) else null
    Surface(
        onClick = onClick,
        // Clipped from outside, as EditorSegmentedListItem's corners: Surface keys its ripple on its
        // shape, so the press's corner animation, passed in, dropped the ripple it had just started.
        modifier = modifier
            .clip(shape)
            .clearAndSetSemantics {
                contentDescription = description
                if (!missing) stateDescription = listOfNotNull(value, readNote).joinToString(", ")
                role = Role.Button
                onClick(label = description) {
                    onClick()
                    true
                }
                error?.let { error(it) }
            },
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.toneAbove(LocalContainerTone.current),
        contentColor = MaterialTheme.colorScheme.onSurface,
        interactionSource = interactionSource,
    ) {
        // A text field's insets: the icon centred in its first 48dp, the value 4dp after that.
        Row(
            modifier = Modifier
                .heightIn(min = TextFieldDefaults.MinHeight)
                .padding(start = 12.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = if (missing) description else value,
                style = MaterialTheme.typography.bodyLarge,
                color = if (missing) MaterialTheme.colorScheme.error else Color.Unspecified,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (mark != null) {
                Spacer(modifier = Modifier.width(16.dp))
                ScanMarkIcon(mark)
            }
        }
    }
}

/** A field's mark after a report scan: [READ] from the report, or [MISSING], left for the user to fill in. */
enum class ScanMark { READ, MISSING }

/** A field's trailing [ScanMark]: the wand for [ScanMark.READ], the error icon for [ScanMark.MISSING]. */
@Composable
fun ScanMarkIcon(mark: ScanMark) {
    when (mark) {
        ScanMark.READ -> Icon(
            painter = painterResource(R.drawable.ic_wand_stars),
            contentDescription = stringResource(R.string.scan_mark_read),
            tint = MaterialTheme.colorScheme.primary,
        )
        ScanMark.MISSING -> Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
    }
}
