package com.mkx.hrttracker.model.medication

/** A button of the patch sheet's bottom row. */
enum class PatchSheetButton {
    REMOVE_NOW,

    /** Delete, with its label. */
    DELETE,

    /** Delete as its icon alone, where the row is short of space. */
    DELETE_ICON,

    /** The split button: Took it off now, and Still wearing it in its menu. */
    TOOK_IT_OFF_NOW,
    SAVE,
}

/**
 * The patch sheet's bottom row, start to end, by the saved record's [status] (not the drafts')
 * and whether the sheet holds anything [unsaved]. Save shows only then; the last button is the
 * filled one, the others are tonal.
 */
fun patchSheetRow(status: PatchStatus, unsaved: Boolean): List<PatchSheetButton> {
    val actions = when (status) {
        is PatchStatus.Wearing -> listOf(PatchSheetButton.REMOVE_NOW)
        is PatchStatus.RemovedAutomatically -> listOf(
            if (unsaved) PatchSheetButton.DELETE_ICON else PatchSheetButton.DELETE,
            PatchSheetButton.TOOK_IT_OFF_NOW,
        )
        is PatchStatus.RemovedManually -> listOf(PatchSheetButton.DELETE)
    }
    return if (unsaved) actions + PatchSheetButton.SAVE else actions
}
