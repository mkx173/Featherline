package com.mkx.hrttracker.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class HrtTextFieldCursorTest {

    @Test
    fun aValueSetFromOutsidePutsTheCursorAtItsEnd() {
        // A chip fills 100 into a field, wherever its cursor or selection was.
        assertEquals(TextRange(3), TextFieldValue("5", TextRange(1)).showing("100", typed = false).selection)
        assertEquals(TextRange(3), TextFieldValue("").showing("100", typed = false).selection)
        assertEquals(TextRange(4), TextFieldValue("250", TextRange(1)).showing("1000", typed = false).selection)
        assertEquals(TextRange(4), TextFieldValue("250", TextRange(0, 2)).showing("1000", typed = false).selection)
    }

    @Test
    fun typingKeepsItsCursor() {
        val typedField = TextFieldValue("12", TextRange(1))
        assertEquals(typedField, typedField.showing("12", typed = true))
        assertEquals(typedField, typedField.showing("12", typed = false))
        // A letter typed after the 1 and refused: the caller gives 12 back, and the cursor does
        // not go to the end.
        assertEquals(TextRange(2), TextFieldValue("1a2", TextRange(2)).showing("12", typed = true).selection)
    }
}
