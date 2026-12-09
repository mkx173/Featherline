package com.mkx.hrttracker.ui.components

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.composed
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.mkx.hrttracker.R

/**
 * Non-text focus anchor for the current editor sheet, used to dismiss the IME.
 *
 * On API 26 `clearFocus()` inside the sheet window makes the platform re-grant
 * focus to the first focusable text field (jumping back to it instead of
 * dismissing). Field IME actions move focus to this anchor instead, which keeps
 * a focused target so no reassignment happens while still hiding the keyboard.
 * Null outside a sheet, where callers fall back to plain `clearFocus()`.
 */
internal val LocalSheetDismissFocusRequester = compositionLocalOf<FocusRequester?> { null }

/**
 * A sheet's bottom padding, by the navigation pill's rule: on a gesture handle or a 3-button
 * bar the content sits right on it, with the bar's inset alone; with no bar it keeps
 * padding_large off the edge. The keyboard is an edge too ([bottomEdgePadding]).
 */
@Composable
internal fun sheetBottomPadding(): Dp {
    val bar = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    return with(LocalDensity.current) { bar.toDp() } + bottomEdgePadding(bar)
}

/**
 * What goes above the navigation bar's inset at the bottom of a sheet or a full-screen page:
 * nothing on a bar, padding_large with no bar; and as the keyboard rises over the bar,
 * padding_large above it, growing with the keyboard (a sheet's or page's own keyboard
 * padding leaves out the bar's inset, so without this the content would touch it).
 * [bar]: the bar's inset, in px, that the caller pads below this.
 */
@Composable
internal fun bottomEdgePadding(bar: Int): Dp {
    val density = LocalDensity.current
    val edge = dimensionResource(R.dimen.padding_large)
    if (bar == 0) return edge
    val keyboardOverBar = (ownImeBottom() - bar).coerceIn(0, with(density) { edge.roundToPx() })
    return with(density) { keyboardOverBar.toDp() }
}

/**
 * The keyboard's inset, in px, as far as it is this window's own. Every window gets the inset of
 * the one keyboard on screen: one raised for a dialog above (typing a time) would push the sheet
 * or page behind it up. While the window is out of focus it holds the inset it had, lowered as its
 * own keyboard goes down but never raised, and once back it doesn't follow a keyboard still going
 * down until that is below what it held.
 */
@Composable
internal fun ownImeBottom(): Int {
    val live = WindowInsets.ime.getBottom(LocalDensity.current)
    val focused = LocalWindowInfo.current.isWindowFocused
    return remember { ImeHold() }.bottom(live, focused)
}

// Plain fields: worked out again each composition from the inset and focus it reads.
internal class ImeHold {
    private var held = 0
    private var following = true
    private var last = 0

    fun bottom(live: Int, focused: Boolean): Int {
        // Back in focus, a keyboard rising is this window's own: one of its fields was tapped
        // while the dialog's was still going down.
        val rising = live > last
        last = live
        if (!focused) following = false else if (!following && (live <= held || rising)) following = true
        // Out of focus, no keyboard rising is this window's: the hold only comes down.
        if (following) held = live else if (!focused) held = minOf(held, live)
        return if (following) live else minOf(live, held)
    }
}

/** [imePadding] by [ownImeBottom]: a page doesn't rise for a dialog's keyboard. */
internal fun Modifier.ownImePadding(): Modifier = composed {
    windowInsetsPadding(WindowInsets(bottom = ownImeBottom())).consumeWindowInsets(WindowInsets.ime)
}

