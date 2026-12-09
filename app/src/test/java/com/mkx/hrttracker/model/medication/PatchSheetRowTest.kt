package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.model.medication.PatchSheetButton.DELETE
import com.mkx.hrttracker.model.medication.PatchSheetButton.REMOVE_NOW
import com.mkx.hrttracker.model.medication.PatchSheetButton.SAVE
import com.mkx.hrttracker.model.medication.PatchSheetButton.TOOK_IT_OFF_NOW
import com.mkx.hrttracker.model.medication.PatchSplitFit.EVEN
import com.mkx.hrttracker.model.medication.PatchSplitFit.ICON_DELETE
import com.mkx.hrttracker.model.medication.PatchSplitFit.MOST_ROOM
import com.mkx.hrttracker.model.medication.PatchSplitFit.NARROW_DELETE
import com.mkx.hrttracker.model.medication.PatchSplitFit.NO_CHECK_ICON
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** The patch sheet's bottom row for every saved status, with and without something unsaved, and how its split button fits. */
class PatchSheetRowTest {
    private val at = Instant.parse("2026-12-09T08:00:00Z")

    @Test
    fun eachStatusAndUnsavedGivesItsRow() {
        val rows = mapOf(
            (PatchStatus.Wearing(at) to false) to listOf(DELETE, REMOVE_NOW),
            (PatchStatus.Wearing(at) to true) to listOf(DELETE, REMOVE_NOW, SAVE),
            (PatchStatus.Wearing(null) to false) to listOf(DELETE, REMOVE_NOW),
            (PatchStatus.Wearing(null) to true) to listOf(DELETE, REMOVE_NOW, SAVE),
            (PatchStatus.RemovedAutomatically(at) to false) to listOf(DELETE, TOOK_IT_OFF_NOW),
            (PatchStatus.RemovedAutomatically(at) to true) to listOf(DELETE, TOOK_IT_OFF_NOW, SAVE),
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

    // Widths in dp, as at font scale 1: the gap 12, the split's spacing and chevron 2 + 48, Delete
    // 94 with its label, Took it off now 149 with its check icon and 123 without.
    private fun fit(space: Float, saveShown: Boolean = false, leading: Float = 149f, leadingWithoutIcon: Float = 123f) =
        patchSplitFit(
            space = space,
            gap = 12f,
            splitTrailing = 50f,
            deleteIconWidth = 48f,
            deleteWidth = 94f,
            leadingWidth = leading,
            leadingWidthWithoutIcon = leadingWithoutIcon,
            saveShown = saveShown,
        )

    @Test
    fun theFirstStepThatShowsTheLabelInFullWins() {
        // Delete and the leading part share 2 × 149: as wide as each other.
        assertEquals(EVEN, fit(space = 12f + 50f + 2 * 149f))
        assertEquals(EVEN, fit(space = 412f - 48f))
        // 1 short of that: Delete at its own width, the leading part takes the rest.
        assertEquals(NARROW_DELETE, fit(space = 12f + 50f + 2 * 149f - 1f))
        assertEquals(NARROW_DELETE, fit(space = 12f + 50f + 94f + 149f))
        // Then without the check icon.
        assertEquals(NO_CHECK_ICON, fit(space = 12f + 50f + 94f + 149f - 1f))
        assertEquals(NO_CHECK_ICON, fit(space = 12f + 50f + 94f + 123f))
        // Then Delete as its icon, the check icon back.
        assertEquals(ICON_DELETE, fit(space = 12f + 50f + 94f + 123f - 1f))
        assertEquals(ICON_DELETE, fit(space = 12f + 50f + 48f + 149f))
        // Then both icons off, the label cut short only if even that is too narrow.
        assertEquals(MOST_ROOM, fit(space = 12f + 50f + 48f + 149f - 1f))
        assertEquals(MOST_ROOM, fit(space = 0f))
    }

    @Test
    fun aLongLabelSkipsTheStepsItDoesNotFit() {
        // The icon alone saves more than Delete's label is wide: Delete becomes an icon first.
        assertEquals(ICON_DELETE, fit(space = 12f + 50f + 240f, leading = 190f, leadingWithoutIcon = 160f))
        // A short label (Simplified Chinese) fits evenly where English does not.
        assertEquals(EVEN, fit(space = 360f - 48f, leading = 112f, leadingWithoutIcon = 86f))
        assertEquals(NARROW_DELETE, fit(space = 360f - 48f))
    }

    @Test
    fun withSaveShownDeleteIsNeverAsWideAsTheLeadingPart() {
        // Room for even, but Save is shown: step 1 is left out.
        assertEquals(EVEN, fit(space = 400f))
        assertEquals(NARROW_DELETE, fit(space = 400f, saveShown = true))
        assertEquals(NO_CHECK_ICON, fit(space = 12f + 50f + 94f + 123f, saveShown = true))
        assertEquals(ICON_DELETE, fit(space = 12f + 50f + 48f + 149f, saveShown = true))
        assertEquals(MOST_ROOM, fit(space = 100f, saveShown = true))
        // 360dp with Save: Delete as its icon, and the label in full without its check icon.
        assertEquals(MOST_ROOM, fit(space = 312f - 12f - 62f, saveShown = true, leading = 142f, leadingWithoutIcon = 116f))
    }
}
