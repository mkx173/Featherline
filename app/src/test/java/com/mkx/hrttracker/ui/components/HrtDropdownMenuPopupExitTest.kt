package com.mkx.hrttracker.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtDropdownMenuPopupExitTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reopenedBeforeItsExitEnds_theExitFinishesThen_andAgainWhenItGoes() {
        var expanded by mutableStateOf(true)
        var exits = 0
        composeRule.setContent {
            HrtDropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                onExitFinished = { exits++ },
            ) {
                Text("Item")
            }
        }
        composeRule.waitForIdle()

        // Closed, then opened again a frame later, while it is still fading out.
        composeRule.mainClock.autoAdvance = false
        expanded = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(0, exits)
        expanded = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(1, exits)

        composeRule.mainClock.autoAdvance = true
        expanded = false
        composeRule.waitForIdle()
        assertEquals(2, exits)
    }
}
