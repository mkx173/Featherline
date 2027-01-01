@file:OptIn(ExperimentalMaterial3Api::class)

package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.unit.dp
import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteColors
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.hideBottomSheet
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import com.mkx.hrttracker.ui.theme.isAppInDarkTheme
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.BasicAlertDialog as MaterialBasicAlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar as MaterialCenterAlignedTopAppBar
import androidx.compose.material3.DatePickerDialog as MaterialDatePickerDialog
import androidx.compose.material3.ModalBottomSheet as MaterialModalBottomSheet
import androidx.compose.material3.TopAppBar as MaterialTopAppBar

// The app-wide blur radius. Every haze blur (chrome, pill, sheets, dialogs, journal frosts) takes
// it through [AppBlurRadius]; change it here.
val AppBlurRadiusDp: Dp = 24.dp

// Applied after every preset or custom style. One shared instance, so the combined Style stays
// equal across recompositions.
val AppBlurRadius: HazeBlurStyle = HazeBlurStyle { blurRadius(AppBlurRadiusDp) }

val LocalHazeBlurEnabled = staticCompositionLocalOf { isHazeBlurSupported() }
val LocalChromeHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * True while composing inside a [HazeBottomSheetSurface]: a segmented row goes one
 * tone up from the sheet's surfaceContainerLow ([segmentedRowContainerColor]).
 */
val LocalHazeBottomSheet = staticCompositionLocalOf { false }

internal const val TopAppBarScrolledOverlapThreshold = 0.01f

/**
 * Maps the bar's content overlap to chrome opacity. The raw fraction is the
 * scrolled distance over the bar height; doubling it reaches full chrome once half
 * the bar is covered, so a slow scroll reads as a deliberate fade instead of a
 * barely-there ramp, while still tracking the content exactly (never lagging a
 * fast fling the way a time-based fade does).
 */
internal fun topAppBarOverlapAlpha(overlappedFraction: Float): Float {
    return (overlappedFraction * 2f).coerceIn(0f, 1f)
}

@Composable
// Chrome haze states are consumed by effects in different windows: the in-window
// top/bottom bars plus bottom sheets and dialogs, which live in their own windows and
// sample the app window's content. Haze 2.0 alphas stored the resolved position strategy
// on the shared state, so those effects fought in a snapshot loop and froze the UI (seen
// on the medication log entry sheet); that pinned Screen here. Haze 2.1 resolves it per
// effect node and no longer exposes the knob, so the default Auto strategy is used.
fun rememberChromeHazeState(): HazeState = rememberHazeState()

/**
 * Top app bar window insets with a synchronously measured status-bar fallback.
 *
 * Compose's first frame is laid out before the window-insets dispatch reaches the
 * composition: the initial composition runs pre-attach with all insets at zero, and
 * the corrected values only land on the next frame (a long-standing toolkit gap —
 * see https://github.com/google/accompanist/issues/155, which still applies to
 * foundation's WindowInsets on cold start). Frame #0 therefore lays the bar out a
 * status-bar-height too short. Pre-haze the opaque bar camouflaged that frame; with
 * content drawn behind a transparent bar it shows as content overlapping the bar,
 * then jumping down — and a fast cold start puts exactly that frame on screen.
 *
 * Unioning with the window-metrics height (API 30+; reports the bar's geometry
 * synchronously, even while it is hidden) makes frame #0 match the final layout with
 * no startup delay; once the live inset arrives the union resolves to the same
 * value, so nothing moves. Below API 30 this is a no-op, which is fine: blur — and
 * with it the transparent bar that makes the artifact visible — requires API 33+.
 *
 * This is the default insets for every [HazeTopAppBar]: cold start puts the home
 * screen on screen, but process-death restore recomposes whichever tab was active
 * with the same first-frame gap.
 */
@Composable
private fun topAppBarWindowInsetsWithStartupFallback(): WindowInsets {
    val context = LocalContext.current
    // remember(context) is invalidated on rotation despite android:configChanges:
    // MainActivity provides a configuration-keyed ContextWrapper as LocalContext,
    // so a stale pre-rotation status-bar height is never served from this cache.
    val fallbackStatusBarTop = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            statusBarHeightFromWindowMetrics(context)
        } else {
            0
        }
    }
    return TopAppBarDefaults.windowInsets.union(WindowInsets(top = fallbackStatusBarTop))
}

@RequiresApi(Build.VERSION_CODES.R)
private fun statusBarHeightFromWindowMetrics(context: Context): Int {
    val windowManager = context.getSystemService(WindowManager::class.java) ?: return 0
    return windowManager.currentWindowMetrics.windowInsets
        .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars())
        .top
}

// Android 13+: the top app bar's native progressive blur needs it, and 12 and 12L are left with the
// unblurred chrome of older versions rather than a third look (the Haze blur alone).
fun isHazeBlurSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
    return sdkInt >= Build.VERSION_CODES.TIRAMISU
}

