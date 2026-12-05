package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.data.backup.BACKUP_APP_PACKAGE_NAME
import com.mkx.hrttracker.data.backup.NewerBackupVersionException
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi

/**
 * Where the file comes from, picked before the file in Import external data: a Featherline
 * JSON export, or one of the sites' exports, read by [ExternalImportParser] as [app].
 */
enum class ImportSource(val app: ExternalTrackerSourceApp?) {
    FEATHERLINE(null),
    TRANSMTF(ExternalTrackerSourceApp.TRANSMTF),
    OYAMA(ExternalTrackerSourceApp.OYAMA),
    HRT_RECORDER(ExternalTrackerSourceApp.NOMTF),
}

/** The file picked is not one [source] exports. */
class WrongImportSourceException(val source: ImportSource) : Exception("Not an export from $source")

/** What a failed import says, once the file was picked. Pure, for the iOS port. */
enum class ImportFailure {
    // A Featherline file from a newer version of the app.
    NEWER_VERSION,
    // "Not an export from …": not a file of the source picked.
    WRONG_SOURCE,
    // "Unable to import this file": anything else.
    FAILED,
}

fun importFailureOf(error: Throwable): ImportFailure = when (error) {
    is NewerBackupVersionException -> ImportFailure.NEWER_VERSION
    is WrongImportSourceException -> ImportFailure.WRONG_SOURCE
    else -> ImportFailure.FAILED
}

// Only the two fields that say whose file it is: the rest is skipped, never built as a tree,
// so telling costs no more memory than the text. Any: a version must be a number, not "8".
@JsonClass(generateAdapter = true)
internal data class FeatherlineProbe(val snapshotVersion: Any? = null, val app: FeatherlineProbeApp? = null)

@JsonClass(generateAdapter = true)
internal data class FeatherlineProbeApp(val packageName: String? = null)

private val featherlineProbe = Moshi.Builder().build().adapter(FeatherlineProbe::class.java)

/**
 * A Featherline JSON file is a snapshot of this app's: an object with a `snapshotVersion`
 * and this app's `app.packageName`. Picked as Featherline JSON, anything else is the wrong file;
 * the Featherline import then validates its contents as a restore does.
 */
fun isFeatherlineSnapshot(json: String): Boolean {
    val probe = try {
        featherlineProbe.fromJson(json)
    } catch (_: Exception) {
        null
    } ?: return false
    return probe.snapshotVersion is Number && probe.app?.packageName == BACKUP_APP_PACKAGE_NAME
}
