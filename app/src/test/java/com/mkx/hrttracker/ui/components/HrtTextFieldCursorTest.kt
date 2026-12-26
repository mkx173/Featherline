package com.mkx.hrttracker.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class HrtTextFieldCursorTest {

    @Test
    fun aValueSetFromOutsideKeepsACursorAtTheEndAtTheEnd() {
        // A chip fills 100 into a field that held 5, or an empty one, with the cursor after it.
        assertEquals(TextRange(3), TextFieldValue("5", TextRange(1)).showing("100").selection)
        assertEquals(TextRange(3), TextFieldValue("").showing("100").selection)
        // Anywhere else the cursor stays, as far as the new text reaches.
        assertEquals(TextRange(1), TextFieldValue("250", TextRange(1)).showing("1000").selection)
        assertEquals(TextRange(1), TextFieldValue("250", TextRange(2)).showing("5").selection)
        assertEquals(TextRange(0, 2), TextFieldValue("250", TextRange(0, 2)).showing("1000").selection)
        // Typing is not a value from outside.
        val typed = TextFieldValue("12", TextRange(1))
        assertEquals(typed, typed.showing("12"))
    }
}