fun effectiveHazeBlurEnabled(
    preferenceEnabled: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean {
    return preferenceEnabled && isHazeBlurSupported(sdkInt)
}

@Composable
fun Modifier.hazeSourceArea(state: HazeState?): Modifier {
    return if (!LocalHazeBlurEnabled.current || state == null) this else hazeSource(state)
}

/**
 * The floating chrome's glass (the pill bar, the top bar's buttons), after Kyant0/AndroidLiquidGlass's
 * bottom tabs: the theme background. In dark the background all but vanished into the page, and a
 * shadow can't show there, so it takes surfaceContainer instead.
 */
@Composable
fun chromeGlassColor(): Color =
    if (isAppInDarkTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background

@Composable
fun Modifier.hazeChrome(
    state: HazeState? = LocalChromeHazeState.current,
    enabled: Boolean = true,
    alpha: (() -> Float)? = null,
    // Defaults to the thin surfaceContainer material; pass a remembered Style to replace it.
    // AppBlurRadius is applied on top either way.
    style: HazeBlurStyle? = null,
): Modifier {
    if (!LocalHazeBlurEnabled.current || !enabled || state == null) return this

    val style = (style ?: HazeMaterials.thin(
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    )).then(AppBlurRadius)
    // The style block reads [alpha] at resolve time, and haze observes snapshot reads
    // there, so scroll-driven alpha redraws without recomposition. Remembered because
    // block styles compare by identity.
    val blurStyle = remember(style, alpha) {
        if (alpha == null) style else style.then { alpha(alpha().coerceIn(0f, 1f)) }
    }
    return hazeBlur(HazeInput.Sources(state), style = blurStyle)
}

/**
 * Top app bar chrome that tracks the content actually covering the bar.
 *
 * [TopAppBarState.overlappedFraction] is the scrolled distance over the bar height
 * — exactly the portion of the bar the content overlaps — so driving the chrome
 * from it (through [topAppBarOverlapAlpha]) fades it in lockstep with the content
 * sliding underneath: a slow scroll ramps it gradually, and a fast fling reaches
 * full chrome in the same frames the content arrives, with no unstyled flash (a
 * time-based fade lags the content there).
 *
 * With blur enabled this is the blur's opacity, read inside the effect block which
 * haze re-evaluates on snapshot changes; the effect node attaches only once the bar
 * is overlapped at all. With blur disabled the same overlap drives a draw-time lerp
 * between the vanilla container and scrolled-container colors, replacing M3's
 * threshold-triggered time-based crossfade (the Material containers stay
 * transparent via [hazeTopAppBarColors] in both modes). Either way, per-scroll-frame
 * updates skip recomposition.
 */
@Composable
private fun Modifier.hazeTopAppBar(
    scrollBehavior: TopAppBarScrollBehavior,
    state: HazeState? = LocalChromeHazeState.current,
): Modifier {
    val defaultColors = TopAppBarDefaults.topAppBarColors()
    // Beside side navigation, the bar keeps its resting background as the page scrolls: the
    // navigation never tints, so a tinted bar would read as cut off at it.
    if (LocalTopAppBarBesideSideNavigation.current) {
        val containerColor = defaultColors.containerColor
        return drawBehind { drawRect(containerColor) }
    }
    if (LocalHazeBlurEnabled.current && state != null) {
        return hazeChrome(
            state = state,
            enabled = topAppBarHazeEnabled(scrollBehavior),
            alpha = { topAppBarOverlapAlpha(scrollBehavior.state.overlappedFraction) },
        )
    }

    val containerColor = defaultColors.containerColor
    val scrolledContainerColor = defaultColors.scrolledContainerColor
    return drawBehind {
        drawRect(
            lerp(
                containerColor,
                scrolledContainerColor,
                topAppBarOverlapAlpha(scrollBehavior.state.overlappedFraction),
            )
        )
    }
}

/**
 * The page under a top app bar, which the bar redraws inside itself with Compose's native
 * progressive blur (API 33+). The page's [AppContentContainer] records its content into [layer]
 * ([topAppBarBackdropSource]). One per page, since the top-level pager composes several pages
 * under one route; without one, the bar keeps the Haze blur.
 */
class TopAppBarBackdrop {
    internal var layer: GraphicsLayer? by mutableStateOf(null)
    internal var sourceInRoot: Offset by mutableStateOf(Offset.Zero)
}

val LocalTopAppBarBackdrop = staticCompositionLocalOf<TopAppBarBackdrop?> { null }

// The top app bar's native progressive blur, after iOS 26's soft scroll edge effect: a blur and a
// wash of the surface, both full through the title and easing out across the bar's bottom edge and
// just past it, the blur a little higher, so a line at the edge is only softened along its top.
// Off while the page is at the top.
// An A/B switch, set in code only (no in-app switch); on is the shipped bar. Off: the single
// AppBlurRadius Haze blur under the thin material.
private const val TopAppBarNativeProgressiveBlur = true
private const val TopAppBarFadeOpacity = 0.6f
// At the top of the bar. Stronger than iOS's (σ ≈ 1.8pt, about 3dp here), which read too weak on the
// S26 Ultra.
private val TopAppBarBlurRadius: Dp = 10.dp
// The blur takes the wash's mask raised by this, as iOS's own navigation bar sets its edge 10pt
// above its bottom (106pt against 116pt): the first line under the bar's bottom edge at a page
// title's hand-over gets about a quarter of the blur along its top, as on iOS.
private val TopAppBarBlurRaise: Dp = 16.dp
// The mask, as on iOS: (dp from the bar's bottom edge, share of full strength), measured on the
// iOS 26.5 simulator under safeAreaBar, the same for any bar height. Full above the first stop.
private val TopAppBarEdgeMask = listOf(
    -40f to 1f, -30f to 0.94f, -24f to 0.9f, -12f to 0.73f, 0f to 0.48f,
    12f to 0.23f, 24f to 0.09f, 36f to 0.02f, 45f to 0f,
)
// How far the effect reaches below the bar. Shorter than the mask: it ends at none here.
private val TopAppBarEdgeExtent: Dp = 36.dp

/** [TopAppBarEdgeMask] as (fraction, share) stops over a box [height] tall, bar plus extent. */
private fun topAppBarEdgeStops(height: Dp, raise: Dp = 0.dp): List<Pair<Float, Float>> {
    val edge = height - TopAppBarEdgeExtent - raise
    return listOf(0f to 1f) + TopAppBarEdgeMask
        .map { (fromEdge, share) -> ((edge.value + fromEdge) / height.value) to share }
        .filter { (fraction, _) -> fraction > 0f && fraction < 1f } + (1f to 0f)
}

@Composable
private fun topAppBarNativeBackdrop(): TopAppBarBackdrop? {
    val backdrop = LocalTopAppBarBackdrop.current
    val enabled = TopAppBarNativeProgressiveBlur &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        // Beside side navigation too: the wash is the page's own surface, so the bar does not read
        // as cut off at the navigation, as the Haze blur's tint did (hazeTopAppBar).
        LocalHazeBlurEnabled.current
    return backdrop.takeIf { enabled }
}

/** Records the page into [LocalTopAppBarBackdrop] while the top app bar draws it blurred. */
@Composable
fun Modifier.topAppBarBackdropSource(): Modifier {
    val backdrop = topAppBarNativeBackdrop() ?: return this
    val layer = rememberGraphicsLayer()
    DisposableEffect(backdrop, layer) {
        backdrop.layer = layer
        onDispose { if (backdrop.layer === layer) backdrop.layer = null }
    }
    return onPlaced { backdrop.sourceInRoot = it.positionInRoot() }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/** Fills the bar: the page under it again, blurred progressively, under the fade. */
@Composable
private fun TopAppBarNativeBlur(
    backdrop: TopAppBarBackdrop,
    scrollBehavior: TopAppBarScrollBehavior,
    // With a page title, only the wash shows until its hand-over, so the title is washed but never
    // blurred, as SwiftUI's large title. The content below it is then at the bar's bottom edge,
    // softened only along its top (TopAppBarBlurRaise).
    handover: State<Float>?,
    modifier: Modifier,
) {
    if (!topAppBarHazeEnabled(scrollBehavior)) return
    val background = MaterialTheme.colorScheme.background
    val surface = MaterialTheme.colorScheme.surface
    var barInRoot by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    // The box's height shapes the blur and the wash, so it has to be right on the first frame, before
    // onPlaced measures it: saved, for a page coming back, and otherwise the bar's own height (its
    // inset and row) plus the extent. Measured as 0, a page coming back drew its bar almost unblurred
    // for a frame.
    val insetTop = topAppBarWindowInsetsWithStartupFallback().getTop(density)
    var heightPx by rememberSaveable {
        mutableIntStateOf(
            with(density) { insetTop + (TopAppBarDefaults.TopAppBarExpandedHeight + TopAppBarEdgeExtent).roundToPx() },
        )
    }
    val height = with(density) { heightPx.toDp() }.coerceAtLeast(TopAppBarEdgeExtent + 1.dp)
    val stops = remember(height) { topAppBarEdgeStops(height) }
    val wash = remember(stops, surface) {
        Brush.verticalGradient(
            *stops.map { (fraction, share) -> fraction to surface.copy(alpha = TopAppBarFadeOpacity * share) }
                .toTypedArray(),
        )
    }
    val blurScale = handover?.value ?: 1f
    val blurSpec = remember(height, blurScale) {
        BlurRadiusSpec.verticalGradient(
            topAppBarEdgeStops(height, raise = TopAppBarBlurRaise).map { (fraction, share) ->
                BlurStop(fraction = fraction, radius = TopAppBarBlurRadius * share * blurScale)
            },
        )
    }
    Box(
        modifier
            .onPlaced {
                barInRoot = it.positionInRoot()
                heightPx = it.size.height
            }
            // Read at draw time, so scrolling redraws without recomposition.
            .graphicsLayer {
                alpha = topAppBarOverlapAlpha(scrollBehavior.state.overlappedFraction)
            }
            .drawWithContent {
                drawContent()
                drawRect(wash)
            }
            .blur(blurSpec)
            .drawBehind {
                // Opaque under the copy, so the sharp page beneath the bar doesn't show through
                // where the page itself is transparent, like a section header on the background.
                drawRect(background)
                val layer = backdrop.layer ?: return@drawBehind
                val offset = backdrop.sourceInRoot - barInRoot
                translate(offset.x, offset.y) { drawLayer(layer) }
            },
    )
}

private fun hazeBottomSheetContentWindowInsets(): WindowInsets = WindowInsets(0, 0, 0, 0)

// Whether the route hosting a modal is still the current back-stack
// destination, provided per-route by the NavHost. Must be backed by a live
// navController.currentBackStackEntry read — currentBackStackEntryAsState()
// lags navigate()'s synchronous lifecycle drop by a frame. The custom local
// does propagate into nested dialog/popup windows, but the gate below never
// engages there in practice: those windows re-provide LocalLifecycleOwner as
// the Activity's, which sits at RESUMED whenever the app is foregrounded, so
// a nested modal (a picker opened from inside a sheet or dialog) composes
// with allowed = true and is neither held nor dropped. Only route-level
// modals get the gate; the nested gap is reachable only through the
// deep-link lock bypass and is accepted (see pr60-review.md, finding 9).
// Null outside the NavHost (previews, onboarding, NavHost-level hosts):
// treated as still-current.
internal val LocalModalHostIsCurrentDestination =
    staticCompositionLocalOf<(() -> Boolean)?> { null }

// Whether the page hosting a modal is on screen, false for a top-level pager page slid away
// by a deep link while the modal was open. A modal already shown is dismissed with it, as it
// was with a route left behind, and hidden until its page is back if it doesn't close.
internal val LocalModalHostShown = compositionLocalOf { true }

// Whether the app lock screen is up over the page hosting a modal or menu, which is hidden, not
// closed, until the unlock.
internal val LocalAppLocked = compositionLocalOf { false }

// Hides the modal window whose content it is applied to while the app lock is up, as Dialog.hide()
// does: still composed, the modal keeps what it holds, such as a half-typed draft, and shows again
// on unlock. Its own back does nothing meanwhile, would it get any. One first composed under the
// lock isn't shown at all until the unlock, see rememberModalWindowAllowed. Composed, to reach the
// window the content lands in rather than the caller's.
internal fun Modifier.hiddenUnderAppLock(): Modifier = composed {
    val locked = LocalAppLocked.current
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val lockHidden = remember(window) { window?.let(::LockHiddenWindow) }
    SideEffect {
        val decorView = window?.decorView ?: return@SideEffect
        decorView.visibility = if (locked) View.GONE else View.VISIBLE
        lockHidden?.update(locked)
        decorView.findViewTreeNavigationEventDispatcherOwner()?.navigationEventDispatcher?.isEnabled =
            !locked
    }
    InsetsDispatchedAgainWhenShown()
    Modifier
}

// The window itself is hidden too, not only its view: the window manager may keep a GONE window's
// surface and show it again, with its last frame and touch region, over the lock screen, as once
// a system panel over the locked app closes. Meanwhile it's transparent, takes no touch or focus
// and dims nothing; the unlock puts back its own alpha and those flags.
private class LockHiddenWindow(private val window: Window) {
    private var hidden = false
    private var shownAlpha = 1f
    private var shownFlags = 0

    fun update(locked: Boolean) {
        if (locked == hidden) return
        hidden = locked
        val attributes = window.attributes
        if (locked) {
            shownAlpha = attributes.alpha
            shownFlags = attributes.flags
        }
        attributes.alpha = if (locked) 0f else shownAlpha
        window.attributes = attributes
        val flags = if (locked) FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE else shownFlags
        window.setFlags(flags, LockHiddenFlags)
    }
}

// Dispatches the insets of the window it's composed in again whenever that window shows again, as
// when the app comes back or a modal comes back from under the app lock. Before API 30 the IME inset
// is worked out from the window's visible insets, which ViewRootImpl updates only after dispatching
// the insets of a window shown again: that dispatch still has the keyboard closed while the window
// was hidden, and the compat insets animation it starts outlasts the IME one of the next dispatch,
// so Compose keeps the keyboard in the layout until a dispatch after both. Once right away, and once
// that animation is over.
@Composable
internal fun InsetsDispatchedAgainWhenShown() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return
    val view = LocalView.current
    var shown by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        // Pre-draw comes on every traversal, the one showing the window included.
        var visible = view.windowVisibility == View.VISIBLE
        val listener = ViewTreeObserver.OnPreDrawListener {
            val nowVisible = view.windowVisibility == View.VISIBLE
            if (nowVisible && !visible) shown++
            visible = nowVisible
            true
        }
        // From the observer it was added to: a dismissed dialog's view is detached first, and its
        // viewTreeObserver is a fresh floating one by now.
        val observer = view.viewTreeObserver
        observer.addOnPreDrawListener(listener)
        onDispose { if (observer.isAlive) observer.removeOnPreDrawListener(listener) }
    }
    LaunchedEffect(shown) {
        if (shown == 0) return@LaunchedEffect
        view.requestApplyInsets()
        // ponytail: 250 ms is androidx.core's longest compat insets animation (Impl21); follow it
        // if that changes. In frame time, so a slow frame can't land the dispatch before it ends.
        val shownAt = withFrameMillis { it }
        while (withFrameMillis { it } < shownAt + 250) { }
        view.requestApplyInsets()
    }
}

private const val LockHiddenFlags = FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE or FLAG_DIM_BEHIND

/** Whether the page sits beside side navigation, the upright pill or the classic rail. */
val LocalTopAppBarBesideSideNavigation = compositionLocalOf { false }

// Route content stays composed and interactive while its exit transition
// runs, so a tap can open a dialog/sheet after navigation has already begun.
// The modal window renders above everything — it would blink over the
// destination page and vanish when the outgoing route is disposed. Hold a
// modal back when it is first composed while its host lifecycle is below
// RESUMED. Whether the host route is still the current back-stack destination
// then decides drop vs show:
//  - no longer current: the open raced a navigation the user already won —
//    clear the open state (onDismissRequest) so the modal doesn't re-present
//    "out of nowhere" on the next return to this page. Checked again when a
//    still-held gate is disposed, because a navigation that wins mid-hold
//    disposes the route at the end of its exit transition without any
//    lifecycle event the hold could observe.
//  - still current: settling in (tab return, config change, paused
//    activity) — show when the host resumes, as before.
// Held back too while first composed under the app lock: a window hides only
// once its content composes, after it has drawn a frame or more over the lock
// screen, so it isn't shown until the unlock. Rather than lose a draft, one
// shown before the lock hides under it (hiddenUnderAppLock).
// Once shown, a modal stays shown through later lifecycle dips (e.g. the
// activity pausing behind a system dialog).
@Composable
internal fun rememberModalWindowAllowed(onDismissRequest: () -> Unit): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isHostCurrentDestination = LocalModalHostIsCurrentDestination.current
    val locked = LocalAppLocked.current
    var allowed by remember {
        mutableStateOf(!locked && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val hostShown = LocalModalHostShown.current
    // Closed by a deep link taking the user elsewhere, one opened after it left alone.
    val navigationLock = LocalNavigationLock.current
    val dismissRequestAtOpen = remember { navigationLock.modalDismissRequest }
    val dismissRequest = navigationLock.modalDismissRequest
    // Apart, and keyed by each request: a modal ignoring one (saving) still closes with its page
    // or on the next request.
    if (allowed && !hostShown) {
        LaunchedEffect(Unit) { currentOnDismissRequest() }
    }
    if (dismissRequest != dismissRequestAtOpen) {
        LaunchedEffect(dismissRequest) { currentOnDismissRequest() }
    }
    if (!allowed) {
        // One drop per held window, whichever of the two checks fires first.
        val dropped = remember { mutableStateOf(false) }
        val leaving = isHostCurrentDestination?.invoke() == false
        // Shown by the first composition that sees the host resumed with the app unlocked, not by
        // the effect: back from a stop that relocked the app, ON_START and ON_RESUME come in one
        // turn, so the resume lands before any composition has seen the lock.
        var resumed by remember { mutableStateOf(false) }
        LaunchedEffect(leaving, locked) {
            resumed = false
            if (leaving) {
                if (!dropped.value) {
                    dropped.value = true
                    currentOnDismissRequest()
                }
            } else if (!locked) {
                lifecycle.withResumed { }
                resumed = true
            }
        }
        if (resumed && !locked && !leaving) {
            SideEffect { allowed = true }
        }
        DisposableEffect(Unit) {
            onDispose {
                if (!dropped.value && isHostCurrentDestination?.invoke() == false) {
                    dropped.value = true
                    currentOnDismissRequest()
                }
            }
        }
    }
    // Hidden too, for a modal that won't close yet, such as while it saves: it waits off screen,
    // without locking the chrome, and shows again over its page.
    return allowed && hostShown
}

/**
 * The app's modal bottom sheet: opaque, no blur behind it. The Material sheet is
 * inset-free, and the [HazeBottomSheetSurface] inside draws the modal content
 * insets, a status-bar pad that holds under a drag, and an accessible drag handle.
 * Screens must use this wrapper instead of Material3's ModalBottomSheet.
 */
@Composable
fun HazeModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    // While true the user cannot put the sheet away: no swipe, no scrim tap, no Back, no tap on
    // the drag handle. The caller can still hide it (hideBottomSheet), as a save that goes through
    // does. HrtSheetScaffold sets it while its sheet saves.
    dismissLocked: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Previews never resume, and a modal window wouldn't render in one anyway:
    // draw the sheet inline, fully expanded.
    if (LocalInspectionMode.current) {
        Surface(
            modifier = modifier,
            shape = BottomSheetDefaults.ExpandedShape,
            color = BottomSheetDefaults.ContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            HazeBottomSheetSurface(
                sheetState = sheetState,
                onDismissRequest = onDismissRequest,
                statusBarTop = 0,
                dragHandle = dragHandle,
                dismissLocked = dismissLocked,
                content = content,
            )
        }
        return
    }
    if (!rememberModalWindowAllowed(onDismissRequest = onDismissRequest)) {
        return
    }
    // Every modal window locks top-level navigation for its whole composition,
    // covering the appear/disappear frames where the window doesn't yet (or no
    // longer) blocks chrome taps itself. Busy while locked: a save counts as a
    // mutation, which a deep link waits for before it closes the modal windows.
    NavigationLockEffect(active = true, busy = dismissLocked)
    // Raw status-bar height from the host window, read before Material3's
    // per-offset inset consumption inside the sheet can shrink it.
    val hostView = LocalView.current
    val statusBarTop = remember(hostView) {
        ViewCompat.getRootWindowInsets(hostView)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
    }
    // The sheet's back handlers go on the dispatcher they inherit, by default their own window's.
    // A top-level page provides one of its own (TopLevelPager), on the activity's window, which
    // gets no Back while the sheet's window has focus: once that window is up, they get its own.
    var windowBackOwner by remember { mutableStateOf<NavigationEventDispatcherOwner?>(null) }
    CompositionLocalProvider(
        *listOfNotNull(windowBackOwner?.let { LocalNavigationEventDispatcherOwner provides it })
            .toTypedArray(),
    ) {
        MaterialModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier.hiddenUnderAppLock(),
            sheetState = sheetState,
            sheetGesturesEnabled = !dismissLocked,
            // Back off also turns off the predictive back that would shrink the sheet with the swipe.
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = !dismissLocked,
                shouldDismissOnClickOutside = !dismissLocked,
            ),
            containerColor = BottomSheetDefaults.ContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            dragHandle = null,
            contentWindowInsets = { hazeBottomSheetContentWindowInsets() },
        ) {
            val sheetWindowBackOwner = LocalView.current.findViewTreeNavigationEventDispatcherOwner()
            SideEffect { windowBackOwner = sheetWindowBackOwner }
            // Opened from inside a dialog window (a full-screen page), the sheet's window takes
            // that dialog's dim-behind from its theme, on top of the sheet's own scrim.
            val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
            DisposableEffect(sheetWindow) {
                sheetWindow?.clearFlags(FLAG_DIM_BEHIND)
                onDispose { }
            }
            // The sheet's window is built from Theme.DeviceDefault.Dialog by now, and a dialog opened
            // from the sheet would take that theme after it: One UI makes such a dialog as wide as
            // the screen where its content fills the width (the time picker). The page's theme again,
            // for a dialog as on the page.
            val sheetView = LocalView.current
            remember(sheetView, hostView) {
                sheetView.context.theme.also { it.setTo(hostView.context.theme) }
            }
            HazeBottomSheetSurface(
                sheetState = sheetState,
                onDismissRequest = onDismissRequest,
                statusBarTop = statusBarTop,
                dragHandle = dragHandle,
                dismissLocked = dismissLocked,
                content = content,
            )
        }
    }
}

