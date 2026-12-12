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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** The patch sheet's bottom row for every saved status, with and without something unsaved, and how its buttons share the row. */
class PatchSheetRowTest {
    private val at = Instant.parse("2026-12-09T08:00:00Z")
    private val later = at.plusSeconds(3_600)

    // At rest: each its label, the last action filled.
    private fun rest(vararg buttons: PatchSheetButton) =
        buttons.map { PatchRowSlot(it, filled = it != DELETE && it == buttons.last()) }

    // With Save: Save filled, half the row; the rest share the other half, as icons when two.
    private fun withSave(vararg buttons: PatchSheetButton) =
        buttons.map { PatchRowSlot(it, iconOnly = buttons.size > 1, share = 0.5f / buttons.size) } +
            PatchRowSlot(SAVE, filled = true, share = 0.5f)

    @Test
    fun wornShowsDeleteAndRemoveNow_withSaveBothAsIcons() {
        val wearing = PatchStatus.Wearing(at)
        assertEquals(
            listOf(PatchRowSlot(DELETE), PatchRowSlot(REMOVE_NOW, filled = true)),
            patchSheetRow(wearing, unsaved = false),
        )
        assertEquals(rest(DELETE, REMOVE_NOW), patchSheetRow(PatchStatus.Wearing(null), unsaved = false))
        // Its wear time edited: Delete and Remove now as two icons, a quarter each, then Save.
        assertEquals(
            listOf(
                PatchRowSlot(DELETE, iconOnly = true, share = 0.25f),
                PatchRowSlot(REMOVE_NOW, iconOnly = true, share = 0.25f),
                PatchRowSlot(SAVE, filled = true, share = 0.5f),
            ),
            patchSheetRow(wearing, unsaved = true, draft = PatchStatus.Wearing(later)),
        )
        assertEquals(withSave(DELETE, REMOVE_NOW), patchSheetRow(PatchStatus.Wearing(null), unsaved = true))
    }

    @Test
    fun aPatchLoggedAheadOfTimeHasNoRemoveNow() {
        val wearing = PatchStatus.Wearing(at)
        assertEquals(rest(DELETE), patchSheetRow(wearing, unsaved = false, started = false))
        assertEquals(withSave(DELETE), patchSheetRow(wearing, unsaved = true, started = false))
        // Once it came off it has started: the flag changes nothing there.
        val auto = PatchStatus.RemovedAutomatically(at)
        assertEquals(patchSheetRow(auto, unsaved = false), patchSheetRow(auto, unsaved = false, started = false))
        // Delete is never alone on it: Save stays, with nothing unsaved too.
        assertTrue(patchSheetShowsSave(wearing, unsaved = false, started = false))
        assertFalse(patchSheetShowsSave(wearing, unsaved = false, started = true))
        assertFalse(patchSheetShowsSave(auto, unsaved = false, started = false))
        // Nor on a legacy patch its "Remove patch" record ended, which has no action either.
        val byRecord = PatchStatus.RemovedManually(at, legacyRemovalRecordUuid = java.util.UUID.randomUUID())
        assertTrue(patchSheetShowsSave(byRecord, unsaved = false, started = true))
        assertEquals(withSave(DELETE), patchSheetRow(byRecord, unsaved = true))
        assertFalse(patchSheetShowsSave(PatchStatus.RemovedManually(at, null), unsaved = false, started = true))
        assertTrue(patchSheetShowsSave(auto, unsaved = true, started = true))
    }

