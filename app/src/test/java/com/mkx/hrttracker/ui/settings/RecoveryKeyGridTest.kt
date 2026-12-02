package com.mkx.hrttracker.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class RecoveryKeyGridTest {
    @Test
    fun grid_twoGroupsALine() {
        assertEquals("K7QM 3XRT\n9F2B HW4D", recoveryKeyGrid("K7QM3XRT9F2BHW4D").text)
    }

    @Test
    fun cursor_standsWhereTypingGoes_andTapsMapBack() {
        val grid = recoveryKeyGrid("K7QM3XRT".padEnd(16)).text
        val offsets = RecoveryKeyGridOffsets(symbolCount = 8, gridLength = grid.length)
        // After a group: the next group's first slot, past the space or the line break.
        assertEquals(5, offsets.originalToTransformed(4))
        assertEquals(10, offsets.originalToTransformed(8))
        assertEquals(3, offsets.originalToTransformed(3))
        // A tap on an empty slot lands after what was typed.
        assertEquals(8, offsets.transformedToOriginal(15))
        assertEquals(4, offsets.transformedToOriginal(5))
        assertEquals(8, offsets.transformedToOriginal(9))
        // Full: the end of the grid.
        assertEquals(19, RecoveryKeyGridOffsets(16, 19).originalToTransformed(16))
    }

    @Test
    fun wrongGroups_onlyTheOnesThatDiffer() {
        assertEquals(setOf(3), recoveryKeyWrongGroups("K7QM3XRT9F2BHW4E", "K7QM3XRT9F2BHW4D"))
    }
}
