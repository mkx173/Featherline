@file:OptIn(ExperimentalMaterial3Api::class)

package com.mkx.hrttracker.ui.components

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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.unit.dp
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
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.TimePickerDialogDefaults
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.BasicAlertDialog as MaterialBasicAlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar as MaterialCenterAlignedTopAppBar
import androidx.compose.material3.DatePickerDialog as MaterialDatePickerDialog
import androidx.compose.material3.ModalBottomSheet as MaterialModalBottomSheet
import androidx.compose.material3.TimePickerDialog as MaterialTimePickerDialog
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
 * True while composing inside a [HazeBottomSheetSurface]. Components whose default
 * container color blends into the translucent sheet material (e.g. connected button
 * groups) use this to lift their container to a higher-contrast tone.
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
 * with it the transparent bar that makes the artifact visible — requires API 31+.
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

fun isHazeBlurSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
    return sdkInt >= Build.VERSION_CODES.S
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

// The top app bar's native progressive blur, with no scrim or tint, like iOS 26's scroll edge: full
// TopAppBarBlurRadius at the top of the bar, easing to none at its bottom edge, under a fade into
// the page background that keeps the title readable. Off while the page is at the top.
// An A/B switch, set in code only (no in-app switch). Off, the shipped bar: the single
// AppBlurRadius Haze blur under the thin material, as on API 31-32 even when on (Compose ignores a
// varying radius there).
private const val TopAppBarNativeProgressiveBlur = false
private const val TopAppBarFadeOpacity = 0.85f
// Stronger than AppBlurRadius: with no tint the blur alone has to separate the title from the content.
private val TopAppBarBlurRadius: Dp = 48.dp
// Halves every eighth of the bar after the top: 48, 32, 16, 8, 4, 2 and 1 at the band centres of the
// usual banded web recipe, then none, but per pixel rather than in bands. Blur reads roughly by its
// logarithm, so halving looks like an even falloff, where a linear or smoothstep ramp stays strong
// down most of the bar.
private val TopAppBarBlurSpec = BlurRadiusSpec.verticalGradient(
    listOf(
        0f to 1f, 0.0625f to 1f, 0.1875f to 2f / 3, 0.3125f to 1f / 3, 0.4375f to 1f / 6,
        0.5625f to 1f / 12, 0.6875f to 1f / 24, 0.8125f to 1f / 48, 1f to 0f,
    ).map { (fraction, share) -> BlurStop(fraction = fraction, radius = TopAppBarBlurRadius * share) },
)

@Composable
private fun topAppBarNativeBackdrop(): TopAppBarBackdrop? {
    val backdrop = LocalTopAppBarBackdrop.current
    val enabled = TopAppBarNativeProgressiveBlur &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        LocalHazeBlurEnabled.current &&
        // Beside side navigation the bar keeps its resting background (hazeTopAppBar).
        !LocalTopAppBarBesideSideNavigation.current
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
    modifier: Modifier,
) {
    if (!topAppBarHazeEnabled(scrollBehavior)) return
    val background = MaterialTheme.colorScheme.background
    val surface = MaterialTheme.colorScheme.surface
    var barInRoot by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onPlaced { barInRoot = it.positionInRoot() }
            // Read at draw time, so scrolling redraws without recomposition.
            .graphicsLayer { alpha = topAppBarOverlapAlpha(scrollBehavior.state.overlappedFraction) }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to surface.copy(alpha = TopAppBarFadeOpacity),
                        1f to surface.copy(alpha = 0f),
                    ),
                )
            }
            .blur(TopAppBarBlurSpec)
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

@Composable
fun Modifier.hazeBottomSheet(
    state: HazeState? = LocalChromeHazeState.current,
): Modifier {
    if (!LocalHazeBlurEnabled.current || state == null) return this

    val style = HazeMaterials.regular(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ).then(AppBlurRadius)
    return hazeBlur(HazeInput.Sources(state), style = style)
}

@Composable
fun Modifier.hazeDialog(
    state: HazeState? = LocalChromeHazeState.current,
    shape: Shape = AlertDialogDefaults.shape,
): Modifier {
    if (!LocalHazeBlurEnabled.current || state == null) return this

    val style = HazeMaterials.regular(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ).then(AppBlurRadius)
    return this.clip(shape)
        .hazeBlur(
            HazeInput.Sources(state),
            style = remember(style, shape) { style.then { blurredEdgeTreatment(BlurredEdgeTreatment(shape)) } },
        )
}

