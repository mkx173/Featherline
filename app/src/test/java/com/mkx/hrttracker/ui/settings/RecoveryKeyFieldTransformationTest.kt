package com.mkx.hrttracker.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.insert
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Test

class RecoveryKeyFieldTransformationTest {
    @Test
    fun output_groupsSymbolsInFours() {
        assertEquals("K7QM-3XRT-9F2B-HW4D", shown("K7QM3XRT9F2BHW4D"))
        assertEquals("K7QM-3", shown("K7QM3"))
        assertEquals("K7QM", shown("K7QM"))
        assertEquals("", shown(""))
    }

    @Test
    fun input_foldsOnlyWhatWasTyped_andTheCursorStaysAfterIt() {
        val state = TextFieldState("K7QM3", TextRange(2))
        state.edit {
            // A lowercase o (read as 0) and a space, typed in the middle.
            insert(2, "o ")
            selection = TextRange(4)
            with(RecoveryKeyInputTransformation) { transformInput() }
        }
        assertEquals("K70QM3", state.text.toString())
        assertEquals(TextRange(3), state.selection)
    }

    @Test
    fun input_keeps16_aSymbolTypedIntoAFullKeyReplacesTheOneAfterTheCursor() {
        val state = TextFieldState("ABCDEFGHJKMNPQRS", TextRange(4))
        state.edit {
            insert(4, "z")
            selection = TextRange(5)
            with(RecoveryKeyInputTransformation) { transformInput() }
        }
        assertEquals("ABCDZFGHJKMNPQRS", state.text.toString())
        assertEquals(TextRange(5), state.selection)

        // At the end, nothing goes in.
        state.edit {
            insert(16, "X")
            selection = TextRange(17)
            with(RecoveryKeyInputTransformation) { transformInput() }
        }
        assertEquals("ABCDZFGHJKMNPQRS", state.text.toString())
        assertEquals(TextRange(16), state.selection)

        // Several at once near the end: the symbols after are replaced, then what went in is cut.
        state.edit {
            insert(14, "xy-z")
            selection = TextRange(18)
            with(RecoveryKeyInputTransformation) { transformInput() }
        }
        assertEquals("ABCDZFGHJKMNPQXY", state.text.toString())
        assertEquals(TextRange(16), state.selection)
    }

    private fun shown(text: String): String {
        val state = TextFieldState(text)
        state.edit { with(RecoveryKeyOutputTransformation) { transformOutput() } }
        return state.text.toString()
    }
}
