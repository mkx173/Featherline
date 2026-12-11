package com.mkx.hrttracker.ui.components

import android.view.KeyEvent
import android.view.Window
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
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
 * The app's sheet that asks one question (DESIGN.md, "Confirmations are bottom sheets"): an
 * [HrtStateSheet] with [icon], [title] and [detail], [content], then the dismiss and confirm
 * buttons side by side. While [isInProgress] the circle waits, the confirm looks disabled and
 * neither the buttons, Back, a scrim tap nor a drag close it. An editor is [HrtSheetScaffold].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtConfirmSheet(
    icon: ImageVector,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    detail: String? = null,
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
    HrtStateSheet(
        sheetState = sheetState,
        onDismiss = dismiss,
        icon = icon,
        title = title,
        detail = detail,
        // Held as long as the confirm's disabled look, so the two change together.
        isWaiting = rememberShownAtLeast(isInProgress),
        buttons = {
            button { modifier ->
                HrtActionButton(
                    text = dismissLabel,
                    // Slides away as Back and a scrim tap do, then cancels.
                    onClick = { if (!isInProgress) hideBottomSheet(scope, sheetState, onDismiss) },
                    blocked = isInProgress,
                    tonal = true,
                    modifier = modifier,
                )
            }
            button { modifier ->
                HrtActionButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    isInProgress = isInProgress,
                    destructive = isDestructive,
                    modifier = modifier,
                )
            }
        },
        content = content,
    )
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

/** The one line on what happens, on a page. */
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
    internal val buttons = mutableListOf<@Composable (Modifier) -> Unit>()

    /** One button, an equal share of the row. Give [content]'s modifier to the button. */
    fun button(content: @Composable (modifier: Modifier) -> Unit) {
        buttons += content
    }
}

/**
 * A sheet's bottom buttons in an M3 standard (not connected) button group, as the patch sheet's:
 * equal shares of the row. One button alone fills the row. [stacked]: full width, one above the
 * other, for ways in of which none is the main one (Take photo, Choose images).
 */
@Composable
internal fun HrtSheetButtons(stacked: Boolean = false, content: HrtSheetButtonsScope.() -> Unit) {
    val buttons = HrtSheetButtonsScope().apply(content).buttons
    if (stacked) {
        // Each button's 48dp touch box is 4dp taller than it on each side, so 4dp between the
        // boxes reads 12dp, as the gap from the content above to the first button does.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            buttons.forEach { button -> button(Modifier.fillMaxWidth()) }
        }
        return
    }
    // ponytail: equal weights always fit the row, so nothing overflows into a menu.
    ButtonGroup(overflowIndicator = { }, modifier = Modifier.fillMaxWidth()) {
        buttons.forEach { button ->
            customItem(
                buttonGroupContent = { button(Modifier.weight(1f)) },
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
    // Before the label, at Material's button icon size.
    icon: ImageVector? = null,
) {
    // Its own work: the disabled look until it ends, held a moment so that quick work
    // doesn't make it flicker.
    val isWorking = rememberShownAtLeast(isInProgress)
    val guardedClick = { if (!isWorking && !blocked) onClick() }
    val label: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(text = text)
    }
    if (tonal) {
        FilledTonalButton(
            onClick = guardedClick,
            enabled = enabled && !isWorking,
            modifier = modifier,
            content = label,
        )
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