/**
 * The app's sheet for editing or choosing something: a title with Cancel, the content, then
 * the confirm (with [destructiveButtonText] beside it). A sheet that asks one question is
 * [HrtConfirmSheet] instead. Without [confirmButtonText] there is no bottom button: a picker,
 * whose rows choose, or content that holds its own.
 *
 * While [isSaving] the sheet holds still, so a save's result always lands in the sheet that sent
 * it: no swipe, scrim tap, Back, drag-handle tap, Cancel, confirm or destructive action, and no
 * touch reaches the content; the keyboard goes down; a deep link waits for the save. Nothing
 * changes its look (blocked, not disabled). The caller still hides the sheet itself when the save
 * goes through, and clears [isSaving] when it does not. A sheet sliding away takes no Cancel,
 * confirm, destructive action or touch either, so no save starts in one that is closing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtSheetScaffold(
    modifier: Modifier = Modifier,
    // Null drops the header so the content can draw (and animate) its own title.
    title: String?,
    sheetState: SheetState,
    confirmButtonText: String?,
    onDismissRequest: () -> Unit,
    // Null hides the header Cancel button (read-only sheets have nothing to cancel).
    onCloseClick: (() -> Unit)?,
    fillAvailableHeight: Boolean,
    isSaving: Boolean,
    confirmEnabled: Boolean = true,
    destructiveButtonText: String? = null,
    onDestructiveAction: (() -> Unit)? = null,
    disclaimerKinds: List<MedicalDisclaimerKind> = emptyList(),
    onConfirm: () -> Unit = {},
    // The sheet's own bottom row, in place of the confirm and destructive buttons. [locked]: its
    // clicks do nothing, as theirs.
    bottomRow: (@Composable (locked: Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Latest values: Material3 keeps the first onDismissRequest its swipe-to-dismiss was given.
    val currentIsSaving by rememberUpdatedState(isSaving)
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    // Settled open, and on its way out: the whole of a hide (its target is Hidden throughout) and
    // a swipe from halfway down (where its target turns Hidden and it stops counting as visible).
    // ponytail: the first half of a fling looks like a sheet at rest; the replay below covers a
    // save started there.
    val closing by remember(sheetState) {
        derivedStateOf {
            sheetState.currentValue != SheetValue.Hidden &&
                (sheetState.targetValue == SheetValue.Hidden || !sheetState.isVisible)
        }
    }
    val locked = isSaving || closing
    // A dismissal that arrives while saving (a swipe that began before Save and ended after it,
    // a modal host going away) is held, then carried out once the save is over: dropped, it
    // would leave a sheet slid away but still open, an invisible window over the page.
    var dismissHeld by remember { mutableStateOf(false) }
    LaunchedEffect(isSaving, dismissHeld) {
        if (!isSaving && dismissHeld) {
            dismissHeld = false
            currentOnDismissRequest()
        }
    }
    HazeModalBottomSheet(
        // Also a deep link's request, which waits for a save first (dismissLocked holds the
        // navigation lock busy).
        onDismissRequest = {
            if (currentIsSaving) dismissHeld = true else currentOnDismissRequest()
        },
        modifier = modifier.consumeWindowInsets(WindowInsets.navigationBars),
        sheetState = sheetState,
        dismissLocked = isSaving,
    ) {
        // On API 26 the ModalBottomSheet window forces focus onto the first
        // focusable text field: it auto-opens the IME on entry, and when a
        // field's IME action clears focus the window re-grants focus to that
        // first field instead of dismissing. Parking focus on this non-text
        // anchor absorbs both — requesting it on entry stops the auto-open, and
        // field IME actions route here (via LocalSheetDismissFocusRequester) so
        // dismissing keeps a focused target and never jumps back. Newer API
        // levels don't reassign focus this way, so the anchor stays unfocused.
        val dismissFocusAnchor = remember { FocusRequester() }
        LaunchedEffect(Unit) { dismissFocusAnchor.requestFocus() }
        // A save puts the keyboard down: typing can't reach a field it is about to read.
        LaunchedEffect(isSaving) { if (isSaving) dismissFocusAnchor.requestFocus() }

        Box(
            modifier = Modifier
                .then(if (fillAvailableHeight) Modifier.fillMaxSize() else Modifier)
                .fillMaxWidth(),
        ) {
            Spacer(
                // Decorative dismiss anchor: focusable for the IME workaround
                // but kept out of the a11y/traversal tree so TalkBack and
                // keyboard navigation don't land on an empty stop. Outside the
                // scrolling column: a focusable brings itself into view when
                // focused, which would scroll the sheet to its top.
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .focusRequester(dismissFocusAnchor)
                    .focusable(),
            )
            val horizontalPadding = dimensionResource(R.dimen.padding_large)
            val bottomPadding = sheetBottomPadding()
            Column(
                modifier = Modifier
                    .then(if (fillAvailableHeight) Modifier.fillMaxSize() else Modifier)
                    .fillMaxWidth(),
            ) {
                // The content scrolls above the bottom row, which stays right on the bar: inside the
                // scroll, a sheet grown to full height (a large font) left it under the gesture handle.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = fillAvailableHeight)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            bottom = if (bottomRow != null) 0.dp else bottomPadding,
                        ),
                ) {
                    val columnScope = this
                    if (title != null || onCloseClick != null) {
                        // As tall as the Cancel button whether or not it is shown, so the
                        // title sits at the same height in every sheet (HrtSheetHead too).
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ButtonDefaults.MinHeight),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            title?.let { Text(text = it, style = MaterialTheme.typography.titleLarge) }
                            if (onCloseClick != null) {
                                HrtFilledTonalButton(
                                    text = stringResource(R.string.cancel),
                                    onClick = { if (!locked) onCloseClick() },
                                    compact = true
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(SheetTitleGap))
                    }

                    CompositionLocalProvider(LocalSheetDismissFocusRequester provides dismissFocusAnchor) {
                        with(columnScope) { content() }
                    }

                    if (disclaimerKinds.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                        MedicalDisclaimerText(kinds = disclaimerKinds)
                    }

                    if (bottomRow == null && confirmButtonText != null) {
                        Spacer(modifier = Modifier.height(SheetButtonsGap))

                        // Buttons stay visually enabled while a save is in flight; the
                        // click handlers no-op so a second tap can't fire a duplicate save
                        // / delete. The sheet dismissal lock keeps the buttons in view
                        // until ROOM finishes.
                        val hasDestructiveAction =
                            destructiveButtonText != null && onDestructiveAction != null
                        if (hasDestructiveAction) {
                            val destructiveAction = checkNotNull(onDestructiveAction)
                            HrtSheetButtons {
                                HrtFilledTonalButton(
                                    text = destructiveButtonText,
                                    onClick = { if (!locked) destructiveAction() },
                                    modifier = Modifier.weight(1f),
                                )
                                HrtButton(
                                    text = confirmButtonText,
                                    onClick = { if (!locked) onConfirm() },
                                    enabled = confirmEnabled,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            HrtButton(
                                text = confirmButtonText,
                                onClick = { if (!locked) onConfirm() },
                                enabled = confirmEnabled,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                if (bottomRow != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = horizontalPadding, end = horizontalPadding, bottom = bottomPadding),
                    ) {
                        Spacer(modifier = Modifier.height(SheetButtonsGap))
                        bottomRow(locked)
                    }
                }
            }
            if (locked) {
                // Over the content and its buttons, so no tap, drag or scroll reaches them.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        },
                )
            }
        }
    }
}
