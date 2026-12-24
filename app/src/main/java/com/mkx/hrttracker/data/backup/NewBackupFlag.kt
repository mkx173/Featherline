package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.BuildConfig
import javax.inject.Inject

/**
 * Whether this build has the new backup: container v4 with its recovery key, passkeys and
 * security keys, and automatic backup. Off (newBackup in app/build.gradle.kts), a backup
 * is a v3 file under a password, as in v1.4.2, and a v4 file reads as a newer version's.
 */
class NewBackupFlag(val isOn: Boolean) {
    @Inject
    constructor() : this(BuildConfig.NEW_BACKUP)
}