/**
 * Status-bar padding that does not depend on the sheet's drag offset.
 *
 * Material3 consumes the top inset by the sheet's current offset, so a
 * content-sized sheet that reaches the top of the screen loses status-bar
 * padding as it is dragged, shrinks, and has its expanded anchor recomputed
 * under the finger (it snaps back up). Instead: content that would reach the
 * top makes the sheet exactly full height with a fixed status-bar pad; shorter
 * content is left content-sized with no top pad, which is what the consumed
 * inset would have produced anyway.
 */
private fun Modifier.stableStatusBarPadding(statusBarTop: Int): Modifier = layout { measurable, constraints ->
    val maxHeight = constraints.maxHeight
    val placeable = measurable.measure(
        constraints.copy(minHeight = 0, maxHeight = (maxHeight - statusBarTop).coerceAtLeast(0)),
    )
    val reachesTop = placeable.height + statusBarTop >= maxHeight
    layout(placeable.width, if (reachesTop) maxHeight else placeable.height) {
        placeable.place(0, if (reachesTop) statusBarTop else 0)
    }
}

/**
 * Works around Material3 1.5.0: when a row in a sheet ends a sideways fling, the sheet claims the
 * speed the row used up a second time, and the row's overscroll stretches wherever it stopped.
 * The sheet answers with the consumed speed plus what this claims before it, so minus a half
 * here brings the sum to zero. SheetSidewaysFlingTest fails once Material3 no longer does this.
 */
