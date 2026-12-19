package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.hideBottomSheet

@Composable
fun ExactAlarmAccessDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    HazeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.group_notifications_exact_alarm_title))
        },
        text = {
            Text(text = stringResource(R.string.group_notifications_exact_alarm_message))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.group_notifications_exact_alarm_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.group_notifications_exact_alarm_skip))
            }
        }
    )
}

/**
 * "Allow exact alarms", from a reminder switch's split row while exact alarms aren't allowed.
 * Open settings opens Android's exact-alarm setting, and the line goes once it is allowed; Don’t
 * remind me again hides that line for good. A scrim tap, Back or a drag closes it and the line stays.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExactAlarmSheet(
    onOpenSettings: () -> Unit,
    onHideLine: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    HrtStateSheet(
        sheetState = sheetState,
        onDismiss = onDismiss,
        icon = ImageVector.vectorResource(R.drawable.ic_alarm_filled),
        title = stringResource(R.string.exact_alarm_sheet_title),
        detail = stringResource(R.string.exact_alarm_sheet_message),
    ) {
        // ponytail: stacked in the content, as HrtSheetButtons only sets buttons side by side, where
        // the long second label would wrap. Move it into HrtSheetButtons if another sheet stacks.
        Column(verticalArrangement = Arrangement.spacedBy(SheetButtonsGap)) {
            HrtActionButton(
                text = stringResource(R.string.group_notifications_exact_alarm_settings),
                // Android's setting covers the sheet at once; it is gone when the user comes back.
                onClick = {
                    onOpenSettings()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            HrtActionButton(
                text = stringResource(R.string.exact_alarm_sheet_hide),
                onClick = { hideBottomSheet(scope, sheetState) { onHideLine() } },
                tonal = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
