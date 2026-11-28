package com.mkx.hrttracker.ui.navigation

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.LocalAppContentBottomInset
import com.mkx.hrttracker.ui.components.LocalChromeHazeState
import com.mkx.hrttracker.ui.components.LocalHazeBlurEnabled
import com.mkx.hrttracker.ui.components.PagerSwipeExemption
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class PillNavigationBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var selectedScreen by mutableStateOf<Screen>(Screen.Main)
    private val clickedScreens = mutableListOf<Screen>()
    private val recordedInsets = mutableListOf<Dp>()

    private fun setBar(fontScale: Float = 1f) {
        clickedScreens.clear()
        recordedInsets.clear()
        selectedScreen = Screen.Main
        composeRule.setContent {
            HrtTrackerTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    EdgeToEdgeNavigationSuiteScaffold(navigationChromeHazeState = null) {
                        BottomBarOverPage(
                            bar = {
                                PillNavigationBar(
                                    items = topLevelNavigationItems,
                                    selectedScreen = selectedScreen,
                                    onItemClick = { screen ->
                                        clickedScreens += screen
                                        selectedScreen = screen
                                    },
                                    hazeState = null,
                                )
                            },
                            onBarHeightChange = { },
                        ) {
                            recordedInsets += LocalAppContentBottomInset.current
                            Box(Modifier.size(48.dp))
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun horizontalPillFitsWholeLabelsAtLargeFontScale() {
        // At 1.5x, "Settings" (~73dp) is wider than the old fixed pill left room for (~55dp); the
        // bar widens to the screen and then overlaps its pills less until every label fits.
        setBar(fontScale = 1.5f)
        val labels = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        // Both layers (outlined and filled) carry the labels.
        assertTrue(labels.size >= topLevelNavigationItems.size)
        labels.forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            val layout = layouts.single()
            assertFalse("label '${layout.layoutInput.text}' is ellipsized", layout.isLineEllipsized(0))
        }
    }

    @Test
    fun horizontalPillStaysExpandedAtRestAndOnHold() {
        setBar()
        val tabs = composeRule.onAllNodes(hasClickAction())
        val firstTab = tabs[0]
        val restingBounds = firstTab.getBoundsInRoot()
        val secondRestingBounds = tabs[1].getBoundsInRoot()
        val restingInset = recordedInsets.last()

        assertTrue(
            "expected horizontal item height to be expanded at rest (>= 58dp): height=${restingBounds.height}",
            restingBounds.height >= 57.5.dp,
        )
        assertTrue(
            "expected adjacent horizontal pill slots to overlap at rest: tab0.right=${restingBounds.right}, tab1.left=${secondRestingBounds.left}",
            restingBounds.right > secondRestingBounds.left + 8.dp,
        )

        composeRule.mainClock.autoAdvance = false
        firstTab.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(1200L)
        composeRule.waitForIdle()

        val heldBounds = firstTab.getBoundsInRoot()
        assertEquals(restingBounds.height.value, heldBounds.height.value, 0.5f)
        assertEquals(restingBounds.width.value, heldBounds.width.value, 0.5f)
        assertEquals(
            "holding the horizontal pill must not reflow LocalAppContentBottomInset",
            setOf(restingInset),
            recordedInsets.toSet(),
        )

        // Because the horizontal bar does not collapse/peek, releasing without dragging still
        // triggers a normal tap on the selected tab.
        firstTab.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        val releasedBounds = firstTab.getBoundsInRoot()
        assertEquals(restingBounds.height.value, releasedBounds.height.value, 0.5f)
        assertEquals(restingBounds.width.value, releasedBounds.width.value, 0.5f)
        assertEquals(listOf(Screen.Main), clickedScreens)
    }

    @Test
    fun verticalPillExpandsOnHoldAndCollapsesOnRelease() {
        clickedScreens.clear()
        selectedScreen = Screen.Main
        composeRule.setContent {
            HrtTrackerTheme {
                EdgeToEdgeNavigationSuiteScaffold(
                    navigationChromeHazeState = null,
                    pill = {
                        PillNavigationBar(
                            items = topLevelNavigationItems,
                            selectedScreen = selectedScreen,
                            onItemClick = { screen ->
                                clickedScreens += screen
                                selectedScreen = screen
                            },
                            hazeState = null,
                            vertical = true,
                        )
                    },
                    pillStartInset = VerticalPillNavigationBarWidth + 16.dp,
                ) {
                    Box(Modifier.size(48.dp))
                }
            }
        }
        composeRule.waitForIdle()

        val firstTab = composeRule.onAllNodes(hasClickAction())[0]
        val restingBounds = firstTab.getBoundsInRoot()

        composeRule.mainClock.autoAdvance = false
        firstTab.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(1200L)
        composeRule.waitForIdle()

        val expandedBounds = firstTab.getBoundsInRoot()
        assertTrue(
            "expected vertical item width to expand on hold: resting=${restingBounds.width}, expanded=${expandedBounds.width}",
            expandedBounds.width > restingBounds.width + 15.dp,
        )
        assertTrue(
            "expected vertical item height to be >= width so selection pill corners stay concentric: width=${expandedBounds.width}, height=${expandedBounds.height}",
            expandedBounds.height >= expandedBounds.width - 0.5.dp,
        )

        firstTab.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(1200L)
        composeRule.waitForIdle()

        val collapsedBounds = firstTab.getBoundsInRoot()
        assertEquals(restingBounds.width.value, collapsedBounds.width.value, 0.5f)
        assertEquals(restingBounds.height.value, collapsedBounds.height.value, 0.5f)
        assertTrue(
            "peeking labels on the selected vertical tab should not trigger onItemClick: $clickedScreens",
            clickedScreens.isEmpty(),
        )
    }

    @Test
    fun quickTapSelectsAnotherTabAndCurrentTabNormally() {
        setBar()
        val tabs = composeRule.onAllNodes(hasClickAction())

        // Quick tap on currently selected tab triggers click (scroll-to-top).
        tabs[0].performTouchInput {
            down(center)
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(Screen.Main), clickedScreens)

        // Quick tap on Plan switches to Plan.
        tabs[1].performTouchInput {
            down(center)
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(Screen.Main, Screen.Plan), clickedScreens)
    }

    @Test
    fun tapAndHoldOnAnotherTabSelectsItOnRelease() {
        setBar()
        val secondTab = composeRule.onAllNodes(hasClickAction())[1]

        composeRule.mainClock.autoAdvance = false
        secondTab.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        secondTab.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        assertEquals(listOf(Screen.Plan), clickedScreens)
    }

    @Test
    fun dragAcrossExpandedPillSelectsTargetTab() {
        setBar()
        val tabs = composeRule.onAllNodes(hasClickAction())
        val firstTab = tabs[0]
        val thirdTabBounds = tabs[2].getBoundsInRoot()
        val firstTabBounds = firstTab.getBoundsInRoot()
        val dxPx = with(composeRule.density) { (thirdTabBounds.left - firstTabBounds.left).toPx() }

        composeRule.mainClock.autoAdvance = false
        firstTab.performTouchInput {
            down(center)
            advanceEventTime(200L)
            moveBy(Offset(dxPx, 0f))
            advanceEventTime(100L)
            up()
        }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        assertEquals(listOf(Screen.Journal), clickedScreens)
    }

    @Test
    fun nonPagerTopLevelSwitchCutsInstantlyWithIsolatedPerPageHazeStates() {
        val routeHazeState = HazeState()
        var activePage by mutableIntStateOf(0)
        val pageHazeStates = mutableMapOf<Screen, HazeState?>()

        composeRule.setContent {
            HrtTrackerTheme {
                CompositionLocalProvider(
                    LocalHazeBlurEnabled provides true,
                    LocalChromeHazeState provides routeHazeState,
                ) {
                    val pagerState = rememberPagerState { topLevelNavigationItems.size }
                    val dragInteractions = remember { MutableInteractionSource() }
                    val swipeExemption = remember { PagerSwipeExemption() }
                    TopLevelPager(
                        state = pagerState,
                        dragInteractions = dragInteractions,
                        swipeExemption = swipeExemption,
                        swipeEnabled = false,
                        pagerMode = false,
                        activePage = activePage,
                    ) { screen ->
                        pageHazeStates[screen] = LocalChromeHazeState.current
                        AppContentContainer {
                            Box(Modifier.size(48.dp).testTag("page-${screen.route}"))
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("page-${Screen.Main.route}").assertIsDisplayed()
        assertTrue(
            "each top-level page must receive its own isolated HazeState instead of the route container's",
            pageHazeStates[Screen.Main] != null && pageHazeStates[Screen.Main] !== routeHazeState,
        )

        composeRule.runOnIdle { activePage = 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("page-${Screen.Plan.route}").assertIsDisplayed()
        composeRule.onNodeWithTag("page-${Screen.Main.route}").assertIsNotDisplayed()
        assertTrue(
            "each page gets a distinct HazeState",
            pageHazeStates[Screen.Plan] != null &&
                pageHazeStates[Screen.Plan] !== routeHazeState &&
                pageHazeStates[Screen.Plan] !== pageHazeStates[Screen.Main],
        )
    }
}