private val sidewaysFlingFix = object : NestedScrollConnection {
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(x = -consumed.x / 2, y = 0f)
}

@Composable
private fun HazeBottomSheetSurface(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    statusBarTop: Int,
    modifier: Modifier = Modifier,
    // BottomSheetDefaults.modalWindowInsets without the keyboard, which ownImePadding pads for.
    contentWindowInsets: @Composable () -> WindowInsets = {
        WindowInsets.systemBars.union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Top)
    },
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    dismissLocked: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(
        LocalHazeBottomSheet provides true,
        LocalContainerTone provides BottomSheetDefaults.ContainerColor,
    ) {
        Column(
            modifier = modifier
                // Locked, Material3 leaves out the connection this makes up for.
                .then(if (dismissLocked) Modifier else Modifier.nestedScroll(sidewaysFlingFix))
                .fillMaxWidth()
                .ownImePadding()
                .windowInsetsPadding(
                    contentWindowInsets().only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
                .stableStatusBarPadding(statusBarTop),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (dragHandle != null) {
                // The ModalBottomSheet dragHandle slot stays null (the handle must
                // render inside this surface), but Material3 only
                // attaches tap-to-dismiss and the TalkBack dismiss action when that
                // slot is non-null — so re-add them here. All haze sheets skip the
                // partially-expanded state, so dismiss is the only M3 handle
                // affordance that applies.
                val scope = rememberCoroutineScope()
                val dismissLabel = stringResource(R.string.bottom_sheet_dismiss)
                Box(
                    modifier = Modifier
                        // Blocked, not disabled, while locked: it keeps its look.
                        .clickable {
                            if (!dismissLocked) hideBottomSheet(scope, sheetState, onDismissRequest)
                        }
                        .semantics(mergeDescendants = true) {
                            if (!dismissLocked) {
                                dismiss(dismissLabel) {
                                    hideBottomSheet(scope, sheetState, onDismissRequest)
                                    true
                                }
                            }
                        },
                ) {
                    dragHandle()
                }
            }
            content()
        }
    }
}

