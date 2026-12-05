package com.mkx.hrttracker.ui.components

import android.view.KeyEvent
import android.view.Window
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.hideBottomSheet

/**
 * The app's sheet that asks one question (DESIGN.md, "Confirmations are bottom sheets"):
 * [title] (with [subtitle]), [content], then the dismiss and confirm buttons side by side.
 * While [isInProgress] the confirm looks disabled and neither the buttons, Back, a scrim tap
 * nor a drag close it. An editor or a picker is [HrtSheetScaffold] instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtConfirmSheet(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    dismissLabel: String = stringResource(R.string.cancel),
    isInProgress: Boolean = false,
    // The confirm deletes something: it is drawn in the error container.
    isDestructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val locked by rememberUpdatedState(isInProgress)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !locked },
    )
    val scope = rememberCoroutineScope()
    val dismiss = { if (!locked) onDismiss() }
    HrtSheetFrame(sheetState = sheetState, onDismiss = dismiss) {
        HrtSheetHead(title = title, subtitle = subtitle)
        content()
        HrtSheetButtons {
            HrtActionButton(
                text = dismissLabel,
                // Slides away as Back and a scrim tap do, then cancels.
                onClick = { if (!isInProgress) hideBottomSheet(scope, sheetState, onDismiss) },
                blocked = isInProgress,
                tonal = true,
                modifier = Modifier.weight(1f),
            )
            HrtActionButton(
                text = confirmLabel,
                onClick = onConfirm,
                isInProgress = isInProgress,
                destructive = isDestructive,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The frame [HrtConfirmSheet] is built on, for a sheet in its family that isn't a question
 * (a wait, a result): padding, a scrolling column with 16dp gaps, Esc as Back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtSheetFrame(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    HazeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars),
        properties = properties,
    ) {
        EscapeAsBackEffect(onDismiss)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = dimensionResource(R.dimen.padding_large),
                    end = dimensionResource(R.dimen.padding_large),
                    bottom = sheetBottomPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium)),
            content = content,
        )
    }
}

@Composable
internal fun HrtSheetHead(title: String, subtitle: String? = null) {
    // No icon: every sheet opens on its question, the same way.
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The one line on what happens. */
@Composable
internal fun HrtSheetLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun HrtSheetButtons(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = dimensionResource(R.dimen.padding_small)),
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
        content = content,
    )
}

/**
 * A page's or sheet's action button. While its own work runs ([isInProgress]) it looks
 * disabled and keeps its label, so a second tap can't start the work again: no spinner.
 */
@Composable
internal fun HrtActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isInProgress: Boolean = false,
    tonal: Boolean = false,
    // An action that deletes something: Material's error container, as iOS's destructive role.
    destructive: Boolean = false,
    // Another action is at work: the button keeps its look and its tap does nothing.
    blocked: Boolean = false,
) {
    // Its own work: the disabled look until it ends, held a moment so that quick work
    // doesn't make it flicker.
    val isWorking = rememberShownAtLeast(isInProgress)
    val guardedClick = { if (!isWorking && !blocked) onClick() }
    val label: @Composable RowScope.() -> Unit = { Text(text = text) }
    if (tonal) {
        FilledTonalButton(onClick = guardedClick, enabled = enabled && !isWorking, modifier = modifier, content = label)
    } else {
        Button(
            onClick = guardedClick,
            enabled = enabled && !isWorking,
            modifier = modifier,
            colors = if (destructive) {
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                ButtonDefaults.buttonColors()
            },
            content = label,
        )
    }
}

/**
 * A hardware Esc in this dialog window (a page's, or a sheet's over it) is
 * [onBack], as system Back is, whatever the window would do with it: taken at
 * the window, before any view, down and up, so nothing else acts on the key.
 */
@Composable
internal fun EscapeAsBackEffect(onBack: () -> Unit) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val latestOnBack by rememberUpdatedState(onBack)
    DisposableEffect(window) {
        val original = window.callback
        window.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_ESCAPE) return original.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) latestOnBack()
                return true
            }
        }
        onDispose { window.callback = original }
    }
}
