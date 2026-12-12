package com.mkx.hrttracker.model.medication

/** A button of the patch sheet's bottom row, in the order the row holds them. */
enum class PatchSheetButton {
    DELETE,
    REMOVE_NOW,

    /** Confirm, after it came off by its wear time: removed by hand at that same instant. */
    CONFIRM,
    SAVE,
}

/**
 * A button of the row and how it shows: its label, or its icon alone ([iconOnly]: its label then
 * in a tooltip), [filled] or tonal, and its [share] of the row ([patchSlotWidth]). At rest the
 * share is null: the labels share the row by [patchRowFit], and there Delete may still give way
 * to its icon.
 */
data class PatchRowSlot(
    val button: PatchSheetButton,
    val iconOnly: Boolean = false,
    val filled: Boolean = false,
    val share: Float? = null,
)

/**
 * The patch sheet's bottom row, start to end, by the saved record's [status] and whether the sheet
 * holds anything [unsaved]. At rest every button shows its label, and the action is filled (Delete
 * alone stays tonal). Save shows while something is unsaved ([patchSheetShowsSave] says when else,
 * so Delete never shows alone): filled, half the row. Beside it, Delete and the sheet's action
 * share the other half as two icons; after it came off by its wear time, Delete alone: Confirm
 * shows only at rest. A removed patch has no other action: "Still wearing it" is the X on its
 * status row, a draft that Save writes. While the [draft]'s status, what Save would write, is
 * another kind than the saved one, the row holds no action: it would contradict the status row,
 * which shows the draft. Nor has a patch not [started], one logged ahead of time, Remove now: it
 * is not on yet.
 */
fun patchSheetRow(
    status: PatchStatus,
    unsaved: Boolean,
    draft: PatchStatus = status,
    started: Boolean = true,
): List<PatchRowSlot> {
    val buttons = if (draft::class != status::class) listOf(PatchSheetButton.DELETE) else when (status) {
        // Remove now ends that patch alone: a "Remove patch" record ends every patch on.
        is PatchStatus.Wearing -> listOfNotNull(PatchSheetButton.DELETE, PatchSheetButton.REMOVE_NOW.takeIf { started })
        // With an unsaved edit, never Confirm: Save keeps the automatic time.
        is PatchStatus.RemovedAutomatically -> listOfNotNull(PatchSheetButton.DELETE, PatchSheetButton.CONFIRM.takeIf { !unsaved })
        // Taken off by hand, or ended by a "Remove patch" record, which only that record changes.
        is PatchStatus.RemovedManually -> listOf(PatchSheetButton.DELETE)
    }
    if (!unsaved) {
        return buttons.map { PatchRowSlot(it, filled = it != PatchSheetButton.DELETE && it == buttons.last()) }
    }
    val share = 0.5f / buttons.size
    return buttons.map { PatchRowSlot(it, iconOnly = buttons.size > 1, share = share) } +
        PatchRowSlot(PatchSheetButton.SAVE, filled = true, share = 0.5f)
}

/**
 * Whether the row holds Save: while something is [unsaved], and always where Delete would stand
 * alone at rest, which looks unfinished: a worn patch not [started] (one logged ahead of time, with
 * no Remove now), and a patch taken off by hand or ended by a "Remove patch" record.
 */
fun patchSheetShowsSave(status: PatchStatus, unsaved: Boolean, started: Boolean): Boolean =
    unsaved || patchSheetRow(status, unsaved = false, started = started).size == 1

/**
 * The action that turns into Save where it stands, rather than giving way to Save growing in at the
 * row's end: the one filled at rest, while the [draft] is another kind than the saved [status], so
 * the row holds no action beside Save. Null otherwise, and where none is filled at rest. Null too
 * while [saveStands], Save already at the row's end from an earlier edit of the same kind (a wear
 * time changed, then shortened past now): Save stays where it is and the action leaves.
 */
fun patchSaveReplaces(
    status: PatchStatus,
    unsaved: Boolean,
    draft: PatchStatus,
    started: Boolean = true,
    saveStands: Boolean = false,
): PatchSheetButton? =
    if (!unsaved || saveStands || draft::class == status::class) {
        null
    } else {
        patchSheetRow(status, unsaved = false, started = started).firstOrNull { it.filled }?.button
    }

/**
 * A button's width for its [share] of a row [width] wide, [gap] between its buttons: each button
 * and a gap take their share of the row and one gap more, so the shares of a row add up to 1.
 */
fun patchSlotWidth(share: Float, width: Float, gap: Float): Float = share * (width + gap) - gap

/** How Delete and the action beside it share the row at rest: the first step that shows their labels in full. */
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
 * The [PatchRowFit] for [space], the row's width for Delete, the gap and the action beside it at
 * rest, needing [actionWidth]. The widths are what each needs to show its label in full. Any one
 * unit, the same throughout.
 */
fun patchRowFit(space: Float, gap: Float, deleteWidth: Float, actionWidth: Float): PatchRowFit {
    // Delete and the action, the gap between them taken out.
    val buttons = space - gap
    return when {
        buttons / 2 >= maxOf(deleteWidth, actionWidth) -> PatchRowFit.EVEN
        buttons - deleteWidth >= actionWidth -> PatchRowFit.NARROW_DELETE
        else -> PatchRowFit.ICON_DELETE
    }
}

/** The patch sheet's section label over its status row. */
enum class PatchSectionLabel {
    /** "Wear time": while worn, over the Remove automatically row. */
    WEAR_TIME,

    /** "Removed": a removed patch, which has no Remove automatically row. */
    REMOVED,
}

/**
 * Whether the patch sheet shows the Remove automatically row under its status row: only while the
 * saved record's [status] is worn. Once it came off, by its wear time or by hand, the X on its
 * status row ("Still wearing it") is what keeps it on.
 */
fun patchShowsWearTime(status: PatchStatus): Boolean = status is PatchStatus.Wearing

/** "Removed" over a removed patch's status row, by [status]; else "Wear time". */
fun patchSectionLabel(status: PatchStatus): PatchSectionLabel =
    if (status is PatchStatus.Wearing) PatchSectionLabel.WEAR_TIME else PatchSectionLabel.REMOVED
