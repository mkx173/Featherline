package com.mkx.hrttracker.ui.components

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.composed
import androidx.compose.ui.unit.Density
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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
 * A sheet's bottom padding: padding_large above the navigation bar's inset, a gesture handle and
 * a 3-button bar alike (only the navigation pill sits right on the bar). With the keyboard up the
 * sheet pads the keyboard above the bar, so the same padding_large stays above the keyboard.
 */
@Composable
internal fun sheetBottomPadding(): Dp =
    with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() } +
        dimensionResource(R.dimen.padding_large)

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

/**
 * [ownImeBottom] to read where something is placed. There it moves with the keyboard: the inset
 * changes after composition in a frame, so a read in composition is a frame behind.
 */
@Composable
internal fun rememberOwnImeBottom(): Density.() -> Int {
    val ime = WindowInsets.ime
    val windowInfo = LocalWindowInfo.current
    return remember(ime, windowInfo) {
        val hold = ImeHold();
        { hold.bottom(ime.getBottom(this), windowInfo.isWindowFocused) }
    }
}

// Plain fields: worked out again from the inset and focus each time either changes.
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

/**
 * Padding for the keyboard by [ownImeBottom]: a page doesn't rise for a dialog's keyboard. It is
 * the keyboard's whole height, whatever is consumed above: pages and sheets consume the navigation
 * bars without padding for them (their content does, inside its scroll), and a padding that took
 * those off would leave the last field that far under the keyboard (108 px on a Pixel). So it
 * goes before any padding for the bars, which then pads only for what the keyboard leaves.
 */
internal fun Modifier.ownImePadding(): Modifier = composed {
    val imeBottom = ownImeBottom()
    padding(bottom = with(LocalDensity.current) { imeBottom.toDp() })
        .consumeWindowInsets(WindowInsets(bottom = imeBottom))
}

/**
 * A write a sheet waits for: [isSaving], for [HrtSheetScaffold], from the tap until it is over, so
 * one made before the database is open holds the sheet still until it is. The sheet closes once the
 * write went through. One that failed leaves it as it was, and whoever wrote says so.
 */
@Stable
internal class SheetSave(private val scope: CoroutineScope, private val close: () -> Unit) {
    var isSaving by mutableStateOf(false)
        private set

    /** [write] returns whether it went through. Nothing while one is under way. */
    fun run(write: suspend () -> Boolean) {
        if (isSaving) return
        isSaving = true
        // Still saving as it closes, so nothing in the closing sheet can be tapped again.
        scope.launch { if (write()) close() else isSaving = false }
    }
}

@Composable
internal fun rememberSheetSave(close: () -> Unit): SheetSave {
    val scope = rememberCoroutineScope()
    val currentClose by rememberUpdatedState(close)
    return remember(scope) { SheetSave(scope) { currentClose() } }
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
                // The content scrolls above the bottom row, which stays above the bar: inside the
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
                        // title sits at the same height in every sheet.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ButtonDefaults.MinHeight),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // A long one wraps, and leaves Cancel its place.
                            title?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                )
                            }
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
                        Spacer(modifier = Modifier.height(SheetDisclaimerGap))
                        MedicalDisclaimerText(kinds = disclaimerKinds)
                    }

                    if (bottomRow == null && confirmButtonText != null) {
                        Spacer(modifier = Modifier.height(SheetButtonsGap))

                        // Buttons stay visually enabled while a save is in flight; the
                        // click handlers no-op so a second tap can't fire a duplicate save
                        // / delete. The sheet dismissal lock keeps the buttons in view
                        // until ROOM finishes.
                        // The confirm alone is a group of one, as wide as the row.
                        HrtSheetButtons(isSheetOpen = sheetState.currentValue == SheetValue.Expanded) {
                            // Keyed: the destructive one comes and goes before the confirm.
                            if (destructiveButtonText != null && onDestructiveAction != null) {
                                button(key = "destructive") { modifier ->
                                    HrtFilledTonalButton(
                                        text = destructiveButtonText,
                                        onClick = { if (!locked) onDestructiveAction() },
                                        modifier = modifier,
                                    )
                                }
                            }
                            button(key = "confirm") { modifier ->
                                HrtButton(
                                    text = confirmButtonText,
                                    onClick = { if (!locked) onConfirm() },
                                    enabled = confirmEnabled,
                                    modifier = modifier,
                                )
                            }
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
