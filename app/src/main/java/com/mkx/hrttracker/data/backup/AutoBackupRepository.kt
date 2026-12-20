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
import kotlinx.coroutines.flow.updateAndGet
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

/**
 * Automatic backup's state, and its folder when it has one and it has been listed: null while a
 * folder just chosen is listed for the first time. [listedRefresh]: the [AutoBackupRepository.refresh]
 * the listing began after.
 */
class AutoBackupLoaded(val state: ScheduledBackupState, val folder: AutoBackupFolder?, val listedRefresh: Int = 0)

/** A listing of [folderUri], begun after refresh [refresh]. */
private class Listing(val folderUri: String?, val refresh: Int, val folder: AutoBackupFolder?)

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

    /**
     * Manage backups' delete under way. Here rather than in its page's view model, as the delete
     * runs in the app's scope: the app closed and opened again during it shows it too.
     */
    val isDeleting = MutableStateFlow(false)

    /** Null until the first read; started by the first access. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val loaded: StateFlow<AutoBackupLoaded?> by lazy {
        val listing = combine(
            store.state.map { it.folderUri to it.lastSuccessAt }.distinctUntilChanged(),
            refreshes,
        ) { (folderUri, _), refresh -> folderUri to refresh }
            .mapLatest { (folderUri, refresh) -> Listing(folderUri, refresh, folderUri?.let { read(it) }) }
        // The folder before a change isn't listed as the new one while the new one is read.
        combine(store.state, listing) { state, listed ->
            AutoBackupLoaded(state, listed.folder.takeIf { listed.folderUri == state.folderUri }, listed.refresh)
        }.stateIn(appScope, SharingStarted.Eagerly, null)
    }

    /** Lists the folder again: a page came back, or files were deleted. */
    fun refresh() {
        refreshes.update { it + 1 }
    }

    /**
     * [refresh], returning once the folder has been listed again: at once with no folder, or when
     * it goes. Not on a listing begun before, which a slow folder can finish after this asks.
     */
    suspend fun relist() {
        if (loaded.value?.state?.folderUri == null) return
        val target = refreshes.updateAndGet { it + 1 }
        loaded.first { it != null && (it.state.folderUri == null || it.listedRefresh >= target) }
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
