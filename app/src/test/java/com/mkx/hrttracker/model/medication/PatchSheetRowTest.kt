package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.model.medication.PatchRowFit.EVEN
import com.mkx.hrttracker.model.medication.PatchRowFit.ICON_DELETE
import com.mkx.hrttracker.model.medication.PatchRowFit.NARROW_DELETE
import com.mkx.hrttracker.model.medication.PatchSheetButton.CONFIRM
import com.mkx.hrttracker.model.medication.PatchSheetButton.DELETE
import com.mkx.hrttracker.model.medication.PatchSheetButton.REMOVE_NOW
import com.mkx.hrttracker.model.medication.PatchSheetButton.SAVE
import com.mkx.hrttracker.model.medication.PatchSheetButton.STILL_WEARING
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** The patch sheet's bottom row for every saved status, with and without something unsaved, and how Delete fits beside its action. */
class PatchSheetRowTest {
    private val at = Instant.parse("2026-12-09T08:00:00Z")

    @Test
    fun eachStatusAndUnsavedGivesItsRow() {
        // Each status: the row at rest.
        val rows = mapOf(
            PatchStatus.Wearing(at) to listOf(DELETE, REMOVE_NOW),
            PatchStatus.Wearing(null) to listOf(DELETE, REMOVE_NOW),
            PatchStatus.RemovedAutomatically(at) to listOf(DELETE, CONFIRM),
            PatchStatus.RemovedManually(at, null) to listOf(DELETE, STILL_WEARING),
            // A legacy patch's "Remove patch" record ended it.
            PatchStatus.RemovedManually(at, UUID(0, 1)) to listOf(DELETE),
        )
        rows.forEach { (status, row) ->
            assertEquals("$status", row, patchSheetRow(status, unsaved = false))
            // Save joins it, last, while something is unsaved.
            assertEquals("$status, unsaved", row + SAVE, patchSheetRow(status, unsaved = true))
        }
    }

    @Test
    fun aDraftOfAnotherKindLeavesDeleteAndSave() {
        val later = at.plusSeconds(3_600)
        val wearing = PatchStatus.Wearing(at)
        val auto = PatchStatus.RemovedAutomatically(at)
        val manual = PatchStatus.RemovedManually(at, null)
        // Remove automatically turned on past its wear time: the status row reads Automatically
        // removed, so no Remove now beside Save.
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(wearing, unsaved = true, draft = auto))
        // After it came off by its wear time: Remove automatically turned off (still wearing it),
        // or Now or a picked time (removed by hand).
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(auto, unsaved = true, draft = PatchStatus.Wearing(null)))
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedManually(later, null)))
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(manual, unsaved = true, draft = wearing))
        // The same kind, its time edited: the row as it was.
        assertEquals(
            listOf(DELETE, STILL_WEARING, SAVE),
            patchSheetRow(manual, unsaved = true, draft = PatchStatus.RemovedManually(later, null)),
        )
        assertEquals(listOf(DELETE, REMOVE_NOW, SAVE), patchSheetRow(wearing, unsaved = true, draft = PatchStatus.Wearing(later)))
        // An edited application date that still leaves it removed automatically.
        assertEquals(
            listOf(DELETE, CONFIRM, SAVE),
            patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedAutomatically(later)),
        )
    }

    // Widths in dp, as at font scale 1: the gap 12, Delete 94 with its label, Remove now 113.
    private fun fit(space: Float, saveShown: Boolean = false, action: Float = 113f) =
        patchRowFit(space = space, gap = 12f, deleteWidth = 94f, actionWidth = action, saveShown = saveShown)

    @Test
    fun theFirstStepThatShowsTheLabelInFullWins() {
        // Delete and the action share 2 × 113: as wide as each other.
        assertEquals(EVEN, fit(space = 12f + 2 * 113f))
        assertEquals(EVEN, fit(space = 412f - 48f))
        // 1 short of that: Delete at its own width, the action takes the rest.
        assertEquals(NARROW_DELETE, fit(space = 12f + 2 * 113f - 1f))
        assertEquals(NARROW_DELETE, fit(space = 12f + 94f + 113f))
        // Then Delete as its icon, the label cut short only if even that is too narrow.
        assertEquals(ICON_DELETE, fit(space = 12f + 94f + 113f - 1f))
        assertEquals(ICON_DELETE, fit(space = 0f))
    }

    @Test
    fun withSaveShownDeleteIsNeverAsWideAsTheAction() {
        // Room for even, but Save is shown: step 1 is left out.
        assertEquals(EVEN, fit(space = 400f))
        assertEquals(NARROW_DELETE, fit(space = 400f, saveShown = true))
        assertEquals(ICON_DELETE, fit(space = 100f, saveShown = true))
    }
}
