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
    fun afterItCameOffByItsWearTimeStillWearingItGivesWayToSave() {
        val auto = PatchStatus.RemovedAutomatically(at)
        // At rest, three: Still wearing it between Delete and Confirm.
        assertEquals(listOf(DELETE, STILL_WEARING, CONFIRM), patchSheetRow(auto, unsaved = false))
        // Something unsaved of the same kind: Still wearing it leaves as Save comes, never four.
        assertEquals(listOf(DELETE, CONFIRM, SAVE), patchSheetRow(auto, unsaved = true))
        assertEquals(
            listOf(DELETE, CONFIRM, SAVE),
            patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedAutomatically(at.plusSeconds(60))),
        )
        // Another kind: Delete and Save.
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(auto, unsaved = true, draft = PatchStatus.Wearing(null)))
        assertEquals(listOf(DELETE, SAVE), patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedManually(at, null)))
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
        patchRowFit(space = space, gap = 12f, deleteWidth = 94f, actionWidths = listOf(action), saveShown = saveShown)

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

    // Delete | Still wearing it | Confirm: Still wearing it 150, Confirm 100.
    private fun fitThree(space: Float) =
        patchRowFit(space = space, gap = 12f, deleteWidth = 94f, actionWidths = listOf(150f, 100f), saveShown = false)

    @Test
    fun threeButtonsGiveDeleteItsIconFirst() {
        // Three of 150 and two gaps.
        assertEquals(EVEN, fitThree(space = 3 * 150f + 2 * 12f))
        assertEquals(NARROW_DELETE, fitThree(space = 3 * 150f + 2 * 12f - 1f))
        assertEquals(NARROW_DELETE, fitThree(space = 94f + 150f + 100f + 2 * 12f))
        // Then Delete as its icon, before any label is cut.
        assertEquals(ICON_DELETE, fitThree(space = 94f + 150f + 100f + 2 * 12f - 1f))
    }

    @Test
    fun confirmKeepsItsLabelAndStillWearingItIsCutLast() {
        // Halves while both fit in one.
        assertEquals(150f, patchActionSplit(room = 300f, firstWidth = 150f, lastWidth = 100f))
        // Each its label and half the rest.
        assertEquals(155f, patchActionSplit(room = 260f, firstWidth = 150f, lastWidth = 100f))
        assertEquals(150f, patchActionSplit(room = 250f, firstWidth = 150f, lastWidth = 100f))
        // Short of both: Confirm keeps its label, Still wearing it takes the rest.
        assertEquals(140f, patchActionSplit(room = 240f, firstWidth = 150f, lastWidth = 100f))
        assertEquals(0f, patchActionSplit(room = 80f, firstWidth = 150f, lastWidth = 100f))
    }

    @Test
    fun onlyAWornPatchShowsItsWearTimeRow_aRemovedOneIsLabeledRemoved() {
        val auto = PatchStatus.RemovedAutomatically(at)
        val manual = PatchStatus.RemovedManually(at, null)
        val legacyEnded = PatchStatus.RemovedManually(at, UUID(0, 1))
        val wearing = PatchStatus.Wearing(null)
        val wearingUntil = PatchStatus.Wearing(at)

        // Worn: the Remove automatically row, under Wear time.
        assertEquals(true, patchShowsWearTime(wearing, legacy = false))
        assertEquals(true, patchShowsWearTime(wearingUntil, legacy = false))
        assertEquals(PatchSectionLabel.WEAR_TIME, patchSectionLabel(wearing))
        assertEquals(PatchSectionLabel.WEAR_TIME, patchSectionLabel(wearingUntil))
        // A worn legacy patch has no such row, but is not removed.
        assertEquals(false, patchShowsWearTime(wearing, legacy = true))
        // Came off by its wear time: no row (Still wearing it keeps it on), and Removed.
        assertEquals(false, patchShowsWearTime(auto, legacy = false))
        assertEquals(PatchSectionLabel.REMOVED, patchSectionLabel(auto))
        // Taken off by hand, and a legacy patch ended by its record.
        assertEquals(false, patchShowsWearTime(manual, legacy = false))
        assertEquals(PatchSectionLabel.REMOVED, patchSectionLabel(manual))
        assertEquals(false, patchShowsWearTime(legacyEnded, legacy = true))
        assertEquals(PatchSectionLabel.REMOVED, patchSectionLabel(legacyEnded))
    }
}
