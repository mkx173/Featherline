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

/**
 * The folder a document picked in the save dialog went into, from its provider's
 * [authority] and its [documentId], for "Saved to Documents". Null where the id says none:
 * then the caller asks the provider, or says only that it was exported.
 */
fun exportFolderName(authority: String?, documentId: String?): String? {
    if (authority != EXTERNAL_STORAGE_AUTHORITY || documentId == null) return null
    // "primary:Documents/Health/x.json": the path after the volume, its last folder.
    val path = documentId.substringAfter(':', missingDelimiterValue = "")
    return path.substringBeforeLast('/', missingDelimiterValue = "")
        .substringAfterLast('/')
        .takeIf { it.isNotBlank() }
}

const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"
