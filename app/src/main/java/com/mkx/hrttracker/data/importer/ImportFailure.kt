package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.data.backup.NewerBackupVersionException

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
