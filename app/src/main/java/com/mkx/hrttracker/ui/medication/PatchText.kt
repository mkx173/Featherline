package com.mkx.hrttracker.ui.medication

import androidx.annotation.StringRes
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.util.LocalDateFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** How a patch's time reads beside [reference]: "08:00" that day, "Wed 08:00" within the week, else with its date. */
internal enum class PatchTimeLabel { TIME, WEEKDAY_TIME, DATE_TIME }

internal fun patchTimeLabel(at: LocalDate, reference: LocalDate): PatchTimeLabel {
    val days = abs(ChronoUnit.DAYS.between(reference, at))
    return when {
        days == 0L -> PatchTimeLabel.TIME
        days < 7 -> PatchTimeLabel.WEEKDAY_TIME
        else -> PatchTimeLabel.DATE_TIME
    }
}

internal fun patchTimeText(
    at: LocalDateTime,
    reference: LocalDate,
    locale: Locale,
    timeFormatter: DateTimeFormatter,
    dateFormatter: LocalDateFormatter,
): String {
    val time = at.format(timeFormatter)
    return when (patchTimeLabel(at.toLocalDate(), reference)) {
        PatchTimeLabel.TIME -> time
        PatchTimeLabel.WEEKDAY_TIME -> "${at.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} $time"
        PatchTimeLabel.DATE_TIME -> "${dateFormatter(at.toLocalDate())} $time"
    }
}

/**
 * The Home row's line: its string and the time it names, null for "Until removed"; [elapsed] names
 * it as the time since then ("2h ago"), else as the time itself.
 */
internal data class PatchCardLine(@param:StringRes val textRes: Int, val at: Instant?, val elapsed: Boolean = false)

/** The Home row's line for a patch put on at [appliedAt]. */
internal fun patchCardLine(status: PatchStatus, appliedAt: Instant): PatchCardLine = when (status) {
    // "Until Fri 08:00", as the sheet, Plan and History say it: a time ahead is not "removed".
    // With no wear time, "On for 4d": a patch left on unlogged shows its age, not "Until removed".
    is PatchStatus.Wearing -> status.until?.let { PatchCardLine(R.string.patch_status_until, it) }
        ?: PatchCardLine(R.string.patch_card_on_for, appliedAt, elapsed = true)
    is PatchStatus.RemovedAutomatically -> PatchCardLine(R.string.patch_card_removed_ago, status.at, elapsed = true)
    // Never on the card (onCardAt leaves it off).
    is PatchStatus.RemovedManually -> PatchCardLine(R.string.patch_status_removed_manually, null)
}

/**
 * How a patch record's History row says it ends at [now]: "Until Wed 08:00", "Until removed",
 * "Automatically removed Wed 08:00" or "Manually removed Wed 10:00". Null for a legacy patch,
 * which keeps its wear time ("3 days"), and for any other record.
 */
internal fun patchHistoryLine(record: MedicationLogEntry, now: Instant): PatchCardLine? {
    if (record.applicationType != MedicationApplicationType.PATCH_ON || record.patchLegacy) return null
    // A new patch is ended by nothing but its own times, so it needs no "Remove patch" records.
    return when (val status = PatchFacts(record).statusAt(now)) {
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
