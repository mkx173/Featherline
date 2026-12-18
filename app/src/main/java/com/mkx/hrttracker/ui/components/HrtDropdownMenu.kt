package com.mkx.hrttracker.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.runtime.IntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipScope
import androidx.compose.material3.TooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.PopupPositionProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

data class HrtDropdownMenuItem(
    val text: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val supportingText: String? = null,
    val trailingIcon: (@Composable () -> Unit)? = null,
    // The current choice: in tertiary with a check mark, and the menu opens with it over the middle
    // of its anchor.
    val selected: Boolean = false,
)

/**
 * Anchor position for [HrtDropdownMenu]. Wraps the experimental
 * [MenuAnchorPosition] so callers don't need to opt in.
 */
sealed class HrtDropdownAnchor {
    /** Menu's start edge aligns with the anchor's start edge (Material default). */
    object Below : HrtDropdownAnchor()

    /** Menu's end edge aligns with the anchor's end edge. */
    object EndAlignedBelow : HrtDropdownAnchor()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HrtDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<HrtDropdownMenuItem>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuGroupContentPadding,
    // Invoked once the popup has fully dismissed (after its exit animation), when the
    // menu content actually leaves the composition. Callers that must avoid disrupting
    // the UI while the menu is still animating out — e.g. a language switch that
    // re-localizes the whole screen — can defer that work until here.
    onExitFinished: () -> Unit = {},
) {
    if (items.isEmpty()) {
        return
    }
    val scrollState = rememberScrollState()
    // The choice it opened with, kept while it closes, so a pick moves neither the menu nor its
    // highlight on the way out. ponytail: a plain slot, written only while open.
    val openedSelection = remember { intArrayOf(-1) }
    if (expanded) openedSelection[0] = items.indexOfFirst { it.selected }
    val selectedIndex = openedSelection[0]
    // The selected item's middle, in px from the menu's top; -1 until it is laid out.
    val selectedCenter = remember { mutableIntStateOf(-1) }
    val group = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val verticalMargin = with(LocalDensity.current) { MenuWindowMargin.roundToPx() }
    val positionProvider = if (selectedIndex >= 0) {
        remember(verticalMargin) { SelectedOverAnchorPositionProvider(selectedCenter, verticalMargin) }
    } else {
        MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    }
    val measureSelected = Modifier.onPlaced { coordinates ->
        group[0]?.let { menu ->
            selectedCenter.intValue =
                (menu.localPositionOf(coordinates, Offset.Zero).y + coordinates.size.height / 2f).roundToInt()
        }
    }

    HrtDropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        positionProvider = positionProvider,
        onExitFinished = onExitFinished,
    ) {
        DropdownMenuGroup(
            // At the menu's top-left, inside its open and close scaling, so measuring from it
            // leaves the scale out.
            modifier = Modifier
                .onPlaced { group[0] = it }
                .verticalScroll(scrollState),
            shapes = MenuDefaults.groupShapes(),
            contentPadding = contentPadding,
        ) {
            items.forEachIndexed { index, item ->
                val onClick = {
                    onDismissRequest()
                    item.onClick()
                }
                val supportingText: (@Composable () -> Unit)? =
                    item.supportingText?.let { text -> { Text(text = text) } }
                if (selectedIndex >= 0) {
                    // As Home's unit menu: the current choice in tertiary, with a check mark.
                    SelectableDropdownMenuItem(
                        selected = index == selectedIndex,
                        onClick = onClick,
                        text = { Text(text = item.text) },
                        shapes = MenuDefaults.itemShape(index, items.size),
                        modifier = if (index == selectedIndex) measureSelected else Modifier,
                        trailingContent = if (index == selectedIndex) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.TrailingIconSize),
                                )
                            }
                        } else {
                            item.trailingIcon
                        },
                        supportingText = supportingText,
                        enabled = item.enabled,
                    )
                } else {
                    DropdownMenuItem(
                        onClick = onClick,
                        text = { Text(text = item.text) },
                        shape = expressiveMenuItemShape(index = index, count = items.size),
                        enabled = item.enabled,
                        supportingText = supportingText,
                        trailingContent = item.trailingIcon,
                    )
                }
            }
        }
    }
}

// Material's own distance from the window's top and bottom (MenuVerticalMargin).
private val MenuWindowMargin = 48.dp

