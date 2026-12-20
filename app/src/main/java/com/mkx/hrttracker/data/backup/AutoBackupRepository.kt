package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** Automatic backup's folder as the backup pages show it: its name and backups, or that it can't be listed. */
class AutoBackupFolder(
    val name: String?,
    val files: List<StoredBackup>?,
    val deviceId: String? = null,
    val isUnreachable: Boolean = false,
)

/** Automatic backup's state, and its folder when it has one. */
class AutoBackupLoaded(val state: ScheduledBackupState, val folder: AutoBackupFolder?)

/**
 * Automatic backup's state and folder for the backup pages, read ahead and kept live, as
 * calibration's data is: Settings starts it, about a second after launch, so the pages
 * open on it. The folder is listed again when it changes, after each backup and on [refresh].
 */
@Singleton
class AutoBackupRepository @Inject constructor(
    private val store: ScheduledBackupStore,
    private val backupFolders: BackupFolders,
    private val backupDevice: BackupDevice,
    @param:AppScope private val appScope: CoroutineScope,
) {
    private val refreshes = MutableStateFlow(0)

    /** Null until the first read; started by the first access. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val loaded: StateFlow<AutoBackupLoaded?> by lazy {
        val folder = combine(
            store.state.map { it.folderUri to it.lastSuccessAt }.distinctUntilChanged(),
            refreshes,
        ) { (folderUri, _), _ -> folderUri }
            .mapLatest { folderUri -> folderUri?.let { read(it) } }
        combine(store.state, folder) { state, listed -> AutoBackupLoaded(state, listed) }
            .stateIn(appScope, SharingStarted.Eagerly, null)
    }

    /** Lists the folder again: a page came back, or files were deleted. */
    fun refresh() {
        refreshes.update { it + 1 }
    }

    /** [refresh], returning once the folder has been listed again: at once with no folder. */
    suspend fun relist() {
        val before = loaded.value ?: return
        if (before.state.folderUri == null) return
        refresh()
        // A new listing is a new folder object; a state change alone keeps the old one.
        loaded.first { it?.folder !== before.folder }
    }

    private suspend fun read(folderUri: String): AutoBackupFolder = try {
        AutoBackupFolder(
            name = backupFolders.displayName(folderUri),
            files = backupFolders.storage(folderUri).list(),
            deviceId = backupDevice.id(),
        )
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        val isUnreachable = error is SecurityException || error is FileNotFoundException || error is IllegalArgumentException
        // Recorded, so the Settings row says it too until a backup gets through. Best effort:
        // a write that fails too must not leave this app-scoped flow, where it would end the app.
        if (isUnreachable) {
            try {
                store.setError(ScheduledBackupError.FOLDER)
            } catch (writeError: CancellationException) {
                throw writeError
            } catch (_: Exception) {
            }
        }
        AutoBackupFolder(name = null, files = null, isUnreachable = isUnreachable)
    }
}
