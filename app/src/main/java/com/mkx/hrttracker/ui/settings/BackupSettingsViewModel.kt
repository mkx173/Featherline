package com.mkx.hrttracker.ui.settings

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.AuthenticatorNames
import com.mkx.hrttracker.data.backup.AutoBackupFolder
import com.mkx.hrttracker.data.backup.AutoBackupRepository
import com.mkx.hrttracker.data.backup.BackUpNowStatus
import com.mkx.hrttracker.data.backup.BackupDecryptionException
import com.mkx.hrttracker.data.backup.abandonableIo
import com.mkx.hrttracker.data.backup.BackupDevice
import com.mkx.hrttracker.data.backup.BackupExportService
import com.mkx.hrttracker.data.backup.BackupFolders
import com.mkx.hrttracker.data.backup.BackupKeyReadFailedException
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.data.backup.BackupKeyStore
import com.mkx.hrttracker.data.backup.BackupKeyUnreadableException
import com.mkx.hrttracker.data.backup.ChosenFileExistsException
import com.mkx.hrttracker.data.backup.BackupRestoreOutcome
import com.mkx.hrttracker.data.backup.BackupRestoreService
import com.mkx.hrttracker.data.backup.CreatedPasskey
import com.mkx.hrttracker.data.backup.DamagedBackupFileException
import com.mkx.hrttracker.data.backup.IncompatibleBackupFileException
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.data.backup.PasskeyCancelledException
import com.mkx.hrttracker.data.backup.PasskeyPrfUnsupportedException
import com.mkx.hrttracker.data.backup.PasskeyNotFoundException
import com.mkx.hrttracker.data.backup.PasskeyProviderUnavailableException
import com.mkx.hrttracker.data.backup.PasskeySlots
import com.mkx.hrttracker.data.backup.PreparedBackupExport
import com.mkx.hrttracker.data.backup.RecoveryKey
import com.mkx.hrttracker.data.backup.RecoveryKeyPasswordManager
import com.mkx.hrttracker.data.backup.SavedKeyCancelledException
import com.mkx.hrttracker.data.backup.SavedKeyUnavailableException
import com.mkx.hrttracker.data.backup.ScheduledBackupError
import com.mkx.hrttracker.data.backup.ScheduledBackupScheduler
import com.mkx.hrttracker.data.backup.ScheduledBackupState
import com.mkx.hrttracker.data.backup.ScheduledBackupStore
import com.mkx.hrttracker.data.backup.SecurityKeyException
import com.mkx.hrttracker.data.backup.SecurityKeyNotLinkedException
import com.mkx.hrttracker.data.backup.SecurityKeyPinBlockedException
import com.mkx.hrttracker.data.backup.SecurityKeyPinNotSetException
import com.mkx.hrttracker.data.backup.SecurityKeySlots
import com.mkx.hrttracker.data.backup.SecurityKeyStatus
import com.mkx.hrttracker.data.backup.SecurityKeyUnavailableException
import com.mkx.hrttracker.data.backup.SecurityKeyUnsupportedException
import com.mkx.hrttracker.data.backup.SecurityKeyWrongPinException
import com.mkx.hrttracker.data.backup.NewBackupFlag
import com.mkx.hrttracker.data.backup.NewerBackupVersionException
import com.mkx.hrttracker.data.backup.StoredBackup
import com.mkx.hrttracker.data.backup.ValidatedBackupSnapshot
import com.mkx.hrttracker.data.backup.WrongRecoveryKeyException
import com.mkx.hrttracker.data.backup.isInternalStorageTree
import com.mkx.hrttracker.data.backup.plainExportFileName
import com.mkx.hrttracker.data.backup.recoveryKeyId
import com.mkx.hrttracker.data.backup.SECURITY_KEY_NAME_MAX_LENGTH
import com.mkx.hrttracker.data.backup.uniqueSecurityKeyName
import com.mkx.hrttracker.data.importer.ExternalImportCommitResult
import com.mkx.hrttracker.data.importer.ExternalImportPreview
import com.mkx.hrttracker.data.importer.ExternalImportService
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.data.importer.ImportSource
import com.mkx.hrttracker.data.importer.WrongImportSourceException
import com.mkx.hrttracker.data.importer.isFeatherlineSnapshot
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.ui.components.AppMessage
import com.mkx.hrttracker.ui.components.AppMessages
import com.mkx.hrttracker.ui.security.AuthenticationPromptRequest
import com.mkx.hrttracker.util.AppLockSecurityManager
import com.mkx.hrttracker.util.AppTimeSnapshot
import com.mkx.hrttracker.util.AppTimeSource
import com.mkx.hrttracker.util.UPDATING_MIN_HOLD_MILLIS
import com.mkx.hrttracker.util.withAppLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class BackupSettingsViewModel @Inject constructor(
    @param:ApplicationContext private val applicationContext: Context,
    private val backupExportService: BackupExportService,
    private val backupRestoreService: BackupRestoreService,
    private val externalImportService: ExternalImportService,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    private val backupKeyStore: BackupKeyStore,
    private val keyringCrypto: KeyringCrypto,
    private val passkeySlots: PasskeySlots,
    private val securityKeySlots: SecurityKeySlots,
    private val recoveryKeyPasswordManager: RecoveryKeyPasswordManager,
    private val appLockSecurityManager: AppLockSecurityManager,
    private val backupDevice: BackupDevice,
    private val autoBackupRepository: AutoBackupRepository,
    private val scheduledBackupScheduler: ScheduledBackupScheduler,
    private val scheduledBackupStore: ScheduledBackupStore,
    private val backupFolders: BackupFolders,
    private val newBackupFlag: NewBackupFlag,
    appTimeSource: AppTimeSource,
    // Delete's result, said on whatever page is open when it ends.
    private val appMessages: AppMessages,
    // Where a read or write the user gave up on runs to its end ([abandonableIo]), and Delete runs.
    @param:AppScope private val appScope: CoroutineScope,
) : ViewModel() {
    // The app's clock: "Last backed up …" moves on with each minute while the page is open.
    val timeSnapshot: StateFlow<AppTimeSnapshot> = appTimeSource.currentSnapshot

    private val pendingPreparedBackupExport = MutableStateFlow<PendingPreparedBackupExport?>(null)
    private val pendingRestoreRequest = MutableStateFlow<PendingBackupRestoreRequest?>(null)
    private val pendingExternalImportPreview = MutableStateFlow<ExternalImportPreview?>(null)
    private val isBackupExportInProgress = MutableStateFlow(false)

    /** Whether the page has the new backup's rows; off, Back up to file asks for a password. */
    val isNewBackupOn: Boolean = newBackupFlag.isOn
    private val isBackupPasswordShown = MutableStateFlow(false)

    // The read or write of a picked folder or file now running, which Cancel on its sheet
    // gives up: the page shows that sheet once it has run for a second.
    private val slowIo = MutableStateFlow<BackupSlowIo?>(null)
    private var slowIoJob: Job? = null
    private val isBackupRestoreInProgress = MutableStateFlow(false)
    private val isExternalImportInProgress = MutableStateFlow(false)
    // Export as JSON's sheet, or its write; null while the prompt or the save dialog is up.
    private val jsonExport = MutableStateFlow<JsonExportStep?>(null)
    // A Featherline JSON file, validated, waiting for its confirm's Import.
    private val pendingFeatherlineImport = MutableStateFlow<PendingFeatherlineImport?>(null)
    private val keySetup = MutableStateFlow<BackupKeySetupUiState?>(null)
    private val restoreKey = MutableStateFlow<BackupRestoreKeyUiState?>(null)
    private val encryptionKey = MutableStateFlow(BackupEncryptionKeyUiState())
    // Save to password manager is shown and Choose's row usable; false for the rest
    // of the session once a call finds no password manager.
    private val isPasswordManagerOffered = MutableStateFlow(recoveryKeyPasswordManager.canOffer())

    /**
     * Unlock's Use saved key is shown where Credential Manager can reach a
     * password manager at all, and stays: one that finds none says No saved key found.
     */
    val isSavedKeyOffered: Boolean by lazy { recoveryKeyPasswordManager.isSupported() }
    // A password manager sheet is open.
    private var isPasswordManagerInProgress = false
    private var nextPromptId = 0L

    // What the device credential in [encryptionKey]'s prompt unlocks.
    private var pendingKeyAction: KeyAction? = null
    private var pendingRemoveSlot: KeyringSlot? = null
    // A passkey created without a PRF result, for "One more step"'s Use passkey.
    private var pendingPasskey: CreatedPasskey? = null

    // The running E4 operation (Add, C1, re-link); the sheet's Cancel cancels it.
    private var securityKeyJob: Job? = null
    // What E4's PIN step is for.
    private var securityKeyUse: SecurityKeyUse? = null

    // E2's new MK, held from the install while New key active can still keep
    // an old passkey or security-key slot, then zeroed by [endRelink].
    @VisibleForTesting
    internal var relinkMasterKey: ByteArray? = null
        private set
    // The old slot New key active's Keep is linking.
    private var keepingSlot: KeyringSlot? = null

    // Flow C's MK, from this phone's store (C2 directly) or the file's
    // recovery slot (C1), with the recovery key typed at C1. Kept out of the
    // UI state next to [pendingRestoreRequest]; zeroed by [endRestoreKey] on
    // every exit, onCleared() is only a backstop.
    @VisibleForTesting
    internal var restoreMasterKey: ByteArray? = null
        private set
    private var restoreRecoveryKey: String? = null

    // "Backup restored" on a No-key phone, asking whether to keep the file's key.
    private val restored = MutableStateFlow(false)

    // The restored file's key, held from the restore until "Backup restored"
    // closes and zeroed then. Memory only: a process death on that page adopts
    // nothing and leaves this phone at No key, as a failed install does.
    @VisibleForTesting
    internal var restoredKey: RestoredKey? = null
        private set

    // Key setup's MK, generated with [keySetup]'s recovery key. Kept out of
    // the UI state; zeroed by [endKeySetup] on every exit, onCleared() is
    // only a backstop.
    @VisibleForTesting
    internal var keySetupMasterKey: ByteArray? = null
        private set
    private val externalImportEventsInternal = MutableSharedFlow<ExternalImportEvent>(
        replay = 1,
        extraBufferCapacity = 4,
    )

    // Replay the most recent result so the UI still sees it after a config
    // change recreates the collector; without replay the success/failure
    // toast would be lost in the gap. The restored locale and dark mode
    // apply in place (the manifest handles them), so they don't recreate it.
    private val restoreEvents = MutableSharedFlow<BackupRestoreEvent>(
        replay = 1,
        extraBufferCapacity = 4,
    )
    // Replayed like restoreEvents: the export outlives a recreation, and the new
    // composition still has to launch the save dialog or show the result.
    private val exportEvents = MutableSharedFlow<BackupExportEvent>(
        replay = 1,
        extraBufferCapacity = 4,
    )

    val uiState: StateFlow<BackupSettingsUiState> = combine(
        pendingPreparedBackupExport,
        pendingRestoreRequest,
        pendingExternalImportPreview,
        isBackupExportInProgress,
        isBackupRestoreInProgress,
        isExternalImportInProgress,
        keySetup,
        restoreKey,
        encryptionKey,
        isPasswordManagerOffered,
        restored,
        jsonExport,
        pendingFeatherlineImport,
        slowIo,
        isBackupPasswordShown,
    ) { values ->
        BackupSettingsUiState(
            pendingPreparedBackupExport = values[0] as PendingPreparedBackupExport?,
            pendingRestoreRequest = values[1] as PendingBackupRestoreRequest?,
            pendingExternalImportPreview = values[2] as ExternalImportPreview?,
            isBackupExportInProgress = values[3] as Boolean,
            isBackupRestoreInProgress = values[4] as Boolean,
            isExternalImportInProgress = values[5] as Boolean,
            keySetup = values[6] as BackupKeySetupUiState?,
            restoreKey = values[7] as BackupRestoreKeyUiState?,
            encryptionKey = values[8] as BackupEncryptionKeyUiState,
            isPasswordManagerOffered = values[9] as Boolean,
            isRestoredShown = values[10] as Boolean,
            jsonExport = values[11] as JsonExportStep?,
            pendingFeatherlineImport = values[12] as PendingFeatherlineImport?,
            slowIo = values[13] as BackupSlowIo?,
            isBackupPasswordShown = values[14] as Boolean,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BackupSettingsUiState(),
    )

    init {
        viewModelScope.launch {
            runCatching { backupExportService.discardAbandonedPreparedBackups() }
        }
    }

    // Automatic backup: its rows, and the Manage backups page's list. The folder is listed again
    // on each backup, on a folder change and when the page asks (it resumed).
    private val autoBackupMessage = MutableStateFlow<Int?>(null)
    private val isRefreshingBackups = MutableStateFlow(false)

    val autoBackup: StateFlow<AutoBackupUiState> = combine(
        // Read ahead from Settings and kept live (AutoBackupRepository), as calibration's data;
        // no placeholder first, so the switch and the count never show a default that flips.
        autoBackupRepository.loaded.filterNotNull(),
        autoBackupMessage,
        autoBackupRepository.isDeleting,
        isRefreshingBackups,
    ) { loaded, messageRes, isDeleting, isRefreshing ->
        autoBackupUiState(loaded.state, loaded.folder, messageRes, isDeleting, isRefreshing)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        // Already read when the page opens, so its first frame has it.
        initialValue = autoBackupRepository.loaded.value
            ?.let { autoBackupUiState(it.state, it.folder, null, autoBackupRepository.isDeleting.value, false) }
            ?: AutoBackupUiState(),
    )

    private fun autoBackupUiState(
        state: ScheduledBackupState,
        folder: AutoBackupFolder?,
        messageRes: Int?,
        isDeleting: Boolean,
        isRefreshing: Boolean,
    ): AutoBackupUiState =
        AutoBackupUiState(
            isLoaded = true,
            isOn = state.isOn,
            folderUri = state.folderUri,
            folderName = folder?.name,
            lastSuccessAt = state.lastSuccessAt,
            onSince = state.onSince,
            dailyWorkRanAt = state.dailyWorkRanAt,
            dailyWorkLate = state.dailyWorkLate,
            checkDismissedAt = state.checkDismissedAt,
            failureLineHidden = state.failureLineHidden,
            // A folder the page can't list says so before a backup has tried it.
            error = state.error ?: ScheduledBackupError.FOLDER.takeIf { state.isOn && folder?.isUnreachable == true },
            files = folder?.files,
            deviceId = folder?.deviceId,
            isDeleting = isDeleting,
            isRefreshing = isRefreshing,
            messageRes = messageRes,
        )

    /** A page came back. Not during a delete, which lists the folder once it ends: no sooner. */
    fun refreshAutoBackup() {
        if (!autoBackupRepository.isDeleting.value) autoBackupRepository.refresh()
    }

    /**
     * The folder picker's answer, turning automatic backup on or moving it: the new
     * folder's grant, the old one's released, and a backup now. Null (cancelled)
     * changes nothing.
     */
    fun onAutoBackupFolderChosen(folderUri: Uri?) {
        val uri = folderUri?.toString() ?: return
        // Local only: an SD card or another app's folder is refused before any grant.
        if (!isInternalStorageTree(uri)) {
            autoBackupMessage.value = R.string.settings_backup_auto_error_internal_only
            return
        }
        viewModelScope.launch {
            try {
                backupFolders.takeGrant(uri)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                autoBackupMessage.value = R.string.settings_backup_auto_error_folder
                return@launch
            }
            val oldUri = scheduledBackupStore.current().folderUri
            // ponytail: after a failed write (disk full) the grant just taken stays; picking the
            // folder again uses it.
            if (!saveAutoBackupFolder(uri)) return@launch
            if (oldUri != null && oldUri != uri) backupFolders.releaseGrant(oldUri)
            scheduledBackupScheduler.queueDaily()
            backUpNowRunId.value = scheduledBackupScheduler.queueNow()
        }
    }

    /** Dismiss, Open App info or [forever] "Don’t remind me again" on the backup failure sheet. */
    fun dismissChecks(forever: Boolean) {
        viewModelScope.launch {
            dismissPermissionChecks(medicationReminderScheduler, scheduledBackupStore, hideBackup = forever)
        }
    }

    /** The files stay in the folder; the daily work stays for the reminders. */
    fun turnOffAutoBackup() {
        viewModelScope.launch {
            val oldUri = scheduledBackupStore.current().folderUri ?: return@launch
            if (!saveAutoBackupFolder(null)) return@launch
            scheduledBackupScheduler.cancelNow()
            backupFolders.releaseGrant(oldUri)
        }
    }

    // False when the write failed: said so, and automatic backup stays as it was.
    private suspend fun saveAutoBackupFolder(folderUri: String?): Boolean = try {
        scheduledBackupStore.setFolder(folderUri)
        true
    } catch (_: IOException) {
        autoBackupMessage.value = R.string.settings_update_failed
        false
    }

    // Automatic backup stopped at a key error runs again under the new key. Best effort: the
    // daily work or the next app start catches it up.
    private suspend fun notifyKeyInstalled() {
        try {
            scheduledBackupScheduler.onKeyInstalled()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
        }
    }

    // The run Back up now (or turning automatic backup on) started, which its line follows
    // until the page is left. Never a daily or app-open run.
    private val backUpNowRunId = MutableStateFlow<UUID?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val backUpNowStatus: StateFlow<BackUpNowStatus?> = backUpNowRunId
        .flatMapLatest { id -> id?.let(scheduledBackupScheduler::runStatus) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun backUpNow() {
        if (backUpNowStatus.value == BackUpNowStatus.RUNNING) return
        backUpNowRunId.value = scheduledBackupScheduler.backUpNow()
    }

    /** The page was left: Back up now's line goes back to when the last backup was. */
    fun clearBackUpNowStatus() {
        backUpNowRunId.value = null
    }

    /** A row on the Manage backups page: its bytes, then the restore as for a picked file. */
    fun openStoredBackup(file: StoredBackup) {
        if (isBackupRestoreInProgress.value || pendingRestoreRequest.value != null) return
        setBackupRestoreInProgress(true)
        viewModelScope.launch {
            try {
                val folderUri = scheduledBackupStore.current().folderUri ?: return@launch
                val encryptedBytes = backupFolders.storage(folderUri).get(file)
                var transferred = false
                try {
                    backupRestoreService.validateBackupBytes(encryptedBytes)
                    setPendingRestoreRequest(backupFolders.documentUri(folderUri, file), file.name, encryptedBytes)
                    transferred = true
                } finally {
                    if (!transferred) encryptedBytes.fill(0)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // A file that is gone leaves the list too.
                refreshAutoBackup()
                restoreEvents.tryEmit(BackupRestoreEvent.Failure(error))
            } finally {
                setBackupRestoreInProgress(false)
            }
        }
    }

    /** Manage backups' pull to refresh: the folder listed again. */
    fun pullRefreshAutoBackup() {
        if (isRefreshingBackups.value || autoBackupRepository.isDeleting.value) return
        isRefreshingBackups.value = true
        viewModelScope.launch {
            try {
                relistAfterHold {}
            } finally {
                isRefreshingBackups.value = false
            }
        }
    }

    /**
     * Manage backups' work under its indicator: [work], then the folder listed again, no sooner
     * than [UPDATING_MIN_HOLD_MILLIS] after the start, so the list changes as the indicator leaves.
     */
    private suspend fun <T> relistAfterHold(work: suspend () -> T): T = coroutineScope {
        val hold = launch { delay(UPDATING_MIN_HOLD_MILLIS) }
        val result = work()
        hold.join()
        autoBackupRepository.relist()
        result
    }

    /**
     * Delete on the Manage backups page, under the pull to refresh indicator, until the folder
     * has been listed again. It runs in the app's scope, so the user can leave, and its result
     * is a snackbar on whatever page is open then.
     */
    fun deleteStoredBackups(files: List<StoredBackup>) {
        if (files.isEmpty() || !autoBackupRepository.isDeleting.compareAndSet(false, true)) return
        appScope.launch {
            val failed = try {
                relistAfterHold {
                    val folderUri = scheduledBackupStore.current().folderUri ?: return@relistAfterHold files.size
                    val storage = backupFolders.storage(folderUri)
                    files.count { file ->
                        try {
                            storage.delete(file)
                            false
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            true
                        }
                    }
                }
            } finally {
                autoBackupRepository.isDeleting.value = false
            }
            val total = files.size
            appMessages.post(
                when {
                    failed == 0 -> AppMessage(isError = false) {
                        it.resources.getQuantityString(R.plurals.settings_backup_files_deleted, total, total)
                    }
                    total == 1 -> AppMessage(isError = true) { it.getString(R.string.settings_backup_files_delete_failed) }
                    else -> AppMessage(isError = true) {
                        it.resources.getQuantityString(R.plurals.settings_backup_files_delete_failed_some, failed, failed)
                    }
                },
            )
        }
    }

    fun consumeAutoBackupMessage() {
        autoBackupMessage.value = null
    }

    // Null until the store's first read; the footer treats that as unknown.
    val backupKeyState: StateFlow<BackupKeyState?> = backupKeyStore.keyState

    /** That read failed: the page shows without the key's rows, in place of its spinner. */
    val backupKeyReadFailed: StateFlow<Boolean> = backupKeyStore.keyReadFailed

    /** The page came back: a first read that failed (it is read ahead, at launch) is tried again. */
    fun retryBackupKeyRead() {
        backupKeyStore.retryKeyState()
    }

    /**
     * The Backup page comes to the front, at first or back from another app. A password
     * manager set up meanwhile is offered again: "none on this device" held only until now.
     */
    fun onPageStart() {
        if (!isPasswordManagerOffered.value && !isPasswordManagerInProgress) {
            recoveryKeyPasswordManager.retry()
            if (recoveryKeyPasswordManager.canOffer()) {
                isPasswordManagerOffered.value = true
                keySetup.update { it?.copy(unavailable = it.unavailable - SetupChoice.PASSWORD_MANAGER) }
                encryptionKey.update { it.copy(isShownRecoveryKeyPasswordManagerMissing = false) }
            }
        }
    }

    // E4's status line, while the sheet is open.
    val securityKeyStatus: StateFlow<SecurityKeyStatus?> = securityKeySlots.status

    /**
     * E3 Add: the two-choice sheet when both can work, else the one that can. Null where
     * neither can: no Add, and no Passkeys row on the Backup page for a key without any.
     */
    val addKeyChoice: AddKeyChoice? by lazy {
        val canPasskey = passkeySlots.canOffer()
        when {
            !securityKeySlots.isAvailable() -> AddKeyChoice.PASSKEY.takeIf { canPasskey }
            canPasskey -> AddKeyChoice.BOTH
            else -> AddKeyChoice.SECURITY_KEY
        }
    }

    /**
     * Back up: prepares the export with this phone's key and asks for a
     * folder (Flow B). The main page offers it only with a key; at No key
     * nothing happens, and the page's Set up card is the way in. A key the
     * Keystore has lost for good starts the setup instead.
     */
    fun onBackupToFileClick() {
        if (!newBackupFlag.isOn) {
            isBackupPasswordShown.value = true
            return
        }
        if (keySetup.value != null) return
        launchBackupExport {
            var mk: ByteArray? = null
            var isKeyLost = false
            try {
                // Asked on every tap: keyState may still be null (not read yet).
                mk = try {
                    backupKeyStore.masterKey()
                } catch (_: BackupKeyUnreadableException) {
                    // ponytail: the Keystore can't decrypt the MK blob, and it
                    // won't for the rest of this process. Set up a new key:
                    // install overwrites both halves.
                    isKeyLost = true
                    null
                }
                // Any other failure (the keyring file, say) is an export
                // failure, never a reason to replace a key this phone holds.
                val keyringJson = mk?.let { backupKeyStore.keyringJson() }
                if (mk != null && keyringJson != null) {
                    return@launchBackupExport prepareBackupExport(mk, keyringJson)
                }
            } finally {
                mk?.fill(0)
            }
            if (isKeyLost) startKeySetup(isReplace = false)
            null
        }
    }

    /** The password page's Continue: the backup under [password], then the save dialog. */
    fun confirmBackupPassword(password: String) = launchBackupExport {
        try {
            backupExportService.prepareBackupExport(password).also(::holdPreparedBackup)
        } finally {
            isBackupPasswordShown.value = false
        }
    }

    /** The password page's Cancel or Back; not while it encrypts. */
    fun dismissBackupPassword() {
        if (!isBackupExportInProgress.value) isBackupPasswordShown.value = false
    }

    /**
     * The main page's Set up (No key): intro, recovery key, Confirm, then the
     * Choose page. Nothing is written until one way to unlock succeeds.
     */
    fun onSetUpClick() {
        if (isBackupExportInProgress.value || keySetup.value != null) return
        startKeySetup(isReplace = false)
    }

    // A new MK and recovery key, held here until the install. [hasRowsStep]: Replace's
    // New key active has rows (the password manager's, old passkeys or security keys to keep).
    private fun startKeySetup(isReplace: Boolean, hasRowsStep: Boolean = false) {
        val secureRandom = SecureRandom()
        keySetupMasterKey?.fill(0)
        keySetupMasterKey = ByteArray(MASTER_KEY_LENGTH_BYTES).also(secureRandom::nextBytes)
        val unavailable = buildMap {
            if (!isPasswordManagerOffered.value) put(SetupChoice.PASSWORD_MANAGER, R.string.settings_backup_password_manager_unavailable)
            if (!passkeySlots.canOffer()) put(SetupChoice.PASSKEY, R.string.settings_backup_passkey_no_provider)
            if (!securityKeySlots.isAvailable()) put(SetupChoice.SECURITY_KEY, R.string.settings_backup_security_key_unavailable)
        }
        // Every row, those this phone can't use dimmed with why; none usable, no Choose. Replace
        // has none: New key active offers the password manager and keeps the old keys.
        val choices = if (!isReplace && unavailable.size < SetupChoice.entries.size) SetupChoice.entries else emptyList()
        keySetup.value = BackupKeySetupUiState(
            recoveryKey = RecoveryKey.generate(secureRandom),
            recoverySlotId = keyringCrypto.freshSlotId(isFree = backupKeyStore::isKeyIdFree),
            isReplace = isReplace,
            choices = choices,
            unavailable = if (choices.isEmpty()) emptyMap() else unavailable,
            hasLastStep = choices.isNotEmpty() || hasRowsStep,
        )
    }

    /**
     * The intro's Continue: the recovery key. Replace from the Recovery key page closes that
     * page now, under the flow's window, which has long been on screen: see [onReplaceKeyClick].
     */
    fun continueKeySetupIntro() {
        keySetup.update { it?.copy(isIntroShown = false, isKeyShown = true) }
        dismissShownRecoveryKey()
    }

    // A way to unlock or the install is running: the flow holds still.
    private fun isKeySetupBusy(): Boolean = keySetup.value?.let { it.isInstalling || it.busyChoice != null } == true

    /**
     * Back, the arrow or the system's: one step back, to Confirm from Choose,
     * to the key from Confirm (what was typed comes back with Confirm), to the intro from the
     * key. On the intro it leaves the flow, asking "Discard this key?" first
     * once the key was shown. Not while a way to unlock or the install runs.
     */
    fun backKeySetup() {
        if (isKeySetupBusy()) return
        val setup = keySetup.value ?: return
        when {
            setup.isIntroShown -> if (setup.isKeyShown) keySetup.value = setup.copy(isDiscardShown = true) else cancelKeySetup()
            setup.isChoosing -> keySetup.value = setup.copy(isChoosing = false, isNotNowShown = false)
            setup.confirm != null -> keySetup.value = setup.copy(confirm = null, keptConfirmInput = setup.confirm.input)
            else -> keySetup.value = setup.copy(isIntroShown = true)
        }
    }

    /** The discard sheet's Cancel: back to the page, unchanged. */
    fun dismissDiscardKeySetup() {
        keySetup.update { it?.copy(isDiscardShown = false) }
    }

    /** Discard: nothing is written. */
    fun cancelKeySetup() {
        if (isKeySetupBusy()) return
        pendingPasskey = null
        endKeySetup()
    }

    /**
     * I saved it: opens "Confirm your recovery key". Nothing is installed
     * until what is entered there is the key that was shown.
     */
    fun onKeySavedClick() {
        if (isKeySetupBusy()) return
        keySetup.update { it?.copy(isDiscardShown = false, confirm = it.confirm ?: BackupKeyConfirmUiState(input = it.keptConfirmInput)) }
    }

    /** Confirm's field, typed or pasted. */
    fun onKeyConfirmInputChanged(input: String) {
        if (isKeySetupBusy()) return
        keySetup.update { setup ->
            if (setup?.confirm == null || setup.isChoosing) setup else setup.copy(confirm = BackupKeyConfirmUiState(input = input))
        }
    }

    // The setup whose key the Confirm page's field holds, dashes, case and
    // look-alikes aside. Anything else shakes the field.
    private fun confirmedKeySetup(): BackupKeySetupUiState? {
        val setup = keySetup.value ?: return null
        val confirm = setup.confirm ?: return null
        if (RecoveryKey.parse(confirm.input) == setup.recoveryKey) return setup
        keySetup.value = setup.copy(confirm = confirm.copy(wrongAttempts = confirm.wrongAttempts + 1))
        return null
    }

    /**
     * Confirm, with the key shown typed or pasted: the setup's Choose page. For Replace,
     * and where this phone can offer no way to unlock, the key goes in with its recovery
     * slot only, and the flow ends on New key active (Replace) or Setup done.
     */
    fun confirmKeySetup() {
        if (isKeySetupBusy()) return
        val setup = confirmedKeySetup() ?: return
        if (setup.choices.isNotEmpty()) {
            keySetup.value = setup.copy(isChoosing = true)
            return
        }
        val mk = keySetupMasterKey ?: return
        viewModelScope.launch { installKeySetup(setup, mk, slot = null, choice = null) }
    }

    // Choose: [choice]'s row at work, the others wait. Null when the page
    // isn't open, something already runs, or the row isn't offered or usable.
    private fun beginSetupChoice(choice: SetupChoice): Pair<BackupKeySetupUiState, ByteArray>? {
        val setup = keySetup.value ?: return null
        if (!setup.isChoosing || setup.busyChoice != null || setup.isInstalling || !setup.canUse(choice)) return null
        val mk = keySetupMasterKey ?: return null
        return setup.copy(busyChoice = choice).also { keySetup.value = it } to mk
    }

    /** Choose's Not now: asks "Use only your recovery key?" first. Not while a row is at work. */
    fun requestSkipSetupChoice() {
        if (isKeySetupBusy()) return
        keySetup.update { setup -> if (setup?.isChoosing == true) setup.copy(isNotNowShown = true) else setup }
    }

    /** That sheet's Go back: Choose, unchanged. */
    fun dismissSkipSetupChoice() {
        keySetup.update { it?.copy(isNotNowShown = false) }
    }

    /**
     * That sheet's Not now: the key goes in with its recovery slot only, as where
     * this phone offers no way to unlock: Setup done "Kept by you", or New key
     * active for Replace. Not while a row is at work.
     */
    fun skipSetupChoice() {
        val setup = keySetup.value?.takeIf { it.isChoosing } ?: return
        if (isKeySetupBusy()) return
        val mk = keySetupMasterKey ?: return
        // At work at once, so a second tap finds the flow busy; Not now on the page looks disabled.
        keySetup.value = setup.copy(isInstalling = true, isNotNowShown = false)
        viewModelScope.launch { installKeySetup(setup, mk, slot = null, choice = null) }
    }

    // The row's work ended without a key: Choose again, and the snackbar says why if it says.
    private fun endSetupChoice(@StringRes messageRes: Int? = null) {
        keySetup.update { it?.copy(busyChoice = null) }
        messageRes?.let(::showKeyMessage)
    }

    // [choice] turned out not to work on this phone (no password manager or
    // passkey provider, no PRF, no NFC or USB): its row stays, dimmed, with
    // [reasonRes] in place of its detail. Choose stays, Not now included.
    private fun disableSetupChoice(choice: SetupChoice, @StringRes reasonRes: Int) {
        keySetup.update { it?.copy(busyChoice = null, unavailable = it.unavailable + (choice to reasonRes)) }
    }

    // A failed passkey or security key on Choose: why, in the row's place where
    // the phone can't do it, in the snackbar otherwise. A cancel says nothing.
    private fun failSetupChoice(choice: SetupChoice, error: Exception, @StringRes messageRes: Int?) {
        val isUnavailable = error is PasskeyProviderUnavailableException || error is PasskeyPrfUnsupportedException ||
                error is SecurityKeyUnavailableException
        if (isUnavailable && messageRes != null) disableSetupChoice(choice, messageRes) else endSetupChoice(messageRes)
    }

    /**
     * Change password manager was opened, on Choose under a passkey row a password manager
     * without PRF disabled, or on the Add passkey notice: the row, or the notice's Continue,
     * is usable again for the one switched to.
     */
    fun onChangePasswordManager() {
        keySetup.update { setup ->
            if (setup?.unavailable?.get(SetupChoice.PASSKEY) == R.string.settings_backup_passkey_no_prf) {
                setup.copy(unavailable = setup.unavailable - SetupChoice.PASSKEY)
            } else {
                setup
            }
        }
        encryptionKey.update { it.copy(isPasskeyProviderFailed = false) }
    }

    /**
     * Choose, Save to password manager: the recovery key as the one
     * entry, then the install with the recovery slot only. A cancelled
     * sheet stays on Choose, saying nothing; a failure says so under the rows;
     * no password manager dims the row and says so in its place.
     */
    fun chooseSetupPasswordManager(activity: Activity) {
        if (isPasswordManagerInProgress) return
        val (setup, mk) = beginSetupChoice(SetupChoice.PASSWORD_MANAGER) ?: return
        isPasswordManagerInProgress = true
        viewModelScope.launch {
            try {
                recoveryKeyPasswordManager.save(activity, setup.recoveryKey, RecoveryKey.id(setup.recoverySlotId))
            } catch (error: CancellationException) {
                endSetupChoice()
                throw error
            } catch (_: SavedKeyCancelledException) {
                endSetupChoice()
                return@launch
            } catch (_: SavedKeyUnavailableException) {
                isPasswordManagerOffered.value = false
                disableSetupChoice(SetupChoice.PASSWORD_MANAGER, R.string.settings_backup_password_manager_unavailable)
                return@launch
            } catch (_: Exception) {
                endSetupChoice(R.string.settings_backup_key_save_failed)
                return@launch
            } finally {
                isPasswordManagerInProgress = false
            }
            installKeySetup(setup, mk, slot = null, choice = SetupChoice.PASSWORD_MANAGER)
        }
    }

    /**
     * Choose, Passkey: creates one and wraps the held MK under it, then the
     * install with its slot. Without a PRF result at creation, "One more
     * step" first. A cancel stays on Choose; a failure says why there.
     */
    fun chooseSetupPasskey(activity: Activity) {
        val (setup, heldMk) = beginSetupChoice(SetupChoice.PASSKEY) ?: return
        // A copy for the passkey's work: Back or onCleared() zeroes the held one meanwhile.
        val mk = heldMk.copyOf()
        viewModelScope.launch {
            val slot = try {
                // A passkey's ID has no word, so it can't be the setup's recovery key's either.
                val slotId = keyringCrypto.freshSlotId(RecoveryKey::passkeyId, backupKeyStore::isKeyIdFree)
                val created = passkeySlots.create(activity, slotId)
                if (created.prfOutput == null) {
                    pendingPasskey = created
                    encryptionKey.update { it.copy(passkeyVerify = PasskeyVerifyUiState(isSetup = true)) }
                    endSetupChoice()
                    return@launch
                }
                passkeySlots.finish(activity, created, mk)
            } catch (error: CancellationException) {
                endSetupChoice()
                throw error
            } catch (error: Exception) {
                failSetupChoice(SetupChoice.PASSKEY, error, setupPasskeyErrorRes(error))
                return@launch
            }
            passkeySlots.failedProviderAaguid = null
            installKeySetup(setup, mk, slot, SetupChoice.PASSKEY)
        }.invokeOnCompletion { mk.fill(0) }
    }

    // A passkey's failure on Choose. No PRF names the password manager that
    // just saved it, remembered so its next passkey fails at once.
    @StringRes
    private fun setupPasskeyErrorRes(error: Exception): Int? {
        if (error is PasskeyPrfUnsupportedException) error.aaguid?.let { passkeySlots.failedProviderAaguid = it }
        return addErrorMessageRes(error)
    }

    /** Choose, Security key: E4's PIN and touch sheets over the page, then the install. */
    fun chooseSetupSecurityKey() {
        beginSetupChoice(SetupChoice.SECURITY_KEY) ?: return
        showSecurityKeyPin(SecurityKeyUse.SETUP)
    }

    private fun setupSecurityKey(activity: Activity, pin: CharArray) {
        val setup = keySetup.value?.takeIf { it.busyChoice == SetupChoice.SECURITY_KEY }
        // A copy for the key's thread: Back or onCleared() zeroes the held one meanwhile.
        val mk = keySetupMasterKey?.copyOf()
        if (setup == null || mk == null) {
            mk?.fill(0)
            pin.fill(' ')
            encryptionKey.update { it.copy(securityKeyPrompt = null) }
            return
        }
        encryptionKey.update { it.copy(securityKeyPrompt = SecurityKeyPromptUiState()) }
        securityKeyJob = viewModelScope.launch {
            val slot = try {
                securityKeySlots.add(activity, mk, pin)
            } catch (error: CancellationException) {
                // Cancel on the sheet: [cancelSecurityKey] ended the row's work.
                throw error
            } catch (error: SecurityKeyWrongPinException) {
                showSecurityKeyPin(SecurityKeyUse.SETUP, isWrongPin = true, retries = error.retries)
                return@launch
            } catch (error: Exception) {
                securityKeyJob = null
                encryptionKey.update { it.copy(securityKeyPrompt = null) }
                failSetupChoice(SetupChoice.SECURITY_KEY, error, slotErrorMessageRes(error, isSecurityKey = true))
                return@launch
            } finally {
                pin.fill(' ')
            }
            // The key was touched for it: a Cancel now is too late.
            securityKeyJob = null
            installKeySetup(setup, mk, slot, SetupChoice.SECURITY_KEY)
            encryptionKey.update { it.copy(securityKeyPrompt = null) }
        }.apply { invokeOnCompletion { mk.fill(0) } }
    }

    /**
     * Installs the setup's key with [slot] (null: the recovery slot only),
     * then Setup done, or New key active for Replace. Until here nothing was
     * written: the slot was made with the held MK. One [BackupKeyStore.install]
     * writes the keyring with every slot, the recovery key, then MK, and puts
     * the old ones back if a write throws, so the key goes in with its slot or
     * not at all, and Replace's old key stays until then. A failure stays on
     * the page with its message.
     *
     * Works on its own copy of [heldMk]: the install runs on after the
     * ViewModel is cleared, and onCleared() zeroes the held key meanwhile.
     */
    private suspend fun installKeySetup(
        setup: BackupKeySetupUiState,
        heldMk: ByteArray,
        slot: KeyringSlot?,
        choice: SetupChoice?,
    ) {
        val mk = heldMk.copyOf()
        keySetup.update { it?.copy(isInstalling = true) }
        try {
            // The slot exists now (a passkey, a touched key): leaving the screen mustn't strand it.
            withContext(NonCancellable) {
                // Replace: the old passkey and security-key slots, offered to
                // keep once the new key is in. Each kind only where this phone
                // can use it; elsewhere their slots are dropped.
                // A read that only failed just now stops the replace: going
                // on would drop every slot without asking.
                val oldSlots = if (setup.isReplace) {
                    val canUsePasskeys = passkeySlots.canOffer()
                    val canUseSecurityKeys = securityKeySlots.isAvailable()
                    try {
                        backupKeyStore.keyringJson()?.let { json ->
                            // That read refreshed keyState from this keyring, its
                            // slots' AAGUIDs opened with the old MK: New key active names them.
                            val opened = (backupKeyStore.keyState.value as? BackupKeyState.Key)
                                ?.let { it.passkeySlots + it.securityKeySlots }.orEmpty().associateBy { it.id }
                            keyringCrypto.decode(json).slots.filter {
                                (canUsePasskeys && it.type == KeyringCrypto.SLOT_TYPE_PASSKEY) ||
                                        (canUseSecurityKeys && it.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY)
                            }.map { opened[it.id] ?: it }
                        }
                    } catch (_: BackupKeyUnreadableException) {
                        // The old key is lost for good; there is nothing to keep.
                        null
                    }.orEmpty()
                } else {
                    emptyList()
                }
                // Argon2id (64 MiB, t=3): off the main thread, as at unlock.
                val keyring = withContext(Dispatchers.Default) {
                    keyringCrypto.newKeyring(
                        mk,
                        setup.recoveryKey,
                        now = System.currentTimeMillis(),
                        // The id a save to the password manager at Choose already named the key by.
                        recoverySlotId = setup.recoverySlotId.ifEmpty { keyringCrypto.freshSlotId(isFree = backupKeyStore::isKeyIdFree) },
                    )
                }
                // A new keyring for a new MK, so the model's encode loses nothing.
                // Replace carries no part of the old one: its slots and anything a
                // newer build put there are under the old MK. Keep re-links a slot
                // into this one with addSlot.
                backupKeyStore.install(
                    mk,
                    setup.recoveryKey,
                    keyringCrypto.encode(keyring.copy(slots = keyring.slots + listOfNotNull(slot))),
                )
                // The result page first, so the flow's window never finds nothing to show.
                if (setup.isReplace) {
                    endRelink()
                    // Not onto a cleared ViewModel: its onCleared() has run, and nothing would zero it.
                    if (viewModelScope.isActive) relinkMasterKey = mk.copyOf()
                    encryptionKey.update {
                        it.copy(
                            newKeyActive = NewKeyActiveUiState(
                                slots = oldSlots,
                                slotsTitleRes = backupPasskeysTitleRes(addKeyChoice),
                                stepCount = setup.stepCount,
                                // The password manager still holds the old key.
                                hasPasswordManagerRow = isPasswordManagerOffered.value,
                            ),
                        )
                    }
                    try {
                        scheduledBackupScheduler.onKeyReplaced()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        // The key is in. Unqueued, the backup runs at the next app start or daily
                        // run, but the old files stay until another Replace.
                    }
                } else {
                    notifyKeyInstalled()
                    encryptionKey.update {
                        it.copy(setupDone = SetupDoneUiState(
                                choice = choice,
                                slot = slot,
                                stepCount = setup.stepCount,
                            ))
                    }
                }
                endKeySetup()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            keySetup.update { it?.copy(isInstalling = false, busyChoice = null) }
            showKeyMessage(if (setup.isReplace) R.string.settings_backup_replace_key_failed else R.string.settings_backup_setup_failed)
        } finally {
            mk.fill(0)
        }
    }

    /** Setup done's Done, X or Back: the main page. */
    fun dismissSetupDone() {
        encryptionKey.update { it.copy(setupDone = null) }
    }

    /**
     * Save to password manager, on the Recovery key page: the key on screen as
     * the password of the one entry; a later save, after Replace say, updates
     * it. A cancelled sheet says nothing; one that finds no password manager
     * dims the button and says why in the snackbar; any other failure says so
     * there and leaves the button for another try.
     */
    fun saveRecoveryKeyToPasswordManager(activity: Activity) {
        val recoveryKey = encryptionKey.value.shownRecoveryKey ?: return
        if (!isPasswordManagerOffered.value || isPasswordManagerInProgress) return
        isPasswordManagerInProgress = true
        viewModelScope.launch {
            try {
                recoveryKeyPasswordManager.save(activity, recoveryKey, installedRecoveryKeyId())
                // Saved on the page that asked only: it may have closed under the sheet.
                encryptionKey.update {
                    if (it.shownRecoveryKey == recoveryKey) it.copy(isShownRecoveryKeySaved = true) else it
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: SavedKeyUnavailableException) {
                // The button stays, dimmed, and the snackbar says why.
                isPasswordManagerOffered.value = false
                showRecoveryKeySaveError(recoveryKey, R.string.settings_backup_password_manager_unavailable)
            } catch (_: SavedKeyCancelledException) {
                // A closed sheet says nothing.
            } catch (_: Exception) {
                // The button stays for another try.
                showRecoveryKeySaveError(recoveryKey, R.string.settings_backup_key_save_failed)
            } finally {
                isPasswordManagerInProgress = false
            }
        }
    }

    // The installed key's [RecoveryKey.id], from the keyring the store last read.
    private fun installedRecoveryKeyId(): String? = (backupKeyStore.keyState.value as? BackupKeyState.Key)?.recoveryKeyId

    // On the page that asked only: it may have closed under the sheet.
    private fun showRecoveryKeySaveError(recoveryKey: String, @StringRes messageRes: Int) {
        encryptionKey.update {
            if (it.shownRecoveryKey != recoveryKey) {
                it
            } else {
                it.copy(
                    messageRes = messageRes,
                    isShownRecoveryKeyPasswordManagerMissing = messageRes == R.string.settings_backup_password_manager_unavailable,
                )
            }
        }
    }

    /**
     * Use saved key, on Unlock: the password manager's sheet, then the key it
     * returns goes in the field. It isn't submitted. Nothing saved, or no
     * password manager, is the snackbar's; a cancelled sheet says nothing.
     */
    fun useSavedRecoveryKey(activity: Activity) {
        if (restoreKey.value == null || isPasswordManagerInProgress) return
        isPasswordManagerInProgress = true
        viewModelScope.launch {
            try {
                fillRecoveryKeyField(recoveryKeyPasswordManager.read(activity)?.let(RecoveryKey::fieldSymbols))
            } catch (error: CancellationException) {
                throw error
            } catch (_: SavedKeyCancelledException) {
                // Silent.
            } catch (_: SavedKeyUnavailableException) {
                isPasswordManagerOffered.value = false
                fillRecoveryKeyField(null)
            } catch (_: Exception) {
                fillRecoveryKeyField(null)
            } finally {
                isPasswordManagerInProgress = false
            }
        }
    }

    // Into Unlock's field while it isn't at work. Null: none found, or no password manager to
    // ask, which the snackbar says.
    private fun fillRecoveryKeyField(input: String?) {
        val state = restoreKey.value
        if (state == null || state.isUnlocked || state.isUnlocking) return
        if (input != null) {
            onUnlockInputChanged(input)
        } else {
            showKeyMessage(
                if (isPasswordManagerOffered.value) {
                    R.string.settings_backup_key_no_saved
                } else {
                    R.string.settings_backup_password_manager_unavailable
                }
            )
        }
    }

    /** E1 Recovery key: the device credential, then Show. */
    fun onShowRecoveryKeyClick() = requestKeyCredential(KeyAction.SHOW)

    /**
     * E2, from the Recovery key page: the intro and the new key. That page opened
     * behind the device credential a moment ago, so it doesn't ask again. It stays
     * under the flow's window through the intro, and Back there returns to it; the
     * intro's Continue closes it. Closed as the flow's window came up, the secure
     * window went while the new one was still coming in, and the screen went black.
     */
    fun onReplaceKeyClick() {
        if (isBackupExportInProgress.value || keySetup.value != null) return
        if (encryptionKey.value.shownRecoveryKey != null) {
            runKeyAction(KeyAction.REPLACE)
            return
        }
        requestKeyCredential(KeyAction.REPLACE)
    }

    // No screen lock: go ahead without a prompt, as the threat model allows.
    private fun requestKeyCredential(action: KeyAction) {
        if (appLockSecurityManager.isScreenLockMissing()) {
            runKeyAction(action)
            return
        }
        appLockSecurityManager.availabilityErrorMessageRes()?.let { messageRes ->
            encryptionKey.update { it.copy(messageRes = messageRes) }
            return
        }
        pendingKeyAction = action
        encryptionKey.update {
            it.copy(
                pendingPrompt = AuthenticationPromptRequest(
                    id = ++nextPromptId,
                    titleRes = when (action) {
                        KeyAction.SHOW -> R.string.settings_backup_show_key_prompt_title
                        KeyAction.REPLACE -> R.string.settings_backup_replace_key
                        KeyAction.REMOVE_SLOT -> if (pendingRemoveSlot?.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) {
                            R.string.settings_backup_remove_security_key
                        } else {
                            R.string.settings_backup_remove_passkey
                        }
                        KeyAction.ADD_SECURITY_KEY -> R.string.settings_backup_add_security_key
                        KeyAction.EXPORT_JSON -> R.string.settings_backup_export_json
                    },
                    subtitleRes = R.string.settings_backup_verify_prompt_subtitle,
                ),
            )
        }
    }

    fun onKeyCredentialAuthenticated() {
        val action = pendingKeyAction ?: return
        pendingKeyAction = null
        encryptionKey.update { it.copy(pendingPrompt = null) }
        runKeyAction(action)
    }

    // Cancel maps to no message, so it stops silently.
    fun onKeyCredentialError(errorCode: Int) {
        pendingKeyAction = null
        encryptionKey.update {
            it.copy(
                pendingPrompt = null,
                messageRes = appLockSecurityManager.promptErrorMessageRes(errorCode),
            )
        }
    }

    private fun runKeyAction(action: KeyAction) {
        when (action) {
            KeyAction.SHOW -> viewModelScope.launch {
                // Any failure, the Keystore's included, ends Show: there is
                // nothing to show and nothing here to repair.
                val recoveryKey = try {
                    backupKeyStore.recoveryKey()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
                encryptionKey.update {
                    if (recoveryKey == null) {
                        it.copy(messageRes = R.string.settings_backup_key_read_failed)
                    } else {
                        it.copy(shownRecoveryKey = recoveryKey)
                    }
                }
            }

            KeyAction.REPLACE -> {
                if (isBackupExportInProgress.value || keySetup.value != null) return
                // New key active's rows: the password manager's, and the old passkeys and
                // security keys to keep, each kind where it works here.
                val key = backupKeyStore.keyState.value as? BackupKeyState.Key
                startKeySetup(
                    isReplace = true,
                    hasRowsStep = isPasswordManagerOffered.value || key != null &&
                            ((key.passkeySlots.isNotEmpty() && passkeySlots.canOffer()) ||
                                    (key.securityKeySlots.isNotEmpty() && securityKeySlots.isAvailable())),
                )
            }

            KeyAction.REMOVE_SLOT -> {
                val slot = pendingRemoveSlot ?: return
                pendingRemoveSlot = null
                encryptionKey.update { it.copy(removeSlot = slot) }
            }

            KeyAction.ADD_SECURITY_KEY -> showSecurityKeyPin(SecurityKeyUse.ADD)

            // The save dialog next; the snapshot is read when the file is written.
            KeyAction.EXPORT_JSON ->
                exportEvents.tryEmit(BackupExportEvent.ChooseJsonFile(plainExportFileName(Instant.now())))
        }
    }

    /** Export as JSON: its sheet first, saying the file isn't encrypted. Needs no backup key. */
    fun onExportJsonClick() {
        if (jsonExport.value == null) jsonExport.value = JsonExportStep.CONFIRM
    }

    fun dismissExportJson() {
        if (jsonExport.value == JsonExportStep.CONFIRM) jsonExport.value = null
    }

    /** The sheet's Export: the screen lock, as for the recovery key, then the save dialog. */
    fun confirmExportJson() {
        if (jsonExport.value != JsonExportStep.CONFIRM) return
        jsonExport.value = null
        requestKeyCredential(KeyAction.EXPORT_JSON)
    }

    /** The save dialog's document, written now; null (cancelled) says nothing. */
    fun onExportJsonFileChosen(fileUri: Uri?) {
        if (fileUri == null || jsonExport.value == JsonExportStep.WRITING) return
        jsonExport.value = JsonExportStep.WRITING
        slowIoJob = viewModelScope.launch {
            val event = try {
                slowIo.value = BackupSlowIo.EXPORTING_DATA
                // Given up: the write ends on its own time, and its file goes then.
                abandonableIo(appScope, onAbandoned = { backupExportService.deleteAbandonedExport(fileUri) }) {
                    backupExportService.writePlainExport(fileUri)
                }
                BackupExportEvent.JsonSaved
            } catch (error: CancellationException) {
                throw error
            } catch (_: ChosenFileExistsException) {
                BackupExportEvent.FileExists
            } catch (_: Exception) {
                BackupExportEvent.JsonFailure
            } finally {
                slowIo.value = null
                jsonExport.value = null
            }
            exportEvents.tryEmit(event)
        }
    }

    /** E3 Add: the two-choice sheet, or straight to the one kind this phone can add. */
    fun onAddKeyClick() {
        if (encryptionKey.value.isPasskeyInProgress) return
        when (addKeyChoice) {
            AddKeyChoice.BOTH -> encryptionKey.update { it.copy(isKeyChoiceShown = true) }
            AddKeyChoice.SECURITY_KEY -> onAddSecurityKeyClick()
            AddKeyChoice.PASSKEY -> onAddPasskeyClick()
            null -> Unit
        }
    }

    /** C1 Use passkey or security key: the same two-choice sheet. */
    fun onUseKeyClick() {
        encryptionKey.update { it.copy(isKeyChoiceShown = true) }
    }

    fun dismissKeyChoice() {
        encryptionKey.update { it.copy(isKeyChoiceShown = false) }
    }

    /**
     * E3 Add passkey: the account notice, with no device credential first;
     * creating the passkey already verifies the user.
     */
    fun onAddPasskeyClick() {
        if (encryptionKey.value.isPasskeyInProgress) return
        encryptionKey.update {
            it.copy(
                isKeyChoiceShown = false,
                isAddPasskeyNoticeShown = true,
                isPasskeyProviderFailed = passkeySlots.failedProviderAaguid != null,
            )
        }
    }

    /**
     * E3 Add security key: the device credential first (as for every change
     * to the keyring), then E4.
     */
    fun onAddSecurityKeyClick() {
        if (encryptionKey.value.isPasskeyInProgress) return
        encryptionKey.update { it.copy(isKeyChoiceShown = false) }
        requestKeyCredential(KeyAction.ADD_SECURITY_KEY)
    }

    // E4's first step for Add, C1 unlock and re-link: the key's PIN. Every
    // call verifies the user, so the key derives the same secret each time.
    private fun showSecurityKeyPin(use: SecurityKeyUse, isWrongPin: Boolean = false, retries: Int? = null) {
        securityKeyUse = use
        encryptionKey.update {
            it.copy(
                securityKeyPrompt = SecurityKeyPromptUiState(
                    needsPin = true,
                    isWrongPin = isWrongPin,
                    pinRetries = retries?.takeIf { count -> count >= 0 },
                ),
                isPasskeyInProgress = false,
            )
        }
    }

    /** E4's PIN step Continue: talks to the key with [pin], never retried on its own. */
    fun submitSecurityKeyPin(activity: Activity, pin: String) {
        if (encryptionKey.value.securityKeyPrompt?.needsPin != true || pin.isEmpty()) return
        val chars = pin.toCharArray()
        when (securityKeyUse) {
            SecurityKeyUse.ADD -> addSecurityKey(activity, chars)
            SecurityKeyUse.UNLOCK -> unlockRestoreWithSecurityKey(activity, chars)
            SecurityKeyUse.RELINK -> linkSecurityKey(activity, chars)
            SecurityKeyUse.SETUP -> setupSecurityKey(activity, chars)
            null -> chars.fill(' ')
        }
    }

    /** E4 Cancel: stops discovery; nothing is written. */
    fun cancelSecurityKey() {
        securityKeyJob?.cancel()
        securityKeyJob = null
        securityKeyUse = null
        restoreKey.update { it?.copy(isUnlocking = false) }
        keepingSlot = null
        // Choose's row is free again, unless the key already went in and installs.
        keySetup.update {
            if (it?.busyChoice == SetupChoice.SECURITY_KEY && !it.isInstalling) it.copy(busyChoice = null) else it
        }
        encryptionKey.update {
            it.copy(
                securityKeyPrompt = null,
                isPasskeyInProgress = false,
                newKeyActive = it.newKeyActive?.copy(keepingId = null),
            )
        }
    }

    /**
     * The app went to the background while E4 waits for the key: cancelled as its Cancel
     * does. NFC reader mode is bound to the activity it was started on, which a
     * recreation meanwhile replaces, and the wait would never hear the key. Not at the PIN
     * step (the PIN may be copied from a password manager), not once the key has answered
     * (its status is cleared: the setup's install), and only while a key's work runs.
     */
    fun onSecurityKeyWaitStopped() {
        val prompt = encryptionKey.value.securityKeyPrompt ?: return
        val status = securityKeyStatus.value
        if (prompt.needsPin || securityKeyJob?.isActive != true || status == null) return
        cancelSecurityKey()
    }

    // E4 after the PIN, then the slot is appended; the sheet turns into "Security key added".
    private fun addSecurityKey(activity: Activity, pin: CharArray) {
        encryptionKey.update {
            it.copy(securityKeyPrompt = SecurityKeyPromptUiState(), isPasskeyInProgress = true)
        }
        securityKeyJob = viewModelScope.launch {
            var mk: ByteArray? = null
            try {
                mk = checkNotNull(backupKeyStore.masterKey()) { "No backup key." }
                val keyringJson = checkNotNull(backupKeyStore.keyringJson())
                val added = securityKeySlots.add(activity, mk, pin)
                // Its model's name or "Security key", numbered where another key has it.
                val name = securityKeyName(added, "").takeIf { it != securityKeyTitle(added) }
                val slot = added.copy(name = name)
                val withSlot = keyringCrypto.addSlot(keyringJson, slot)
                val json = name?.let { keyringCrypto.renameSlot(withSlot, slot.id, mk, it) } ?: withSlot
                // A Cancel now is too late: the user already touched the key for it.
                withContext(NonCancellable) {
                    backupKeyStore.replaceKeyring(json)
                }
                securityKeyJob = null
                encryptionKey.update { it.copy(isPasskeyInProgress = false, addedSlot = slot) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: SecurityKeyWrongPinException) {
                showSecurityKeyPin(SecurityKeyUse.ADD, isWrongPin = true, retries = error.retries)
            } catch (error: Exception) {
                endSecurityKeyAction(slotErrorMessageRes(error, isSecurityKey = true))
            } finally {
                mk?.fill(0)
                pin.fill(' ')
            }
        }
    }

    private fun endSecurityKeyAction(@StringRes messageRes: Int?) {
        securityKeyJob = null
        encryptionKey.update { it.copy(securityKeyPrompt = null, isPasskeyInProgress = false, messageRes = messageRes) }
    }

    // E4's status step while [block] talks to the key with [pin] (C1,
    // re-link); a wrong PIN brings the PIN step back for [use].
    private suspend fun <T> withSecurityKeyPrompt(use: SecurityKeyUse, pin: CharArray, block: suspend () -> T): T {
        encryptionKey.update { it.copy(securityKeyPrompt = SecurityKeyPromptUiState()) }
        return try {
            block()
        } catch (error: SecurityKeyWrongPinException) {
            showSecurityKeyPin(use, isWrongPin = true, retries = error.retries)
            throw error
        } finally {
            pin.fill(' ')
            if (encryptionKey.value.securityKeyPrompt?.needsPin != true) {
                encryptionKey.update { it.copy(securityKeyPrompt = null) }
            }
        }
    }

    fun dismissAddPasskeyNotice() {
        encryptionKey.update { it.copy(isAddPasskeyNoticeShown = false) }
    }

    /**
     * The notice's Continue: creates the passkey and appends its slot, then
     * "Passkey added"; or "One more step" when the password manager gave no
     * PRF result.
     */
    fun confirmAddPasskey(activity: Activity) {
        if (encryptionKey.value.isPasskeyInProgress) return
        encryptionKey.update { it.copy(isAddPasskeyNoticeShown = false, isPasskeyInProgress = true) }
        viewModelScope.launch {
            try {
                val slot = addPasskeySlot(activity)
                encryptionKey.update {
                    if (slot == null) {
                        it.copy(isPasskeyInProgress = false, passkeyVerify = PasskeyVerifyUiState(isSetup = false))
                    } else {
                        it.copy(isPasskeyInProgress = false, addedSlot = slot)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                endPasskeyAction(addErrorMessageRes(error))
            }
        }
    }

    /**
     * "One more step"'s Use passkey: the second system sheet, for the PRF
     * result the creation didn't give. Then "Passkey added" (Setup done in the
     * setup), as without the step. A cancel or failure stays on the step, a
     * failure saying so in the snackbar; a provider without PRF after all ends
     * it with that message, back on Choose in the setup.
     */
    fun verifyPasskey(activity: Activity) {
        val verify = encryptionKey.value.passkeyVerify ?: return
        val created = pendingPasskey ?: return
        if (verify.isLeaveShown || encryptionKey.value.isPasskeyInProgress) return
        encryptionKey.update { it.copy(isPasskeyInProgress = true) }
        // The setup's: a copy for the passkey's work, as at Choose.
        val mk = keySetupMasterKey?.takeIf { verify.isSetup }?.copyOf()
        viewModelScope.launch {
            val slot = try {
                if (verify.isSetup) {
                    passkeySlots.finish(activity, created, checkNotNull(mk))
                } else {
                    checkNotNull(addPasskeySlot(activity, created))
                }
            } catch (error: CancellationException) {
                encryptionKey.update { it.copy(isPasskeyInProgress = false) }
                throw error
            } catch (error: PasskeyPrfUnsupportedException) {
                pendingPasskey = null
                // The setup: back on Choose, which says so; Keys: the page's message.
                if (verify.isSetup) {
                    failSetupChoice(SetupChoice.PASSKEY, error, setupPasskeyErrorRes(error))
                    encryptionKey.update { it.copy(passkeyVerify = null, isPasskeyInProgress = false) }
                } else {
                    encryptionKey.update {
                        it.copy(passkeyVerify = null, isPasskeyInProgress = false, messageRes = addErrorMessageRes(error))
                    }
                }
                return@launch
            } catch (error: Exception) {
                // A cancel says nothing.
                endPasskeyAction(slotErrorMessageRes(error))
                return@launch
            }
            pendingPasskey = null
            if (verify.isSetup) {
                // The step stays at work through the install: Setup done, or Choose with why.
                passkeySlots.failedProviderAaguid = null
                keySetup.value?.let { setup -> installKeySetup(setup, checkNotNull(keySetupMasterKey), slot, SetupChoice.PASSKEY) }
                encryptionKey.update { it.copy(passkeyVerify = null, isPasskeyInProgress = false) }
            } else {
                encryptionKey.update { it.copy(passkeyVerify = null, isPasskeyInProgress = false, addedSlot = slot) }
            }
        }.invokeOnCompletion { mk?.fill(0) }
    }

    /** "One more step"'s X, Back or Cancel: "Stop adding the passkey?" first. */
    fun requestLeavePasskeyVerify() {
        if (encryptionKey.value.isPasskeyInProgress) return
        encryptionKey.update { it.copy(passkeyVerify = it.passkeyVerify?.copy(isLeaveShown = true)) }
    }

    /** "Stop adding the passkey?" Cancel: back to the step. */
    fun dismissLeavePasskeyVerify() {
        encryptionKey.update { it.copy(passkeyVerify = it.passkeyVerify?.copy(isLeaveShown = false)) }
    }

    /**
     * Stop: nothing goes in the keyring. The passkey stays in the password
     * manager for the user to delete. The setup is back on Choose.
     */
    fun stopPasskeyVerify() {
        val verify = encryptionKey.value.passkeyVerify ?: return
        if (!verify.isLeaveShown || encryptionKey.value.isPasskeyInProgress) return
        pendingPasskey = null
        encryptionKey.update { it.copy(passkeyVerify = null) }
    }

    /**
     * Creates a passkey for this phone's MK and appends its slot to the
     * keyring. Null: the password manager gave no PRF result, and
     * [pendingPasskey] waits for "One more step". With [created], that step:
     * its second sheet, then the slot.
     */
    private suspend fun addPasskeySlot(activity: Activity, created: CreatedPasskey? = null): KeyringSlot? {
        var mk: ByteArray? = null
        try {
            mk = checkNotNull(backupKeyStore.masterKey()) { "No backup key." }
            val keyringJson = checkNotNull(backupKeyStore.keyringJson())
            val keyring = keyringCrypto.decode(keyringJson)
            // The keyring's passkeys share one PRF salt, so unlock asks for
            // all of them in one sheet.
            val passkey = created ?: passkeySlots.create(
                activity,
                slotId = keyringCrypto.freshSlotId(RecoveryKey::passkeyId, backupKeyStore::isKeyIdFree),
                sharedPrfSalt = keyring.slots.firstOrNull { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }?.prfSalt,
            )
            if (passkey.prfOutput == null && created == null) {
                pendingPasskey = passkey
                return null
            }
            val slot = passkeySlots.finish(activity, passkey, mk)
            // The passkey exists now: leaving the screen (the offer runs in its
            // scope) must not strand it in the password manager without a slot.
            withContext(NonCancellable) {
                backupKeyStore.replaceKeyring(keyringCrypto.addSlot(keyringJson, slot))
                passkeySlots.failedProviderAaguid = null
            }
            return slot
        } catch (error: PasskeyPrfUnsupportedException) {
            // Remembered for the next Add's note, and so it fails at once.
            error.aaguid?.let { passkeySlots.failedProviderAaguid = it }
            throw error
        } finally {
            mk?.fill(0)
        }
    }

    /** "Passkey added" / "Security key added": Done, Back or a scrim tap, a security key's Name field as [name]. */
    fun dismissAddedSlot(name: String? = null) {
        val slot = encryptionKey.value.addedSlot
        encryptionKey.update { it.copy(addedSlot = null, securityKeyPrompt = null) }
        if (slot != null && name != null) saveSecurityKeyName(slot, name)
    }

    /** Passkeys & security keys, a security key's Rename: its sheet. A passkey keeps its password manager's name. */
    fun onRenameSlotClick(slot: KeyringSlot) {
        // ponytail: no device credential, unlike Add and Remove: a name opens nothing.
        if (encryptionKey.value.isPasskeyInProgress || slot.type != KeyringCrypto.SLOT_TYPE_SECURITY_KEY) return
        encryptionKey.update { it.copy(renameSlot = slot) }
    }

    fun dismissRenameSlot() {
        encryptionKey.update { it.copy(renameSlot = null) }
    }

    /** Rename's Save. */
    fun confirmRenameSlot(name: String) {
        val slot = encryptionKey.value.renameSlot ?: return
        encryptionKey.update { it.copy(renameSlot = null) }
        saveSecurityKeyName(slot, name)
    }

    // A security key as the app shows it: its name, its model's, or "Security key".
    private fun securityKeyTitle(slot: KeyringSlot): String = slot.name ?: AuthenticatorNames.of(slot.aaguid)
        ?: applicationContext.withAppLanguage().getString(R.string.settings_backup_security_key)

    // [typed] trimmed (empty, for a new key: the model's name or "Security key"), numbered where another
    // of the keyring's security keys has it.
    private fun securityKeyName(slot: KeyringSlot, typed: String): String {
        val others = (backupKeyStore.keyState.value as? BackupKeyState.Key)?.securityKeySlots.orEmpty().filter { it.id != slot.id }
        val name = typed.trim().take(SECURITY_KEY_NAME_MAX_LENGTH).trim().ifEmpty { securityKeyTitle(slot.copy(name = null)) }
        return uniqueSecurityKeyName(name, others.map(::securityKeyTitle))
    }

    /**
     * [typed] as the security key [slot]'s name, where that changes it: sealed in its
     * meta under MK, as the keyring is readable in every backup file. Its model's name
     * or "Security key" is stored as none, so the latter follows the app's language.
     */
    private fun saveSecurityKeyName(slot: KeyringSlot, typed: String) {
        // Blank is no name: the key keeps the one it has (Back from a cleared field).
        if (typed.isBlank()) return
        // As stored now: the slot on screen may be older than the last write.
        val current = (backupKeyStore.keyState.value as? BackupKeyState.Key)
            ?.securityKeySlots?.firstOrNull { it.id == slot.id } ?: return
        val name = securityKeyName(current, typed)
        if (name == securityKeyTitle(current) || encryptionKey.value.isPasskeyInProgress) return
        val stored = name.takeIf { it != securityKeyTitle(current.copy(name = null)) }
        encryptionKey.update { it.copy(isPasskeyInProgress = true) }
        viewModelScope.launch {
            try {
                val mk = checkNotNull(backupKeyStore.masterKey()) { "No backup key." }
                try {
                    withContext(NonCancellable) {
                        backupKeyStore.replaceKeyring(
                            keyringCrypto.renameSlot(checkNotNull(backupKeyStore.keyringJson()), slot.id, mk, stored)
                        )
                    }
                } finally {
                    mk.fill(0)
                }
                // Setup done's row shows the key as it was added: now by this name.
                encryptionKey.update { state ->
                    val done = state.setupDone?.takeIf { it.slot?.id == slot.id }
                    state.copy(setupDone = done?.copy(slot = current.copy(name = stored)) ?: state.setupDone)
                }
                endPasskeyAction(null)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                endPasskeyAction(R.string.settings_backup_security_keys_update_failed)
            }
        }
    }

    /** E3 Remove (passkey or security key): the device credential, then the confirm. */
    fun onRemoveSlotClick(slot: KeyringSlot) {
        if (encryptionKey.value.isPasskeyInProgress) return
        pendingRemoveSlot = slot
        requestKeyCredential(KeyAction.REMOVE_SLOT)
    }

    fun dismissRemoveSlot() {
        encryptionKey.update { it.copy(removeSlot = null) }
    }

    /**
     * Rewrites the keyring without the slot. A passkey stays in its provider;
     * a security key stores nothing to delete.
     */
    fun confirmRemoveSlot() {
        val slot = encryptionKey.value.removeSlot ?: return
        val slotId = slot.id
        if (encryptionKey.value.isPasskeyInProgress) return
        encryptionKey.update { it.copy(removeSlot = null, isPasskeyInProgress = true) }
        viewModelScope.launch {
            try {
                backupKeyStore.replaceKeyring(
                    keyringCrypto.removeSlot(checkNotNull(backupKeyStore.keyringJson()), slotId)
                )
                endPasskeyAction(null)
                encryptionKey.update {
                    it.copy(
                        doneMessageRes = if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) {
                            R.string.settings_backup_security_key_removed
                        } else {
                            R.string.settings_backup_passkey_removed
                        }
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                endPasskeyAction(
                    if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) {
                        R.string.settings_backup_security_keys_update_failed
                    } else {
                        R.string.settings_backup_passkeys_update_failed
                    }
                )
            }
        }
    }

    /**
     * New key active, Keep: wraps the new MK under this old passkey or
     * security-key slot, as Link did. The row shows its work; the rest of
     * the page waits for it.
     */
    fun keepSlot(activity: Activity, slot: KeyringSlot) {
        val state = encryptionKey.value.newKeyActive ?: return
        if (relinkMasterKey == null || state.keepingId != null || slot.id in state.keptIds) return
        if (state.slots.none { it.id == slot.id }) return
        keepingSlot = slot
        updateNewKeyActive { it.copy(keepingId = slot.id) }
        if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) {
            showSecurityKeyPin(SecurityKeyUse.RELINK)
        } else {
            relink(slot) { mk -> passkeySlots.rewrap(activity, slot, mk) }
        }
    }

    private fun linkSecurityKey(activity: Activity, pin: CharArray) {
        val slot = keepingSlot
        securityKeyJob = slot?.let {
            relink(slot) { mk ->
                withSecurityKeyPrompt(SecurityKeyUse.RELINK, pin) { securityKeySlots.rewrap(activity, slot, mk, pin) }
            }
        }
        if (securityKeyJob == null) {
            pin.fill(' ')
            encryptionKey.update { it.copy(securityKeyPrompt = null) }
        }
    }

    private fun relink(slot: KeyringSlot, rewrap: suspend (ByteArray) -> KeyringSlot): Job? {
        // A copy for the key's or passkey's work: leaving New key active zeroes the held one.
        val mk = relinkMasterKey?.copyOf() ?: return null
        return viewModelScope.launch {
            try {
                val newSlot = rewrap(mk)
                // The key was touched or the passkey used: the slot goes in whatever happens to the screen.
                withContext(NonCancellable) {
                    backupKeyStore.replaceKeyring(keyringCrypto.addSlot(checkNotNull(backupKeyStore.keyringJson()), newSlot))
                }
                updateNewKeyActive { it.copy(keepingId = null, keptIds = it.keptIds + slot.id) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: SecurityKeyWrongPinException) {
                // The PIN step is back; the row stays at work under it.
            } catch (error: Exception) {
                // The row's Keep is back, and the snackbar says why; a cancel says nothing.
                updateNewKeyActive { it.copy(keepingId = null) }
                slotErrorMessageRes(error, isSecurityKey = slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY)
                    ?.let(::showKeyMessage)
            } finally {
                mk.fill(0)
                if (encryptionKey.value.newKeyActive?.keepingId == null) keepingSlot = null
            }
        }
    }

    /**
     * New key active's password manager row, Save: the new recovery key over
     * the one entry. The row shows its work like a Keep; a failure, no
     * password manager after all included, says so in the snackbar, and a
     * cancel says nothing.
     */
    fun saveNewKeyToPasswordManager(activity: Activity) {
        val state = encryptionKey.value.newKeyActive ?: return
        if (!state.hasPasswordManagerRow || state.isPasswordManagerSaved || state.keepingId != null) return
        if (isPasswordManagerInProgress) return
        isPasswordManagerInProgress = true
        updateNewKeyActive { it.copy(keepingId = NewKeyActiveUiState.PASSWORD_MANAGER_ROW_ID) }
        viewModelScope.launch {
            try {
                // From the store: the new key is installed, and nothing else holds it now.
                val recoveryKey = checkNotNull(backupKeyStore.recoveryKey()) { "No recovery key." }
                recoveryKeyPasswordManager.save(activity, recoveryKey, installedRecoveryKeyId())
                updateNewKeyActive { it.copy(keepingId = null, isPasswordManagerSaved = true) }
            } catch (error: CancellationException) {
                updateNewKeyActive { it.copy(keepingId = null) }
                throw error
            } catch (_: SavedKeyCancelledException) {
                updateNewKeyActive { it.copy(keepingId = null) }
            } catch (_: SavedKeyUnavailableException) {
                isPasswordManagerOffered.value = false
                updateNewKeyActive { it.copy(keepingId = null) }
                showKeyMessage(R.string.settings_backup_password_manager_unavailable)
            } catch (_: Exception) {
                updateNewKeyActive { it.copy(keepingId = null) }
                showKeyMessage(R.string.settings_backup_key_save_failed)
            } finally {
                isPasswordManagerInProgress = false
            }
        }
    }

    /**
     * New key active's Done, X or Back. With a key not kept, asks
     * "Remove N keys?" first; otherwise leaves.
     */
    fun leaveNewKeyActive() {
        val state = encryptionKey.value.newKeyActive ?: return
        if (state.keepingId != null) return
        if (state.unkept.isEmpty()) {
            finishNewKeyActive()
        } else {
            updateNewKeyActive { it.copy(isLeaveShown = true) }
        }
    }

    /** "Remove N keys?" Cancel: back to the page. */
    fun dismissLeaveNewKeyActive() {
        updateNewKeyActive { it.copy(isLeaveShown = false) }
    }

    /**
     * "Remove N keys?" Remove: the keys not kept were never written to the
     * new keyring, so leaving drops them.
     */
    fun confirmLeaveNewKeyActive() {
        if (encryptionKey.value.newKeyActive?.isLeaveShown != true) return
        finishNewKeyActive()
    }

    private fun finishNewKeyActive() {
        endRelink()
        encryptionKey.update { it.copy(newKeyActive = null) }
    }

    private fun updateNewKeyActive(transform: (NewKeyActiveUiState) -> NewKeyActiveUiState) {
        encryptionKey.update { state -> state.copy(newKeyActive = state.newKeyActive?.let(transform)) }
    }

    private fun endRelink() {
        relinkMasterKey?.fill(0)
        relinkMasterKey = null
        keepingSlot = null
    }

    private fun endPasskeyAction(@StringRes messageRes: Int?) {
        encryptionKey.update { it.copy(isPasskeyInProgress = false, messageRes = messageRes) }
    }

    // An action that ended, for the snackbar: the app's, or a key window's own over it.
    private fun showKeyMessage(@StringRes messageRes: Int) {
        encryptionKey.update { it.copy(messageRes = messageRes) }
    }

    // Cancel is silent. [error] from a passkey or a security-key call.
    @StringRes
    // [isSecurityKey] names the flow for a failure neither kind's exception
    // explains (the keyring write, say).
    private fun slotErrorMessageRes(error: Exception, isSecurityKey: Boolean = false): Int? = when (error) {
        is PasskeyCancelledException -> null
        is PasskeyProviderUnavailableException -> R.string.settings_backup_passkey_no_provider
        is PasskeyNotFoundException -> R.string.settings_backup_passkey_not_found
        is SecurityKeyUnavailableException -> R.string.settings_backup_security_key_unavailable
        is SecurityKeyUnsupportedException -> R.string.settings_backup_security_key_unsupported
        is SecurityKeyNotLinkedException -> R.string.settings_backup_security_key_not_linked
        is SecurityKeyPinNotSetException -> R.string.settings_backup_security_key_pin_not_set
        is SecurityKeyPinBlockedException -> R.string.settings_backup_security_key_pin_blocked
        is SecurityKeyWrongPinException -> R.string.settings_backup_security_key_pin_failed
        is SecurityKeyException -> R.string.settings_backup_security_key_failed
        else -> if (isSecurityKey) R.string.settings_backup_security_key_failed else R.string.settings_backup_passkey_failed
    }

    // An Add's failure: no PRF names the password manager that just saved the passkey.
    @StringRes
    private fun addErrorMessageRes(error: Exception): Int? =
        if (error is PasskeyPrfUnsupportedException) R.string.settings_backup_passkey_no_prf else slotErrorMessageRes(error)

    fun dismissShownRecoveryKey() {
        encryptionKey.update { it.copy(shownRecoveryKey = null, isShownRecoveryKeySaved = false, isShownRecoveryKeyPasswordManagerMissing = false) }
    }

    fun consumeEncryptionKeyMessage() {
        encryptionKey.update { it.copy(messageRes = null, doneMessageRes = null) }
    }

    private enum class KeyAction { SHOW, REPLACE, REMOVE_SLOT, ADD_SECURITY_KEY, EXPORT_JSON }

    private suspend fun prepareBackupExport(
        mk: ByteArray,
        keyringJson: String,
    ): PreparedBackupExport {
        val preparedBackupExport = backupExportService.prepareBackupExport(
            mk = mk,
            keyringJson = keyringJson,
        )
        holdPreparedBackup(preparedBackupExport)
        return preparedBackupExport
    }

    private fun holdPreparedBackup(preparedBackupExport: PreparedBackupExport) = setPendingPreparedBackupExport(
        displayName = preparedBackupExport.displayName,
        tempFilePath = preparedBackupExport.tempFilePath,
    )

    /**
     * Runs [prepare] in viewModelScope, so a recreation neither cancels it nor loses
     * its file; a prepared backup ([BackupExportEvent.ChooseBackupFile]) then asks the
     * screen for the save dialog. [prepare] returns null when a dialog comes first.
     */
    private fun launchBackupExport(prepare: suspend () -> PreparedBackupExport?) {
        // Checked and set synchronously, as requestBackupRestore does: the dialog's own
        // busy check reads the flag its last frame drew, so a repeat tap or IME Done
        // before the next frame still reaches here.
        if (isBackupExportInProgress.value || pendingPreparedBackupExport.value != null) return
        setBackupExportInProgress(true)
        viewModelScope.launch {
            val event = try {
                prepare()?.let { BackupExportEvent.ChooseBackupFile(it.displayName) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: BackupKeyReadFailedException) {
                BackupExportEvent.KeyReadFailed
            } catch (_: Exception) {
                BackupExportEvent.Failure
            } finally {
                setBackupExportInProgress(false)
            }
            // Emitted once idle: the screen may answer at once, as a save dialog that
            // fails to open hands the export straight back.
            event?.let(exportEvents::tryEmit)
        }
    }

    /** The save dialog's document for the prepared backup; null if the dialog was cancelled. */
    fun onBackupFileChosen(fileUri: Uri?) {
        if (isBackupExportInProgress.value) return
        val pending = pendingPreparedBackupExport.value
        if (pending == null) {
            // Nothing prepared to write: the process died while the dialog was open. The
            // empty document the dialog made goes, so it isn't taken for a backup; a file
            // chosen to write over keeps what it had.
            if (fileUri != null) {
                exportEvents.tryEmit(BackupExportEvent.Failure)
                appScope.launch { backupExportService.discardUnwrittenDocument(fileUri) }
            }
            return
        }
        val prepared = PreparedBackupExport(
            displayName = pending.displayName,
            tempFilePath = pending.tempFilePath,
        )
        setBackupExportInProgress(true)
        slowIoJob = viewModelScope.launch {
            try {
                if (fileUri == null) {
                    backupExportService.discardPreparedBackup(prepared)
                } else {
                    slowIo.value = BackupSlowIo.SAVING_BACKUP
                    // Given up: the write ends on its own time, and its file goes then.
                    abandonableIo(appScope, onAbandoned = { backupExportService.deleteAbandonedExport(fileUri) }) {
                        backupExportService.exportPreparedBackup(fileUri = fileUri, preparedBackupExport = prepared)
                    }
                    exportEvents.tryEmit(BackupExportEvent.Success)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: ChosenFileExistsException) {
                exportEvents.tryEmit(BackupExportEvent.FileExists)
            } catch (_: Exception) {
                exportEvents.tryEmit(BackupExportEvent.Failure)
            } finally {
                slowIo.value = null
                setBackupExportInProgress(false)
                clearPendingPreparedBackupExport()
            }
        }
    }

    /**
     * Cancel, Back or a tap outside the slow read or write's sheet: the page is free at
     * once and says nothing. Only while one runs: the local work after a read isn't given up.
     */
    fun cancelSlowIo() {
        if (slowIo.value != null) slowIoJob?.cancel()
    }

    val backupExportEvents: SharedFlow<BackupExportEvent> = exportEvents.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeBackupExportEvent() {
        exportEvents.resetReplayCache()
    }

    private fun endKeySetup() {
        keySetupMasterKey?.fill(0)
        keySetupMasterKey = null
        keySetup.value = null
    }

    override fun onCleared() {
        endKeySetup()
        endRestoreKey()
        restoredKey?.mk?.fill(0)
        restoredKey = null
        endRelink()
        // A prepared backup the save dialog never answered: no later screen can finish it.
        // ponytail: one unlink on the main thread; viewModelScope is already cancelled here.
        pendingPreparedBackupExport.value?.let { pending -> File(pending.tempFilePath).delete() }
        super.onCleared()
    }

    /**
     * Restore handler that survives configuration change. The restored
     * language and dark mode apply in place, but any other recreate would
     * cancel a `rememberCoroutineScope()` launch mid-flight and lose the
     * success toast. Running on `viewModelScope` and emitting events via a
     * replaying SharedFlow lets the new composition pick up the result.
     */
    // [password] for a v2/v3 file; a v4 file (C2) restores with the held MK.
    fun requestBackupRestore(password: String? = null) {
        // Guard against a rapid double-tap / IME re-submit on the
        // password dialog: this method is only invoked from the main
        // thread, so a sequential check-and-set is enough to prevent a
        // second launch from starting while the first is in flight.
        if (isBackupRestoreInProgress.value) return
        val request = pendingRestoreRequest.value ?: return
        val ownedBytes = request.encryptedBytes
        if (ownedBytes.isEmpty()) return
        val keyringJson = request.keyringJson
        val mk = restoreMasterKey
        val recoveryKey = restoreRecoveryKey
        val canAdopt = restoreKey.value?.canAdopt == true
        // v4 still at C1, or v2/v3 without its password.
        if (keyringJson != null && mk == null) return
        if (keyringJson == null && password == null) return
        if (request.isWrongPassword) pendingRestoreRequest.value = request.withWrongPassword(false)
        var wrongPassword = false
        // Flip the in-progress flag *synchronously* before launching so
        // a second click that lands before the coroutine runs sees it
        // and short-circuits at the guard above.
        setBackupRestoreInProgress(true)
        // Keep the pending request in state while the restore is active so
        // the password dialog stays rendered and locked across a slow Room
        // open or a recreate.
        viewModelScope.launch {
            try {
                val outcome = if (keyringJson != null && mk != null) {
                    val outcome = heldForItsSheet { backupRestoreService.restoreBackupBytes(encryptedBytes = ownedBytes, mk = mk) }
                    if (canAdopt) {
                        // After the commit only: the payload tag just vouched for the
                        // peeked keyring. "Backup restored" asks whether to keep it;
                        // the key moves there, out of [endRestoreKey]'s reach.
                        restoreMasterKey = null
                        restoredKey = RestoredKey(mk, recoveryKey, keyringJson, outcome)
                        restored.value = true
                        return@launch
                    }
                    outcome
                } else {
                    heldForItsSheet {
                        backupRestoreService.restoreBackupBytes(
                            encryptedBytes = ownedBytes,
                            password = checkNotNull(password),
                        )
                    }
                }
                restoreEvents.tryEmit(
                    when (outcome) {
                        BackupRestoreOutcome.RESTORED -> BackupRestoreEvent.Success
                        BackupRestoreOutcome.FOLLOW_UP_FAILED -> BackupRestoreEvent.FollowUpFailed
                    }
                )
            } catch (error: CancellationException) {
                // Still active, it was a step's own failure, not a cancel: report it, not nothing.
                ensureActive()
                restoreEvents.tryEmit(BackupRestoreEvent.Failure(error))
            } catch (error: Exception) {
                // A password that doesn't open a v2/v3 file: nothing was written, so the file is
                // kept for another try and the page shakes its field, which says it alone. A
                // damaged file closes the page, and the snackbar says so.
                wrongPassword = keyringJson == null && error is BackupDecryptionException
                if (!wrongPassword) restoreEvents.tryEmit(BackupRestoreEvent.Failure(error))
            } finally {
                if (wrongPassword) {
                    pendingRestoreRequest.update { it?.withWrongPassword(true) }
                    setBackupRestoreInProgress(false)
                } else {
                    ownedBytes.fill(0)
                    setBackupRestoreInProgress(false)
                    clearPendingRestoreRequest()
                }
            }
        }
    }

    /**
     * [work] whose end closes its own sheet: it returns or throws no sooner than
     * [UPDATING_MIN_HOLD_MILLIS] after the start. The sheet's own hold goes with the sheet,
     * so without this one quick work flashes the spinner.
     */
    private suspend fun <T> heldForItsSheet(work: suspend () -> T): T {
        val hold = viewModelScope.launch { delay(UPDATING_MIN_HOLD_MILLIS) }
        val result = runCatching { work() }
        hold.join()
        return result.getOrThrow()
    }

    val backupRestoreEvents: SharedFlow<BackupRestoreEvent> = restoreEvents.asSharedFlow()
    val externalImportEvents: SharedFlow<ExternalImportEvent> =
        externalImportEventsInternal.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeBackupRestoreEvent() {
        restoreEvents.resetReplayCache()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeExternalImportEvent() {
        externalImportEventsInternal.resetReplayCache()
    }

    /**
     * Restore from file's picked file: read once, while the picker's grant is fresh, and
     * checked, then its dialog ([setPendingRestoreRequest]); the password step decrypts from
     * memory. The read runs here so that it outlives a recreation and can be given up
     * ([cancelSlowIo]). A failure is a restore failure, said as one.
     */
    fun openRestoreFile(fileUri: Uri) {
        if (isBackupExportInProgress.value || isBackupRestoreInProgress.value) return
        setBackupRestoreInProgress(true)
        slowIoJob = viewModelScope.launch {
            var readBytes: ByteArray? = null
            try {
                slowIo.value = BackupSlowIo.OPENING_BACKUP
                // The name before the bytes: a failed lookup then strands none.
                val (displayName, encryptedBytes) = abandonableIo(appScope, onAbandoned = { it.second.fill(0) }) {
                    backupRestoreService.documentDisplayName(fileUri) to loadAndValidateBackupBytes(fileUri)
                }
                readBytes = encryptedBytes
                slowIo.value = null
                setPendingRestoreRequest(fileUri = fileUri, displayName = displayName, encryptedBytes = encryptedBytes)
                readBytes = null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                restoreEvents.tryEmit(BackupRestoreEvent.Failure(error))
            } finally {
                readBytes?.fill(0)
                slowIo.value = null
                setBackupRestoreInProgress(false)
            }
        }
    }

    /** Import external data's picked file: read and checked into its confirm or review, as [openRestoreFile] reads a backup. */
    fun openExternalImportFile(fileUri: Uri, source: ImportSource) {
        if (isExternalImportInProgress.value) return
        setExternalImportInProgress(true)
        slowIoJob = viewModelScope.launch {
            try {
                slowIo.value = BackupSlowIo.READING_IMPORT
                // A Featherline JSON file's confirm names the file; no name is no failure.
                val displayName = try {
                    abandonableIo(appScope) { backupRestoreService.documentDisplayName(fileUri) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
                // Its failures come back as events, one replaying flow.
                loadImport(fileUri, displayName, source)
            } finally {
                slowIo.value = null
                setExternalImportInProgress(false)
            }
        }
    }

    /**
     * Reads the backup file once and validates its header. Returning the
     * loaded bytes lets the caller decrypt later (after the password
     * dialog) without re-opening the URI, which can fail when the SAF
     * temporary read grant lapses while the dialog is up.
     */
    suspend fun loadAndValidateBackupBytes(
        fileUri: Uri,
    ): ByteArray {
        val encryptedBytes = backupRestoreService.loadEncryptedBackupBytes(fileUri)
        var keepBytes = false
        try {
            backupRestoreService.validateBackupBytes(encryptedBytes)
            keepBytes = true
            return encryptedBytes
        } finally {
            if (!keepBytes) {
                encryptedBytes.fill(0)
            }
        }
    }

    /**
     * The file picked from Import external data, read as the [source] picked before it:
     * Featherline JSON goes to its confirm, a site's export to the review. A file of
     * another source is refused as one.
     */
    suspend fun loadImport(fileUri: Uri, displayName: String?, source: ImportSource) {
        if (source == ImportSource.FEATHERLINE) {
            loadFeatherlineImport(fileUri, displayName)
            return
        }
        try {
            loadExternalImportPreview(fileUri, source)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Said through the event loadExternalImportPreview emitted.
        }
    }

    suspend fun loadExternalImportPreview(
        fileUri: Uri,
        source: ImportSource? = null,
    ): ExternalImportPreview {
        return try {
            val preview = abandonableIo(appScope) {
                importIo {
                    val json = readExternalImportText(fileUri)
                    externalImportService.buildPreview(json, source = source)
                }
            }
            pendingExternalImportPreview.value = preview
            preview
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            pendingExternalImportPreview.value = null
            externalImportEventsInternal.tryEmit(ExternalImportEvent.Failure(error))
            throw error
        }
    }

    /**
     * Featherline JSON: the file read and checked as a restore checks a backup, writing
     * nothing; then its confirm, which says what it replaces. One from a newer version
     * says so instead.
     */
    suspend fun loadFeatherlineImport(fileUri: Uri, displayName: String?) {
        try {
            val snapshot = abandonableIo(appScope) {
                importIo {
                    val json = readExternalImportText(fileUri)
                    if (!isFeatherlineSnapshot(json)) throw WrongImportSourceException(ImportSource.FEATHERLINE)
                    backupRestoreService.validateSnapshotJson(json)
                }
            }
            pendingFeatherlineImport.value = PendingFeatherlineImport(displayName, snapshot)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            pendingFeatherlineImport.value = null
            externalImportEventsInternal.tryEmit(ExternalImportEvent.Failure(error))
        }
    }

    /**
     * The confirm's Import: replaces the data as Restore from backup does, through the
     * restore's own commit and follow-ups, and says how it went.
     */
    fun requestFeatherlineImport() {
        if (isExternalImportInProgress.value) return
        val pending = pendingFeatherlineImport.value ?: return
        setExternalImportInProgress(true)
        viewModelScope.launch {
            try {
                val outcome = heldForItsSheet { backupRestoreService.restoreValidatedSnapshot(pending.snapshot) }
                externalImportEventsInternal.tryEmit(ExternalImportEvent.FeatherlineImported(outcome))
            } catch (error: CancellationException) {
                // Still active, it was a step's own failure, not a cancel: report it, as restore does.
                ensureActive()
                externalImportEventsInternal.tryEmit(ExternalImportEvent.Failure(error))
            } catch (error: Exception) {
                externalImportEventsInternal.tryEmit(ExternalImportEvent.Failure(error))
            } finally {
                setExternalImportInProgress(false)
                clearFeatherlineImport()
            }
        }
    }

    /** The confirm's Cancel or Back; not while it imports. */
    fun dismissFeatherlineImport() {
        if (!isExternalImportInProgress.value) clearFeatherlineImport()
    }

    private fun clearFeatherlineImport() {
        pendingFeatherlineImport.value = null
    }

    fun requestExternalImport() {
        if (isExternalImportInProgress.value) return
        val preview = pendingExternalImportPreview.value ?: return
        setExternalImportInProgress(true)
        viewModelScope.launch {
            try {
                val result = heldForItsSheet {
                    externalImportService.commit(preview).also {
                        // An imported patch still on gets its removal reminder, as one logged here does.
                        runCatching { medicationReminderScheduler.reschedulePatchRemovals() }
                    }
                }
                externalImportEventsInternal.tryEmit(ExternalImportEvent.Success(result))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The sheet closes and the snackbar says so, as a Featherline import's failure does.
                externalImportEventsInternal.tryEmit(ExternalImportEvent.Failure(error))
            } finally {
                pendingExternalImportPreview.value = null
                setExternalImportInProgress(false)
            }
        }
    }

    fun clearPendingExternalImportPreview() {
        pendingExternalImportPreview.value = null
    }

    /**
     * Holds a validated file for restore and picks its dialog (Flow C): v2/v3
     * the password dialog; v4 C2 when this phone's key made it, else C1.
     * Throws [IncompatibleBackupFileException], or [DamagedBackupFileException] for a
     * keyring that is not what this app writes, without taking [encryptedBytes].
     */
    suspend fun setPendingRestoreRequest(
        fileUri: Uri,
        displayName: String?,
        encryptedBytes: ByteArray,
    ) {
        val keyringJson = backupRestoreService.peekRestoreKeyring(encryptedBytes)
        if (keyringJson != null && !newBackupFlag.isOn) {
            throw NewerBackupVersionException("The new backup is off in this build.")
        }
        var mk: ByteArray? = null
        var restoreKeyState: BackupRestoreKeyUiState? = null
        if (keyringJson != null) {
            // The file's header is a v4 backup's, so a keyring that doesn't read is damage:
            // said now, not as a wrong key after Unlock. A newer keyring version says
            // what a newer file version does.
            val keyring = try {
                keyringCrypto.decode(keyringJson).also(keyringCrypto::requireIntact)
            } catch (error: NewerBackupVersionException) {
                throw error
            } catch (error: IllegalArgumentException) {
                throw DamagedBackupFileException(error)
            } catch (error: IOException) {
                throw DamagedBackupFileException(error)
            }
            mk = try {
                backupKeyStore.masterKey()
            } catch (_: BackupKeyUnreadableException) {
                // As at backup: a Keystore failure reads as No key. Nothing is
                // cleared or written here; only an adopt would install. Any
                // other failure is a restore failure.
                null
            }
            val hasKey = mk != null
            if (mk != null && !keyringCrypto.mkCheckMatches(mk, keyring)) {
                mk.fill(0)
                mk = null
            }
            // This phone's key opens it: the confirm comes next, saying what the file is.
            val details = try {
                mk?.let { restoreDetails(encryptedBytes, it) }
            } catch (error: Exception) {
                mk?.fill(0)
                throw error
            }
            restoreKeyState = BackupRestoreKeyUiState(
                isUnlocked = mk != null,
                details = details,
                // This phone's own key opens it: the confirm comes straight over the main page.
                needsUnlock = mk == null,
                canAdopt = !hasKey,
                recoveryKeyId = keyring.recoveryKeyId,
                // Either kind is hidden where this phone can't use it; the recovery key still opens it.
                passkeySlots = if (passkeySlots.canOffer()) {
                    keyring.slots.filter { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }
                } else {
                    emptyList()
                },
                securityKeySlots = if (securityKeySlots.isAvailable()) {
                    keyring.slots.filter { it.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY }
                } else {
                    emptyList()
                },
            )
        }
        val previous = pendingRestoreRequest.value
        endRestoreKey()
        restoreMasterKey = mk
        restoreKey.value = restoreKeyState
        pendingRestoreRequest.value = PendingBackupRestoreRequest(
            uri = fileUri,
            displayName = displayName,
            encryptedBytes = encryptedBytes,
            keyringJson = keyringJson,
        )
        previous?.encryptedBytes?.fill(0)
    }

    /**
     * The restore confirm's Cancel or Back. Over Unlock, back to it with what
     * was typed still there; the held MK is zeroed, so Unlock asks again.
     * Opened by this phone's own key, the file is dropped. Not while restoring.
     */
    fun dismissRestoreConfirm() {
        if (isBackupRestoreInProgress.value) return
        val state = restoreKey.value ?: return
        if (!state.needsUnlock) {
            clearPendingRestoreRequest()
            return
        }
        restoreMasterKey?.fill(0)
        restoreMasterKey = null
        restoreRecoveryKey = null
        restoreKey.value = state.copy(isUnlocked = false, details = null)
    }

    // What the confirm says about the file: its device ("This device" when
    // this install made it) and time. Throws [DamagedBackupFileException].
    private suspend fun restoreDetails(encryptedBytes: ByteArray, mk: ByteArray): RestoreDetailsUiState? =
        backupRestoreService.peekBackupDetails(encryptedBytes, mk)?.let { details ->
            RestoreDetailsUiState(
                deviceName = details.deviceName,
                isThisDevice = details.deviceId != null && details.deviceId == runCatching { backupDevice.id() }.getOrNull(),
                exportedAtEpochMillis = details.exportedAtEpochMillis,
            )
        }

    /** The older-backup password was edited: it is no longer shown as wrong. */
    fun onRestorePasswordEdited() {
        pendingRestoreRequest.update { if (it?.isWrongPassword == true) it.withWrongPassword(false) else it }
    }

    fun clearPendingRestoreRequest() {
        val previous = pendingRestoreRequest.value
        pendingRestoreRequest.value = null
        endRestoreKey()
        previous?.encryptedBytes?.fill(0)
    }

    fun onUnlockInputChanged(input: String) {
        restoreKey.update { it?.copy(input = input, wrongAttempts = 0) }
    }

    /**
     * C1 Scan: a recovery key unlocks at once; any other code is the snackbar's. Null
     * (cancelled) does nothing.
     */
    fun onUnlockScanned(contents: String?) {
        contents ?: return
        if (restoreKey.value?.let { it.isUnlocked || it.isUnlocking } != false) return
        val recoveryKey = RecoveryKey.parse(contents)
        if (recoveryKey == null) {
            showKeyMessage(R.string.settings_backup_key_not_a_key)
            return
        }
        onUnlockInputChanged(recoveryKey)
        unlockBackupRestore()
    }

    /** C1 Unlock: opens the file's recovery slot, then C2. */
    fun unlockBackupRestore() {
        val request = pendingRestoreRequest.value ?: return
        val keyringJson = request.keyringJson ?: return
        val state = restoreKey.value ?: return
        if (state.isUnlocked || state.isUnlocking) return
        if (!RecoveryKey.isFull(state.input)) return
        val recoveryKey = RecoveryKey.parse(state.input)
        if (recoveryKey == null) {
            // A full key with a symbol no key has: wrong, as any other.
            restoreKey.value = state.copy(wrongAttempts = state.wrongAttempts + 1)
            return
        }
        restoreKey.value = state.copy(isUnlocking = true, wrongAttempts = 0)
        viewModelScope.launch {
            var mk: ByteArray? = null
            try {
                // Argon2id: a moment of CPU.
                mk = withContext(Dispatchers.Default) {
                    keyringCrypto.unwrapRecovery(keyringCrypto.decode(keyringJson), recoveryKey)
                }
                // A damaged payload says so here, before the confirm.
                val details = restoreDetails(request.encryptedBytes, mk)
                // Cancelled or replaced while unwrapping: drop it.
                if (pendingRestoreRequest.value !== request) return@launch
                restoreMasterKey = mk
                restoreRecoveryKey = recoveryKey
                mk = null
                restoreKey.update { it?.copy(isUnlocked = true, isUnlocking = false, details = details) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: WrongRecoveryKeyException) {
                // No attempt limit: the file is open to offline guessing anyway.
                if (pendingRestoreRequest.value === request) {
                    restoreKey.update { it?.copy(wrongAttempts = it.wrongAttempts + 1, isUnlocking = false) }
                }
            } catch (error: Exception) {
                // Not a wrong key: a malformed slot (incompatible) or a crypto
                // failure. Close C1 with the matching toast.
                if (pendingRestoreRequest.value === request) {
                    clearPendingRestoreRequest()
                    restoreEvents.tryEmit(BackupRestoreEvent.Failure(error))
                }
            } finally {
                mk?.fill(0)
            }
        }
    }

    /**
     * C1 Use passkey: one Credential Manager sheet opens the file's passkey
     * slot. The recovery key comes from the keyring, so an adopt caches it
     * and Show recovery key works on this phone later.
     */
    fun unlockBackupRestoreWithPasskey(activity: Activity) {
        encryptionKey.update { it.copy(isKeyChoiceShown = false) }
        unlockBackupRestoreWithSlot(BackupRestoreKeyUiState::passkeySlots) { slots ->
            passkeySlots.unlock(activity, slots).second
        }
    }

    /** C1 Use security key: E4, the key's PIN and a touch, as Use passkey. */
    fun unlockBackupRestoreWithSecurityKey() {
        encryptionKey.update { it.copy(isKeyChoiceShown = false) }
        val state = restoreKey.value ?: return
        if (state.isUnlocked || state.isUnlocking || state.securityKeySlots.isEmpty()) return
        showSecurityKeyPin(SecurityKeyUse.UNLOCK)
    }

    private fun unlockRestoreWithSecurityKey(activity: Activity, pin: CharArray) {
        securityKeyJob = unlockBackupRestoreWithSlot(BackupRestoreKeyUiState::securityKeySlots) { slots ->
            withSecurityKeyPrompt(SecurityKeyUse.UNLOCK, pin) { securityKeySlots.unlock(activity, slots, pin).second }
        }
        if (securityKeyJob == null) {
            pin.fill(' ')
            encryptionKey.update { it.copy(securityKeyPrompt = null) }
        }
    }

    private fun unlockBackupRestoreWithSlot(
        slotsOf: (BackupRestoreKeyUiState) -> List<KeyringSlot>,
        unlock: suspend (List<KeyringSlot>) -> ByteArray,
    ): Job? {
        val request = pendingRestoreRequest.value ?: return null
        val keyringJson = request.keyringJson ?: return null
        val state = restoreKey.value ?: return null
        val slots = slotsOf(state)
        if (state.isUnlocked || state.isUnlocking || slots.isEmpty()) return null
        restoreKey.value = state.copy(isUnlocking = true, wrongAttempts = 0)
        return viewModelScope.launch {
            var mk: ByteArray? = null
            try {
                mk = unlock(slots)
                val recoveryKey = runCatching {
                    keyringCrypto.unwrapRecoveryKey(keyringCrypto.decode(keyringJson), mk)
                }.getOrNull()
                val details = restoreDetails(request.encryptedBytes, mk)
                if (pendingRestoreRequest.value !== request) return@launch
                restoreMasterKey = mk
                restoreRecoveryKey = recoveryKey
                mk = null
                restoreKey.update { it?.copy(isUnlocked = true, isUnlocking = false, details = details) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: DamagedBackupFileException) {
                // The key was right and the file is damaged: close C1, as Unlock does.
                if (pendingRestoreRequest.value === request) {
                    clearPendingRestoreRequest()
                    restoreEvents.tryEmit(BackupRestoreEvent.Failure(error))
                }
            } catch (error: Exception) {
                // C1 stays with the field: the recovery key still works. Its
                // message is the snackbar's, over the page. A wrong PIN has already
                // brought E4's PIN step back.
                if (pendingRestoreRequest.value === request) {
                    val isSecurityKey = slots.first().type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY
                    restoreKey.update { it?.copy(isUnlocking = false) }
                    if (error !is SecurityKeyWrongPinException) slotErrorMessageRes(error, isSecurityKey)?.let(::showKeyMessage)
                }
            } finally {
                mk?.fill(0)
            }
        }
    }

    /**
     * "Backup restored"'s Yes ([adopt]) or No, the X and Back too: keeps the file's
     * recovery key on Yes, then zeroes it, and either way the snackbar says how the restore
     * went. Busy as the restore while it installs, so a backup can't start a key of its own
     * meanwhile.
     */
    fun finishRestored(adopt: Boolean) {
        if (!restored.value) return
        val key = restoredKey ?: return
        restored.value = false
        restoredKey = null
        setBackupRestoreInProgress(true)
        viewModelScope.launch {
            var isKeyFailed = false
            val sayKeyNotKept = {
                isKeyFailed = true
                encryptionKey.update { it.copy(messageRes = R.string.settings_backup_restore_adopt_key_failed) }
            }
            try {
                // Re-check the phone has no key: canAdopt was fixed at file open, where a
                // one-off Keystore failure reads as No key, and install would overwrite a real one.
                if (adopt) when (isOwnKey(key.mk)) {
                    null -> {
                        backupKeyStore.install(key.mk, key.recoveryKey, key.keyringJson)
                        notifyKeyInstalled()
                    }
                    // It keeps its own, not the file's as asked.
                    false -> sayKeyNotKept()
                    true -> Unit
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The data is restored; only the key wasn't kept, and that is said. The
                // phone reads as No key and the next backup sets up a key (Flow A).
                sayKeyNotKept()
            } finally {
                key.mk.fill(0)
                setBackupRestoreInProgress(false)
            }
            // A key not kept is said on its own: Backup restored after it would only stack up.
            when {
                key.outcome == BackupRestoreOutcome.FOLLOW_UP_FAILED -> restoreEvents.tryEmit(BackupRestoreEvent.FollowUpFailed)
                !isKeyFailed -> restoreEvents.tryEmit(BackupRestoreEvent.Success)
            }
        }
    }

    private fun endRestoreKey() {
        restoreMasterKey?.fill(0)
        restoreMasterKey = null
        restoreRecoveryKey = null
        restoreKey.value = null
    }

    // Whether this phone's own key is [mk]; null, it has none. The Keystore failure
    // reads as No key here too: install overwrites both halves. Any other failure
    // throws, so nothing is overwritten and the caller says the key wasn't kept.
    private suspend fun isOwnKey(mk: ByteArray): Boolean? = try {
        backupKeyStore.masterKey()?.let { own ->
            own.contentEquals(mk).also { own.fill(0) }
        }
    } catch (_: BackupKeyUnreadableException) {
        null
    }

    fun setPendingPreparedBackupExport(
        displayName: String,
        tempFilePath: String,
    ) {
        pendingPreparedBackupExport.value = PendingPreparedBackupExport(
            displayName = displayName,
            tempFilePath = tempFilePath,
        )
    }

    fun clearPendingPreparedBackupExport() {
        pendingPreparedBackupExport.value = null
    }

    private fun setBackupExportInProgress(
        inProgress: Boolean,
    ) {
        isBackupExportInProgress.value = inProgress
    }

    fun setBackupRestoreInProgress(
        inProgress: Boolean,
    ) {
        isBackupRestoreInProgress.value = inProgress
    }

    fun setExternalImportInProgress(
        inProgress: Boolean,
    ) {
        isExternalImportInProgress.value = inProgress
    }

    // A file this device's heap can't hold fails as an unreadable one does; the buffers that
    // ran out are garbage once the error unwinds, so the app carries on.
    private suspend fun <T> importIo(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (error: OutOfMemoryError) {
            throw IOException("Selected import file is too large to read on this device.", error)
        }
    }

    private fun readExternalImportText(fileUri: Uri): String {
        return applicationContext.contentResolver.openInputStream(fileUri)
            ?.use { inputStream -> readBoundedExternalImportBytes(inputStream) }
            ?.let { bytes -> String(bytes, Charsets.UTF_8) }
            ?: throw IOException("Unable to open the selected external import file.")
    }
}

// Automatic backup's rows and the Manage backups page.
data class AutoBackupUiState(
    // The stored state and, when on, the folder have been read once: until then the page loads.
    val isLoaded: Boolean = false,
    val isOn: Boolean = false,
    // The folder's tree URI, where Manage backups' Folder row opens the picker; null when off.
    val folderUri: String? = null,
    // The folder's name as Files shows it; null until read, or when it can't be.
    val folderName: String? = null,
    val lastSuccessAt: Instant? = null,
    // When automatic backup was turned on: with no backup yet, the stale warning counts from it.
    val onSince: Instant? = null,
    // The daily work's last run: 36 h without one, Back up automatically says "Check permissions".
    val dailyWorkRanAt: Instant? = null,
    // That run came late: the line stays until one comes on time.
    val dailyWorkLate: Boolean = false,
    // Dismiss and "Don’t remind me again" on a failure sheet ([showsBackupCheck]).
    val checkDismissedAt: Instant? = null,
    val failureLineHidden: Boolean = false,
    val error: ScheduledBackupError? = null,
    // Every backup file in the folder (.flbackup or an older .hrtbackup); null until listed, or when it can't be.
    val files: List<StoredBackup>? = null,
    // This device's id, which its automatic backups carry; read with the list.
    val deviceId: String? = null,
    // Delete on Manage backups, until the folder has been listed again: under the pull to refresh indicator.
    val isDeleting: Boolean = false,
    // Manage backups' pull to refresh.
    val isRefreshing: Boolean = false,
    // A message for the snackbar, then consumed.
    @param:StringRes val messageRes: Int? = null,
)

data class BackupSettingsUiState(
    val pendingPreparedBackupExport: PendingPreparedBackupExport? = null,
    val pendingRestoreRequest: PendingBackupRestoreRequest? = null,
    val pendingExternalImportPreview: ExternalImportPreview? = null,
    val isBackupExportInProgress: Boolean = false,
    val isBackupRestoreInProgress: Boolean = false,
    val isExternalImportInProgress: Boolean = false,
    val keySetup: BackupKeySetupUiState? = null,
    // Flow C, for a v4 file in [pendingRestoreRequest]; null for v2/v3.
    val restoreKey: BackupRestoreKeyUiState? = null,
    val encryptionKey: BackupEncryptionKeyUiState = BackupEncryptionKeyUiState(),
    // Recovery key shows Save to password manager, Unlock Use saved key, Choose its row.
    val isPasswordManagerOffered: Boolean = false,
    // "Backup restored", after a restore that can keep the file's recovery key.
    val isRestoredShown: Boolean = false,
    val jsonExport: JsonExportStep? = null,
    val pendingFeatherlineImport: PendingFeatherlineImport? = null,
    // A picked folder or file being read or written: its sheet, once slow, has Cancel.
    val slowIo: BackupSlowIo? = null,
    // Back up to file asks for a password: the new backup is off.
    val isBackupPasswordShown: Boolean = false,
)

/** A Featherline JSON file, checked as a restore checks a backup, for its confirm. */
class PendingFeatherlineImport internal constructor(
    val displayName: String?,
    internal val snapshot: ValidatedBackupSnapshot,
)

/** Export as JSON: its sheet is open, or the chosen file is being written. */
enum class JsonExportStep { CONFIRM, WRITING }

// What the slow read or write's sheet says it is doing.
enum class BackupSlowIo { SAVING_BACKUP, OPENING_BACKUP, READING_IMPORT, EXPORTING_DATA }

// What "Backup restored" holds until it closes: the file's key and how the restore went.
class RestoredKey(
    val mk: ByteArray,
    val recoveryKey: String?,
    val keyringJson: String,
    val outcome: BackupRestoreOutcome,
)

// The Encryption key group (E1, E2).
data class BackupEncryptionKeyUiState(
    val pendingPrompt: AuthenticationPromptRequest? = null,
    // E1 Show: the recovery key on screen.
    val shownRecoveryKey: String? = null,
    // The password manager took it: the page's button reads Saved.
    val isShownRecoveryKeySaved: Boolean = false,
    // A save found no password manager: the button stays, dimmed.
    val isShownRecoveryKeyPasswordManagerMissing: Boolean = false,
    // E2 done: the "New key active" page.
    val newKeyActive: NewKeyActiveUiState? = null,
    // E3 Add: "Anyone who can sign in…".
    val isAddPasskeyNoticeShown: Boolean = false,
    // E3 Add done: "Passkey added" / "Security key added" for this slot.
    val addedSlot: KeyringSlot? = null,
    // The setup installed its key: "Backups are set up".
    val setupDone: SetupDoneUiState? = null,
    // A passkey created without a PRF result: "One more step" (the setup's page, or a sheet on Keys).
    val passkeyVerify: PasskeyVerifyUiState? = null,
    // A password manager failed PRF before: the Add notice says so, its Continue waiting until
    // Change password manager is opened.
    val isPasskeyProviderFailed: Boolean = false,
    // E3 Remove, after the credential: the confirm for this slot.
    val removeSlot: KeyringSlot? = null,
    // Rename security key's sheet, for this slot.
    val renameSlot: KeyringSlot? = null,
    // E3 Add or C1: "Passkey" / "Security key".
    val isKeyChoiceShown: Boolean = false,
    // E4, the security key sheet.
    val securityKeyPrompt: SecurityKeyPromptUiState? = null,
    // A Credential Manager or security-key call, or a keyring write, is running.
    val isPasskeyInProgress: Boolean = false,
    // A one-shot message for the snackbar: the page's, or the key window's over it.
    @param:StringRes val messageRes: Int? = null,
    // The same for something done, led by the check: a key removed.
    @param:StringRes val doneMessageRes: Int? = null,
)

// E2 done: the old passkey and security-key slots, each kept (re-wrapped
// under the new key) or left out of the new keyring.
data class NewKeyActiveUiState(
    val slots: List<KeyringSlot>,
    // The slots' heading: "Passkeys" where security keys can't be added, as on the Keys page.
    @param:StringRes val slotsTitleRes: Int = R.string.settings_backup_passkeys,
    val keptIds: Set<String> = emptySet(),
    // The slot Keep is linking; every other button waits.
    val keepingId: String? = null,
    // Done, X or Back with keys not kept: "Remove N keys?".
    val isLeaveShown: Boolean = false,
    // The Replace flow's step bar: 4 where this page has rows, else 3.
    val stepCount: Int = 3,
    // The password manager row: Save puts the new recovery key over the old one.
    // Not a slot: leaving without it removes nothing.
    val hasPasswordManagerRow: Boolean = false,
    val isPasswordManagerSaved: Boolean = false,
) {
    // Not kept, and so dropped on leaving; the password manager row isn't one.
    val unkept: List<KeyringSlot> get() = slots.filterNot { it.id in keptIds }

    // The page lists rows to act on; without any it is a plain "New key active".
    val hasRows: Boolean get() = slots.isNotEmpty() || hasPasswordManagerRow

    companion object {
        // [keepingId] for the password manager row.
        const val PASSWORD_MANAGER_ROW_ID = "password-manager"
    }
}

data class PasskeyVerifyUiState(
    // The setup's page (Stop goes back to Choose), else the Keys page's sheet.
    val isSetup: Boolean,
    // X, Back or Cancel: "Stop adding the passkey?".
    val isLeaveShown: Boolean = false,
)

data class SecurityKeyPromptUiState(
    // E4's first step (Add, C1, re-link): the key's PIN; then the status line.
    val needsPin: Boolean = false,
    val isWrongPin: Boolean = false,
    val pinRetries: Int? = null,
)

enum class AddKeyChoice { PASSKEY, SECURITY_KEY, BOTH }

private enum class SecurityKeyUse { ADD, UNLOCK, RELINK, SETUP }

/** The Choose page's ways to unlock, in its order. */
enum class SetupChoice { PASSWORD_MANAGER, PASSKEY, SECURITY_KEY }

// Setup done: what the setup added ([choice] null: the recovery key only, kept by you).
data class SetupDoneUiState(
    val choice: SetupChoice?,
    // The passkey or security key just added, for its name; null otherwise.
    val slot: KeyringSlot? = null,
    // The setup's step bar: 4 where it had Choose (Not now included), else 3.
    val stepCount: Int = 3,
)

data class BackupRestoreKeyUiState(
    // False: C1 (unlock). True: C2 (confirm), with the MK held.
    val isUnlocked: Boolean,
    // C2 over C1, so its Cancel goes back to C1; false when this phone's key opened the file.
    val needsUnlock: Boolean = true,
    // A No-key phone: after the restore, "Backup restored" offers to keep the file's recovery key.
    val canAdopt: Boolean,
    val input: String = "",
    // Wrong keys tried since the last edit, or since another unlock began: each more shakes the field.
    val wrongAttempts: Int = 0,
    val isUnlocking: Boolean = false,
    // The file's recovery key's [RecoveryKey.id]: C1 names it, so the right saved key is picked.
    val recoveryKeyId: String? = null,
    // The file's passkey slots: C1 offers Use passkey when there are any.
    val passkeySlots: List<KeyringSlot> = emptyList(),
    // Its security-key slots, empty on a phone with neither NFC nor USB host.
    val securityKeySlots: List<KeyringSlot> = emptyList(),
    // Once unlocked: which device made the file and when. Null for a file
    // from before 1.7b, which shows its name instead.
    val details: RestoreDetailsUiState? = null,
)

data class RestoreDetailsUiState(
    val deviceName: String?,
    val isThisDevice: Boolean,
    val exportedAtEpochMillis: Long?,
)

data class BackupKeySetupUiState(
    val recoveryKey: String,
    // The id its keyring slot will get, chosen now: [RecoveryKey.id] names the key in the
    // password manager before the keyring is built.
    val recoverySlotId: String = "",
    // E2 Replace rather than the first setup: New key active follows.
    val isReplace: Boolean = false,
    // The flow's intro: before the key is shown, and again after Back from it.
    val isIntroShown: Boolean = true,
    // The key page was reached: leaving the flow now asks first.
    val isKeyShown: Boolean = false,
    // The rows Choose shows. Empty where this phone can use none of them: no
    // Choose, Confirm installs the key with its recovery slot only.
    val choices: List<SetupChoice> = emptyList(),
    // Rows this phone can't use, from the start or since one failed for good,
    // each with the string that says why: dimmed, with it as their detail.
    val unavailable: Map<SetupChoice, Int> = emptyMap(),
    // The flow has its 4th step: the setup's Choose, or the rows of Replace's New key active.
    val hasLastStep: Boolean = false,
    // Back on the intro once the key was shown: "Discard this key?".
    val isDiscardShown: Boolean = false,
    // After I saved it: "Confirm your recovery key". Null on the key page.
    val confirm: BackupKeyConfirmUiState? = null,
    // What Confirm's field held when Back left it, there again on the next Continue. Here
    // only, as the key is: gone with the flow, never in saved-instance state.
    val keptConfirmInput: String = "",
    // The key at Confirm matched: Choose.
    val isChoosing: Boolean = false,
    // Choose's Not now: "Use only your recovery key?".
    val isNotNowShown: Boolean = false,
    // Choose's row whose system sheet runs; the others wait.
    val busyChoice: SetupChoice? = null,
    // The key is going in: the page holds still.
    val isInstalling: Boolean = false,
) {
    val stepCount: Int get() = if (hasLastStep) 4 else 3

    fun canUse(choice: SetupChoice): Boolean = choice in choices && choice !in unavailable
}

// What was typed to confirm the key shown. Held here only, never in
// saved-instance state.
data class BackupKeyConfirmUiState(
    val input: String = "",
    // Times it wasn't the key shown, since the last edit: each more shakes the field.
    val wrongAttempts: Int = 0,
)

data class PendingPreparedBackupExport(
    val displayName: String,
    val tempFilePath: String,
)

sealed class BackupRestoreEvent {
    data object Success : BackupRestoreEvent()

    /** The data was replaced, but some of its settings or reminders weren't. */
    data object FollowUpFailed : BackupRestoreEvent()
    data class Failure(val error: Throwable) : BackupRestoreEvent()
}

/**
 * Only a failed decryption blames the password, and a v4 payload failing under the right key
 * says the file is damaged; a newer file, keyring or snapshot version says to update the app
 * first; anything else unexplained says to try again.
 */
fun BackupRestoreEvent.messageRes(): Int = when (this) {
    BackupRestoreEvent.Success -> R.string.settings_backup_restore_success
    // The data is in, but a setting or reminder isn't: restoring again redoes them (B6).
    BackupRestoreEvent.FollowUpFailed -> R.string.settings_backup_restore_unable
    is BackupRestoreEvent.Failure -> when (error) {
        is DamagedBackupFileException -> R.string.settings_backup_restore_damaged
        is BackupDecryptionException -> R.string.settings_backup_password_wrong
        is IncompatibleBackupFileException,
        is IllegalArgumentException -> R.string.settings_backup_restore_incompatible_file

        is BackupKeyReadFailedException -> R.string.settings_backup_key_unreadable
        // A newer file or keyring version: the file is fine, this app is behind. Said so, or
        // someone told it failed may think the file is broken and delete it.
        is NewerBackupVersionException -> R.string.settings_backup_restore_newer_version

        else -> R.string.settings_backup_restore_unable
    }
}

sealed interface BackupExportEvent {
    /** The backup is prepared: the save dialog, offering [fileName], says where it goes. */
    data class ChooseBackupFile(val fileName: String) : BackupExportEvent
    data object Success : BackupExportEvent
    data object Failure : BackupExportEvent
    // The save dialog handed back a file that already exists; it was left as it was.
    data object FileExists : BackupExportEvent

    /** The Keystore failed to read this phone's key; nothing was replaced. */
    data object KeyReadFailed : BackupExportEvent

    /** Export as JSON was verified: the save dialog, offering [fileName]. */
    data class ChooseJsonFile(val fileName: String) : BackupExportEvent
    data object JsonSaved : BackupExportEvent
    data object JsonFailure : BackupExportEvent
}

sealed interface ExternalImportEvent {
    data class Success(val result: ExternalImportCommitResult) : ExternalImportEvent

    /** A Featherline JSON import replaced the data; [outcome] says whether its follow-ups did. */
    data class FeatherlineImported(val outcome: BackupRestoreOutcome) : ExternalImportEvent

    data class Failure(val error: Throwable) : ExternalImportEvent
}

class PendingBackupRestoreRequest(
    val uri: Uri,
    val displayName: String?,
    /**
     * Pre-loaded encrypted backup contents. Held until the password dialog
     * is confirmed or dismissed so that decryption never has to re-open the
     * URI (whose SAF temporary read grant can expire while the dialog is
     * up). Reference-only — equality on this class deliberately ignores
     * the contents so two separate restore attempts compare as distinct
     * even if they wrap the same file.
     */
    val encryptedBytes: ByteArray,
    // A v4 file's keyring, verbatim as peeked; null for v2/v3.
    val keyringJson: String? = null,
    // A v2/v3 file its password didn't open: the page says so, with what was typed still there.
    val isWrongPassword: Boolean = false,
) {
    fun withWrongPassword(wrong: Boolean) =
        PendingBackupRestoreRequest(uri, displayName, encryptedBytes, keyringJson, wrong)
}

private fun readBoundedExternalImportBytes(inputStream: InputStream): ByteArray {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val bytesRead = inputStream.read(chunk)
        if (bytesRead == -1) break
        total += bytesRead
        if (total > MAX_EXTERNAL_IMPORT_JSON_BYTES) {
            throw IOException("Selected external import file exceeds the maximum supported size.")
        }
        buffer.write(chunk, 0, bytesRead)
    }
    return buffer.toByteArray()
}

private const val MASTER_KEY_LENGTH_BYTES = 32
private const val MAX_EXTERNAL_IMPORT_JSON_BYTES = 32L * 1024L * 1024L
