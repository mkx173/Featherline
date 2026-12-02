package com.mkx.hrttracker.data.backup

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

// Scheduled backups' rules, with no platform import: the iOS app writes and
// lists the same names. Their cases are data in
// app/src/test/resources/backup/scheduled-backup-cases.json, for both apps.

/** What a scheduled backup's file name says: the phone's model and id, and when it was made. */
internal data class ScheduledBackupName(
    val model: String,
    val deviceId: String,
    val createdAt: Instant,
)

/**
 * `featherline-auto-<model>-<deviceId>-<UTC time>Z.hrtbackup`. The name carries
 * what the Backups page shows, so listing reads no file. It is plaintext to the
 * storage provider, so it holds the model code ([fileNameModel]), never the name
 * the user gave the phone.
 */
internal fun scheduledBackupFileName(model: String?, deviceId: String, createdAt: Instant): String {
    require(DEVICE_ID.matches(deviceId)) { "Not a device id: $deviceId." }
    val time = TIMESTAMP.format(createdAt.truncatedTo(ChronoUnit.SECONDS).atOffset(ZoneOffset.UTC))
    return "featherline-auto-${fileNameModel(model)}-$deviceId-${time}Z.hrtbackup"
}

/**
 * Null for any other file, a manual export included. Read from the right, so a
 * model with dashes parses; a provider's " (1)" for a clashing name is allowed.
 */
internal fun parseScheduledBackupName(name: String): ScheduledBackupName? {
    val match = NAME.matchEntire(name) ?: return null
    val (model, deviceId, time) = match.destructured
    val createdAt = try {
        LocalDateTime.parse(time, TIMESTAMP).toInstant(ZoneOffset.UTC)
    } catch (_: DateTimeParseException) {
        return null
    }
    return ScheduledBackupName(model, deviceId, createdAt)
}

/**
 * The model as a file name allows it: each run of characters outside
 * `[A-Za-z0-9._+-]` becomes `_`, then trimmed of `_`, at most 32 characters,
 * `device` when nothing is left.
 */
internal fun fileNameModel(model: String?): String =
    model.orEmpty()
        .replace(OUTSIDE_FILE_NAME, "_")
        .trim('_')
        .take(MAX_MODEL_LENGTH)
        .trimEnd('_')
        .ifEmpty { "device" }

private const val MAX_MODEL_LENGTH = 32
private val OUTSIDE_FILE_NAME = Regex("[^A-Za-z0-9._+-]+")
private val DEVICE_ID = Regex("[0-9a-f]{8}")
private val NAME = Regex(
    """^featherline-auto-(.+)-([0-9a-f]{8})-(\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2})Z(?: \(\d+\))?\.hrtbackup$""",
)

// uuuu with STRICT, so a day like 02-30 doesn't parse; UTC, so name order is time order.
private val TIMESTAMP: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss").withResolverStyle(ResolverStyle.STRICT)
