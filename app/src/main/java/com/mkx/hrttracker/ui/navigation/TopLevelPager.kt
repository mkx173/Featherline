package com.mkx.hrttracker.ui.navigation

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import com.mkx.hrttracker.ui.components.LocalChromeHazeState
import com.mkx.hrttracker.ui.components.LocalModalHostShown
import com.mkx.hrttracker.ui.components.LocalPagerSwipeExemption
import com.mkx.hrttracker.ui.components.LocalTopAppBarBackdrop
import com.mkx.hrttracker.ui.components.PagerSwipeExemption
import com.mkx.hrttracker.ui.components.PagerSwipeNestedScrollConnection
import com.mkx.hrttracker.ui.components.TopAppBarBackdrop
import com.mkx.hrttracker.ui.components.hazeSourceArea
import com.mkx.hrttracker.ui.components.pagerSwipe
import com.mkx.hrttracker.ui.components.rememberChromeHazeState
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * The four top-level pages side by side, swiped between or scrolled by the navigation bar.
 *
 * Every page stays composed once it has been shown, so a switch only moves pages instead of
 * composing one from scratch in a single frame. The pages not shown yet are composed one per
 * frame shortly after launch, so the first visit to each is cheap too. Covered by a sub page,
 * the pages leave the composition with their destination, and on the way back they are composed
 * again the same way once it has settled, without the wait.
 *
 * Pages swipe sideways even while a page's list is still scrolling, see [pagerSwipe].
 *
 * The route's `LocalChromeHazeState` source attaches to this container so the bottom navigation
 * bar blurs whichever page is currently shown and updates in lockstep on page switches, while each
 * [TopLevelPageSlot] provides its own isolated `LocalChromeHazeState` for its own top app bar and
 * in-page modals.
 *
 * A page off screen is held at [Lifecycle.State.STARTED]: its flows keep it current, so it never
 * slides into view stale or stuck loading, but only the pages on screen are resumed. A dialog or
 * sheet left open on a page sliding off screen is dismissed.
 */
