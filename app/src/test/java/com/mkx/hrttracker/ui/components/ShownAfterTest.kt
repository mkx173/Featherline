package com.mkx.hrttracker.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import com.mkx.hrttracker.util.SLOW_IO_SHEET_DELAY_MILLIS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShownAfterTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shows_only_once_the_work_has_run_for_the_delay_and_goes_when_it_ends() {
        var active by mutableStateOf(true)
        var shown = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { shown = rememberShownAfter(active, SLOW_IO_SHEET_DELAY_MILLIS) }

        composeRule.mainClock.advanceTimeBy(SLOW_IO_SHEET_DELAY_MILLIS - 100)
        assertFalse(shown)
        composeRule.mainClock.advanceTimeBy(200)
        assertTrue(shown)

        set { active = false }
        assertFalse(shown)
    }

    @Test
    fun work_that_ends_inside_the_delay_never_shows_and_the_next_starts_over() {
        var active by mutableStateOf(true)
        var shown = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { shown = rememberShownAfter(active, SLOW_IO_SHEET_DELAY_MILLIS) }

        composeRule.mainClock.advanceTimeBy(SLOW_IO_SHEET_DELAY_MILLIS - 100)
        set { active = false }
        composeRule.mainClock.advanceTimeBy(SLOW_IO_SHEET_DELAY_MILLIS)
        assertFalse(shown)

        set { active = true }
        composeRule.mainClock.advanceTimeBy(SLOW_IO_SHEET_DELAY_MILLIS - 100)
        assertFalse(shown)
        composeRule.mainClock.advanceTimeBy(200)
        assertTrue(shown)
    }

    // A state write from the test, applied and composed before the clock moves on.
    private fun set(write: () -> Unit) {
        write()
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
    }
}
