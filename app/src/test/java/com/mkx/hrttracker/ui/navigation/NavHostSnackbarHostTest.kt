package com.mkx.hrttracker.ui.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavHostSnackbarHostTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val hostState = SnackbarHostState()
    private lateinit var view: View
    private var isWindowFocused by mutableStateOf(true)
    private val window = object : WindowInfo {
        override val isWindowFocused get() = this@NavHostSnackbarHostTest.isWindowFocused
    }

    private fun show(actionLabel: String?, keyboardPx: Int = 0) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalWindowInfo provides window) {
                Box(Modifier.fillMaxSize()) {
                    NavHostSnackbarHost(hostState, restBottom = 20.dp, pillBottom = null, pillShown = { 0f })
                }
            }
            LaunchedEffect(Unit) {
                // After the keyboard's inset is in.
                kotlinx.coroutines.delay(500)
                hostState.showSnackbar("Stock is low", actionLabel, duration = SnackbarDuration.Indefinite)
            }
        }
        setKeyboard(keyboardPx)
        composeRule.mainClock.advanceTimeBy(1_500)
        assertNotNull(hostState.currentSnackbarData)
    }

    private fun setKeyboard(heightPx: Int) {
        composeRule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, heightPx))
                .setVisible(WindowInsetsCompat.Type.ime(), heightPx > 0)
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        composeRule.mainClock.advanceTimeBy(100)
    }

    private fun snackbarBottom(): Float =
        composeRule.onNodeWithText("Stock is low").fetchSemanticsNode().boundsInRoot.bottom

    // Up with a keyboard that opens, and down as it closes, also the next time it opens.
    private fun assertMovesWithTheKeyboard() {
        val rest = snackbarBottom()
        val restGap = with(composeRule.density) { 20.dp.roundToPx() }
        listOf(300, 400, 200, 0, 300).forEach { keyboard ->
            setKeyboard(keyboard)
            assertEquals(rest - maxOf(0, keyboard - restGap), snackbarBottom(), 0.5f)
        }
    }

    @Test
    fun withAnAction_staysAboveAKeyboardThatOpens_andRuns() {
        show(actionLabel = "View")
        assertMovesWithTheKeyboard()
        composeRule.mainClock.advanceTimeBy(7_000)
        assertNotNull(hostState.currentSnackbarData)
        composeRule.mainClock.advanceTimeBy(2_500)
        assertNull(hostState.currentSnackbarData)
    }

    @Test
    fun withoutAnAction_staysAboveAKeyboardThatOpens_andRuns() {
        show(actionLabel = null)
        assertMovesWithTheKeyboard()
        composeRule.mainClock.advanceTimeBy(2_000)
        assertNotNull(hostState.currentSnackbarData)
        composeRule.mainClock.advanceTimeBy(2_500)
        assertNull(hostState.currentSnackbarData)
    }

    @Test
    fun shownAboveTheKeyboard_goesDownWithIt() {
        show(actionLabel = "View", keyboardPx = 300)
        val above = snackbarBottom()
        setKeyboard(0)
        assertEquals(above + 300 - with(composeRule.density) { 20.dp.roundToPx() }, snackbarBottom(), 0.5f)
    }

    // Above the pill on a tab, at the bottom on a sub page, whichever it was shown on.
    @Test
    fun goesUpAndDownWithThePill() {
        var pillShown by mutableStateOf(1f)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Box(Modifier.fillMaxSize()) {
                NavHostSnackbarHost(hostState, restBottom = 20.dp, pillBottom = 100.dp, pillShown = { pillShown })
            }
            LaunchedEffect(Unit) { hostState.showSnackbar("Stock is low", duration = SnackbarDuration.Indefinite) }
        }
        composeRule.mainClock.advanceTimeBy(500)
        val abovePill = snackbarBottom()
        val climb = with(composeRule.density) { 80.dp.toPx() }
        listOf(0.5f, 0f, 0.5f, 1f).forEach { shown ->
            pillShown = shown
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(abovePill + climb * (1f - shown), snackbarBottom(), 1f)
        }
    }

    // Back to a tab and at once to a sub page again: it turns around, and no frame moves it further
    // than the fastest of a run left alone.
    @Test
    fun thePill_turnedAroundMidway_doesNotJump() {
        lateinit var navController: NavHostController
        var shown = 0f
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val density = LocalDensity.current
            navController = rememberNavController()
            NavHost(
                navController,
                startDestination = "tab",
                enterTransition = { sharedAxisXEnterTransition(density, LayoutDirection.Ltr, forward = true) },
                exitTransition = { sharedAxisXExitTransition(density, LayoutDirection.Ltr, forward = true) },
                popEnterTransition = { sharedAxisXEnterTransition(density, LayoutDirection.Ltr, forward = false) },
                popExitTransition = { sharedAxisXExitTransition(density, LayoutDirection.Ltr, forward = false) },
            ) {
                composable("tab") {
                    shown = transition.animatePillShown().value
                    Box(Modifier.fillMaxSize())
                }
                composable("page") { Box(Modifier.fillMaxSize()) }
            }
        }
        fun fastest(frames: Int): Float = (1..frames).maxOf {
            val before = shown
            composeRule.mainClock.advanceTimeByFrame()
            abs(shown - before)
        }
        fun open() = composeRule.runOnUiThread { navController.navigate("page") }
        fun back() = composeRule.runOnUiThread { navController.popBackStack() }
        fastest(30)
        open()
        val down = fastest(40)
        assertEquals(0f, shown, 0f)
        back()
        val up = fastest(40)
        assertEquals(1f, shown, 0f)

        open()
        fastest(40)
        back()
        fastest(12)
        assertTrue("$shown", shown in 0.5f..0.9f)
        open()
        val turned = fastest(40)
        assertTrue("$turned, left alone $down and $up", turned <= maxOf(down, up))
        assertEquals(0f, shown, 0f)
    }

    // A sheet's or a dialog's keyboard: its window has the focus.
    @Test
    fun aKeyboardOfAnotherWindow_leavesItWhereItIs() {
        show(actionLabel = "View")
        val rest = snackbarBottom()
        isWindowFocused = false
        setKeyboard(300)
        assertEquals(rest, snackbarBottom(), 0.5f)
    }

    // As the page under it changes: the one in sight, once read, fades with the page left, and one
    // posted by the change with the page that comes.
    @Test
    fun fadesWithThePageItIsInSightOn() {
        var page by mutableStateOf("backup")
        var fadedWith: String? = null
        val posted = mutableStateListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Box(Modifier.fillMaxSize()) {
                NavHostSnackbarHost(
                    hostState,
                    restBottom = 20.dp,
                    pillBottom = null,
                    pillShown = { 0f },
                    page = page,
                    pageAlpha = { id ->
                        fadedWith = id
                        if (id == page) 1f else 0.5f
                    },
                )
            }
            posted.forEach { text ->
                key(text) {
                    LaunchedEffect(Unit) { hostState.showSnackbar(text, duration = SnackbarDuration.Indefinite) }
                }
            }
        }
        posted += "Not a compatible backup"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(2_500)
        assertEquals("backup", fadedWith)

        page = "settings"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals("backup", fadedWith)

        hostState.currentSnackbarData?.dismiss()
        composeRule.mainClock.advanceTimeBy(500)
        posted += "Saved"
        page = "home"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals("home", fadedWith)
    }

    // A back gesture half drawn: the page is half faded, and a message that won't go with it isn't.
    @Test
    fun oneThatStays_doesNotFadeWithThePage() {
        assertEquals(1f, snackbarAlphaMidFade(actionLabel = null, shownMs = 1_000), 0.02f)
    }

    @Test
    fun oneWithAnAction_doesNotFadeWithThePage() {
        assertEquals(1f, snackbarAlphaMidFade(actionLabel = "View", shownMs = 4_000), 0.02f)
    }

    @Test
    fun oneRead_fadesWithThePage() {
        assertEquals(0.5f, snackbarAlphaMidFade(actionLabel = null, shownMs = 3_000), 0.02f)
    }

    // Its page is gone sooner than the host has faded it out: nothing of it on the page that comes.
    @Test
    fun oneRead_isGoneWithItsPage() {
        assertEquals(0f, snackbarAlphaMidFade(actionLabel = null, shownMs = 3_000, isPageGone = true), 0.02f)
    }

    // How opaque the snackbar is, from a pixel of its background, with its page faded to half, or gone.
    private fun snackbarAlphaMidFade(actionLabel: String?, shownMs: Long, isPageGone: Boolean = false): Float {
        var pageAlpha by mutableStateOf<Float?>(1f)
        var page by mutableStateOf("backup")
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            view = LocalView.current
            MaterialTheme(colorScheme = lightColorScheme(inverseSurface = Color.Black)) {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    NavHostSnackbarHost(
                        hostState,
                        restBottom = 20.dp,
                        pillBottom = null,
                        pillShown = { 0f },
                        page = page,
                        pageAlpha = { id -> pageAlpha.takeIf { id == "backup" } },
                    )
                }
            }
            LaunchedEffect(Unit) {
                hostState.showSnackbar("Stock is low", actionLabel, duration = SnackbarDuration.Indefinite)
            }
        }
        composeRule.mainClock.advanceTimeBy(shownMs)
        pageAlpha = if (isPageGone) null else 0.5f
        if (isPageGone) page = "settings"
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(100)
        val text = composeRule.onNodeWithText("Stock is low").fetchSemanticsNode().boundsInRoot
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread { view.draw(Canvas(bitmap)) }
        // Just left of the text, on the background.
        val pixel = bitmap.getPixel(text.left.toInt() - 4, text.center.y.toInt())
        return 1f - android.graphics.Color.red(pixel) / 255f
    }
}
