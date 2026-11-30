package com.mkx.hrttracker.ui.components

// The older-backup password step's check (BackupRestorePasswordPage).
internal fun validateBackupPasswordInput(
    password: String,
    minimumPasswordLength: Int,
): BackupPasswordValidationError? {
    if (password.isEmpty()) {
        return BackupPasswordValidationError.REQUIRED
    }
    if (password.length < minimumPasswordLength) {
        return BackupPasswordValidationError.TOO_SHORT
    }
    return null
}

internal enum class BackupPasswordValidationError {
    REQUIRED,
    TOO_SHORT,
}
