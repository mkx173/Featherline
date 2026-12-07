package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PatchWearTextTest {
    @Test
    fun `days typed become hours, and what is not a wear time is none`() {
        assertEquals(84.0, patchWearHoursFromDaysText("3.5"))
        assertEquals(84.0, patchWearHoursFromDaysText(" 3,5 "))
        assertEquals(168.0, patchWearHoursFromDaysText("7"))
        assertEquals(72.0, patchWearHoursFromDaysText("3."))
        // Blank, zero, a mistyped number, and days that overflow as hours.
        listOf("", "0", ".", "3..5", "-1", "1e308").forEach { text ->
            assertEquals(text, null, patchWearHoursFromDaysText(text))
        }
    }

    @Test
    fun `the field is valid when blank or a wear time, and Save refuses the rest`() {
        assertTrue(PatchWearDraft().isValid)
        assertTrue(PatchWearDraft().typed("  ").isValid)
        assertTrue(PatchWearDraft().typed("3,5").isValid)
        listOf("0", ".", "3..5", "-1", "1e308").forEach { text ->
            assertFalse(text, PatchWearDraft().typed(text).isValid)
        }
    }

    @Test
    fun `a stored value the field rounds is saved as stored until the text changes`() {
        // 80 h shows as 3.33 days, which typed is 79.92 h.
        val draft = PatchWearDraft.of(80.0)
        assertEquals("3.33", draft.daysText)
        assertEquals(80.0, draft.hours)
        assertEquals(84.0, draft.typed("3.5").hours)
        assertEquals(null, draft.typed("").hours)
        assertEquals(null, PatchWearDraft.of(null).hours)
    }

    @Test
    fun `hours show as days without trailing zeros`() {
        assertEquals("3.5", patchWearDaysText(84.0))
        assertEquals("7", patchWearDaysText(168.0))
        assertEquals("3.33", patchWearDaysText(80.0))
    }
}