@Composable
internal fun TopLevelPager(
    state: PagerState,
    dragInteractions: MutableInteractionSource,
    swipeExemption: PagerSwipeExemption,
    swipeEnabled: Boolean,
    pagerMode: Boolean = true,
    activePage: Int = state.currentPage,
    pageContent: @Composable (Screen) -> Unit,
) {
    val routeHazeState = LocalChromeHazeState.current
    var prewarmedPages by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state) {
        if (!prewarmedInProcess) delay(PrewarmDelayMillis)
        // Not while the destination still slides in, or comes back under a back gesture that
        // may yet be called off.
        lifecycle.withResumed { }
        // Nearest pages first, each in a frame of its own with an idle one after it.
        while (prewarmedPages < topLevelNavigationItems.size) {
            prewarmedPages++
            withFrameNanos { }
            withFrameNanos { }
        }
        prewarmedInProcess = true
    }

    if (pagerMode) {
        // Only while the pages swipe: menus let touch outside them through to the pages for a swipe,
        // and there's none to take beside side navigation, or under a sheet or dialog locking the chrome.
        CompositionLocalProvider(LocalPagerSwipeExemption provides swipeExemption.takeIf { swipeEnabled }) {
            HorizontalPager(
                state = state,
                modifier = Modifier
                    .hazeSourceArea(routeHazeState)
                    .pagerSwipe(state, dragInteractions, swipeExemption, enabled = swipeEnabled),
                // Keeps every page's slot composed whichever page is shown.
                beyondViewportPageCount = topLevelNavigationItems.lastIndex,
                // pagerSwipe swipes the pages instead.
                userScrollEnabled = false,
                pageNestedScrollConnection = PagerSwipeNestedScrollConnection,
                overscrollEffect = null,
                key = { page -> topLevelNavigationItems[page].screen.route },
            ) { page ->
                val visible by remember(state, page) {
                    derivedStateOf {
                        page == state.currentPage ||
                                state.layoutInfo.visiblePagesInfo.any { info -> info.index == page }
                    }
                }
                val prewarmed by remember(state, page) {
                    derivedStateOf { abs(page - state.currentPage) < prewarmedPages }
                }
                TopLevelPageSlot(
                    screen = topLevelNavigationItems[page].screen,
                    visible = visible,
                    prewarmed = prewarmed,
                    pageContent = pageContent,
                )
            }
        }
    } else {
        CompositionLocalProvider(LocalPagerSwipeExemption provides null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSourceArea(routeHazeState)
                    // Ensure the HazeSource layer re-records on the exact frame activePage cuts.
                    .drawBehind { activePage },
            ) {
                topLevelNavigationItems.forEachIndexed { page, navItem ->
                    key(navItem.screen.route) {
                        val isActive = page == activePage
                        val prewarmed by remember(activePage, page) {
                            derivedStateOf { abs(page - activePage) < prewarmedPages }
                        }
                        TopLevelPageSlot(
                            screen = navItem.screen,
                            visible = isActive,
                            prewarmed = prewarmed,
                            modifier = Modifier.layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    if (isActive) placeable.place(0, 0)
                                }
                            },
                            pageContent = pageContent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopLevelPageSlot(
    screen: Screen,
    visible: Boolean,
    prewarmed: Boolean,
    modifier: Modifier = Modifier,
    pageContent: @Composable (Screen) -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    if (visible && !shown) SideEffect { shown = true }
    // A field focused on a page left behind would keep the keyboard up and take typing.
    var hasFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(visible) {
        if (!visible && hasFocus) focusManager.clearFocus(force = true)
    }

    LifecycleCapped(if (visible) Lifecycle.State.RESUMED else Lifecycle.State.STARTED) {
        BackHandledOnlyWhen(visible) {
            // Its own layer, so a swipe only moves the page instead of redrawing it.
            // Off screen, it is hidden from accessibility as a destination left behind was.
            Box(
                modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .then(if (visible) Modifier else Modifier.clearAndSetSemantics { })
                    .onFocusChanged { state -> hasFocus = state.hasFocus }
                    // Nor can keys or a D-pad move focus into it.
                    .focusProperties { onEnter = { if (!visible) cancelFocusChange() } }
                    .focusGroup(),
            ) {
                if (visible || shown || prewarmed) {
                    // Each page gets its own chrome HazeState and TopAppBarBackdrop so its top
                    // bar and in-page modals blur its own body without colliding with siblings or
                    // with TopLevelPager's container source for the bottom bar.
                    val pageHazeState = rememberChromeHazeState()
                    CompositionLocalProvider(
                        LocalChromeHazeState provides pageHazeState,
                        LocalModalHostShown provides visible,
                        LocalTopAppBarBackdrop provides remember { TopAppBarBackdrop() },
                    ) {
                        pageContent(screen)
                    }
                }
            }
        }
    }
}

// ponytail: a fixed wait for launch to settle, not an idle signal; measure if pages still
// compose while the first screen is busy.
private const val PrewarmDelayMillis = 1_000L

// Once per process, so a launch restored after the process was killed waits too.
private var prewarmedInProcess = false

// Off screen, a page stays started for its data, which would leave its back handlers live and
// let a hidden editor take Back. They stay registered, on a child dispatcher off unless [enabled].
@Composable
private fun BackHandledOnlyWhen(enabled: Boolean, content: @Composable () -> Unit) {
    val parent = LocalNavigationEventDispatcherOwner.current ?: return content()
    val owner = rememberNavigationEventDispatcherOwner(enabled = enabled, parent = parent)
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner, content = content)
}

// Provides a lifecycle that follows the surrounding one but never goes above [maxState].
@Composable
private fun LifecycleCapped(maxState: Lifecycle.State, content: @Composable () -> Unit) {
    val parent = LocalLifecycleOwner.current
    val owner = remember(parent) { CappedLifecycleOwner(parent) }
    SideEffect { owner.maxState = maxState }
    DisposableEffect(owner) {
        parent.lifecycle.addObserver(owner)
        onDispose { owner.detach() }
    }
    CompositionLocalProvider(LocalLifecycleOwner provides owner, content = content)
}

private class CappedLifecycleOwner(private val parent: LifecycleOwner) :
    LifecycleOwner, LifecycleEventObserver {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    var maxState = Lifecycle.State.STARTED
        set(value) {
            field = value
            sync()
        }

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) = sync()

    fun detach() {
        parent.lifecycle.removeObserver(this)
        moveTo(Lifecycle.State.DESTROYED)
    }

    private fun sync() = moveTo(minOf(parent.lifecycle.currentState, maxState))

    private fun moveTo(state: Lifecycle.State) {
        val current = registry.currentState
        // DESTROYED is final, and a lifecycle never started cannot be destroyed.
        if (current == Lifecycle.State.DESTROYED) return
        if (state == Lifecycle.State.DESTROYED && current == Lifecycle.State.INITIALIZED) return
        registry.currentState = state
    }
}
