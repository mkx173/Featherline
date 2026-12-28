package com.mkx.hrttracker.util

import com.mkx.hrttracker.model.medication.MedicationLogEntry
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

fun displayZoneOf(
    storedTimeZoneId: String,
    deviceZone: ZoneId = ZoneId.systemDefault(),
): ZoneId {
    return runCatching { ZoneId.of(storedTimeZoneId) }.getOrDefault(deviceZone)
}

fun displayZoneOf(
    entry: MedicationLogEntry,
    deviceZone: ZoneId = ZoneId.systemDefault(),
): ZoneId = displayZoneOf(entry.appliedAtTimeZoneId, deviceZone)

fun isCrossZone(
    instant: Instant,
    storedTimeZoneId: String,
    deviceZone: ZoneId = ZoneId.systemDefault(),
): Boolean {
    val displayZone = displayZoneOf(storedTimeZoneId, deviceZone)
    val displayOffset = displayZone.rules.getOffset(instant)
    val deviceOffset = deviceZone.rules.getOffset(instant)
    return displayOffset != deviceOffset
}

fun isCrossZone(
    entry: MedicationLogEntry,
    deviceZone: ZoneId = ZoneId.systemDefault(),
): Boolean = isCrossZone(entry.appliedAt, entry.appliedAtTimeZoneId, deviceZone)

fun atStoredZone(
    instant: Instant,
    storedTimeZoneId: String,
    deviceZone: ZoneId = ZoneId.systemDefault(),
): LocalDateTime {
    return instant.atZone(displayZoneOf(storedTimeZoneId, deviceZone)).toLocalDateTime()
}

fun appliedAtAsLocalDateTime(
    entry: MedicationLogEntry,
    deviceZone: ZoneId = ZoneId.systemDefault(),
): LocalDateTime = atStoredZone(entry.appliedAt, entry.appliedAtTimeZoneId, deviceZone)

/** [zoneId]'s long name in [locale]: the app's language, as the text around it. */
fun zoneDisplayName(
    zoneId: ZoneId,
    locale: Locale,
): String {
    val longName = zoneId.getDisplayName(TextStyle.FULL, locale)
    return if (longName != zoneId.id) longName else zoneId.id
}

fun formatEditorZoneLabel(
    appliedZoneId: ZoneId,
    appliedAtInstant: Instant,
    deviceZone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String? {
    val pickerOffset = appliedZoneId.rules.getOffset(appliedAtInstant)
    val deviceOffset = deviceZone.rules.getOffset(appliedAtInstant)
    if (pickerOffset == deviceOffset) return null
    return formatZoneLabel(appliedZoneId, appliedAtInstant, locale)
}

fun formatZoneLabel(
    zoneId: ZoneId,
    instant: Instant = Instant.now(),
    locale: Locale = Locale.getDefault(),
): String {
    val offset = zoneId.rules.getOffset(instant)
    return "${zoneDisplayName(zoneId, locale)} · ${formatUtcOffset(offset)}"
}

private fun formatUtcOffset(offset: ZoneOffset): String {
    val total = offset.totalSeconds
    val sign = if (total >= 0) "+" else "-"
    val abs = kotlin.math.abs(total)
    val hours = abs / 3600
    val minutes = (abs % 3600) / 60
    return if (minutes == 0) {
        "UTC$sign$hours"
    } else {
        "UTC$sign$hours:${minutes.toString().padStart(2, '0')}"
    }
}

/**
 * The offset an editor keeps beside the date and time it opens on: which pass of a repeated
 * fall-back hour they mean. Null anywhere else, so a time later moved into such an hour means its
 * first pass, as a plan's slot does, and not the pass that shares the offset the editor opened in.
 */
fun ZonedDateTime.repeatedHourOffset(): ZoneOffset? =
    offset.takeIf { zone.rules.getValidOffsets(toLocalDateTime()).size > 1 }

/**
 * The date and time [picked] in an editor, in [zone]: in an hour the clocks repeat, on [pass]
 * ([repeatedHourOffset]), else its first pass. When that is before [from] or after [until] and the
 * other pass is not, on the other.
 */
fun pickedAt(
    picked: LocalDateTime,
    zone: ZoneId,
    pass: ZoneOffset?,
    from: Instant = Instant.MIN,
    until: Instant,
): ZonedDateTime {
    val at = ZonedDateTime.ofLocal(picked, zone, pass)
    return listOf(at, at.withEarlierOffsetAtOverlap(), at.withLaterOffsetAtOverlap())
        .firstOrNull { it.toInstant() in from..until }
        ?: at
}
