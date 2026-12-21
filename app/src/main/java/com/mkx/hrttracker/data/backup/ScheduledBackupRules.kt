package com.mkx.hrttracker.data.backup

import java.security.MessageDigest
import java.time.Duration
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

/**
 * Which kind of backup a name in the folder is. [AUTO] is automatic backup's own,
 * which retention and a Replace's cleanup delete; [MANUAL] is Back up now's, kept
 * until the user deletes it, as a file saved by Backup to file is.
 */
internal enum class ScheduledBackupKind(val namePart: String) { AUTO("auto"), MANUAL("manual") }

/** What a backup's file name says: its kind, the phone's model and id, and when it was made. */
internal data class ScheduledBackupName(
    val model: String,
    val deviceId: String,
    val createdAt: Instant,
    val kind: ScheduledBackupKind = ScheduledBackupKind.AUTO,
)

/**
 * `featherline-<auto|manual>-<model>-<deviceId>-<UTC time>Z.flbackup`. The name carries
 * what the Manage backups page shows, so listing reads no file. It is plaintext to the
 * storage provider, so it holds the model code ([fileNameModel]), never the name
 * the user gave the phone.
 */
internal fun scheduledBackupFileName(
    model: String?,
    deviceId: String,
    createdAt: Instant,
    kind: ScheduledBackupKind = ScheduledBackupKind.AUTO,
): String {
    require(DEVICE_ID.matches(deviceId)) { "Not a device id: $deviceId." }
    val time = TIMESTAMP.format(createdAt.truncatedTo(ChronoUnit.SECONDS).atOffset(ZoneOffset.UTC))
    return "featherline-${kind.namePart}-${fileNameModel(model)}-$deviceId-${time}Z$SCHEDULED_BACKUP_EXTENSION"
}

/**
 * Null for any other file, a manual export included. Read from the right, so a
 * model with dashes parses; a provider's " (1)" for a clashing name is allowed.
 */
internal fun parseScheduledBackupName(name: String): ScheduledBackupName? {
    val match = NAME.matchEntire(name) ?: return null
    val (kindPart, model, deviceId, time) = match.destructured
    val createdAt = try {
        LocalDateTime.parse(time, TIMESTAMP).toInstant(ZoneOffset.UTC)
    } catch (_: DateTimeParseException) {
        return null
    }
    val kind = ScheduledBackupKind.entries.first { it.namePart == kindPart }
    return ScheduledBackupName(model, deviceId, createdAt, kind)
}

/**
 * The model as a file name allows it: each run of characters outside
 * `[A-Za-z0-9._-]` becomes `_`, then trimmed of `_`, at most 32 characters,
 * `device` when nothing is left. No `+`: S3 signing and WebDAV paths commonly turn
 * it into a space, and the names are a contract once released.
 */
internal fun fileNameModel(model: String?): String =
    model.orEmpty()
        .replace(OUTSIDE_FILE_NAME, "_")
        .trim('_')
        .take(MAX_MODEL_LENGTH)
        .trimEnd('_')
        .ifEmpty { "device" }

/**
 * The files a run deletes once its new file [newFileId] is verified: this
 * phone's ([deviceId]) automatic backups beyond the newest [keep], the new one
 * counted; with [deleteAllOthers] (a Replace since the last write), every one but
 * the new. Never a Back up now or Backup to file backup, never another phone's file.
 */
internal fun scheduledBackupsToDelete(
    files: List<StoredBackup>,
    deviceId: String,
    newFileId: String,
    deleteAllOthers: Boolean,
    keep: Int = KEEP_SCHEDULED_BACKUPS,
): List<StoredBackup> {
    val own = files.mapNotNull { file ->
        parseScheduledBackupName(file.name)
            ?.takeIf { it.deviceId == deviceId && it.kind == ScheduledBackupKind.AUTO }
            ?.let { file to it }
    }
    // Back up now's new file is a manual one: it takes none of the automatic places.
    val newIsOwn = own.any { (file, _) -> file.id == newFileId }
    val olderOwn = own
        .filter { (file, _) -> file.id != newFileId }
        .sortedWith(compareByDescending<Pair<StoredBackup, ScheduledBackupName>> { it.second.createdAt }.thenByDescending { it.first.name })
        .map { it.first }
    return if (deleteAllOthers) olderOwn else olderOwn.drop(if (newIsOwn) keep - 1 else keep)
}