@Composable
fun HazeAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    // Previews never resume, so the window gate below would hide the dialog:
    // draw it inline instead, as HazeModalBottomSheet does.
    // ponytail: approximates AlertDialog's layout (its content is internal to M3).
    if (LocalInspectionMode.current) {
        HazeDialogSurface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            tonalElevation = tonalElevation,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                icon?.let {
                    CompositionLocalProvider(LocalContentColor provides iconContentColor) {
                        Box(Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally)) { it() }
                    }
                }
                title?.let {
                    CompositionLocalProvider(LocalContentColor provides titleContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                            Box(Modifier.padding(bottom = 16.dp)) { it() }
                        }
                    }
                }
                text?.let {
                    CompositionLocalProvider(LocalContentColor provides textContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                            Box(Modifier.padding(bottom = 24.dp)) { it() }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
        return
    }
    if (!rememberModalWindowAllowed(onDismissRequest = onDismissRequest)) {
        return
    }
    NavigationLockEffect(active = true, busy = false)
    MaterialAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.hiddenUnderAppLock(),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text?.let { { CompositionLocalProvider(LocalContainerTone provides containerColor) { it() } } },
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}

@Composable
fun HazeBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AlertDialogDefaults.shape,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    // Previews: inline, as in HazeAlertDialog.
    if (LocalInspectionMode.current) {
        Box(modifier = modifier) { content() }
        return
    }
    if (!rememberModalWindowAllowed(onDismissRequest = onDismissRequest)) {
        return
    }
    NavigationLockEffect(active = true, busy = false)
    MaterialBasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.hiddenUnderAppLock(),
        properties = properties,
        content = content,
    )
}

