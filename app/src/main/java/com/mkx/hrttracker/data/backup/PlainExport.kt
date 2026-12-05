package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.util.backupFileNameTimestampFormatter
import java.time.Instant
import java.time.ZoneId

// Export as JSON: the backup's own snapshot, unencrypted, with no wrapper. Pure, for the iOS port.

/**
 * The snapshot as the plain export writes it: which device made it, and the app lock's
 * settings, left out (null). Restore reads none of them.
 */
fun BackupSnapshot.forPlainExport(): BackupSnapshot = copy(
    deviceName = null,
    deviceId = null,
    settings = settings.copy(appLockGracePeriodOption = null, hideScreenContentEnabled = null),
)

/** `featherline-export-<yyyy-MM-dd_HH-mm-ss>.json`, with the backup file's timestamp. */
fun plainExportFileName(exportedAt: Instant, zoneId: ZoneId = ZoneId.systemDefault()): String =
    "featherline-export-${backupFileNameTimestampFormatter().format(exportedAt.atZone(zoneId))}.json"
