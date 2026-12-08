package com.mkx.hrttracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ImeHoldTest {
    // A dialog over the sheet opens its keyboard and closes it: the sheet stays where it was.
    @Test
    fun aKeyboardRaisedForAnotherWindow_isNotFollowed() {
        val hold = ImeHold()
        assertEquals(0, hold.bottom(live = 0, focused = true))
        assertEquals(0, hold.bottom(live = 0, focused = false))
        assertEquals(0, hold.bottom(live = 900, focused = false))
        // Back in focus while the dialog's keyboard is still going down.
        assertEquals(0, hold.bottom(live = 600, focused = true))
        assertEquals(0, hold.bottom(live = 0, focused = true))
        assertEquals(300, hold.bottom(live = 300, focused = true))
    }

    // The window's own keyboard, up when a dialog opens, still counts.
    @Test
    fun theWindowsOwnKeyboard_isFollowed() {
        val hold = ImeHold()
        assertEquals(900, hold.bottom(live = 900, focused = true))
        assertEquals(900, hold.bottom(live = 900, focused = false))
        assertEquals(400, hold.bottom(live = 400, focused = false))
        assertEquals(900, hold.bottom(live = 900, focused = true))
    }

    // The window's own keyboard goes down once a dialog opens, then the dialog raises its own
    // (typing a time): the window stays down.
    @Test
    fun aDialogsKeyboardAfterTheWindowsOwnWentDown_isNotFollowed() {
        val hold = ImeHold()
        assertEquals(900, hold.bottom(live = 900, focused = true))
        assertEquals(0, hold.bottom(live = 0, focused = false))
        assertEquals(0, hold.bottom(live = 900, focused = false))
    }

    // Back in focus, a field of this window tapped while the dialog's keyboard is still going
    // down: the keyboard turning to rise again is followed.
    @Test
    fun aKeyboardRisingAgainOnceBack_isFollowed() {
        val hold = ImeHold()
        assertEquals(0, hold.bottom(live = 0, focused = true))
        assertEquals(0, hold.bottom(live = 900, focused = false))
        assertEquals(0, hold.bottom(live = 600, focused = true))
        assertEquals(0, hold.bottom(live = 400, focused = true))
        assertEquals(500, hold.bottom(live = 500, focused = true))
        assertEquals(900, hold.bottom(live = 900, focused = true))
    }
}
