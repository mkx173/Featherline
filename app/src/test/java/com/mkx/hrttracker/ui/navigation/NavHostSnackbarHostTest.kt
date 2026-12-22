package com.mkx.hrttracker.ui.navigation

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavHostSnackbarHostTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val hostState = SnackbarHostState()
    private lateinit var view: View

    private fun show(actionLabel: String?, keyboardPx: Int = 0) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            view = LocalView.current
            Box(Modifier.fillMaxSize()) {
                NavHostSnackbarHost(hostState, restBottom = 20.dp, pillBottom = null, pillShown = { 0f })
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

    @Test
    fun withAnAction_waitsOutAKeyboardOpenedOverIt() {
        show(actionLabel = "View")
        setKeyboard(300)
        composeRule.mainClock.advanceTimeBy(30_000)
        assertNotNull(hostState.currentSnackbarData)

        setKeyboard(0)
        composeRule.mainClock.advanceTimeBy(7_000)
        assertNotNull(hostState.currentSnackbarData)
        composeRule.mainClock.advanceTimeBy(3_000)
        assertNull(hostState.currentSnackbarData)
    }

    @Test
    fun withAnAction_shownAboveTheKeyboard_runs() {
        show(actionLabel = "View", keyboardPx = 300)
        composeRule.mainClock.advanceTimeBy(11_000)
        assertNull(hostState.currentSnackbarData)
    }

    @Test
    fun withoutAnAction_runsOutUnderTheKeyboard() {
        show(actionLabel = null)
        setKeyboard(300)
        assertNotNull(hostState.currentSnackbarData)
        composeRule.mainClock.advanceTimeBy(6_000)
        assertNull(hostState.currentSnackbarData)
    }

    // As the page under it changes: the one in sight fades with the page left, and one posted by
    // the change with the page that comes.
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
        composeRule.mainClock.advanceTimeBy(1_000)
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
}
