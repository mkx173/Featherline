package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.model.medication.PatchSheetButton.DELETE
import com.mkx.hrttracker.model.medication.PatchSheetButton.REMOVE_NOW
import com.mkx.hrttracker.model.medication.PatchSheetButton.SAVE
import com.mkx.hrttracker.model.medication.PatchSheetButton.STILL_WEARING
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
        // Each status: the row at rest.
        val rows = mapOf(
            PatchStatus.Wearing(at) to listOf(DELETE, REMOVE_NOW),
            PatchStatus.Wearing(null) to listOf(DELETE, REMOVE_NOW),
            PatchStatus.RemovedAutomatically(at) to listOf(DELETE, TOOK_IT_OFF_NOW),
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
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(auto, unsaved = true, draft = PatchStatus.Wearing(null)))
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(manual, unsaved = true, draft = wearing))
        // The same kind, its time edited: the row as it was.
        assertEquals(
            listOf(DELETE, STILL_WEARING, SAVE),
            patchSheetRow(manual, unsaved = true, draft = PatchStatus.RemovedManually(later, null)),
        )
        assertEquals(listOf(DELETE, REMOVE_NOW, SAVE), patchSheetRow(wearing, unsaved = true, draft = PatchStatus.Wearing(later)))
        assertEquals(
            listOf(DELETE, TOOK_IT_OFF_NOW, SAVE),
            patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedAutomatically(later)),
        )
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
