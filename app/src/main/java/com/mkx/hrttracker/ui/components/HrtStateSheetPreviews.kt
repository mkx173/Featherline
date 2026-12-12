// Previews of HrtStateSheet's states, all in one file to change freely. The text is plain
// English here, not string resources, so each preview reads on its own.
package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StateSheetPreview(
    icon: Int,
    title: String,
    detail: String? = null,
    isWaiting: Boolean = false,
    progress: Float? = null,
    buttons: (HrtSheetButtonsScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    HrtTrackerTheme(dynamicColor = false) {
        HrtStateSheet(
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            onDismiss = {},
            icon = ImageVector.vectorResource(icon),
            title = title,
            detail = detail,
            isWaiting = isWaiting,
            progress = progress?.let { value -> { value } },
            buttons = buttons,
            content = content,
        )
    }
}

private fun HrtSheetButtonsScope.previewButton(text: String, tonal: Boolean = false, destructive: Boolean = false) =
    button { modifier ->
        HrtActionButton(
            text = text,
            onClick = {},
            modifier = modifier,
            tonal = tonal,
            destructive = destructive,
        )
    }

@Preview(name = "Confirm · two buttons", showBackground = true, widthDp = 390)
@Composable
private fun ConfirmPreview() = StateSheetPreview(
    icon = R.drawable.ic_key,
    title = "Continue without a recovery key?",
    detail = "Without a recovery key, a backup can be opened only with a passkey or a security key.",
    buttons = {
        previewButton("Go back", tonal = true)
        previewButton("Continue")
    },
)

@Preview(name = "Confirm · destructive, with item", showBackground = true, widthDp = 390)
@Composable
private fun DestructivePreview() = StateSheetPreview(
    icon = R.drawable.ic_delete,
    title = "Delete backup?",
    detail = "This backup cannot be restored after it is deleted.",
    buttons = {
        previewButton("Cancel", tonal = true)
        previewButton("Delete", destructive = true)
    },
) {
    HrtSheetItem(
        icon = ImageVector.vectorResource(R.drawable.ic_description),
        title = "featherline-backup-2026-12-11_23-17-01.flbackup",
        monospace = true,
    )
}

@Preview(name = "Item with supporting text", showBackground = true, widthDp = 390)
@Composable
private fun ItemPreview() = StateSheetPreview(
    icon = R.drawable.ic_settings_backup_restore,
    title = "Restore backup?",
    detail = "Records on this device will be replaced.",
    buttons = {
        previewButton("Cancel", tonal = true)
        previewButton("Restore")
    },
) {
    HrtSheetItem(
        icon = ImageVector.vectorResource(R.drawable.ic_settings_backup_restore),
        title = "This device",
        supportingText = "Dec 11, 23:17",
    )
}

@Preview(name = "Waiting", showBackground = true, widthDp = 390)
@Composable
private fun WaitingPreview() = StateSheetPreview(
    icon = R.drawable.ic_passkey,
    title = "Use your passkey",
    detail = "Waiting for your passkey…",
    isWaiting = true,
    buttons = { previewButton("Cancel", tonal = true) },
)

@Preview(name = "Progress bar", showBackground = true, widthDp = 390)
@Composable
private fun ProgressPreview() = StateSheetPreview(
    icon = R.drawable.ic_description,
    title = "Reading report…",
    detail = "Page 1 of 2",
    isWaiting = true,
    progress = 0.4f,
)

@Preview(name = "Result · one button", showBackground = true, widthDp = 390)
@Composable
private fun ResultPreview() = StateSheetPreview(
    icon = R.drawable.ic_check,
    title = "Passkey added",
    detail = "Saved to Google Password Manager",
    buttons = { previewButton("Done") },
)

@Preview(name = "Scan · model needed", showBackground = true, widthDp = 390)
@Composable
private fun ScanPreview() = StateSheetPreview(
    icon = R.drawable.ic_add_a_photo,
    title = "Scan a report",
    buttons = { previewButton("Scan") },
) {
    HrtSheetItem(
        icon = ImageVector.vectorResource(R.drawable.ic_sdk),
        title = "Reading model",
        supportingText = "Download before first use",
    )
}

@Preview(name = "No buttons", showBackground = true, widthDp = 390)
@Composable
private fun NoButtonsPreview() = StateSheetPreview(
    icon = R.drawable.ic_file_download,
    title = "Working with a slow folder…",
    isWaiting = true,
)
