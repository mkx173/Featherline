package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Test

class PatchWearTextTest {
    @Test
    fun `days typed become hours, and blank or non-positive is until removed`() {
        assertEquals(84.0, patchWearHoursFromDaysText("3.5"))
        assertEquals(84.0, patchWearHoursFromDaysText(" 3,5 "))
        assertEquals(168.0, patchWearHoursFromDaysText("7"))
        assertEquals(72.0, patchWearHoursFromDaysText("3."))
        assertEquals(null, patchWearHoursFromDaysText(""))
        assertEquals(null, patchWearHoursFromDaysText("0"))
        assertEquals(null, patchWearHoursFromDaysText("."))
    }

    @Test
    fun `hours show as days without trailing zeros`() {
        assertEquals("3.5", patchWearDaysText(84.0))
        assertEquals("7", patchWearDaysText(168.0))
        assertEquals("3.33", patchWearDaysText(80.0))
    }
}