/**
 * Opens a menu of choices with the selected one over the middle of its anchor, as a spinner does,
 * and the menu's end at the anchor's end; kept [margin] inside the window's top and bottom, where
 * it then leaves the middle. It grows out of the anchor's middle.
 */
private class SelectedOverAnchorPositionProvider(
    // In px from the menu's top; -1 until laid out. Read here, so a change moves the popup.
    private val selectedCenter: IntState,
    private val margin: Int,
) : DropdownMenuPopupPositionProvider {
    override var transformOrigin by mutableStateOf(TransformOrigin.Center)
        private set

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val anchorEnd = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right else anchorBounds.left
        val x = (if (layoutDirection == LayoutDirection.Ltr) anchorEnd - width else anchorEnd)
            .coerceIn(0, (windowSize.width - width).coerceAtLeast(0))
        val center = selectedCenter.intValue.takeIf { it >= 0 } ?: (height / 2)
        val y = (anchorBounds.center.y - center)
            .coerceIn(margin, (windowSize.height - margin - height).coerceAtLeast(margin))
        if (width > 0 && height > 0) {
            transformOrigin = TransformOrigin(
                pivotFractionX = ((anchorEnd - x).toFloat() / width).coerceIn(0f, 1f),
                pivotFractionY = ((anchorBounds.center.y - y).toFloat() / height).coerceIn(0f, 1f),
            )
        }
        return IntOffset(x, y)
    }
}

/**
 * [DropdownMenuPopup] for the app's menus: over the top-level pages, a swipe outside it turns
 * them as it closes (see [pagerMenuPopupProperties]), and it closes with a page sliding away. A
 * back swipe closes it with its Back, see [KeepOpenOnBackSwipes].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HrtDropdownMenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    positionProvider: DropdownMenuPopupPositionProvider =
        MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below),
    // Once the menu has gone, after its exit animation, or when it opens again before then: for
    // work held back so the menu doesn't jank on its way out, such as a pick that redraws the page.
    onExitFinished: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val exemption = LocalPagerSwipeExemption.current
    val shown = LocalModalHostShown.current
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnExitFinished by rememberUpdatedState(onExitFinished)
    if (expanded && !shown) LaunchedEffect(Unit) { currentOnDismissRequest() }
    // Above the app lock: gone at once, rather than animating out over it, and open again after.
    if (LocalAppLocked.current) return
    val screen = backSwipeScreen()
    DropdownMenuPopup(
        // Closed at once, even while the caller hasn't caught up.
        expanded = expanded && shown,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        popupPositionProvider = positionProvider,
        properties = pagerMenuPopupProperties(exemption),
    ) {
        DisposableEffect(Unit) { onDispose { currentOnExitFinished() } }
        // Opened again while it was still going, it never leaves: its exit ends here.
        var closed by remember { mutableStateOf(false) }
        LaunchedEffect(expanded && shown) {
            if (!(expanded && shown)) {
                closed = true
            } else if (closed) {
                closed = false
                currentOnExitFinished()
            }
        }
        CountOpenMenu(exemption)
        KeepOpenOnBackSwipes(screen, onTap = { currentOnDismissRequest() }, exemption = exemption)
        content()
    }
}

/**
 * [TooltipBox] for the app's tooltips. Its popup is a window of its own, which a persistent one
 * keeps up until dismissed, over the lock screen too: under the app lock, it's gone at once, as a
 * menu's is ([HrtDropdownMenuPopup]), so nothing in it, such as a colour picker, takes a tap there,
 * and it's open again after. A back swipe leaves it to the screen's Back, see [KeepOpenOnBackSwipes].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HrtTooltipBox(
    positionProvider: PopupPositionProvider,
    tooltip: @Composable TooltipScope.() -> Unit,
    state: TooltipState,
    // Whether a long press shows it.
    enableUserInput: Boolean = true,
    content: @Composable () -> Unit,
) {
    val locked by rememberUpdatedState(LocalAppLocked.current)
    // TooltipBox shows the popup while its state is visible.
    val shownState = remember(state) {
        object : TooltipState by state {
            override val isVisible: Boolean get() = state.isVisible && !locked
        }
    }
    val screen = backSwipeScreen()
    TooltipBox(
        positionProvider = positionProvider,
        tooltip = {
            KeepOpenOnBackSwipes(screen, onTap = state::dismiss)
            tooltip()
        },
        state = shownState,
        enableUserInput = enableUserInput,
        content = content,
    )
}

/**
 * Keeps the popup this is called in open on a touch outside it that starts where a back swipe
 * does: at a side of [screen], within its system gesture insets. Closed on that touch down, the
 * popup's window would go mid-swipe and take the swipe's Back astray: on Android 14 a menu's goes
 * on to the window beneath, which navigates, and a tooltip's is lost. The swipe's Back closes it
 * instead, as the Back key does. A tap there calls [onTap]: a back swipe the system takes ends
 * the touch with a cancel, a tap with an up within the touch slop. A touch modal popup sees that
 * end itself; a menu over the pages leaves it to the pages ([consumeTapsClosingMenus]).
 */