@Composable
fun HazeDialogSurface(
    modifier: Modifier = Modifier,
    shape: Shape = AlertDialogDefaults.shape,
    color: Color = AlertDialogDefaults.containerColor,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = color,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
    ) {
        CompositionLocalProvider(LocalContainerTone provides color, content = content)
    }
}

@Composable
fun HazeDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    shape: Shape = DatePickerDefaults.shape,
    tonalElevation: Dp = DatePickerDefaults.TonalElevation,
    colors: DatePickerColors = DatePickerDefaults.colors(),
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!rememberModalWindowAllowed(onDismissRequest = onDismissRequest)) {
        return
    }
    NavigationLockEffect(active = true, busy = false)
    MaterialDatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.hiddenUnderAppLock(),
        dismissButton = dismissButton,
        shape = shape,
        tonalElevation = tonalElevation,
        colors = colors,
        properties = properties,
        content = content,
    )
}

@Composable
private fun topAppBarHazeEnabled(scrollBehavior: TopAppBarScrollBehavior): Boolean {
    return remember(scrollBehavior) {
        derivedStateOf {
            scrollBehavior.state.overlappedFraction > TopAppBarScrolledOverlapThreshold
        }
    }.value
}

/**
 * The app's top app bar: Material3's bar with the haze chrome wiring applied —
 * [hazeTopAppBarColors] keeps the Material containers transparent and
 * [hazeTopAppBar] draws the bar background (blur, or the overlap-tracking color
 * lerp) from the scroll overlap. Screens must use these wrappers instead of the
 * Material bars; hand-assembling the pieces at every call site is how
 * transparent-bar bugs slip in.
 */
@Composable
fun HazeTopAppBar(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = topAppBarWindowInsetsWithStartupFallback(),
    pageTitle: PageTitleState? = null,
    // With a page title: show the bar's title wherever the page is, as for a selection's count.
    barTitleShown: Boolean = false,
) {
    // A page title takes over from the bar's own, which then comes in at the centre.
    if (pageTitle != null) {
        HazeCenterAlignedTopAppBar(
            title, scrollBehavior, modifier, navigationIcon, actions, windowInsets, pageTitle, barTitleShown,
        )
        return
    }
    TopAppBarFrame(modifier, scrollBehavior, pageTitle = null, barTitleShown = false) { barModifier, _ ->
        MaterialTopAppBar(
            title = { SemiboldTitle(title) },
            modifier = barModifier.appContentColumnPadding(windowInsets),
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = windowInsets.only(WindowInsetsSides.Top),
            colors = hazeTopAppBarColors(),
            scrollBehavior = scrollBehavior,
        )
    }
}

