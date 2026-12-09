package com.mkx.hrttracker.model.medication

/** A button of the patch sheet's bottom row. */
enum class PatchSheetButton {
    REMOVE_NOW,

    /** Delete; beside an action, [patchRowFit] says how it is drawn. */
    DELETE,

    /** Confirm, after it came off by its wear time: removed by hand at that same instant. */
    CONFIRM,

    /** Still wearing it, on its own: back on after it was taken off by hand. */
    STILL_WEARING,
    SAVE,
}

/**
 * The patch sheet's bottom row, start to end, by the saved record's [status] and whether the sheet
 * holds anything [unsaved]. Save shows only then; at rest an action is the filled button, the
 * others are tonal (Delete alone is tonal too). A legacy patch is never removed automatically: it
 * has no wear time. While the [draft]'s status, what Save would write, is another kind than the
 * saved one, the row holds no action: it would contradict the status row, which shows the draft.
 */
fun patchSheetRow(status: PatchStatus, unsaved: Boolean, draft: PatchStatus = status): List<PatchSheetButton> {
    val actions = if (draft::class != status::class) listOf(PatchSheetButton.DELETE) else when (status) {
        // Remove now on a legacy patch too: it ends that patch alone, under the new rule.
        is PatchStatus.Wearing -> listOf(PatchSheetButton.DELETE, PatchSheetButton.REMOVE_NOW)
        is PatchStatus.RemovedAutomatically -> listOf(PatchSheetButton.DELETE, PatchSheetButton.CONFIRM)
        // A legacy patch's "Remove patch" record ends it, so only that record changes it.
        is PatchStatus.RemovedManually -> if (status.legacyRemovalRecordUuid == null) {
            listOf(PatchSheetButton.DELETE, PatchSheetButton.STILL_WEARING)
        } else {
            listOf(PatchSheetButton.DELETE)
        }
    }
    return if (unsaved) actions + PatchSheetButton.SAVE else actions
}

/** How Delete and the action beside it share a row: the first step that shows the action's label in full. */
enum class PatchRowFit(val deleteLabeled: Boolean) {
    /** Delete as wide as the action. */
    EVEN(deleteLabeled = true),

    /** Delete as wide as its label; the action takes the rest. */
    NARROW_DELETE(deleteLabeled = true),

    /**
     * Delete as its icon alone, the action takes the rest: the most room its label gets, and only
     * here is it cut short with an ellipsis, if it still does not fit.
     */
    ICON_DELETE(deleteLabeled = false),
}

/**
 * The [PatchRowFit] for [space], the row's width for Delete, the gap after it and the action
 * (Save and its gap taken out); [PatchRowFit.EVEN] only without Save. The widths are what each
 * needs to show its label in full. Any one unit, the same throughout.
 */
fun patchRowFit(
    space: Float,
    gap: Float,
    deleteWidth: Float,
    actionWidth: Float,
    saveShown: Boolean,
): PatchRowFit {
    // Delete and the action.
    val both = space - gap
    return when {
        !saveShown && both / 2 >= maxOf(deleteWidth, actionWidth) -> PatchRowFit.EVEN
        both - deleteWidth >= actionWidth -> PatchRowFit.NARROW_DELETE
        else -> PatchRowFit.ICON_DELETE
    }
}
