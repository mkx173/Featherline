package com.mkx.hrttracker.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

// Kept out of Auto Backup and device transfer (backup_rules.xml,
// data_extraction_rules.xml): another phone must not take this one's folder grant.
private val Context.scheduledBackupDataStore by preferencesDataStore(
    name = "scheduled_backup",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Why scheduled backups stopped, until one succeeds. */
enum class ScheduledBackupError {
    /** The folder can't be reached: grant revoked, folder deleted, card removed. */
    FOLDER,

    /** No backup key, or one lost for good: set up encrypted backups again. */
    KEY,
}

data class ScheduledBackupState(
    /** The picked folder's tree URI; null when scheduled backups are off. */
    val folderUri: String? = null,
    val lastHash: String? = null,
    val lastFileId: String? = null,
    /** That file's size when it was verified, as the folder lists it. */
    val lastFileSize: Long? = null,
    /** The name a run is writing under, until the file is verified: a run that died left it cut short. */
    val pendingFileName: String? = null,
    val lastSuccessAt: Instant? = null,
    val error: ScheduledBackupError? = null,
    /** A Replace since the last write: the next verified write deletes this phone's older files. */
    val deleteOldFiles: Boolean = false,
    /** When it was turned on, so a first backup that never comes is noticed too. */
    val onSince: Instant? = null,
    /** When the daily work last ran in the background, or the first app start that watched it. */
    val dailyWorkRanAt: Instant? = null,
    /** Whether that run came late ([isDailyRunLate]): the line stays until one comes on time. */
    val dailyWorkLate: Boolean = false,
    /** Dismiss on a failure sheet: a stall begun before it doesn't show ([showsBackupCheck]). */
    val checkDismissedAt: Instant? = null,
    /** "Don’t remind me again" on a failure sheet: the line never shows. */
    val failureLineHidden: Boolean = false,
) {
    val isOn: Boolean get() = folderUri != null
}

@Singleton
class ScheduledBackupStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.scheduledBackupDataStore)

    // A failed read (an IOException) is retried, as SettingsRepository's: uncaught, it would
    // end the app from the app scope that collects this.
    val state: Flow<ScheduledBackupState> = dataStore.data.retryWhen { cause, _ ->
        if (cause !is IOException) return@retryWhen false
        delay(READ_RETRY_DELAY_MILLIS)
        true
    }.map { preferences ->
        ScheduledBackupState(
            folderUri = preferences[folderUriKey],
            lastHash = preferences[lastHashKey],
            lastFileId = preferences[lastFileIdKey],
            lastFileSize = preferences[lastFileSizeKey],
            pendingFileName = preferences[pendingFileNameKey],
            lastSuccessAt = preferences[lastSuccessAtKey]?.let(Instant::ofEpochMilli),
            error = preferences[errorKey]?.let { name -> ScheduledBackupError.entries.firstOrNull { it.name == name } },
            deleteOldFiles = preferences[deleteOldFilesKey] == true,
            onSince = preferences[onSinceKey]?.let(Instant::ofEpochMilli),
            dailyWorkRanAt = preferences[dailyWorkRanAtKey]?.let(Instant::ofEpochMilli),
            dailyWorkLate = preferences[dailyWorkLateKey] == true,
            checkDismissedAt = preferences[checkDismissedAtKey]?.let(Instant::ofEpochMilli),
            failureLineHidden = preferences[failureLinesHiddenKey] == true,
        )
    }

    suspend fun current(): ScheduledBackupState = state.first()

    /**
     * Turns scheduled backups on in [folderUri], or off with null. Either way the
     * next backup is written in full, and an earlier error is cleared. A move to
     * another folder keeps when it was turned on.
     */
    suspend fun setFolder(folderUri: String?, now: Instant = Instant.now()) {
        dataStore.edit { preferences ->
            // A write not yet verified is still looked for in the same folder, picked again.
            if (preferences[folderUriKey] != folderUri) preferences.remove(pendingFileNameKey)
            when {
                folderUri == null -> {
                    preferences.remove(folderUriKey)
                    preferences.remove(onSinceKey)
                    preferences.remove(dailyWorkLateKey)
                    preferences.remove(checkDismissedAtKey)
                    // Turned on again later, it isn't stale from before it was off.
                    preferences.remove(lastSuccessAtKey)
                }
                else -> {
                    if (preferences[folderUriKey] == null) preferences[onSinceKey] = now.toEpochMilli()
                    preferences[folderUriKey] = folderUri
                }
            }
            preferences.remove(lastHashKey)
            preferences.remove(lastFileIdKey)
            preferences.remove(lastFileSizeKey)
            preferences.remove(errorKey)
        }
    }

    /** A verified write of [fileId], [fileSize] bytes as the folder lists it, holding [hash]. */
    suspend fun recordBackup(hash: String, fileId: String, fileSize: Long, at: Instant) {
        dataStore.edit { preferences ->
            preferences[lastHashKey] = hash
            preferences[lastFileIdKey] = fileId
            preferences[lastFileSizeKey] = fileSize
            preferences.recordSuccess(at)
        }
    }

    /** Before a write under [name]; a success forgets it. */
    suspend fun setPendingFile(name: String) {
        dataStore.edit { it[pendingFileNameKey] = name }
    }

    /** Nothing changed since the last file, which is still there. */
    suspend fun recordUnchanged(at: Instant) {
        dataStore.edit { it.recordSuccess(at) }
    }

    suspend fun setError(error: ScheduledBackupError) {
        dataStore.edit { it[errorKey] = error.name }
    }

    suspend fun recordDailyWorkRun(at: Instant) {
        dataStore.edit { preferences ->
            preferences[dailyWorkLateKey] = isDailyRunLate(
                isOn = preferences[folderUriKey] != null,
                previousRanAt = preferences[dailyWorkRanAtKey]?.let(Instant::ofEpochMilli),
                onSince = preferences[onSinceKey]?.let(Instant::ofEpochMilli),
                runAt = at,
                checkDismissedAt = preferences[checkDismissedAtKey]?.let(Instant::ofEpochMilli),
            )
            preferences[dailyWorkRanAtKey] = at.toEpochMilli()
        }
    }

    /**
     * At app start. The daily run's time starts at the first start that watches it: an update
     * doesn't count the time before. A run time, dismissal or "on since" after now (the clock was
     * moved back) becomes now, since each would hide a stall until that date. A clock fix isn't a
     * run, so a late run stays late.
     *
     * The clock is read inside the edit: edits run one at a time, so a run the worker recorded in
     * an earlier edit (frozen work some phones release when the app opens) is never after now.
     */
    suspend fun pullTimesBackAtAppStart(clock: () -> Instant = Instant::now) {
        dataStore.edit { preferences ->
            val now = clock().toEpochMilli()
            if (preferences[dailyWorkRanAtKey] == null) preferences[dailyWorkRanAtKey] = now
            for (key in listOf(dailyWorkRanAtKey, onSinceKey, checkDismissedAtKey)) {
                if ((preferences[key] ?: continue) > now) preferences[key] = now
            }
        }
    }

    /**
     * Dismiss on a failure sheet: the line goes until a new stall or late run. [forever]: "Don’t
     * remind me again", which never shows it again; turning backup off doesn't undo that.
     */

    suspend fun dismissCheck(at: Instant, forever: Boolean = false) {
        dataStore.edit { preferences ->
            preferences[checkDismissedAtKey] = at.toEpochMilli()
            preferences.remove(dailyWorkLateKey)
            if (forever) preferences[failureLinesHiddenKey] = true
        }
    }

    suspend fun setDeleteOldFiles(deleteOldFiles: Boolean) {
        dataStore.edit { it[deleteOldFilesKey] = deleteOldFiles }
    }

    private fun MutablePreferences.recordSuccess(at: Instant) {
        this[lastSuccessAtKey] = at.toEpochMilli()
        remove(errorKey)
        remove(pendingFileNameKey)
    }

    private companion object {
        const val READ_RETRY_DELAY_MILLIS = 1_000L
        val folderUriKey = stringPreferencesKey("folder_uri")
        val lastHashKey = stringPreferencesKey("last_hash")
        val lastFileIdKey = stringPreferencesKey("last_file_id")
        val lastFileSizeKey = longPreferencesKey("last_file_size")
        val pendingFileNameKey = stringPreferencesKey("pending_file_name")
        val lastSuccessAtKey = longPreferencesKey("last_success_at")
        val errorKey = stringPreferencesKey("error")
        val deleteOldFilesKey = booleanPreferencesKey("delete_old_files")
        val onSinceKey = longPreferencesKey("on_since")
        // Epoch millis: the daily work's last run, or the first app start with none.
        val dailyWorkRanAtKey = longPreferencesKey("daily_work_ran_at")
        val dailyWorkLateKey = booleanPreferencesKey("daily_work_late")
        // Epoch millis of the last Dismiss on a failure sheet; turning backup off removes it.
        val checkDismissedAtKey = longPreferencesKey("check_dismissed_at")
        // True once "Don’t remind me again" on a failure sheet; reminder_schedule holds the same key.
        val failureLinesHiddenKey = booleanPreferencesKey("failure_lines_hidden")
    }
}