/**
 * The app was opened and the last backup is over a day old, or none has
 * finished: a phone that stops background work still gets one. A last backup
 * dated after [now] (the clock went back) counts as due too.
 */
internal fun isCatchUpDue(enabled: Boolean, lastSuccessAt: Instant?, now: Instant): Boolean =
    enabled && (lastSuccessAt == null || lastSuccessAt.isAfter(now) ||
            Duration.between(lastSuccessAt, now) > CATCH_UP_AFTER)

/**
 * What a scheduled backup would hold, as hex SHA-256: the snapshot without its
 * export time, then the keyring JSON, so a slot change or a Replace writes a new
 * file though the data hasn't changed.
 */
internal fun scheduledBackupHash(snapshot: BackupSnapshot, keyringJson: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(BackupSnapshotJsonCodec.encode(snapshot.copy(exportedAtEpochMillis = 0)).toByteArray(Charsets.UTF_8))
    digest.update(keyringJson.toByteArray(Charsets.UTF_8))
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Nothing to write: the same backup as the last one, whose file is still in
 * [listed] at the size it was verified at (one the user deleted, or one cut short
 * since, is written again), and no Replace's old files to delete.
 */
internal fun isUnchanged(
    hash: String,
    lastHash: String?,
    lastFileId: String?,
    lastFileSize: Long?,
    listed: Collection<StoredBackup>,
    deleteOldFiles: Boolean,
): Boolean = !deleteOldFiles && hash == lastHash && lastFileId != null &&
    listed.any { it.id == lastFileId && it.sizeBytes == lastFileSize }

/** Whose an automatic backup is, on the Manage backups page. */
internal sealed interface ScheduledBackupLabel {
    data object ThisDevice : ScheduledBackupLabel

    /** Another phone, by its model code; with [idPrefix] when two other phones share it. */
    data class OtherDevice(val model: String, val idPrefix: String?) : ScheduledBackupLabel
}

/**
 * [name]'s label among [all] the automatic backups listed: "This device" for
 * [deviceId]'s, else the model code from the file name, with the first 4
 * characters of its id when another phone (not this one) has the same model.
 */
internal fun scheduledBackupLabel(
    name: ScheduledBackupName,
    all: List<ScheduledBackupName>,
    deviceId: String,
): ScheduledBackupLabel {
    if (name.deviceId == deviceId) return ScheduledBackupLabel.ThisDevice
    val sharesModel = all.any { it.model == name.model && it.deviceId != name.deviceId && it.deviceId != deviceId }
    return ScheduledBackupLabel.OtherDevice(name.model, name.deviceId.take(4).takeIf { sharesModel })
}

/**
 * Backups stopped running without an error: the last one is over 3 days old, or,
 * with none yet, automatic backup has been on ([onSince]) that long. A backup that
 * never starts, or that retries without an error, sets none, so this is how
 * Settings finds out.
 */
internal fun isScheduledBackupStale(lastSuccessAt: Instant?, onSince: Instant?, hasError: Boolean, now: Instant): Boolean {
    val since = lastSuccessAt ?: onSince ?: return false
    return !hasError && Duration.between(since, now) > STALE_AFTER
}

internal const val KEEP_SCHEDULED_BACKUPS = 10

// As BackupExportService's BACKUP_FILE_EXTENSION and LEGACY_BACKUP_FILE_EXTENSION, kept here so
// these rules stay free of Android code for the iOS port. Names written before .flbackup
// still parse, so they keep their labels and their place in retention.
internal const val SCHEDULED_BACKUP_EXTENSION = ".flbackup"
internal const val LEGACY_SCHEDULED_BACKUP_EXTENSION = ".hrtbackup"
/**
 * Back up automatically's line says "Check permissions": it is on, and the daily work hasn't run
 * for [DAILY_WORK_STALLED_AFTER] since its last run or since backup was turned on, the later.
 */
internal fun isDailyWorkStalled(isOn: Boolean, dailyWorkRanAt: Instant?, onSince: Instant?, now: Instant): Boolean {
    if (!isOn) return false
    val since = listOfNotNull(dailyWorkRanAt, onSince).maxOrNull() ?: return false
    return Duration.between(since, now) >= DAILY_WORK_STALLED_AFTER
}

/**
 * A daily run at [runAt] came late: [isDailyWorkStalled] held when it started. On HyperOS a frozen
 * app's held work runs the moment the app is opened, which would clear the line before anyone sees
 * it, so a late run keeps the line until the next run on time. No run before: never late.
 */
internal fun isDailyRunLate(
    isOn: Boolean,
    previousRanAt: Instant?,
    onSince: Instant?,
    runAt: Instant,
    // Dismiss on a failure sheet: a run that ends a stall begun before it isn't late any more.
    checkDismissedAt: Instant? = null,
): Boolean = previousRanAt != null && isDailyWorkStalled(isOn, previousRanAt, onSince, runAt) &&
        stalledSinceDismissal(previousRanAt, onSince, checkDismissedAt, runAt)

/**
 * Back up automatically's line says "Check permissions": it is on, and its last run came late or it
 * is stalled now, and the user hasn't chosen "Don’t remind me again" on a failure sheet. A stall
 * counts from 36 h after the later of the last run and backup turned on; one that began before a
 * Dismiss ([checkDismissedAt]) stays hidden, and the next one shows.
 */
internal fun showsBackupCheck(
    isOn: Boolean,
    dailyWorkRanAt: Instant?,
    onSince: Instant?,
    dailyWorkLate: Boolean,
    checkDismissedAt: Instant?,
    failureLineHidden: Boolean,
    now: Instant,
): Boolean = isOn && !failureLineHidden && (
        dailyWorkLate || isDailyWorkStalled(isOn, dailyWorkRanAt, onSince, now) &&
                stalledSinceDismissal(dailyWorkRanAt, onSince, checkDismissedAt, now)
        )

// The stall began after the dismissal. One dated after now (the clock went back) counts as now.
private fun stalledSinceDismissal(ranAt: Instant?, onSince: Instant?, checkDismissedAt: Instant?, now: Instant): Boolean {
    val dismissedAt = checkDismissedAt?.coerceAtMost(now) ?: return true
    val stalledFrom = listOfNotNull(ranAt, onSince).maxOrNull()?.plus(DAILY_WORK_STALLED_AFTER) ?: return false
    return stalledFrom.isAfter(dismissedAt)
}

private val CATCH_UP_AFTER: Duration = Duration.ofHours(24)
private val STALE_AFTER: Duration = Duration.ofDays(3)
internal val DAILY_WORK_STALLED_AFTER: Duration = Duration.ofHours(36)

private const val MAX_MODEL_LENGTH = 32
private val OUTSIDE_FILE_NAME = Regex("[^A-Za-z0-9._-]+")
private val DEVICE_ID = Regex("[0-9a-f]{8}")
private val NAME = Regex(
    """^featherline-(auto|manual)-(.+)-([0-9a-f]{8})-(\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2})Z(?: \(\d+\))?\.(?:flbackup|hrtbackup)$""",
)

// uuuu with STRICT, so a day like 02-30 doesn't parse; UTC, so name order is time order.
private val TIMESTAMP: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss").withResolverStyle(ResolverStyle.STRICT)