/**
 * Whether components inside a [HazeBottomSheetSurface] should swap their opaque
 * containers for a blur treatment: we're composing on a haze sheet and chrome
 * blur is actually active.
 */
@Composable
fun hazeSheetBlurActive(): Boolean {
    return LocalHazeBottomSheet.current &&
        LocalHazeBlurEnabled.current &&
        LocalChromeHazeState.current != null
}

/**
 * Thick blur for a surface sitting on a haze bottom sheet, tinted with the
 * surface's own [containerColor]. The caller draws its actual container
 * transparent so the blur shows through; gate both on [hazeSheetBlurActive].
 */
@Composable
fun Modifier.hazeSheetSurface(
    containerColor: Color,
    shape: Shape,
    // Defaults to the bottom-sheet gate; a haze dialog (which has no
    // LocalHazeBottomSheet) passes its own gate so its rows get the same blur.
    active: Boolean = hazeSheetBlurActive(),
    state: HazeState? = LocalChromeHazeState.current,
): Modifier {
    if (!active || state == null) return this

    val style = HazeMaterials.thick(containerColor = containerColor).then(AppBlurRadius)
    return this.clip(shape)
        .hazeBlur(
            HazeInput.Sources(state),
            style = remember(style, shape) { style.then { blurredEdgeTreatment(BlurredEdgeTreatment(shape)) } },
        )
}

@Composable
private fun hazeBottomSheetContainerColor(
    // Like the dialog gate below, require an actual haze state before going
    // transparent: hazeBottomSheet() no-ops on a null state, so a transparent
    // container without it renders the sheet invisible.
    enabled: Boolean = LocalHazeBlurEnabled.current && LocalChromeHazeState.current != null,
): Color {
    val defaultColor = BottomSheetDefaults.ContainerColor
    if (!enabled) return defaultColor

    return defaultColor.copy(alpha = 0f)
}

private fun hazeBottomSheetContentWindowInsets(): WindowInsets = WindowInsets(0, 0, 0, 0)

@Composable
fun hazeDialogContainerColor(
    enabled: Boolean = LocalHazeBlurEnabled.current && LocalChromeHazeState.current != null,
    containerColor: Color = AlertDialogDefaults.containerColor,
): Color {
    if (!enabled) return containerColor

    return containerColor.copy(alpha = 0.2f)
}

@Composable
fun hazeDatePickerDialogColors(
    colors: DatePickerColors = DatePickerDefaults.colors(),
): DatePickerColors {
    return colors.copy(
        containerColor = hazeDialogContainerColor(
            containerColor = colors.containerColor,
        ),
    )
}

@Composable
fun hazeDatePickerColors(
    enabled: Boolean = LocalHazeBlurEnabled.current && LocalChromeHazeState.current != null,
    colors: DatePickerColors = DatePickerDefaults.colors(),
) : DatePickerColors {
    if (!enabled) return colors

    return colors.copy(
        containerColor = Color.Transparent,
    )
}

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
 * Modal bottom sheet with the haze chrome wiring applied: the Material sheet's
 * own container is transparent and inset-free, and the [HazeBottomSheetSurface]
 * inside draws the blur (or the opaque fallback container), the modal content
 * insets, and an accessible drag handle. Screens must use this wrapper instead
 * of Material3's ModalBottomSheet; hand-assembling the pieces at every call
 * site is how transparent-sheet bugs slip in.
 */