    @Test
    fun removedAutomaticallyShowsConfirmOnlyAtRest() {
        val auto = PatchStatus.RemovedAutomatically(at)
        // At rest: Delete and Still wearing it as icons, Confirm filled at half the row.
        assertEquals(
            listOf(
                PatchRowSlot(DELETE, iconOnly = true, share = 0.25f),
                PatchRowSlot(STILL_WEARING, iconOnly = true, share = 0.25f),
                PatchRowSlot(CONFIRM, filled = true, share = 0.5f),
            ),
            patchSheetRow(auto, unsaved = false),
        )
        // An unsaved edit of the same kind, as a patch removed by hand: Delete and Still wearing it
        // as icons beside Save, no Confirm.
        assertEquals(withSave(DELETE, STILL_WEARING), patchSheetRow(auto, unsaved = true))
        assertEquals(withSave(DELETE, STILL_WEARING), patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedAutomatically(later)))
        // A draft of another kind: Delete with its label, and Save, halves.
        val deleteAndSave = listOf(PatchRowSlot(DELETE, share = 0.5f), PatchRowSlot(SAVE, filled = true, share = 0.5f))
        assertEquals(deleteAndSave, patchSheetRow(auto, unsaved = true, draft = PatchStatus.Wearing(null)))
        assertEquals(deleteAndSave, patchSheetRow(auto, unsaved = true, draft = PatchStatus.RemovedManually(later, null)))
    }

    @Test
    fun removedByHandShowsStillWearingIt_withSaveAsItsIcon() {
        val manual = PatchStatus.RemovedManually(at, null)
        assertEquals(rest(DELETE, STILL_WEARING), patchSheetRow(manual, unsaved = false))
        assertEquals(
            withSave(DELETE, STILL_WEARING),
            patchSheetRow(manual, unsaved = true, draft = PatchStatus.RemovedManually(later, null)),
        )
    }

    @Test
    fun aLegacyPatchEndedByItsRecordShowsDeleteAlone() {
        val legacyEnded = PatchStatus.RemovedManually(at, UUID(0, 1))
        // Tonal, its label, the whole row.
        assertEquals(listOf(PatchRowSlot(DELETE)), patchSheetRow(legacyEnded, unsaved = false))
        assertEquals(withSave(DELETE), patchSheetRow(legacyEnded, unsaved = true))
    }

    @Test
    fun aDraftOfAnotherKindLeavesDeleteAndSave() {
        val wearing = PatchStatus.Wearing(at)
        val auto = PatchStatus.RemovedAutomatically(at)
        val manual = PatchStatus.RemovedManually(at, null)
        // Remove automatically turned on past its wear time: the status row reads Automatically
        // removed, so no Remove now beside Save.
        assertEquals(withSave(DELETE), patchSheetRow(wearing, unsaved = true, draft = auto))
        assertEquals(withSave(DELETE), patchSheetRow(manual, unsaved = true, draft = wearing))
        // Delete keeps its label.
        assertEquals(false, patchSheetRow(manual, unsaved = true, draft = wearing).first().iconOnly)
    }

    @Test
    fun aDraftOfAnotherKindTurnsTheFilledActionIntoSave() {
        val legacyWorn = PatchStatus.Wearing(null)
        val endedByRecord = PatchStatus.RemovedManually(later, UUID(0, 1))
        // A legacy patch's start moved back across a "Remove patch" record: Remove now becomes Save.
        assertEquals(REMOVE_NOW, patchSaveReplaces(legacyWorn, unsaved = true, draft = endedByRecord))
        assertEquals(STILL_WEARING, patchSaveReplaces(PatchStatus.RemovedManually(at, null), unsaved = true, draft = legacyWorn))
        assertEquals(CONFIRM, patchSaveReplaces(PatchStatus.RemovedAutomatically(at), unsaved = true, draft = legacyWorn))
        // The same kind: Save grows in beside the action.
        assertEquals(null, patchSaveReplaces(legacyWorn, unsaved = true, draft = PatchStatus.Wearing(later)))
        // Nothing filled at rest: Save already stands beside Delete.
        assertEquals(null, patchSaveReplaces(endedByRecord, unsaved = true, draft = legacyWorn))
        assertEquals(null, patchSaveReplaces(PatchStatus.Wearing(at), unsaved = true, draft = endedByRecord, started = false))
    }

    @Test
    fun sharesAddUpToTheRow() {
        // 328 wide, gaps of 8: Save half of it, the gap before it split between the halves.
        assertEquals(160f, patchSlotWidth(0.5f, width = 328f, gap = 8f))
        // Two quarters and their gap make the other half.
        assertEquals(76f, patchSlotWidth(0.25f, width = 328f, gap = 8f))
        assertEquals(328f, 2 * 76f + 8f + 8f + 160f)
        assertEquals(328f, patchSlotWidth(1f, width = 328f, gap = 8f))
    }

    // Widths in dp, as at font scale 1: the gap 12, Delete 70 with its label, Remove now 113.
    private fun fit(space: Float, action: Float = 113f) =
        patchRowFit(space = space, gap = 12f, deleteWidth = 70f, actionWidths = listOf(action))

    @Test
    fun theFirstStepThatShowsTheLabelInFullWins() {
        // Delete and the action share 2 x 113: as wide as each other.
        assertEquals(EVEN, fit(space = 12f + 2 * 113f))
        assertEquals(EVEN, fit(space = 412f - 48f))
        // 1 short of that: Delete at its own width, the action takes the rest.
        assertEquals(NARROW_DELETE, fit(space = 12f + 2 * 113f - 1f))
        assertEquals(NARROW_DELETE, fit(space = 12f + 70f + 113f))
        // Then Delete as its icon, the label cut short only if even that is too narrow.
        assertEquals(ICON_DELETE, fit(space = 12f + 70f + 113f - 1f))
        assertEquals(ICON_DELETE, fit(space = 0f))
    }

    // Delete | Still wearing it | Confirm: Still wearing it 150, Confirm 100.
    private fun fitThree(space: Float) =
        patchRowFit(space = space, gap = 12f, deleteWidth = 70f, actionWidths = listOf(150f, 100f))

    @Test
    fun threeButtonsGiveDeleteItsIconFirst() {
        // Three of 150 and two gaps.
        assertEquals(EVEN, fitThree(space = 3 * 150f + 2 * 12f))
        assertEquals(NARROW_DELETE, fitThree(space = 3 * 150f + 2 * 12f - 1f))
        assertEquals(NARROW_DELETE, fitThree(space = 70f + 150f + 100f + 2 * 12f))
        // Then Delete as its icon, before any label is cut.
        assertEquals(ICON_DELETE, fitThree(space = 70f + 150f + 100f + 2 * 12f - 1f))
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
