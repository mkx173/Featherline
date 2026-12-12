package com.mkx.hrttracker.ui.medication

import androidx.annotation.StringRes
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.util.LocalDateFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * How a patch's time reads beside [reference]: "08:00" that day, else with its date ("Dec 9 08:00"),
 * never its weekday (the user's call, 2026-12-12), on Home's card, History and the patch sheet.
 */
internal fun patchTimeText(
    at: LocalDateTime,
    reference: LocalDate,
    timeFormatter: DateTimeFormatter,
    dateFormatter: LocalDateFormatter,
): String {
    val time = at.format(timeFormatter)
    return if (at.toLocalDate() == reference) time else "${dateFormatter(at.toLocalDate())} $time"
}

/**
 * The Home row's line: its string and the time it names, null for "Until removed"; [elapsed] names
 * it as the time since then ("2h ago"), else as the time itself.
 */
internal data class PatchCardLine(@param:StringRes val textRes: Int, val at: Instant?, val elapsed: Boolean = false)

/** The Home row's line for a patch put on at [appliedAt]. */
internal fun patchCardLine(status: PatchStatus, appliedAt: Instant): PatchCardLine = when (status) {
    // "Wearing · until Fri 08:00": a time ahead is not "removed".
    // With no wear time, "Wearing · 4d": a patch left on unlogged shows its age, not "Until removed".
    is PatchStatus.Wearing -> status.until?.let { PatchCardLine(R.string.patch_card_until, it) }
        ?: PatchCardLine(R.string.patch_card_on_for, appliedAt, elapsed = true)
    is PatchStatus.RemovedAutomatically -> PatchCardLine(R.string.patch_card_removed_ago, status.at, elapsed = true)
    // Never on the card (onCardAt leaves it off).
    is PatchStatus.RemovedManually -> PatchCardLine(R.string.patch_status_removed_manually, null)
}

/**
 * How the History row of the [patch] says it ends at [now]: "Until Wed 08:00", "Until removed",
 * "Automatically removed Wed 08:00" or "Manually removed Wed 10:00".
 */
internal fun patchHistoryLine(patch: PatchFacts, now: Instant): PatchCardLine {
    return when (val status = patch.statusAt(now)) {
        is PatchStatus.Wearing -> status.until?.let { PatchCardLine(R.string.patch_status_until, it) }
            ?: PatchCardLine(R.string.patch_status_until_removed, null)
        is PatchStatus.RemovedAutomatically -> PatchCardLine(R.string.patch_card_removes_at, status.at)
        is PatchStatus.RemovedManually -> PatchCardLine(R.string.patch_removed_manually_at, status.at)
    }
}

internal fun patchStatusTitleRes(status: PatchStatus): Int = when (status) {
    is PatchStatus.Wearing -> R.string.patch_status_wearing
    is PatchStatus.RemovedAutomatically -> R.string.patch_status_removed_automatically
    is PatchStatus.RemovedManually -> R.string.patch_status_removed_manually
}
