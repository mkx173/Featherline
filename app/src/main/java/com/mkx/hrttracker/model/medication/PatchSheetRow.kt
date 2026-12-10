package com.mkx.hrttracker.model.medication

/** A button of the patch sheet's bottom row. */
enum class PatchSheetButton {
    REMOVE_NOW,

    /** Delete; beside an action, [patchRowFit] says how it is drawn. */
    DELETE,

    /** Confirm, after it came off by its wear time: removed by hand at that same instant. */
    CONFIRM,

    /**
     * Still wearing it: back on, worn until removed, after it was taken off by hand or came off by
     * its wear time (there beside Confirm, and only while nothing is unsaved).
     */
    STILL_WEARING,
    SAVE,
}

/**
 * The patch sheet's bottom row, start to end, by the saved record's [status] and whether the sheet
 * holds anything [unsaved]. Save shows only then; at rest an action is the filled button, the
 * others are tonal (Delete alone is tonal too). After it came off by its wear time, Still wearing
 * it sits between Delete and Confirm at rest and leaves as Save comes, so the row never holds four.
 * A legacy patch is never removed automatically: it has no wear time. While the [draft]'s status,
 * what Save would write, is another kind than the saved one, the row holds no action: it would
 * contradict the status row, which shows the draft.
 */
fun patchSheetRow(status: PatchStatus, unsaved: Boolean, draft: PatchStatus = status): List<PatchSheetButton> {
    val actions = if (draft::class != status::class) listOf(PatchSheetButton.DELETE) else when (status) {
        // Remove now on a legacy patch too: it ends that patch alone, under the new rule.
        is PatchStatus.Wearing -> listOf(PatchSheetButton.DELETE, PatchSheetButton.REMOVE_NOW)
        is PatchStatus.RemovedAutomatically -> if (unsaved) {
            listOf(PatchSheetButton.DELETE, PatchSheetButton.CONFIRM)
        } else {
            listOf(PatchSheetButton.DELETE, PatchSheetButton.STILL_WEARING, PatchSheetButton.CONFIRM)
        }
        // A legacy patch's "Remove patch" record ends it, so only that record changes it.
        is PatchStatus.RemovedManually -> if (status.legacyRemovalRecordUuid == null) {
            listOf(PatchSheetButton.DELETE, PatchSheetButton.STILL_WEARING)
        } else {
            listOf(PatchSheetButton.DELETE)
        }
    }
    return if (unsaved) actions + PatchSheetButton.SAVE else actions
}

/** How Delete and the actions beside it share a row: the first step that shows their labels in full. */
enum class PatchRowFit(val deleteLabeled: Boolean) {
    /** Delete as wide as each action. */
    EVEN(deleteLabeled = true),

    /** Delete as wide as its label; the actions take the rest. */
    NARROW_DELETE(deleteLabeled = true),

    /**
     * Delete as its icon alone, the actions take the rest: the most room their labels get, and
     * only here is one cut short with an ellipsis, if they still do not fit ([patchActionSplit]).
     */
    ICON_DELETE(deleteLabeled = false),
}

/**
 * The [PatchRowFit] for [space], the row's width for Delete, the gaps and the actions beside it,
 * one or two, needing [actionWidths] (Save and its gap taken out); [PatchRowFit.EVEN] only
 * without Save. The widths are what each needs to show its label in full. Any one unit, the same
 * throughout.
 */
fun patchRowFit(
    space: Float,
    gap: Float,
    deleteWidth: Float,
    actionWidths: List<Float>,
    saveShown: Boolean,
): PatchRowFit {
    val count = 1 + actionWidths.size
    // Delete and the actions, the gaps between them taken out.
    val buttons = space - gap * (count - 1)
    return when {
        !saveShown && buttons / count >= maxOf(deleteWidth, actionWidths.max()) -> PatchRowFit.EVEN
        buttons - deleteWidth >= actionWidths.sum() -> PatchRowFit.NARROW_DELETE
        else -> PatchRowFit.ICON_DELETE
    }
}

/**
 * How two actions, Still wearing it ([firstWidth]) then Confirm ([lastWidth]), share [room], the
 * gap between them taken out: Still wearing it's width. Halves while each label fits in one;
 * else each as wide as its label, with half of what is left; short of that, Confirm keeps its
 * label and Still wearing it takes the rest, its label ending in an ellipsis.
 */
fun patchActionSplit(room: Float, firstWidth: Float, lastWidth: Float): Float = when {
    room / 2 >= maxOf(firstWidth, lastWidth) -> room / 2
    room >= firstWidth + lastWidth -> firstWidth + (room - firstWidth - lastWidth) / 2
    else -> (room - lastWidth).coerceAtLeast(0f)
}

/** The patch sheet's section label over its status row. */
enum class PatchSectionLabel {
    /** "Wear time": over the Remove automatically row, or while worn. */
    WEAR_TIME,

    /** "Removed": a removed patch with no Remove automatically row. */
    REMOVED,
}

/**
 * Whether the patch sheet shows the Remove automatically row under its status row: not on a
 * legacy patch (it has no wear time), nor once taken off by hand, saved ([status]) or drafted
 * ([draft]: Now or a picked removal time after it came off by its wear time), so the sheet shows
 * what Save would write.
 */
fun patchShowsWearTime(status: PatchStatus, draft: PatchStatus, legacy: Boolean): Boolean =
    !legacy && status !is PatchStatus.RemovedManually && draft !is PatchStatus.RemovedManually

/** "Removed" over a removed patch's status row with no Remove automatically row under it. */
fun patchSectionLabel(status: PatchStatus, draft: PatchStatus, legacy: Boolean): PatchSectionLabel =
    if (status !is PatchStatus.Wearing && !patchShowsWearTime(status, draft, legacy)) {
        PatchSectionLabel.REMOVED
    } else {
        PatchSectionLabel.WEAR_TIME
    }