/**
 * A page title that is part of the page, as SwiftUI's large navigation title (measured on iOS 26.5):
 * [PageTitle] heads the page's content and scrolls with it, under the bar's wash but not its blur,
 * so it greys rather than fades. Once its middle reaches the handover line (the middle of the bar's
 * row when translucent, or the bar's bottom edge when opaque so the title never vanishes behind a
 * solid bar), the bar takes over: the page title goes, and the bar's centred title and its blur
 * come in. Pass the same one to the bar (`pageTitle`) and to [PageTitle].
 */
@Stable
class PageTitleState internal constructor(
    // The hand-over when the page was last shown (rememberPageTitleState saves it), until the title
    // is laid out again: a page coming back scrolled down would otherwise read as not handed over
    // and play the bar title in again, or, with a lazy list that has not composed the title, never.
    private val restoredHandedOver: Boolean = false,
    internal val listState: LazyListState? = null,
) {
    // The bar's bottom edge in root pixels, half the bar row height, and whether the bar paints
    // an opaque background (blur off or below API 33).
    internal var barBottom by mutableFloatStateOf(Float.NaN)
    internal var barRowHalfPx by mutableFloatStateOf(0f)
    internal var barOpaque by mutableStateOf(false)
    // The page title's middle, in root pixels; NEGATIVE_INFINITY once a lazy list without
    // [listState] has dropped it, which it does only past the top.
    internal var titleCenter by mutableFloatStateOf(Float.NaN)

    // How far the title's middle has passed the hand-over line, in px: from 0 there, infinite once
    // it is gone, NaN while unknown.
    private val pastHandoverPx: Float
        get() {
            // A large single-frame scroll in a LazyColumn can measure item 0 only to advance
            // past it, skipping placement without disposing it until a subsequent scroll
            // (`remeasureNeeded`). Checking the list's visible layout catches that immediately.
            val visibleItems = listState?.layoutInfo?.visibleItemsInfo
            if (!visibleItems.isNullOrEmpty() && visibleItems.first().index > 0) {
                return Float.POSITIVE_INFINITY
            }
            val handoverY = if (barOpaque) barBottom else barBottom - barRowHalfPx
            return when {
                titleCenter == Float.NEGATIVE_INFINITY -> Float.POSITIVE_INFINITY
                titleCenter.isNaN() || handoverY.isNaN() -> Float.NaN
                else -> handoverY - titleCenter
            }
        }

    /** Whether the bar has taken over from the page title. */
    internal val handedOver: Boolean
        get() = pastHandoverPx.let { if (it.isNaN()) restoredHandedOver else it >= 0f }

    /**
     * How far the page has scrolled on since the hand-over, 0 to 1 over half the bar's row: the
     * distance the bar's background takes to come in ([topAppBarOverlapAlpha]).
     */
    internal val scrolledPastHandover: Float
        get() = pastHandoverPx.let {
            if (it.isNaN()) {
                if (restoredHandedOver) 1f else 0f
            } else {
                (it / barRowHalfPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
        }
}

private val PageTitleBottomPadding: Dp = 12.dp

@Composable
fun rememberPageTitleState(listState: LazyListState? = null): PageTitleState = rememberSaveable(
    listState,
    saver = Saver(
        save = { it.handedOver },
        restore = { PageTitleState(restoredHandedOver = it, listState = listState) },
    ),
) { PageTitleState(listState = listState) }

/** The page's title, at the top of its scrolling content: large, as the redesign's page title (36sp, bold). */
@Composable
fun PageTitle(
    text: String,
    state: PageTitleState,
    modifier: Modifier = Modifier,
    // 0 in a list that spaces its items itself.
    bottomPadding: Dp = PageTitleBottomPadding,
) {
    DisposableEffect(state) {
        onDispose {
            state.titleCenter = if (state.listState == null) Float.NEGATIVE_INFINITY else Float.NaN
        }
    }
    val handover = pageTitleHandover(state)!!
    val hidden by remember(handover) { derivedStateOf { handover.value >= 0.5f } }
    val bottomPaddingPx = with(LocalDensity.current) { bottomPadding.toPx() }
    Text(
        text = text,
        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .onGloballyPositioned {
                state.titleCenter = it.positionInRoot().y + (it.size.height - bottomPaddingPx) / 2f
            }
            // In line with the section headers (HrtSectionHeader).
            .padding(start = 4.dp, bottom = bottomPadding)
            // Read at draw time, so scrolling redraws without recomposition.
            .graphicsLayer { alpha = 1f - handover.value }
            .then(
                if (hidden) Modifier.clearAndSetSemantics {}
                else Modifier.semantics { heading() },
            ),
    )
}

// SwiftUI's centred title comes in rising 15pt and sharpening from a 4pt blur.
private val PageTitleInBarRise: Dp = 15.dp
private val PageTitleInBarBlur: Dp = 4.dp

/**
 * The bar's title on a page with a [PageTitle]: smaller than the bar's usual title, as SwiftUI's
 * inline title (17pt semibold), in at [handover], rising into place.
 */
@Composable
private fun PageTitleInBar(handover: State<Float>, title: @Composable () -> Unit) {
    val visible by remember(handover) { derivedStateOf { handover.value > 0f } }
    if (!visible) return
    val hidden by remember(handover) { derivedStateOf { handover.value < 0.5f } }
    val rise = with(LocalDensity.current) { PageTitleInBarRise.toPx() }
    val blur = with(LocalDensity.current) { PageTitleInBarBlur.toPx() }
    val blurEnabled = LocalHazeBlurEnabled.current
    Box(
        Modifier
            .graphicsLayer {
                alpha = handover.value
                translationY = (1f - handover.value) * rise
                val radius = if (blurEnabled) (1f - handover.value) * blur else 0f
                renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
            }
            // Read once: the page title is the heading while this one is hidden.
            .then(
                if (hidden) Modifier.clearAndSetSemantics {}
                else Modifier.semantics(mergeDescendants = true) { heading() },
            ),
    ) {
        ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.sp), title)
    }
}

