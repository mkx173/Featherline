package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme

/**
 * Maximum width applied to routed-screen body content. Wider screens (tablets,
 * landscape phones) center the body inside this cap; the top app bar stays full-width.
 */
val AppContentMaxWidth: Dp = 640.dp

/**
 * Bottom padding the body content should apply inside its scrollable region so the
 * last item can scroll past whatever covers the bottom of the screen.
 *
 * The navigation host provides it per destination:
 * - Top-level destinations in bottom-bar layouts: the height of the bottom navigation
 *   bar they draw over their content.
 * - Everywhere else (sub pages, and every page beside the wide rail): the real
 *   `WindowInsets.navigationBars` bottom inset.
 *
 * Body content reads this via [appContentPaddingValues] and adds it to its
 * `LazyColumn.contentPadding` or the `padding(...)` modifier that sits *inside* its
 * `verticalScroll(...)` chain — so the bottom padding scrolls with content rather
 * than reserving a static frame at the bottom of the viewport.
 */
val LocalAppContentBottomInset = compositionLocalOf { 0.dp }

/**
 * Width at the page's start edge covered by navigation floating over it, the upright pill
 * beside the top-level pages: [AppContentContainer] centres the body beside it, and the top
 * app bar its title and actions with the body.
 */
val LocalAppContentStartInset = compositionLocalOf { 0.dp }

/**
 * Standard [PaddingValues] for a routed screen's scrollable body — applied as
 * `LazyColumn.contentPadding` or via `Modifier.padding(...)` inside a
 * `verticalScroll(...)` chain.
 *
 * Adds [LocalAppContentBottomInset] to the bottom so the last item scrolls past the
 * bottom navigation bar or the system navigation gesture bar.
 *
 * @param horizontal padding applied to both `start` and `end`. Defaults to
 *   `R.dimen.padding_medium`.
 * @param top padding applied to the top. Defaults to `R.dimen.padding_medium`.
 * @param bottom base padding applied to the bottom *before* adding the gesture-bar
 *   inset. Defaults to `R.dimen.padding_medium`.
 */
@Composable
fun appContentPaddingValues(
    horizontal: Dp = dimensionResource(R.dimen.padding_medium),
    top: Dp = dimensionResource(R.dimen.padding_medium),
    bottom: Dp = dimensionResource(R.dimen.padding_medium),
): PaddingValues {
    val bottomInset = LocalAppContentBottomInset.current
    return PaddingValues(
        start = horizontal,
        top = top,
        end = horizontal,
        bottom = bottom + bottomInset,
    )
}

/**
 * Lets the routed body viewport draw underneath a top app bar while keeping any horizontal and
 * bottom scaffold insets applied to the frame.
 */
@Composable
fun Modifier.paddingBehindTopAppBar(innerPadding: PaddingValues): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return padding(
        start = innerPadding.calculateStartPadding(layoutDirection),
        top = 0.dp,
        end = innerPadding.calculateEndPadding(layoutDirection),
        bottom = innerPadding.calculateBottomPadding(),
    )
}

/**
 * Scrollable content padding for screens whose viewport draws behind the top app bar. The top app
 * bar inset is applied inside the scrollable content so list/items start below the bar at rest but
 * can scroll underneath it, giving Haze real backdrop content to blur.
 */
@Composable
fun appContentPaddingValuesBehindTopAppBar(
    innerPadding: PaddingValues,
    horizontal: Dp = dimensionResource(R.dimen.padding_medium),
    top: Dp = dimensionResource(R.dimen.padding_medium),
    bottom: Dp = dimensionResource(R.dimen.padding_medium),
): PaddingValues {
    return appContentPaddingValues(
        horizontal = horizontal,
        top = innerPadding.calculateTopPadding() + top,
        bottom = bottom,
    )
}

/**
 * The pull-to-refresh indicator, without the pull: slides down from under the top app bar
 * while [isUpdating] and back up when it ends, for content refreshing in the background.
 */
@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun BoxScope.TopUpdatingIndicator(
    isUpdating: Boolean,
    innerPadding: PaddingValues,
) {
    // Not saveable: a screen restored mid-slide would resume it, and the
    // indicator would come back up after the update it shows has ended.
    val state = remember { PullToRefreshState() }
    LaunchedEffect(isUpdating) {
        if (isUpdating) state.animateToThreshold() else state.animateToHidden()
    }
    PullToRefreshDefaults.LoadingIndicator(
        state = state,
        isRefreshing = isUpdating,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = innerPadding.calculateTopPadding()),
    )
}

/**
 * Centers [content] horizontally inside a box capped at [AppContentMaxWidth]. Pass the
 * containing `Scaffold`'s `innerPadding` via the [modifier] parameter (e.g.
 * `modifier = Modifier.padding(innerPadding)`). The top app bar stays at the screen's
 * full width — only the body is constrained.
 *
 * Body content is responsible for honoring [LocalAppContentBottomInset] inside its
 * scrollable region — see that local's KDoc.
 */
@Composable
fun AppContentContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            // The page under the floating navigation still blurs behind it.
            .hazeSourceArea(LocalChromeHazeState.current)
            // And under the top app bar, for its native progressive blur.
            .topAppBarBackdropSource()
            .appContentColumn(),
        content = content,
    )
}

/**
 * The body's column: beside the side pill ([LocalAppContentStartInset]), centred in the rest of
 * the room, at most [AppContentMaxWidth] wide. The top bar takes it too, to line up with the body.
 */
@Composable
fun Modifier.appContentColumn(): Modifier = this
    .padding(start = LocalAppContentStartInset.current)
    // Filled first, for room to centre in: the Scaffold measures its top bar loosely.
    .fillMaxWidth()
    .wrapContentWidth(Alignment.CenterHorizontally)
    .widthIn(max = AppContentMaxWidth)
    .fillMaxWidth()

@Preview(name = "AppContentContainer - phone", widthDp = 420, heightDp = 600, showBackground = true)
@Preview(
    name = "AppContentContainer - tablet",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true
)
@Composable
private fun AppContentContainerPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
            AppContentContainer {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {}
            }
        }
    }
}
