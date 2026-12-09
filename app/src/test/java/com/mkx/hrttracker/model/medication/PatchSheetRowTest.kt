package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.model.medication.PatchSheetButton.DELETE
import com.mkx.hrttracker.model.medication.PatchSheetButton.DELETE_ICON
import com.mkx.hrttracker.model.medication.PatchSheetButton.REMOVE_NOW
import com.mkx.hrttracker.model.medication.PatchSheetButton.SAVE
import com.mkx.hrttracker.model.medication.PatchSheetButton.TOOK_IT_OFF_NOW
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** The patch sheet's bottom row for every saved status, with and without something unsaved; the last is filled. */
class PatchSheetRowTest {
    private val at = Instant.parse("2026-12-09T08:00:00Z")

    @Test
    fun eachStatusAndUnsavedGivesItsRow() {
        val rows = mapOf(
            (PatchStatus.Wearing(at) to false) to listOf(REMOVE_NOW),
            (PatchStatus.Wearing(at) to true) to listOf(REMOVE_NOW, SAVE),
            (PatchStatus.Wearing(null) to false) to listOf(REMOVE_NOW),
            (PatchStatus.Wearing(null) to true) to listOf(REMOVE_NOW, SAVE),
            (PatchStatus.RemovedAutomatically(at) to false) to listOf(DELETE, TOOK_IT_OFF_NOW),
            (PatchStatus.RemovedAutomatically(at) to true) to listOf(DELETE_ICON, TOOK_IT_OFF_NOW, SAVE),
            (PatchStatus.RemovedManually(at, null) to false) to listOf(DELETE),
            (PatchStatus.RemovedManually(at, null) to true) to listOf(DELETE, SAVE),
            (PatchStatus.RemovedManually(at, UUID(0, 1)) to false) to listOf(DELETE),
            (PatchStatus.RemovedManually(at, UUID(0, 1)) to true) to listOf(DELETE, SAVE),
        )
        rows.forEach { (case, row) ->
            val (status, unsaved) = case
            assertEquals("$status, unsaved $unsaved", row, patchSheetRow(status, unsaved))
        }
    }

    @Test
    fun theOneActionIsFilledUntilSaveShows() {
        val statuses = listOf(
            PatchStatus.Wearing(at),
            PatchStatus.RemovedAutomatically(at),
            PatchStatus.RemovedManually(at, null),
        )
        statuses.forEach { status ->
            assertEquals(SAVE, patchSheetRow(status, unsaved = true).last())
            assertEquals(false, SAVE in patchSheetRow(status, unsaved = false))
        }
        assertEquals(REMOVE_NOW, patchSheetRow(PatchStatus.Wearing(at), unsaved = false).last())
        assertEquals(TOOK_IT_OFF_NOW, patchSheetRow(PatchStatus.RemovedAutomatically(at), unsaved = false).last())
        assertEquals(DELETE, patchSheetRow(PatchStatus.RemovedManually(at, null), unsaved = false).last())
    }
}