/**
 * The bar's hand-over from a [PageTitle], 0 to 1, eased; null without one. [shown] holds it at 1,
 * for a bar title that has to show wherever the page is, such as a selection's count.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun pageTitleHandover(pageTitle: PageTitleState?, shown: Boolean = false): State<Float>? {
    if (pageTitle == null) return null
    val handedOver by remember(pageTitle) { derivedStateOf { pageTitle.handedOver } }
    return animateFloatAsState(
        targetValue = if (handedOver || shown) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "pageTitleHandover",
    )
}

/** The bar's own title style, in semibold, like iOS's inline title. */
@Composable
private fun SemiboldTitle(title: @Composable () -> Unit) {
    ProvideTextStyle(LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold), title)
}

/** [HazeTopAppBar] variant of Material3's CenterAlignedTopAppBar. */
@Composable
fun HazeCenterAlignedTopAppBar(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = topAppBarWindowInsetsWithStartupFallback(),
    pageTitle: PageTitleState? = null,
    barTitleShown: Boolean = false,
) {
    TopAppBarFrame(modifier, scrollBehavior, pageTitle, barTitleShown) { barModifier, handover ->
        MaterialCenterAlignedTopAppBar(
            title = {
                if (handover == null) SemiboldTitle(title) else PageTitleInBar(handover, title)
            },
            modifier = barModifier.appContentColumnPadding(windowInsets),
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = windowInsets.only(WindowInsetsSides.Top),
            colors = hazeTopAppBarColors(),
            scrollBehavior = scrollBehavior,
        )
    }
}

/**
 * The bar's background, spanning the page: the native progressive blur where it runs
 * ([topAppBarNativeBackdrop]), otherwise [hazeTopAppBar] on the bar itself, as shipped.
 */
@Composable
private fun TopAppBarFrame(
    modifier: Modifier,
    scrollBehavior: TopAppBarScrollBehavior,
    pageTitle: PageTitleState?,
    barTitleShown: Boolean,
    bar: @Composable (Modifier, handover: State<Float>?) -> Unit,
) {
    val backdrop = topAppBarNativeBackdrop()
    val opaqueBar = backdrop == null && (
        LocalTopAppBarBesideSideNavigation.current ||
            !LocalHazeBlurEnabled.current ||
            LocalChromeHazeState.current == null
        )
    val barRowHalf = with(LocalDensity.current) { TopAppBarDefaults.TopAppBarExpandedHeight.toPx() / 2f }
    if (pageTitle != null) {
        SideEffect {
            pageTitle.barRowHalfPx = barRowHalf
            pageTitle.barOpaque = opaqueBar
        }
    }
    @Suppress("NAME_SHADOWING")
    val modifier = if (pageTitle == null) modifier else modifier.onGloballyPositioned {
        pageTitle.barBottom = it.positionInRoot().y + it.size.height
    }
    val handover = pageTitleHandover(pageTitle, shown = barTitleShown)
    // The buttons' shadows, drawn here, over the bar's background: Material clips its row. They
    // strengthen with the page's scroll, as the bar's own background does; on a page with a title,
    // only once the title has handed over.
    val buttonShadows = remember(scrollBehavior, pageTitle, barTitleShown) {
        TopAppBarButtonShadows {
            if (pageTitle == null || barTitleShown) {
                topAppBarOverlapAlpha(scrollBehavior.state.overlappedFraction)
            } else {
                pageTitle.scrolledPastHandover
            }
        }
    }
    CompositionLocalProvider(LocalTopAppBarButtonShadows provides buttonShadows) {
        if (backdrop == null) {
            // ponytail: the Haze blur (with TopAppBarNativeProgressiveBlur off) is not held back for a
            // page title; hold it like the native one if the title's blur shows there.
            bar(modifier.hazeTopAppBar(scrollBehavior).topAppBarButtonShadows(buttonShadows), handover)
        } else {
            Box(modifier) {
                TopAppBarNativeBlur(
                    backdrop,
                    scrollBehavior,
                    handover,
                    // The bar's size plus TopAppBarEdgeExtent below it, where the effect eases out over the page.
                    Modifier.matchParentSize().layout { measurable, constraints ->
                        val extent = TopAppBarEdgeExtent.roundToPx()
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = constraints.minHeight + extent, maxHeight = constraints.maxHeight + extent),
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                    },
                )
                bar(Modifier.topAppBarButtonShadows(buttonShadows), handover)
            }
        }
    }
}

/**
 * Pads the bar in to the body's column ([appContentColumn]), so its title and actions line up
 * with the body. Goes after [hazeTopAppBar], so the bar's background still spans the page. The
 * horizontal [windowInsets] come off here, less any a parent consumed, as they do off the body's
 * Scaffold padding; the bar keeps only the top.
 */
@Composable
private fun Modifier.appContentColumnPadding(windowInsets: WindowInsets): Modifier =
    windowInsetsPadding(windowInsets.only(WindowInsetsSides.Horizontal)).appContentColumn()

@Composable
private fun hazeTopAppBarColors(): TopAppBarColors {
    // The Material containers stay transparent in both blur modes: hazeTopAppBar
    // draws the bar background itself (blur, or the overlap-tracking color lerp),
    // so M3's internal threshold-triggered crossfade must never paint over it.
    val defaultColors = TopAppBarDefaults.topAppBarColors()
    return defaultColors.copy(
        containerColor = defaultColors.containerColor.copy(alpha = 0f),
        scrolledContainerColor = defaultColors.scrolledContainerColor.copy(alpha = 0f),
    )
}

@Composable
fun hazeNavigationSuiteColors(
    // Gated on the state like the sheet/dialog containers: hazeChrome(null)
    // no-ops, and a transparent bar without chrome behind it is invisible.
    state: HazeState?,
    enabled: Boolean = LocalHazeBlurEnabled.current && state != null,
): NavigationSuiteColors {
    if (!enabled) return NavigationSuiteDefaults.colors()

    return NavigationSuiteDefaults.colors(
        shortNavigationBarContainerColor = Color.Transparent,
        navigationBarContainerColor = Color.Transparent,
    )
}
