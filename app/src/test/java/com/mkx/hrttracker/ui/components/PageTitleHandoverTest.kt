package com.mkx.hrttracker.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class PageTitleHandoverTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun largeScrollPastPageTitleInLazyColumn_handsOverImmediatelyWithoutSecondScroll() {
        val title = "History"
        lateinit var pageTitleState: PageTitleState
        lateinit var scope: CoroutineScope
        lateinit var scrollListBy: suspend (Float) -> Unit
        var jumpPx = 0f

        composeRule.setContent {
            val listState = rememberLazyListState()
            val scrollBehavior = pinnedTopAppBarScrollBehavior(lazyListState = listState)
            pageTitleState = rememberPageTitleState(listState)
            scope = rememberCoroutineScope()
            scrollListBy = { delta -> listState.scrollBy(delta) }
            jumpPx = with(LocalDensity.current) { 300.dp.toPx() }

            HrtTrackerTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHazeBlurEnabled provides false) {
                    Scaffold(
                        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                        topBar = {
                            HazeTopAppBar(
                                title = { Text(text = title) },
                                pageTitle = pageTitleState,
                                scrollBehavior = scrollBehavior,
                            )
                        },
                    ) { innerPadding ->
                        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp),
                            ) {
                                item(key = "page-title") {
                                    PageTitle(text = title, state = pageTitleState)
                                }
                                items(30) { index ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(72.dp),
                                    ) {
                                        Text(text = "Row $index")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(pageTitleState.handedOver)
        composeRule.onAllNodesWithText(title).assertCountEquals(1)

        // Single large scroll jumping completely past PageTitle (triggers LazyList's remeasureNeeded
        // path where item 0 is measured and skipped without being disposed until another scroll).
        composeRule.runOnIdle {
            scope.launch { scrollListBy(jumpPx) }
        }
        composeRule.waitForIdle()

        assertTrue(pageTitleState.handedOver)
        composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onAllNodesWithText(title).assertCountEquals(1)
    }

    @Test
    fun opaqueBar_handsOverBeforeLargeTitleIsFullyOccluded_withNoDuplicateSemantics() {
        val title = "Settings"
        lateinit var pageTitleState: PageTitleState
        lateinit var scope: CoroutineScope
        lateinit var scrollColumnTo: suspend (Int) -> Unit
        var scroll48DpPx = 0

        composeRule.setContent {
            val scrollState = rememberScrollState()
            val scrollBehavior = pinnedTopAppBarScrollBehavior(scrollState = scrollState)
            pageTitleState = rememberPageTitleState()
            scope = rememberCoroutineScope()
            scrollColumnTo = { value -> scrollState.scrollTo(value) }
            scroll48DpPx = with(LocalDensity.current) { 48.dp.roundToPx() }

            HrtTrackerTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHazeBlurEnabled provides false) {
                    Scaffold(
                        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                        topBar = {
                            HazeTopAppBar(
                                title = { Text(text = title) },
                                pageTitle = pageTitleState,
                                scrollBehavior = scrollBehavior,
                            )
                        },
                    ) { innerPadding ->
                        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(scrollState)
                                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
                            ) {
                                PageTitle(text = title, state = pageTitleState)
                                Box(modifier = Modifier.fillMaxWidth().height(1200.dp))
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(pageTitleState.handedOver)
        composeRule.onAllNodesWithText(title, useUnmergedTree = true).assertCountEquals(1)

        // At 48dp of scroll the large title is completely behind the opaque bar; the inline bar
        // title must already have taken over.
        composeRule.runOnIdle {
            scope.launch { scrollColumnTo(scroll48DpPx) }
        }
        composeRule.waitForIdle()

        assertTrue(pageTitleState.handedOver)
        composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        // PageTitle stays composed in a verticalScroll Column, so its semantics must be cleared
        // once handed over to avoid duplicate TalkBack/test matches.
        composeRule.onAllNodesWithText(title).assertCountEquals(1)
    }

    @Test
    fun translucentBar_waitsUntilTitleReachesBarCenter() {
        val title = "Home"
        lateinit var pageTitleState: PageTitleState
        lateinit var scope: CoroutineScope
        lateinit var scrollColumnTo: suspend (Int) -> Unit
        var scroll28DpPx = 0
        var scroll60DpPx = 0
        var scroll120DpPx = 0

        composeRule.setContent {
            val scrollState = rememberScrollState()
            val scrollBehavior = pinnedTopAppBarScrollBehavior(scrollState = scrollState)
            pageTitleState = rememberPageTitleState()
            scope = rememberCoroutineScope()
            scrollColumnTo = { value -> scrollState.scrollTo(value) }
            scroll28DpPx = with(LocalDensity.current) { 28.dp.roundToPx() }
            scroll60DpPx = with(LocalDensity.current) { 60.dp.roundToPx() }
            scroll120DpPx = with(LocalDensity.current) { 120.dp.roundToPx() }

            HrtTrackerTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalHazeBlurEnabled provides true,
                    LocalChromeHazeState provides rememberChromeHazeState(),
                ) {
                    Scaffold(
                        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                        topBar = {
                            HazeTopAppBar(
                                title = { Text(text = title) },
                                pageTitle = pageTitleState,
                                scrollBehavior = scrollBehavior,
                            )
                        },
                    ) { innerPadding ->
                        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(scrollState)
                                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
                            ) {
                                PageTitle(text = title, state = pageTitleState)
                                Box(modifier = Modifier.fillMaxWidth().height(1200.dp))
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(pageTitleState.handedOver)

        // At 28dp the title is gliding behind the translucent wash and has not reached bar center.
        composeRule.runOnIdle {
            scope.launch { scrollColumnTo(scroll28DpPx) }
        }
        composeRule.waitForIdle()
        assertFalse(pageTitleState.handedOver)
        // The bar buttons' shadow waits for the hand-over.
        assertEquals(0f, pageTitleState.scrolledPastHandover)

        // Past bar center (~54dp), the translucent bar takes over.
        composeRule.runOnIdle {
            scope.launch { scrollColumnTo(scroll60DpPx) }
        }
        composeRule.waitForIdle()
        assertTrue(pageTitleState.handedOver)
        // A few dp on, the shadow has started, and it follows the scroll from there.
        assertTrue(pageTitleState.scrolledPastHandover in 0.01f..0.5f)

        // Half the bar's row past the hand-over, it is full.
        composeRule.runOnIdle {
            scope.launch { scrollColumnTo(scroll120DpPx) }
        }
        composeRule.waitForIdle()
        assertEquals(1f, pageTitleState.scrolledPastHandover)
    }

    @Test
    fun barTitleShownDuringLoading_displaysTitleWithoutPageTitleComposed() {
        val title = "Calibration"

        composeRule.setContent {
            val scrollBehavior = pinnedTopAppBarScrollBehavior(scrollState = rememberScrollState())
            val pageTitle = rememberPageTitleState()

            HrtTrackerTheme(dynamicColor = false) {
                Scaffold(
                    topBar = {
                        HazeTopAppBar(
                            title = { Text(text = title) },
                            pageTitle = pageTitle,
                            barTitleShown = true,
                            scrollBehavior = scrollBehavior,
                        )
                    },
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding).fillMaxSize())
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }
}