// ponytail: a popup that is told only of the touch down and has no pages beneath, such as a
// tooltip, can't see the end, so a tap there still leaves it open. (A menu in a dialog is touch
// modal and closes; checked on API 35.) Over the pages, a vertical drag starting there scrolls
// the page under the open menu.
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun KeepOpenOnBackSwipes(
    screen: View,
    onTap: () -> Unit,
    exemption: PagerSwipeExemption? = null,
) {
    val popup = LocalView.current.rootView
    val currentOnTap by rememberUpdatedState(onTap)
    DisposableEffect(popup, screen, exemption) {
        val touchSlop = ViewConfiguration.get(popup.context).scaledTouchSlop
        // A touch modal popup's edge touch, followed to its end; whether it's still a tap.
        var edgeDown: Offset? = null
        var tap = false
        // Ahead of the popup's own dismissal, on touch down outside it: taken, it never sees it.
        popup.setOnTouchListener { _, event ->
            // A new touch starts afresh, should the last one's end have gone astray.
            if (event.actionMasked == MotionEvent.ACTION_DOWN) edgeDown = null
            val start = edgeDown
            if (start != null) {
                val moved = (Offset(event.rawX, event.rawY) - start).getDistance() > touchSlop
                when (event.actionMasked) {
                    MotionEvent.ACTION_UP -> {
                        edgeDown = null
                        if (tap && !moved) currentOnTap()
                    }
                    MotionEvent.ACTION_CANCEL -> edgeDown = null
                    else -> if (moved || event.pointerCount > 1) tap = false
                }
                return@setOnTouchListener true
            }
            val outside = event.actionMasked == MotionEvent.ACTION_OUTSIDE ||
                event.actionMasked == MotionEvent.ACTION_DOWN &&
                (event.x < 0 || event.x >= popup.width || event.y < 0 || event.y >= popup.height)
            if (!outside || !screen.isOnBackSwipeEdge(event.rawX)) return@setOnTouchListener false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                edgeDown = Offset(event.rawX, event.rawY)
                tap = true
            } else {
                exemption?.closeKeptMenu = { currentOnTap() }
            }
            true
        }
        onDispose {
            popup.setOnTouchListener(null)
            exemption?.closeKeptMenu = null
        }
    }
}

/**
 * The root of the activity's full-screen window, whose sides are the screen's. A dialog's window
 * may not reach them, and its insets only cover where it does.
 */
@Composable
private fun backSwipeScreen(): View = LocalActivity.current?.window?.decorView ?: LocalView.current.rootView

/**
 * Whether a back swipe starts at [rawX] on the screen, at a side of this window root: within its
 * system gesture insets, as the window has them before any view takes them.
 */
private fun View.isOnBackSwipeEdge(rawX: Float): Boolean {
    // No back swipe before Android 10, where these insets fall back to the system bars'.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val edges = ViewCompat.getRootWindowInsets(this)?.getInsets(WindowInsetsCompat.Type.systemGestures())
        ?: return false
    val x = rawX - IntArray(2).also(this::getLocationOnScreen)[0]
    return x >= 0 && x < edges.left || x >= width - edges.right && x < width
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun expressiveMenuItemShape(
    index: Int,
    count: Int,
): Shape {
    return when {
        count <= 1 -> MaterialTheme.shapes.medium
        index == 0 -> MenuDefaults.leadingItemShape
        index == count - 1 -> MenuDefaults.trailingItemShape
        else -> MenuDefaults.middleItemShape
    }
}
