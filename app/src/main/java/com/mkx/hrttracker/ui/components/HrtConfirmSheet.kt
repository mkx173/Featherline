package com.mkx.hrttracker.ui.components

import android.view.KeyEvent
import android.view.Window
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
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
    // False where the confirm can't be used yet: it looks disabled.
    confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val locked by rememberUpdatedState(isInProgress)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !locked },
    )
    val scope = rememberCoroutineScope()
    val dismiss = { if (!locked) onDismiss() }
    HrtSheetFrame(
        sheetState = sheetState,
        onDismiss = dismiss,
        title = title,
        subtitle = subtitle,
        buttons = {
            button { modifier, interactionSource ->
                HrtActionButton(
                    text = dismissLabel,
                    // Slides away as Back and a scrim tap do, then cancels.
                    onClick = { if (!isInProgress) hideBottomSheet(scope, sheetState, onDismiss) },
                    blocked = isInProgress,
                    tonal = true,
                    modifier = modifier,
                    interactionSource = interactionSource,
                )
            }
            button { modifier, interactionSource ->
                HrtActionButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    isInProgress = isInProgress,
                    destructive = isDestructive,
                    modifier = modifier,
                    interactionSource = interactionSource,
                )
            }
        },
        content = content,
    )
}

/**
 * The frame [HrtConfirmSheet] is built on, for a sheet in its family that isn't a question
 * (a wait, a result): padding, Esc as Back, and in a scrolling column the [title] (with
 * [subtitle]), the [content] with 16dp gaps, then the [buttons] side by side. The title and
 * the buttons keep HrtSheetScaffold's gaps: [SheetTitleGap] under the title, [SheetButtonsGap]
 * above the buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtSheetFrame(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    buttons: (HrtSheetButtonsScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    HazeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars),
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
        ) {
            if (title != null) {
                HrtSheetHead(title = title, subtitle = subtitle)
                Spacer(modifier = Modifier.height(SheetTitleGap))
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium)),
                content = content,
            )
            if (buttons != null) {
                Spacer(modifier = Modifier.height(SheetButtonsGap))
                HrtSheetButtons(content = buttons)
            }
        }
    }
}

/**
 * Under a sheet's title row, then above its buttons: HrtSheetScaffold's gaps, in every sheet. The
 * buttons sit in a 48dp touch box 4dp taller than them each side, so the gap reads 12dp, as the
 * sheets built on their own Column (WeightSheet's 8dp spacedBy) read too.
 */
internal val SheetTitleGap = 8.dp
internal val SheetButtonsGap = 8.dp

/** Above a sheet's medical disclaimer: 12dp, as the gap under it to the buttons reads. */
internal val SheetDisclaimerGap = 12.dp

@Composable
private fun HrtSheetHead(title: String, subtitle: String? = null) {
    // No icon: every sheet opens on its question, the same way. The title sits in a row as
    // tall as HrtSheetScaffold's Cancel, so it is at the same height in every sheet.
    Column {
        Box(
            modifier = Modifier.heightIn(min = ButtonDefaults.MinHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        }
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

/** The buttons of an [HrtSheetButtons] row, in order. */
internal class HrtSheetButtonsScope {
    internal val buttons = mutableListOf<@Composable (Modifier, MutableInteractionSource) -> Unit>()

    /**
     * One button, an equal share of the row. Give [content]'s modifier and interaction source both
     * to the button: the group follows its presses.
     */
    fun button(content: @Composable (modifier: Modifier, interactionSource: MutableInteractionSource) -> Unit) {
        buttons += content
    }
}

/**
 * A sheet's bottom buttons in an M3 standard (not connected) button group, as the patch sheet's:
 * equal shares of the row, and a pressed button widens as its neighbour gives way. One button
 * alone fills the row and doesn't widen.
 */
@Composable
internal fun HrtSheetButtons(content: HrtSheetButtonsScope.() -> Unit) {
    val buttons = HrtSheetButtonsScope().apply(content).buttons
    // ponytail: equal weights always fit the row, so nothing overflows into a menu.
    ButtonGroup(overflowIndicator = { }, modifier = Modifier.fillMaxWidth()) {
        buttons.forEach { button ->
            customItem(
                buttonGroupContent = {
                    val source = remember { MutableInteractionSource() }
                    button(Modifier.weight(1f).animateWidth(source), source)
                },
                menuContent = { },
            )
        }
    }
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
    // For a ButtonGroup's animateWidth, which follows the presses.
    interactionSource: MutableInteractionSource? = null,
) {
    // Its own work: the disabled look until it ends, held a moment so that quick work
    // doesn't make it flicker.
    val isWorking = rememberShownAtLeast(isInProgress)
    val guardedClick = { if (!isWorking && !blocked) onClick() }
    val label: @Composable RowScope.() -> Unit = { Text(text = text) }
    if (tonal) {
        FilledTonalButton(
            onClick = guardedClick,
            enabled = enabled && !isWorking,
            modifier = modifier,
            interactionSource = interactionSource,
            content = label,
        )
    } else {
        Button(
            onClick = guardedClick,
            enabled = enabled && !isWorking,
            modifier = modifier,
            interactionSource = interactionSource,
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