@Composable
fun HazeModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    // Previews never resume, and a modal window wouldn't render in one anyway:
    // draw the sheet inline, fully expanded.
    if (LocalInspectionMode.current) {
        Surface(
            modifier = modifier,
            shape = BottomSheetDefaults.ExpandedShape,
            color = hazeBottomSheetContainerColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            HazeBottomSheetSurface(
                sheetState = sheetState,
                onDismissRequest = onDismissRequest,
                statusBarTop = 0,
                dragHandle = dragHandle,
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
    // longer) blocks chrome taps itself.
    NavigationLockEffect(active = true, busy = false)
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
            containerColor = hazeBottomSheetContainerColor(),
            // Explicit: contentColorFor(transparent haze container) falls back to
            // LocalContentColor, which is black where the sheet is composed outside
            // a Surface (onboarding).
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
            HazeBottomSheetSurface(
                sheetState = sheetState,
                onDismissRequest = onDismissRequest,
                statusBarTop = statusBarTop,
                dragHandle = dragHandle,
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

@Composable
private fun HazeBottomSheetSurface(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    statusBarTop: Int,
    modifier: Modifier = Modifier,
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(
        LocalHazeBottomSheet provides true,
        LocalContainerTone provides BottomSheetDefaults.ContainerColor,
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .hazeBottomSheet()
                .background(hazeBottomSheetContainerColor())
                .windowInsetsPadding(
                    contentWindowInsets().only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
                .stableStatusBarPadding(statusBarTop),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (dragHandle != null) {
                // The ModalBottomSheet dragHandle slot stays null (the handle must
                // render inside this surface, on top of the blur), but Material3 only
                // attaches tap-to-dismiss and the TalkBack dismiss action when that
                // slot is non-null — so re-add them here. All haze sheets skip the
                // partially-expanded state, so dismiss is the only M3 handle
                // affordance that applies.
                val scope = rememberCoroutineScope()
                val dismissLabel = stringResource(R.string.bottom_sheet_dismiss)
                Box(
                    modifier = Modifier
                        .clickable { hideBottomSheet(scope, sheetState, onDismissRequest) }
                        .semantics(mergeDescendants = true) {
                            dismiss(dismissLabel) {
                                hideBottomSheet(scope, sheetState, onDismissRequest)
                                true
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
    containerColor: Color = hazeDialogContainerColor(),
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
        modifier = modifier.hazeDialog(shape = shape).hiddenUnderAppLock(),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        // Opaque: the haze container is a translucent copy of the dialog's tone.
        text = text?.let { { CompositionLocalProvider(LocalContainerTone provides containerColor.copy(alpha = 1f)) { it() } } },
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
        modifier = modifier.hazeDialog(shape = shape).hiddenUnderAppLock(),
        properties = properties,
        content = content,
    )
}

@Composable
fun HazeDialogSurface(
    modifier: Modifier = Modifier,
    shape: Shape = AlertDialogDefaults.shape,
    color: Color = hazeDialogContainerColor(),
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
        CompositionLocalProvider(LocalContainerTone provides color.copy(alpha = 1f), content = content)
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
    val hazeColors = hazeDatePickerDialogColors(colors)

    if (!rememberModalWindowAllowed(onDismissRequest = onDismissRequest)) {
        return
    }
    NavigationLockEffect(active = true, busy = false)
    MaterialDatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.hazeDialog(shape = shape).hiddenUnderAppLock(),
        dismissButton = dismissButton,
        shape = shape,
        tonalElevation = tonalElevation,
        colors = hazeColors,
        properties = properties,
        content = content,
    )
}

@Composable
fun HazeTimePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    modeToggleButton: @Composable (() -> Unit)? = null,
    dismissButton: @Composable (() -> Unit)? = null,
    shape: Shape = TimePickerDialogDefaults.shape,
    containerColor: Color = TimePickerDialogDefaults.containerColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!rememberModalWindowAllowed(onDismissRequest = onDismissRequest)) {
        return
    }
    NavigationLockEffect(active = true, busy = false)
    MaterialTimePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        title = title,
        modifier = modifier.hazeDialog(shape = shape).hiddenUnderAppLock(),
        properties = properties,
        modeToggleButton = modeToggleButton,
        dismissButton = dismissButton,
        shape = shape,
        containerColor = hazeDialogContainerColor(containerColor = containerColor),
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
) {
    TopAppBarFrame(modifier, scrollBehavior) { barModifier ->
        MaterialTopAppBar(
            title = title,
            modifier = barModifier.appContentColumnPadding(windowInsets),
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = windowInsets.only(WindowInsetsSides.Top),
            colors = hazeTopAppBarColors(),
            scrollBehavior = scrollBehavior,
        )
    }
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
) {
    TopAppBarFrame(modifier, scrollBehavior) { barModifier ->
        MaterialCenterAlignedTopAppBar(
            title = title,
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
    bar: @Composable (Modifier) -> Unit,
) {
    val backdrop = topAppBarNativeBackdrop()
    if (backdrop == null) {
        bar(modifier.hazeTopAppBar(scrollBehavior))
        return
    }
    Box(modifier) {
        TopAppBarNativeBlur(backdrop, scrollBehavior, Modifier.matchParentSize())
        bar(Modifier)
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
