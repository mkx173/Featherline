package com.mkx.hrttracker.model.medication

/** A button of the patch sheet's bottom row. */
enum class PatchSheetButton {
    REMOVE_NOW,

    /** Delete; beside an action, [patchSplitFit] says how it is drawn. */
    DELETE,

    /** The split button: Took it off now, and Still wearing it in its menu. */
    TOOK_IT_OFF_NOW,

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
        is PatchStatus.RemovedAutomatically -> listOf(PatchSheetButton.DELETE, PatchSheetButton.TOOK_IT_OFF_NOW)
        // A legacy patch's "Remove patch" record ends it, so only that record changes it.
        is PatchStatus.RemovedManually -> if (status.legacyRemovalRecordUuid == null) {
            listOf(PatchSheetButton.DELETE, PatchSheetButton.STILL_WEARING)
        } else {
            listOf(PatchSheetButton.DELETE)
        }
    }
    return if (unsaved) actions + PatchSheetButton.SAVE else actions
}

/** How Delete and the split button share a row: the first step that shows Took it off now in full. */
enum class PatchSplitFit(val deleteLabeled: Boolean, val checkIcon: Boolean) {
    /** Delete as wide as the split's leading part. */
    EVEN(deleteLabeled = true, checkIcon = true),

    /** Delete as wide as its label; the leading part takes the rest. */
    NARROW_DELETE(deleteLabeled = true, checkIcon = true),

    /** As [NARROW_DELETE], the leading part without its check icon. */
    NO_CHECK_ICON(deleteLabeled = true, checkIcon = false),

    /** Delete as its icon alone; the leading part, with its icon, takes the rest. */
    ICON_DELETE(deleteLabeled = false, checkIcon = true),

    /**
     * Delete as its icon alone, the leading part without its check icon: the most room the label
     * gets, and only here is it cut short with an ellipsis, if it still does not fit.
     */
    MOST_ROOM(deleteLabeled = false, checkIcon = false),
}

/**
 * The [PatchSplitFit] for [space], the row's width for Delete, the gap after it and the split
 * button (Save and its gap taken out); [EVEN] only without Save. [splitTrailing] is the split's
 * inner spacing and its chevron; the widths are what each needs to show its label in full. Any
 * one unit, the same throughout.
 */
fun patchSplitFit(
    space: Float,
    gap: Float,
    splitTrailing: Float,
    deleteIconWidth: Float,
    deleteWidth: Float,
    leadingWidth: Float,
    leadingWidthWithoutIcon: Float,
    saveShown: Boolean,
): PatchSplitFit {
    // Delete and the split's leading part.
    val both = space - gap - splitTrailing
    return when {
        !saveShown && both / 2 >= maxOf(deleteWidth, leadingWidth) -> PatchSplitFit.EVEN
        both - deleteWidth >= leadingWidth -> PatchSplitFit.NARROW_DELETE
        both - deleteWidth >= leadingWidthWithoutIcon -> PatchSplitFit.NO_CHECK_ICON
        both - deleteIconWidth >= leadingWidth -> PatchSplitFit.ICON_DELETE
        else -> PatchSplitFit.MOST_ROOM
    }
}
