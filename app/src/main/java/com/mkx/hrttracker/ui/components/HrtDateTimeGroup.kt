package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mkx.hrttracker.R
import com.mkx.hrttracker.util.rememberUses24HourTimeFormat
import java.time.LocalDate
import java.time.LocalTime

/**
 * A date and a time as one segmented group, as an [HrtSection]'s rows: the date's segment, then
 * the time's, 2dp apart, the group's outer corners large and its inner ones small, and each
 * segment's corners rounding while it is pressed. Each segment is an [HrtPickerField] that opens
 * its picker; a closed picker leaves no field focused. [timeErrorText] is the line under the time.
 * With [onNow], a square Now segment ends the time's row and takes the group's last corner.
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        HrtPickerField(
            value = dateText,
            description = stringResource(R.string.select_date),
            onOpen = { pickingDate = true },
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(painter = painterResource(R.drawable.ic_calendar_month), contentDescription = null) },
            shape = segmentCornerShape(dateSource.collectIsPressedAsState().value, topStart = true, topEnd = true),
            pressInteractions = dateSource,
        )
        // The Now segment as tall as the time's, which grows with the font.
        Row(
            modifier = if (onNow != null) Modifier.height(IntrinsicSize.Min) else Modifier,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            HrtPickerField(
                value = timeText,
                description = stringResource(R.string.select_time),
                onOpen = { pickingTime = true },
                modifier = Modifier.weight(1f),
                leadingIcon = { Icon(painter = painterResource(R.drawable.ic_schedule), contentDescription = null) },
                errorText = timeErrorText,
                shape = segmentCornerShape(
                    timeSource.collectIsPressedAsState().value,
                    bottomStart = true,
                    bottomEnd = onNow == null,
                ),
                pressInteractions = timeSource,
            )
            if (onNow != null) {
                val nowText = stringResource(R.string.patch_now)
                // As the bottom row's icon buttons: a long press shows the label and takes no click.
                HrtTooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(nowText) } },
                    state = rememberTooltipState(),
                ) {
                    // The fields' plate and icon colour, so it reads as one of the group.
                    FilledTonalIconButton(
                        onClick = onNow,
                        modifier = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true),
                        shape = segmentCornerShape(nowSource.collectIsPressedAsState().value, bottomEnd = true),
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
}
