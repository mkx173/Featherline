package com.mkx.hrttracker.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class TimeTypingTest {
    /** What a text field hands over when [typed] goes in at [old]'s cursor. */
    private fun type(old: TextFieldValue, typed: String): TextFieldValue {
        val at = old.selection.min
        return TextFieldValue(old.text.substring(0, at) + typed + old.text.substring(at), TextRange(at + typed.length))
    }

    private fun field(text: String, cursor: Int) = TextFieldValue(text, TextRange(cursor))

    // A digit replaces the one after the cursor, and the cursor moves on.
    @Test
    fun digits_overtypeInPlace() {
        val (afterOne, _) = overtypeTimeDigits(field("07", 0), type(field("07", 0), "1"), firstDigitMax = 2, placeholder = "00")
        assertEquals(field("17", 1), afterOne)
        val (afterTwo, carry) = overtypeTimeDigits(afterOne, type(afterOne, "4"), firstDigitMax = 2, placeholder = "00")
        assertEquals(field("14", 2), afterTwo)
        assertEquals("", carry)
    }

    // A first digit that can't start a valid value becomes 0 and that digit: 7 hours, 8 minutes.
    @Test
    fun aFirstDigitPastTheMost_becomesZeroAndIt() {
        assertEquals(field("07", 2), overtypeTimeDigits(field("12", 0), type(field("12", 0), "7"), firstDigitMax = 2, placeholder = "00").first)
        assertEquals(field("08", 2), overtypeTimeDigits(field("30", 0), type(field("30", 0), "8"), firstDigitMax = 5, placeholder = "00").first)
    }

    // Backspace puts back the digit the field started with, before the cursor, and steps back;
    // forward delete puts back the one after it.
    @Test
    fun deleting_putsBackTheStartingDigit() {
        val (back, _) = overtypeTimeDigits(field("14", 2), TextFieldValue("1", TextRange(1)), firstDigitMax = 2, placeholder = "09")
        assertEquals(field("19", 1), back)
        val (backAgain, _) = overtypeTimeDigits(back, TextFieldValue("9", TextRange(0)), firstDigitMax = 2, placeholder = "09")
        assertEquals(field("09", 0), backAgain)
        val (forward, _) = overtypeTimeDigits(field("14", 0), TextFieldValue("4", TextRange(0)), firstDigitMax = 2, placeholder = "09")
        assertEquals(field("04", 0), forward)
    }

    // What doesn't fit, typed at the end or pasted, comes back for the next field.
    @Test
    fun digitsPastTheEnd_carryOn() {
        val (full, carry) = overtypeTimeDigits(field("14", 2), type(field("14", 2), "3"), firstDigitMax = 2, placeholder = "00")
        assertEquals(field("14", 2), full)
        assertEquals("3", carry)

        val (pasted, rest) = overtypeTimeDigits(field("00", 0), type(field("00", 0), "1430"), firstDigitMax = 2, placeholder = "00")
        assertEquals(field("14", 2), pasted)
        assertEquals("30", rest)
    }

    @Test
    fun typedFields_makeAClockTime() {
        assertEquals(LocalTime.of(0, 5), typedClockTime("12", "05", is24Hour = false, isPm = false))
        assertEquals(LocalTime.of(12, 5), typedClockTime("12", "05", is24Hour = false, isPm = true))
        assertEquals(LocalTime.of(19, 30), typedClockTime("07", "30", is24Hour = false, isPm = true))
    }

    // A typed time off the clock is refused, not rounded to one: 29 hours, 75 minutes, and in
    // 12-hour time 0 and 13.
    @Test
    fun aTimeOffTheClock_isNotValid() {
        assertEquals(false, isValidTypedTime("29", "30", is24Hour = true))
        assertEquals(false, isValidTypedTime("09", "75", is24Hour = true))
        assertEquals(false, isValidTypedTime("00", "30", is24Hour = false))
        assertEquals(false, isValidTypedTime("13", "30", is24Hour = false))
        assertEquals(true, isValidTypedTime("00", "00", is24Hour = true))
        assertEquals(true, isValidTypedTime("23", "59", is24Hour = true))
        assertEquals(true, isValidTypedTime("12", "05", is24Hour = false))
    }
}
