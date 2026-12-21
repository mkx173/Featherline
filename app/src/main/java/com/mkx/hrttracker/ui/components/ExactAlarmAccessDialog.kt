package com.mkx.hrttracker.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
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
@Composable
internal fun ExactAlarmSheet(
    onOpenSettings: () -> Unit,
    onHideLine: () -> Unit,
    onDismiss: () -> Unit,
) {
    StackedButtonsSheet(
        icon = ImageVector.vectorResource(R.drawable.ic_alarm_filled),
        title = stringResource(R.string.exact_alarm_sheet_title),
        detail = stringResource(R.string.exact_alarm_sheet_message),
        primaryLabel = stringResource(R.string.group_notifications_exact_alarm_settings),
        onPrimary = onOpenSettings,
        textButton = stringResource(R.string.exact_alarm_sheet_hide) to onHideLine,
        onDismiss = onDismiss,
    )
}

/**
 * A failure sheet: Dose reminders' ([forBackup] false) or Back up automatically's, from its split
 * row. Open App info opens the app's page in Android's settings and counts as Dismiss, made once
 * that page covers the app, so the line doesn't go while it is still seen; Dismiss
 * ([onDismissCheck] false) clears both failure lines until a newer failure; Don’t remind me again
 * ([onDismissCheck] true) clears both too and hides this sheet's line for good, not the other's. A scrim tap, Back or a drag closes it, the line stays.
 */
@Composable
internal fun CheckPermissionsSheet(
    forBackup: Boolean,
    onDismissCheck: (forever: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    StackedButtonsSheet(
        icon = ImageVector.vectorResource(if (forBackup) R.drawable.ic_autorenew else R.drawable.ic_notifications),
        title = stringResource(if (forBackup) R.string.check_permissions_backup_title else R.string.check_permissions_reminders_title),
        detail = stringResource(R.string.check_permissions_message),
        primaryLabel = stringResource(R.string.check_permissions_open_app_info),
        onPrimary = {
            val opened = try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                )
                true
            } catch (_: ActivityNotFoundException) {
                // No App info page on this phone: still a Dismiss, at once.
                false
            }
            if (opened) {
                lifecycle.addObserver(object : DefaultLifecycleObserver {
                    override fun onStop(owner: LifecycleOwner) {
                        owner.lifecycle.removeObserver(this)
                        onDismissCheck(false)
                    }
                })
            } else {
                onDismissCheck(false)
            }
        },
        tonalButton = stringResource(R.string.check_permissions_dismiss) to {
            onDismissCheck(false)
            onDismiss()
        },
        textButton = stringResource(R.string.exact_alarm_sheet_hide) to {
            onDismissCheck(true)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/**
 * An [HrtStateSheet] whose buttons are stacked full width: the primary, which opens a settings
 * page that covers the sheet at once, so it goes with no slide; then a tonal one, if any, and the
 * text one, "Don’t remind me again", the least of them: those two slide the sheet away first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StackedButtonsSheet(
    icon: ImageVector,
    title: String,
    detail: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    tonalButton: Pair<String, () -> Unit>? = null,
    textButton: Pair<String, () -> Unit>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    HrtStateSheet(
        sheetState = sheetState,
        onDismiss = onDismiss,
        icon = icon,
        title = title,
        detail = detail,
    ) {
        // ponytail: stacked in the content, as HrtSheetButtons only sets buttons side by side, where
        // the long labels would wrap. Move it into HrtSheetButtons if another sheet stacks.
        // No gap of its own: the 48dp touch boxes, 4dp taller than the buttons each side, meet, so
        // the buttons read 8dp apart.
        Column {
            HrtActionButton(
                text = primaryLabel,
                onClick = {
                    onPrimary()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            tonalButton?.let { (label, onClick) ->
                HrtActionButton(
                    text = label,
                    onClick = { hideBottomSheet(scope, sheetState) { onClick() } },
                    tonal = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val (label, onClick) = textButton
            TextButton(
                onClick = { hideBottomSheet(scope, sheetState) { onClick() } },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = label)
            }
        }
    }
}
