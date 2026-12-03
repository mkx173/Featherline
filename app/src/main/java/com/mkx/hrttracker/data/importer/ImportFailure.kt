package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.data.backup.BACKUP_APP_PACKAGE_NAME
import com.mkx.hrttracker.data.backup.NewerBackupVersionException
import com.squareup.moshi.Moshi

/** What a failed import says, once the file was picked. Pure, for the iOS port. */
enum class ImportFailure {
    // A Featherline file from a newer version of the app.
    NEWER_VERSION,
    // "Unable to import this file": anything else.
    FAILED,
}

fun importFailureOf(error: Throwable): ImportFailure = when (error) {
    is NewerBackupVersionException -> ImportFailure.NEWER_VERSION
    else -> ImportFailure.FAILED
}

private val featherlineProbe = Moshi.Builder().build().adapter(Any::class.java)

/**
 * A Featherline JSON file is a snapshot of this app's: an object with a `snapshotVersion`
 * and this app's `app.packageName`. Import external data sends it to the Featherline import,
 * which validates its contents as a restore does; anything else, JSON or not, to the site import.
 */
fun isFeatherlineSnapshot(json: String): Boolean {
    val snapshot = try {
        featherlineProbe.fromJson(json)
    } catch (_: Exception) {
        null
    } as? Map<*, *> ?: return false
    val packageName = (snapshot["app"] as? Map<*, *>)?.get("packageName")
    return snapshot["snapshotVersion"] is Number && packageName == BACKUP_APP_PACKAGE_NAME
}
