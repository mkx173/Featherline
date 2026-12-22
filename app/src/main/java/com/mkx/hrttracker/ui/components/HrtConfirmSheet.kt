package com.mkx.hrttracker.ui.components

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.hideBottomSheet

// Set by [HrtSheetHost] while the sheet inside slides away: what to call once it has gone.
private val LocalSheetGone = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * [content] (an [HrtConfirmSheet]) while [value] is set, and with the last value while the sheet
 * slides away after it goes null, as BackupWindow does for a page: for a sheet that the end of its
 * own work closes. Only dropped, it would vanish in one frame, its spinner still turning.
 */
@Composable
internal fun <T : Any> HrtSheetHost(value: T?, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    val shown = last ?: return
    val isLeaving = value == null
    if (isLeaving) {
        // Messages wait while it slides away (NavigationLockState.awaitWindowsClosed).
        val lock = LocalNavigationLock.current
        DisposableEffect(lock) {
            lock.closingStarted()
            onDispose { lock.closingEnded() }
        }
    }
    val onGone = { last = null }
    CompositionLocalProvider(LocalSheetGone provides if (isLeaving) onGone else null) { content(shown) }
}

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
    // Quick work, with no progress of its own: the confirm slides the sheet away as Cancel
    // does, then confirms, so the sheet never vanishes under the caller dropping it.
    slidesAwayOnConfirm: Boolean = false,
    content: @Composable () -> Unit = {},
) {
    var isSlidingAway by remember { mutableStateOf(false) }
    val onGone = LocalSheetGone.current
    val isLocked = isInProgress || isSlidingAway || onGone != null
    val vetoesHide by rememberUpdatedState(isInProgress && onGone == null)
    val locked by rememberUpdatedState(isLocked)
    val latestOnConfirm by rememberUpdatedState(onConfirm)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Only work still running vetoes Hidden: [isSlidingAway] and [HrtSheetHost]'s leaving are
        // our own hides, while [dismissLocked] below already turns off swipe, scrim tap, Back and
        // the drag handle.
        confirmValueChange = { it != SheetValue.Hidden || !vetoesHide },
    )
    val scope = rememberCoroutineScope()
    if (onGone != null) {
        LaunchedEffect(Unit) { hideBottomSheet(scope, sheetState, onGone) }
    }
    val dismiss = { if (!locked) latestOnDismiss() }
    val slideAway = { onHidden: () -> Unit ->
        if (!locked) {
            isSlidingAway = true
            hideBottomSheet(scope, sheetState) {
                isSlidingAway = false
                onHidden()
            }
        }
    }
    HrtStateSheet(
        sheetState = sheetState,
        onDismiss = dismiss,
        icon = icon,
        title = title,
        detail = detail,
        // Held as long as the confirm's disabled look, so the two change together.
        isWaiting = rememberShownAtLeast(isInProgress),
        dismissLocked = isLocked,
        buttons = {
            button { modifier ->
                HrtActionButton(
                    text = dismissLabel,
                    // Slides away as Back and a scrim tap do, then cancels.
                    onClick = { slideAway { latestOnDismiss() } },
                    blocked = isLocked,
                    tonal = true,
                    modifier = modifier,
                )
            }
            button { modifier ->
                HrtActionButton(
                    text = confirmLabel,
                    onClick = { if (slidesAwayOnConfirm) slideAway { latestOnConfirm() } else latestOnConfirm() },
                    enabled = confirmEnabled,
                    isInProgress = isInProgress,
                    blocked = isSlidingAway,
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
    internal val buttons = mutableListOf<Pair<Any, @Composable (Modifier) -> Unit>>()

    /**
     * One button, an equal share of the row. Give [content]'s modifier to the button. [key]
     * tells a button from the one before it, by default its place: give one where a button
     * before it comes and goes.
     */
    fun button(key: Any? = null, content: @Composable (modifier: Modifier) -> Unit) {
        buttons += (key ?: buttons.size) to content
    }
}

/**
 * A sheet's bottom buttons in an M3 standard (not connected) button group, as the patch sheet's:
 * equal shares of the row. One button alone fills the row. A button that comes grows from
 * nothing and fades in, one that goes shrinks and fades out and takes no tap meanwhile, and
 * the others ease to their new widths, as WeightSheet's Clear does. The first buttons are just there.
 */
@Composable
internal fun HrtSheetButtons(content: HrtSheetButtonsScope.() -> Unit) {
    val current = HrtSheetButtonsScope().apply(content).buttons
    val currentKeys = current.map { it.first }
    // Not state: the weights' frames recompose this, and a gone button leaves once its own is 0.
    val shownKeys = remember { mutableListOf<Any>() }
    val contents = remember { mutableMapOf<Any, @Composable (Modifier) -> Unit>() }
    val weights = remember { mutableMapOf<Any, Animatable<Float, AnimationVector1D>>() }
    val isFirst = shownKeys.isEmpty() && weights.isEmpty()
    current.forEach { (key, button) -> contents[key] = button }
    // The buttons now, with each going one kept after the one it followed.
    val keys = currentKeys.toMutableList()
    shownKeys.forEachIndexed { index, key ->
        if (key !in currentKeys && weights[key]?.let { it.value > 0f || it.isRunning } == true) {
            val before = shownKeys.subList(0, index).lastOrNull { it in keys }
            keys.add(if (before == null) 0 else keys.indexOf(before) + 1, key)
        }
    }
    shownKeys.clear()
    shownKeys.addAll(keys)
    (weights.keys - keys.toSet()).forEach { weights.remove(it); contents.remove(it) }
    keys.forEach { key ->
        key(key) {
            val weight = weights.getOrPut(key) { Animatable(if (isFirst) 1f else 0f) }
            val target = if (key in currentKeys) 1f else 0f
            LaunchedEffect(target) { weight.animateTo(target, SheetButtonWeightSpec) }
        }
    }
    val values = keys.map { weights.getValue(it).value }
    // ponytail: equal weights always fit the row, so nothing overflows into a menu.
    ButtonGroup(
        overflowIndicator = { },
        modifier = Modifier.fillMaxWidth(),
        // The gaps are items of their own, so one goes with the button that goes.
        horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        keys.forEachIndexed { index, key ->
            val weight = values[index]
            if (weight <= 0f) return@forEachIndexed
            if (index > 0) {
                customItem(
                    buttonGroupContent = {
                        Spacer(Modifier.width(ButtonGroupDefaults.HorizontalArrangement.spacing * minOf(weight, values[index - 1])))
                    },
                    menuContent = { },
                )
            }
            val button = contents.getValue(key)
            val isGoing = key !in currentKeys
            customItem(
                buttonGroupContent = {
                    if (weight >= 1f && !isGoing) {
                        button(Modifier.weight(1f))
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .clipToBounds()
                                .graphicsLayer { alpha = weight }
                                .then(if (isGoing) Modifier.takesNoInput() else Modifier),
                        ) {
                            // At its own width at least, clipped: the label never wraps on the way.
                            button(Modifier.atLeastNaturalWidth())
                        }
                    }
                },
                menuContent = { },
            )
        }
    }
}

// As long as the sheet's height takes to ease (SheetHeightSpec); a tween, as a spring's
// overshoot would take a weight below 0.
private val SheetButtonWeightSpec = tween<Float>(durationMillis = 300, easing = FastOutSlowInEasing)

/** Fills the incoming width, but never measures narrower than its content wants. */
internal fun Modifier.atLeastNaturalWidth(): Modifier = layout { measurable, constraints ->
    val width = maxOf(constraints.maxWidth, measurable.maxIntrinsicWidth(constraints.maxHeight))
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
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
