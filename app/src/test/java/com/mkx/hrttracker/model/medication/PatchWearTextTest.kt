package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PatchWearTextTest {
    @Test
    fun `the switch keeps the picked time while off`() {
        val off = PatchWearDraft.of(168.0).switched(false)
        assertNull(off.hours)
        assertEquals(168.0, off.switched(true).hours)
        assertNull(PatchWearDraft.of(null).hours)
        assertEquals(PATCH_WEAR_DEFAULT_HOURS, PatchWearDraft.of(null).switched(true).hours)
        assertEquals(36.0, PatchWearDraft().picked(36.0).hours)
    }

    @Test
    fun `on with nothing picked starts at the given default, a picked time stays`() {
        val day = TESTOSTERONE_PATCH_WEAR_DEFAULT_HOURS
        assertEquals(day, PatchWearDraft().switched(true, day).hours)
        // Still only a default after off and on again.
        assertEquals(day, PatchWearDraft().switched(true, 84.0).switched(false).switched(true, day).hours)
        assertEquals(168.0, PatchWearDraft.of(168.0).switched(false).switched(true, day).hours)
        assertEquals(36.0, PatchWearDraft().picked(36.0).switched(false).switched(true, day).hours)
    }

    @Test
    fun `hours split into days and hours, rounded to the hour`() {
        assertEquals(3 to 12, patchWearDaysAndHours(84.0))
        assertEquals(7 to 0, patchWearDaysAndHours(168.0))
        assertEquals(3 to 8, patchWearDaysAndHours(79.92))
        assertEquals(1 to 0, patchWearDaysAndHours(23.6))
        // Off the picker's range shows as it is; the wheels fit it.
        assertEquals(20 to 20, patchWearDaysAndHours(500.0))
        assertEquals(10 to 0, patchWearPickerDaysAndHours(500.0))
        assertEquals(0 to 1, patchWearPickerDaysAndHours(0.2))
    }
}
