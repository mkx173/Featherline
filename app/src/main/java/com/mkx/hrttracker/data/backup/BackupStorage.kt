package com.mkx.hrttracker.data.backup

/**
 * A backup file in a [BackupStorage], addressed by [id]: a provider may rename
 * a clashing [name] (SAF adds " (1)"), and a drive may hold two files with one name.
 */
data class StoredBackup(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedAtEpochMillis: Long,
)

/**
 * Where scheduled backups go. It moves bytes only: the files are the same
 * self-contained container v4 files as Backup to file. The folder the user picks
 * is [FolderBackupStorage]; online drives (phase 2) and the iOS app implement
 * the same four calls.
 */
interface BackupStorage {
    suspend fun put(name: String, bytes: ByteArray): StoredBackup

    /** Every backup file (`*.flbackup`, or an older `*.hrtbackup`), in no set order. */
    suspend fun list(): List<StoredBackup>

    suspend fun get(file: StoredBackup): ByteArray

    /** Idempotent: a file already gone is not an error. */
    suspend fun delete(file: StoredBackup)
}
