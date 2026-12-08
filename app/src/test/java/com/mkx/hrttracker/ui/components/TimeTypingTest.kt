package com.mkx.hrttracker.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class TimeTypingTest {
    private fun field(text: String, cursor: Int) = TextFieldValue(text, TextRange(cursor))

    private fun typeAt(
        old: TextFieldValue,
        typed: String,
        firstDigitMax: Int = 2,
        placeholder: String = "00",
        typedMask: Int = 0,
    ): TimeOvertypeResult = overtypeTimeDigits(
        oldText = old.text,
        oldSelection = old.selection,
        replacedRange = old.selection,
        insertedText = typed,
        firstDigitMax = firstDigitMax,
        placeholder = placeholder,
        typedMask = typedMask,
    )

    private fun deleteRange(
        old: TextFieldValue,
        range: TextRange,
        firstDigitMax: Int = 2,
        placeholder: String = "09",
        typedMask: Int = 0b11,
    ): TimeOvertypeResult = overtypeTimeDigits(
        oldText = old.text,
        oldSelection = old.selection,
        replacedRange = range,
        insertedText = "",
        firstDigitMax = firstDigitMax,
        placeholder = placeholder,
        typedMask = typedMask,
    )

    // A digit replaces the one after the cursor, and the cursor moves on.
    @Test
    fun digits_overtypeInPlace() {
        val afterOne = typeAt(field("07", 0), "1")
        assertEquals(field("17", 1), afterOne.value)
        assertEquals(0b01, afterOne.typedMask)
        val afterTwo = typeAt(afterOne.value, "4", typedMask = afterOne.typedMask)
        assertEquals(field("14", 2), afterTwo.value)
        assertEquals("", afterTwo.carry)
        assertEquals(0b11, afterTwo.typedMask)
    }

    // A first digit that can't start a valid value becomes 0 and that digit: 7 hours, 8 minutes.
    @Test
    fun aFirstDigitPastTheMost_becomesZeroAndIt() {
        assertEquals(field("07", 2), typeAt(field("12", 0), "7", firstDigitMax = 2).value)
        assertEquals(field("08", 2), typeAt(field("30", 0), "8", firstDigitMax = 5).value)
    }

    // Backspace puts back the digit the field started with, before the cursor, and steps back;
    // forward delete puts back the one after it while preserving the typed state of the other slot.
    @Test
    fun deleting_putsBackTheStartingDigit_andKeepsOtherDigitTypedMask() {
        val back = deleteRange(field("14", 2), TextRange(1, 2), placeholder = "09", typedMask = 0b11)
        assertEquals(field("19", 1), back.value)
        assertEquals(0b01, back.typedMask)

        val backAgain = deleteRange(back.value, TextRange(0, 1), placeholder = "09", typedMask = back.typedMask)
        assertEquals(field("09", 0), backAgain.value)
        assertEquals(0, backAgain.typedMask)

        val forward = deleteRange(field("14", 0), TextRange(0, 1), placeholder = "09", typedMask = 0b11)
        assertEquals(field("04", 0), forward.value)
        assertEquals(0b10, forward.typedMask)

        // Backspace at cursor 1 after typing both digits restores slot 0 while keeping slot 1 typed.
        val backFirst = deleteRange(field("14", 1), TextRange(0, 1), placeholder = "09", typedMask = 0b11)
        assertEquals(field("04", 0), backFirst.value)
        assertEquals(0b10, backFirst.typedMask)
    }

    // A single digit typed past the end carries on to the next field; multi-character pastes and
    // inputs containing separators (such as "1:05" or "1430") are rejected intact.
    @Test
    fun digitsPastTheEnd_carryOn_andPastedStrings_areRejectedIntact() {
        val full = typeAt(field("14", 2), "3")
        assertEquals(field("14", 2), full.value)
        assertEquals("3", full.carry)

        val pastedWithColon = typeAt(field("08", 0), "1:05", placeholder = "08")
        assertEquals(field("08", 0), pastedWithColon.value)
        assertEquals("", pastedWithColon.carry)
        assertEquals(0, pastedWithColon.typedMask)

        val pastedDigits = typeAt(field("08", 0), "1430", placeholder = "08")
        assertEquals(field("08", 0), pastedDigits.value)
        assertEquals("", pastedDigits.carry)
        assertEquals(0, pastedDigits.typedMask)

        val pastedTwoDigits = typeAt(field("08", 0), "14", placeholder = "08")
        assertEquals(field("08", 0), pastedTwoDigits.value)
        assertEquals("", pastedTwoDigits.carry)
        assertEquals(0, pastedTwoDigits.typedMask)
    }

    // Semantics ACTION_SET_TEXT replaces the full range while the prior selection was collapsed.
    @Test
    fun setText_replacesFullField() {
        val twoDigits = overtypeTimeDigits(
            oldText = "09",
            oldSelection = TextRange(0),
            replacedRange = TextRange(0, 2),
            insertedText = "15",
            firstDigitMax = 2,
            placeholder = "09",
        )
        assertEquals(field("15", 2), twoDigits.value)
        assertEquals(0b11, twoDigits.typedMask)

        val oneSmallDigit = overtypeTimeDigits(
            oldText = "09",
            oldSelection = TextRange(0),
            replacedRange = TextRange(0, 2),
            insertedText = "1",
            firstDigitMax = 2,
            placeholder = "09",
        )
        assertEquals(field("01", 2), oneSmallDigit.value)
        assertEquals(0b11, oneSmallDigit.typedMask)

        val oneLargeDigit = overtypeTimeDigits(
            oldText = "12",
            oldSelection = TextRange(0),
            replacedRange = TextRange(0, 2),
            insertedText = "9",
            firstDigitMax = 2,
            placeholder = "09",
        )
        assertEquals(field("09", 2), oneLargeDigit.value)
        assertEquals(0b11, oneLargeDigit.typedMask)

        val cleared = overtypeTimeDigits(
            oldText = "15",
            oldSelection = TextRange(2),
            replacedRange = TextRange(0, 2),
            insertedText = "",
            firstDigitMax = 2,
            placeholder = "09",
            typedMask = 0b11,
        )
        assertEquals(field("09", 0), cleared.value)
        assertEquals(0, cleared.typedMask)

        val rejectedSeparator = overtypeTimeDigits(
            oldText = "08",
            oldSelection = TextRange(0),
            replacedRange = TextRange(0, 2),
            insertedText = "1:05",
            firstDigitMax = 2,
            placeholder = "08",
        )
        assertEquals(field("08", 0), rejectedSeparator.value)
        assertEquals("", rejectedSeparator.carry)
        assertEquals(0, rejectedSeparator.typedMask)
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
