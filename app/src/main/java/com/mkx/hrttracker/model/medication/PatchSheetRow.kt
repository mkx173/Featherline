package com.mkx.hrttracker.model.medication

/** A button of the patch sheet's bottom row, in the order the row holds them. */
enum class PatchSheetButton {
    DELETE,
    REMOVE_NOW,

    /**
     * Still wearing it: back on, worn until removed, after it was taken off by hand or came off by
     * its wear time (there beside Confirm, and only at rest).
     */
    STILL_WEARING,

    /** Confirm, after it came off by its wear time: removed by hand at that same instant. */
    CONFIRM,
    SAVE,
}

/**
 * A button of the row and how it shows: its label, or its icon alone ([iconOnly]: its label then
 * in a tooltip), [filled] or tonal, and its [share] of the row ([patchSlotWidth]). At rest the
 * share is null: the labels share the row by [patchRowFit] and [patchActionSplit], and there
 * Delete may still give way to its icon.
 */
data class PatchRowSlot(
    val button: PatchSheetButton,
    val iconOnly: Boolean = false,
    val filled: Boolean = false,
    val share: Float? = null,
)

/**
 * The patch sheet's bottom row, start to end, by the saved record's [status] and whether the sheet
 * holds anything [unsaved]. At rest every button shows its label, and the last action is filled
 * (Delete alone stays tonal). Save shows while something is unsaved ([patchSheetShowsSave] says
 * when else, so Delete never shows alone): filled, half the row.
 * Beside it, Delete and the sheet's action share the other half as two icons; after it came off by
 * its wear time, Delete alone: Confirm and Still wearing it show only at rest. A legacy patch is
 * never removed automatically: it has no wear time. While the [draft]'s status, what Save would
 * write, is another kind than the saved one, the row holds no action: it would contradict the
 * status row, which shows the draft. Nor has a patch not [started], one logged ahead of time,
 * Remove now: it is not on yet.
 */
fun patchSheetRow(
    status: PatchStatus,
    unsaved: Boolean,
    draft: PatchStatus = status,
    started: Boolean = true,
): List<PatchRowSlot> {
    val buttons = if (draft::class != status::class) listOf(PatchSheetButton.DELETE) else when (status) {
        // Remove now on a legacy patch too: it ends that patch alone, under the new rule.
        is PatchStatus.Wearing -> listOfNotNull(PatchSheetButton.DELETE, PatchSheetButton.REMOVE_NOW.takeIf { started })
        // With an unsaved edit, as a patch removed by hand: Delete and Still wearing it beside Save,
        // never Confirm (Save keeps the automatic time).
        is PatchStatus.RemovedAutomatically -> if (unsaved) {
            listOf(PatchSheetButton.DELETE, PatchSheetButton.STILL_WEARING)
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
    // Automatically removed, at rest: as with Save, Delete and Still wearing it as icons beside
    // Confirm at half the row.
    if (!unsaved && buttons.last() == PatchSheetButton.CONFIRM) {
        return buttons.dropLast(1).map { PatchRowSlot(it, iconOnly = true, share = 0.25f) } +
            PatchRowSlot(PatchSheetButton.CONFIRM, filled = true, share = 0.5f)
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
 * no Remove now), and a legacy patch its "Remove patch" record ended.
 */
fun patchSheetShowsSave(status: PatchStatus, unsaved: Boolean, started: Boolean): Boolean =
    unsaved || patchSheetRow(status, unsaved = false, started = started).size == 1

/**
 * The action that turns into Save where it stands, rather than giving way to Save growing in at the
 * row's end: the one filled at rest, while the [draft] is another kind than the saved [status], so
 * the row holds no action beside Save. Null otherwise, and where none is filled at rest.
 */
fun patchSaveReplaces(status: PatchStatus, unsaved: Boolean, draft: PatchStatus, started: Boolean = true): PatchSheetButton? =
    if (!unsaved || draft::class == status::class) {
        null
    } else {
        patchSheetRow(status, unsaved = false, started = started).firstOrNull { it.filled }?.button
    }

/**
 * A button's width for its [share] of a row [width] wide, [gap] between its buttons: each button
 * and a gap take their share of the row and one gap more, so the shares of a row add up to 1.
 */
fun patchSlotWidth(share: Float, width: Float, gap: Float): Float = share * (width + gap) - gap

/** How Delete and the actions beside it share the row at rest: the first step that shows their labels in full. */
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
 * The [PatchRowFit] for [space], the row's width for Delete, the gaps and the actions beside it at
 * rest, one or two, needing [actionWidths]. The widths are what each needs to show its label in
 * full. Any one unit, the same throughout.
 */
fun patchRowFit(space: Float, gap: Float, deleteWidth: Float, actionWidths: List<Float>): PatchRowFit {
    val count = 1 + actionWidths.size
    // Delete and the actions, the gaps between them taken out.
    val buttons = space - gap * (count - 1)
    return when {
        buttons / count >= maxOf(deleteWidth, actionWidths.max()) -> PatchRowFit.EVEN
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
    /** "Wear time": while worn, over the Remove automatically row. */
    WEAR_TIME,

    /** "Removed": a removed patch, which has no Remove automatically row. */
    REMOVED,
}

/**
 * Whether the patch sheet shows the Remove automatically row under its status row: only while the
 * saved record's [status] is worn, and not on a legacy patch (it has no wear time). Once it came
 * off, by its wear time or by hand, Still wearing it is what keeps it on.
 */
fun patchShowsWearTime(status: PatchStatus, legacy: Boolean): Boolean = !legacy && status is PatchStatus.Wearing

/** "Removed" over a removed patch's status row, by the saved record's [status]; else "Wear time". */
fun patchSectionLabel(status: PatchStatus): PatchSectionLabel =
    if (status is PatchStatus.Wearing) PatchSectionLabel.WEAR_TIME else PatchSectionLabel.REMOVED
