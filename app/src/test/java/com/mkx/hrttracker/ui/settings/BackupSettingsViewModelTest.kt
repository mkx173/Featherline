package com.mkx.hrttracker.ui.settings

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.res.Resources
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.AppMessages
import com.mkx.hrttracker.data.backup.AutoBackupRepository
import com.mkx.hrttracker.data.backup.BackUpNowStatus
import com.mkx.hrttracker.data.backup.BackupCrypto
import com.mkx.hrttracker.data.backup.BackupDecryptionException
import com.mkx.hrttracker.data.backup.BackupDetails
import com.mkx.hrttracker.data.backup.BackupDevice
import com.mkx.hrttracker.data.backup.BackupExportService
import com.mkx.hrttracker.data.backup.BackupFolders
import com.mkx.hrttracker.data.backup.BackupKeyReadFailedException
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.data.backup.ChosenFileExistsException
import com.mkx.hrttracker.data.backup.BackupKeyStore
import com.mkx.hrttracker.data.backup.BackupKeyUnreadableException
import com.mkx.hrttracker.data.backup.BackupRestoreOutcome
import com.mkx.hrttracker.data.backup.BackupRestoreService
import com.mkx.hrttracker.data.backup.BackupStorage
import com.mkx.hrttracker.data.backup.CreatedPasskey
import com.mkx.hrttracker.data.backup.DamagedBackupFileException
import com.mkx.hrttracker.data.backup.IncompatibleBackupFileException
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.data.backup.NewerBackupVersionException
import com.mkx.hrttracker.data.backup.KeyringJson
import com.mkx.hrttracker.data.backup.NewBackupFlag
import com.mkx.hrttracker.data.backup.PasskeyCancelledException
import com.mkx.hrttracker.data.backup.PasskeyPrfUnsupportedException
import com.mkx.hrttracker.data.backup.PasskeyNotFoundException
import com.mkx.hrttracker.data.backup.PasskeyProviderUnavailableException
import com.mkx.hrttracker.data.backup.recoveryKeyId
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
import com.mkx.hrttracker.data.backup.SecurityKeyNotLinkedException
import com.mkx.hrttracker.data.backup.SecurityKeyPinBlockedException
import com.mkx.hrttracker.data.backup.SecurityKeyPinNotSetException
import com.mkx.hrttracker.data.backup.SecurityKeySlots
import com.mkx.hrttracker.data.backup.SecurityKeyStatus
import com.mkx.hrttracker.data.backup.SecurityKeyUnsupportedException
import com.mkx.hrttracker.data.backup.SecurityKeyWrongPinException
import com.mkx.hrttracker.data.backup.StoredBackup
import com.mkx.hrttracker.data.backup.TestBackupArgon2KeyDeriver
import com.mkx.hrttracker.data.backup.ValidatedBackupSnapshot
import com.mkx.hrttracker.data.importer.ImportFailure
import com.mkx.hrttracker.data.importer.ImportSource
import com.mkx.hrttracker.data.importer.WrongImportSourceException
import com.mkx.hrttracker.data.importer.importFailureOf
import com.mkx.hrttracker.data.importer.ExternalImportCommitResult
import com.mkx.hrttracker.data.importer.ExternalImportFatalException
import com.mkx.hrttracker.data.importer.ExternalImportParseResult
import com.mkx.hrttracker.data.importer.ExternalImportPreview
import com.mkx.hrttracker.data.importer.ExternalImportService
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.data.importer.ExternalTrackerSourceApp
import com.mkx.hrttracker.util.AppLockSecurityManager
import com.mkx.hrttracker.util.FakeAppTimeSource
import com.mkx.hrttracker.util.UPDATING_MIN_HOLD_MILLIS
import com.mkx.hrttracker.util.withAppLanguage
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupSettingsViewModelTest {
    private val applicationContext: Context = mockk()
    private val contentResolver: ContentResolver = mockk()
    private val backupExportService: BackupExportService = mockk()
    private val backupRestoreService: BackupRestoreService = mockk()
    private val externalImportService: ExternalImportService = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk(relaxed = true)
    private val backupKeyStore: BackupKeyStore = mockk()
    private val keyringCrypto = KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver()))
    private val passkeySlots: PasskeySlots = mockk()
    private val securityKeySlots: SecurityKeySlots = mockk()
    private val recoveryKeyPasswordManager: RecoveryKeyPasswordManager = mockk()
    private val appLockSecurityManager: AppLockSecurityManager = mockk()
    private val backupDevice: BackupDevice = mockk()
    private val scheduledBackupScheduler: ScheduledBackupScheduler = mockk(relaxed = true)
    // Automatic backup's store, as a state the stubs below change.
    private val scheduledBackupState = MutableStateFlow(ScheduledBackupState())
    private val scheduledBackupStore: ScheduledBackupStore = mockk()
    private val backupFolders: BackupFolders = mockk(relaxed = true)
    // The repository's own scope, on the test's Main dispatcher, cancelled after each test.
    private val repositoryScope by lazy { CoroutineScope(Dispatchers.Main + SupervisorJob()) }
    private val folderStorage: BackupStorage = mockk()
    private val preparedBackupExport = PreparedBackupExport(
        displayName = "featherline-backup.hrtbackup",
        tempFilePath = "/cache/prepared-backup.tmp",
    )
    private val dispatcher = StandardTestDispatcher()
    // Where an abandoned read or write runs on: the test's own scheduler.
    private val appScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val appMessages = AppMessages()
    // PasskeySlots' remembered AAGUID of a password manager that failed PRF.
    private var failedAaguid: String? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { applicationContext.contentResolver } returns contentResolver
        mockkStatic("com.mkx.hrttracker.util.LocalizationKt")
        every { applicationContext.withAppLanguage() } returns applicationContext
        every { applicationContext.getString(R.string.settings_backup_security_key) } returns "Security key"
        every { backupKeyStore.keyState } returns MutableStateFlow(null)
        every { backupKeyStore.keyReadFailed } returns MutableStateFlow(false)
        every { backupKeyStore.isKeyIdFree(any()) } returns true
        coEvery { backupExportService.discardAbandonedPreparedBackups() } just Runs
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns null
        coEvery { backupRestoreService.peekBackupDetails(any(), any()) } returns null
        every { backupDevice.id() } returns THIS_DEVICE_ID
        every { appLockSecurityManager.isScreenLockMissing() } returns false
        every { appLockSecurityManager.availabilityErrorMessageRes() } returns null
        every { passkeySlots.canOffer() } returns false
        every { passkeySlots.failedProviderAaguid } answers { failedAaguid }
        every { passkeySlots.failedProviderAaguid = any() } answers { failedAaguid = firstArg() }
        every { securityKeySlots.status } returns MutableStateFlow(null)
        every { securityKeySlots.isAvailable() } returns false
        every { recoveryKeyPasswordManager.canOffer() } returns true
        every { scheduledBackupStore.state } returns scheduledBackupState
        coEvery { scheduledBackupStore.current() } answers { scheduledBackupState.value }
        coEvery { scheduledBackupStore.setFolder(any(), any()) } answers {
            scheduledBackupState.value = ScheduledBackupState(folderUri = firstArg())
        }
        coEvery { scheduledBackupStore.setError(any()) } answers {
            scheduledBackupState.value = scheduledBackupState.value.copy(error = firstArg())
        }
        every { scheduledBackupScheduler.runStatus(any()) } returns flowOf(null)
        every { backupFolders.storage(any()) } returns folderStorage
        coEvery { backupFolders.displayName(any()) } returns "Featherline"
        coEvery { folderStorage.list() } returns emptyList()
    }

    @After
    fun tearDown() {
        repositoryScope.cancel()
        Dispatchers.resetMain()
        unmockkStatic("com.mkx.hrttracker.util.LocalizationKt")
    }

    // The key message the snackbar would show, consumed as the page does.
    private fun BackupSettingsViewModel.takeKeyMessage(): Int? =
        uiState.value.encryptionKey.messageRes.also { consumeEncryptionKeyMessage() }

    private fun folderUri(value: String): Uri = mockk { every { this@mockk.toString() } returns value }

    @Test
    fun autoBackup_aChosenFolder_isGrantedStoredAndBackedUpNow_aCancelledPickerChangesNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onAutoBackupFolderChosen(null)
        advanceUntilIdle()
        coVerify(exactly = 0) { scheduledBackupStore.setFolder(any(), any()) }

        viewModel.onAutoBackupFolderChosen(folderUri("content://com.android.externalstorage.documents/tree/primary%3Aa"))
        advanceUntilIdle()

        coVerifyOrder {
            backupFolders.takeGrant("content://com.android.externalstorage.documents/tree/primary%3Aa")
            scheduledBackupStore.setFolder("content://com.android.externalstorage.documents/tree/primary%3Aa", any())
            scheduledBackupScheduler.queueDaily()
            scheduledBackupScheduler.queueNow(any())
        }
        val state = viewModel.autoBackup.first { it.folderName != null }
        assertTrue(state.isOn)
        assertEquals("Featherline", state.folderName)
        assertEquals(emptyList<StoredBackup>(), state.files)
        assertEquals(THIS_DEVICE_ID, state.deviceId)
    }

    @Test
    fun backUpNow_followsItsOwnRun_untilThePageIsLeft() = runTest {
        val runId = UUID.randomUUID()
        val run = MutableStateFlow<BackUpNowStatus?>(BackUpNowStatus.RUNNING)
        every { scheduledBackupScheduler.backUpNow() } returns runId
        every { scheduledBackupScheduler.runStatus(runId) } returns run
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertNull(viewModel.backUpNowStatus.value)

        viewModel.backUpNow()
        advanceUntilIdle()
        assertEquals(BackUpNowStatus.RUNNING, viewModel.backUpNowStatus.value)
        // A second tap while it runs starts nothing.
        viewModel.backUpNow()
        advanceUntilIdle()
        verify(exactly = 1) { scheduledBackupScheduler.backUpNow() }

        run.value = BackUpNowStatus.WRITTEN
        advanceUntilIdle()
        assertEquals(BackUpNowStatus.WRITTEN, viewModel.backUpNowStatus.value)

        viewModel.clearBackUpNowStatus()
        advanceUntilIdle()
        assertNull(viewModel.backUpNowStatus.value)
    }

    @Test
    fun autoBackup_aFolderOffInternalStorage_isRefusedBeforeAnyGrant() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onAutoBackupFolderChosen(folderUri("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3ABackups"))
        advanceUntilIdle()

        verify(exactly = 0) { backupFolders.takeGrant(any()) }
        coVerify(exactly = 0) { scheduledBackupStore.setFolder(any(), any()) }
        assertFalse(scheduledBackupState.value.isOn)
        assertEquals(R.string.settings_backup_auto_error_internal_only, viewModel.autoBackup.value.messageRes)
    }

    @Test
    fun autoBackup_anotherFolder_releasesTheOldGrant_andAGrantRefused_saysSo() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onAutoBackupFolderChosen(folderUri("content://com.android.externalstorage.documents/tree/primary%3Ab"))
        advanceUntilIdle()
        verify { backupFolders.releaseGrant("content://com.android.externalstorage.documents/tree/primary%3Aa") }

        every { backupFolders.takeGrant("content://com.android.externalstorage.documents/tree/primary%3Ac") } throws SecurityException("No persistable grant")
        viewModel.onAutoBackupFolderChosen(folderUri("content://com.android.externalstorage.documents/tree/primary%3Ac"))
        advanceUntilIdle()
        assertEquals("content://com.android.externalstorage.documents/tree/primary%3Ab", scheduledBackupState.value.folderUri)
        assertEquals(R.string.settings_backup_auto_error_folder, viewModel.autoBackup.value.messageRes)
    }

    @Test
    fun autoBackup_turnedOff_forgetsTheFolder_cancelsBackUpNow_andReleasesTheGrant() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.turnOffAutoBackup()
        advanceUntilIdle()

        coVerify { scheduledBackupStore.setFolder(null, any()) }
        verify { scheduledBackupScheduler.cancelNow() }
        verify { backupFolders.releaseGrant("content://com.android.externalstorage.documents/tree/primary%3Aa") }
        assertFalse(viewModel.autoBackup.value.isOn)
    }

    @Test
    fun autoBackup_turnedOff_whenTheWriteFails_saysSo_andStaysOn() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        coEvery { scheduledBackupStore.setFolder(any(), any()) } throws IOException("disk full")
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.turnOffAutoBackup()
        advanceUntilIdle()

        verify(exactly = 0) { scheduledBackupScheduler.cancelNow() }
        verify(exactly = 0) { backupFolders.releaseGrant(any()) }
        assertTrue(viewModel.autoBackup.value.isOn)
        assertEquals(R.string.settings_update_failed, viewModel.autoBackup.value.messageRes)
    }

    @Test
    fun autoBackup_readAheadBySettings_thePageOpensLoaded() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        coEvery { folderStorage.list() } returns listOf(StoredBackup("1", "featherline-auto-Pixel-$THIS_DEVICE_ID-2026-12-02_12-00-00Z.hrtbackup", 1_000L, 0L))
        val repository = autoBackupRepository()
        // Settings' preload, a second after launch.
        repository.loaded
        advanceUntilIdle()

        val viewModel = createViewModel(repository)

        // Its first value, before the page's ViewModel has run anything.
        val first = viewModel.autoBackup.value
        assertTrue(first.isLoaded)
        assertTrue(first.isOn)
        assertEquals("Featherline", first.folderName)
        assertEquals(1, first.files?.size)
    }

    @Test
    fun autoBackup_aFolderThatCantBeListed_showsTheFolderError_beforeABackupTriesIt() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        coEvery { folderStorage.list() } throws SecurityException("Permission Denial")
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(ScheduledBackupError.FOLDER, viewModel.autoBackup.value.error)
        assertNull(viewModel.autoBackup.value.files)
        // Stored, for the Settings row.
        assertEquals(ScheduledBackupError.FOLDER, scheduledBackupState.value.error)
    }

    @Test
    fun autoBackup_aFolderThatListsAgain_hasItsFiles_andKeepsABackupsFolderError() = runTest {
        scheduledBackupState.value = ScheduledBackupState(
            folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa",
            error = ScheduledBackupError.FOLDER,
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        // The page lists them, to restore from; the error stays until a backup gets through.
        assertEquals(ScheduledBackupError.FOLDER, viewModel.autoBackup.value.error)
        assertEquals(emptyList<StoredBackup>(), viewModel.autoBackup.value.files)
    }

    @Test
    fun autoBackup_aFolderErrorThatCantBeStored_stillShowsOnThePage() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        coEvery { folderStorage.list() } throws SecurityException("Permission Denial")
        coEvery { scheduledBackupStore.setError(any()) } throws IOException("disk full")
        val viewModel = createViewModel()
        // An exception left in the repository's scope would fail the test here.
        advanceUntilIdle()

        assertEquals(ScheduledBackupError.FOLDER, viewModel.autoBackup.value.error)
    }

    @Test
    fun backupsPage_aRow_opensTheRestoreWithItsBytes_andDeleteRemovesTheSelection() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        val file = StoredBackup("doc-1", "featherline-backup-2026-10-01_09-15-00.hrtbackup", 3, 1)
        val other = StoredBackup("doc-2", "featherline-backup-2026-10-02_09-15-00.hrtbackup", 3, 2)
        coEvery { folderStorage.get(file) } returns byteArrayOf(1, 2, 3)
        coEvery { backupRestoreService.validateBackupBytes(any()) } just Runs
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.openStoredBackup(file)
        advanceUntilIdle()

        val request = checkNotNull(viewModel.uiState.value.pendingRestoreRequest)
        assertEquals(file.name, request.displayName)
        assertArrayEquals(byteArrayOf(1, 2, 3), request.encryptedBytes)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
        viewModel.clearPendingRestoreRequest()

        coEvery { folderStorage.delete(file) } just Runs
        coEvery { folderStorage.delete(other) } throws IOException("Provider refused")
        val resources = mockk<Resources>()
        every { applicationContext.resources } returns resources
        every { resources.getQuantityString(R.plurals.settings_backup_files_delete_failed_some, 1, 1) } returns "1 backup"
        viewModel.deleteStoredBackups(listOf(file, other))
        // Under the indicator for its minimum, with the list as it was.
        advanceTimeBy(UPDATING_MIN_HOLD_MILLIS - 1)
        runCurrent()
        coVerify { folderStorage.delete(file) }
        assertTrue(viewModel.autoBackup.value.isDeleting)
        advanceUntilIdle()

        // Then until the folder has been listed again.
        assertFalse(viewModel.autoBackup.value.isDeleting)
        // Said by the app's snackbar, wherever the user is by then.
        val message = appMessages.messages.first()
        assertTrue(message.isError)
        assertEquals("1 backup", message.text(applicationContext))
    }

    @Test
    fun relist_waitsForItsOwnListing_notOneBegunBefore() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        val repository = autoBackupRepository()
        repository.loaded
        advanceUntilIdle()
        val deleted = StoredBackup("doc-1", "featherline-backup-2026-10-01_09-15-00.hrtbackup", 3, 1)
        val listedWhenDone = CompletableDeferred<List<StoredBackup>?>()
        var listings = 0
        // A slow listing a page began before the delete ends just as Delete asks for its own,
        // with the file still in it.
        coEvery { folderStorage.list() } coAnswers {
            if (++listings > 1) return@coAnswers emptyList()
            launch {
                repository.relist()
                listedWhenDone.complete(repository.loaded.value?.folder?.files)
            }
            listOf(deleted)
        }

        repository.refresh()
        advanceUntilIdle()

        assertEquals(emptyList<StoredBackup>(), listedWhenDone.await())
    }

    @Test
    fun relist_stopsWaiting_whenTheFolderGoesBeforeItsFirstListing() = runTest {
        val repository = autoBackupRepository()
        repository.loaded
        advanceUntilIdle()
        coEvery { folderStorage.list() } coAnswers { awaitCancellation() }
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        runCurrent()

        val relisted = async { repository.relist() }
        runCurrent()
        assertFalse(relisted.isCompleted)
        // Automatic backup turned off while the folder is still being listed.
        scheduledBackupState.value = ScheduledBackupState()
        runCurrent()

        assertTrue(relisted.isCompleted)
    }

    @Test
    fun aNewFolder_isNotGivenTheOldOnesList_whileItIsListed() = runTest {
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Aa")
        val file = StoredBackup("doc-1", "featherline-backup-2026-10-01_09-15-00.hrtbackup", 3, 1)
        coEvery { folderStorage.list() } returns listOf(file)
        val repository = autoBackupRepository()
        repository.loaded
        advanceUntilIdle()
        assertEquals(listOf(file), repository.loaded.value?.folder?.files)

        coEvery { folderStorage.list() } coAnswers { awaitCancellation() }
        scheduledBackupState.value = ScheduledBackupState(folderUri = "content://com.android.externalstorage.documents/tree/primary%3Ab")
        runCurrent()

        assertNull(repository.loaded.value?.folder)
    }

    @Test
    fun pendingRestoreRequest_staysInViewModelUntilCleared() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri = mockk<Uri>()

        viewModel.setPendingRestoreRequest(
            fileUri = uri,
            displayName = "backup.json",
            encryptedBytes = ByteArray(0),
        )
        advanceUntilIdle()

        val restoreRequest = viewModel.uiState.value.pendingRestoreRequest
        assertNotNull(restoreRequest)
        checkNotNull(restoreRequest)
        assertSame(uri, restoreRequest.uri)
        assertEquals("backup.json", restoreRequest.displayName)

        viewModel.clearPendingRestoreRequest()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreRequest)
    }

    @Test
    fun pendingPreparedBackupExport_staysInViewModelUntilCleared() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.setPendingPreparedBackupExport(
            displayName = "featherline-backup.hrtbackup",
            tempFilePath = "C:\\temp\\backup.tmp",
        )
        advanceUntilIdle()

        val pendingPreparedBackupExport = viewModel.uiState.value.pendingPreparedBackupExport
        assertNotNull(pendingPreparedBackupExport)
        checkNotNull(pendingPreparedBackupExport)
        assertEquals("featherline-backup.hrtbackup", pendingPreparedBackupExport.displayName)
        assertEquals("C:\\temp\\backup.tmp", pendingPreparedBackupExport.tempFilePath)

        viewModel.clearPendingPreparedBackupExport()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingPreparedBackupExport)
    }

    @Test
    fun featherlineImport_aCheckedFileWaitsForItsConfirm_thenReplacesAsARestore() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = importFixtureText()
        val validated: ValidatedBackupSnapshot = mockk()
        every { contentResolver.openInputStream(uri) } returns ByteArrayInputStream(json.toByteArray())
        every { backupRestoreService.validateSnapshotJson(json) } returns validated
        coEvery { backupRestoreService.restoreValidatedSnapshot(validated) } returns BackupRestoreOutcome.RESTORED

        viewModel.loadFeatherlineImport(uri, "featherline-export.json")
        advanceUntilIdle()

        val pending = checkNotNull(viewModel.uiState.value.pendingFeatherlineImport)
        assertEquals("featherline-export.json", pending.displayName)
        coVerify(exactly = 0) { backupRestoreService.restoreValidatedSnapshot(any()) }

        viewModel.requestFeatherlineImport()
        // Quick work: the sheet stays, waiting, for the spinner's minimum.
        advanceTimeBy(UPDATING_MIN_HOLD_MILLIS - 1)
        runCurrent()
        assertNotNull(viewModel.uiState.value.pendingFeatherlineImport)
        assertTrue(viewModel.uiState.value.isExternalImportInProgress)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRestoreService.restoreValidatedSnapshot(validated) }
        assertEquals(
            ExternalImportEvent.FeatherlineImported(BackupRestoreOutcome.RESTORED),
            viewModel.externalImportEvents.replayCache.single(),
        )
        assertNull(viewModel.uiState.value.pendingFeatherlineImport)
        assertFalse(viewModel.uiState.value.isExternalImportInProgress)
    }

    @Test
    fun featherlineImport_cancelDropsTheFile_aFailedCommitSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = importFixtureText()
        val validated: ValidatedBackupSnapshot = mockk()
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(json.toByteArray()) }
        every { backupRestoreService.validateSnapshotJson(json) } returns validated

        viewModel.loadFeatherlineImport(uri, null)
        advanceUntilIdle()
        viewModel.dismissFeatherlineImport()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.pendingFeatherlineImport)
        coVerify(exactly = 0) { backupRestoreService.restoreValidatedSnapshot(any()) }

        coEvery { backupRestoreService.restoreValidatedSnapshot(validated) } throws IllegalStateException("disk full")
        viewModel.loadFeatherlineImport(uri, null)
        advanceUntilIdle()
        viewModel.requestFeatherlineImport()
        advanceUntilIdle()
        val failure = viewModel.externalImportEvents.replayCache.single() as ExternalImportEvent.Failure
        assertEquals(ImportFailure.FAILED, importFailureOf(failure.error))
        assertNull(viewModel.uiState.value.pendingFeatherlineImport)
    }

    @Test
    fun featherlineImport_aNewerOneSaysWhy_andWaitsForNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()

        val newer = importFixtureText().replace("\"snapshotVersion\": 8", "\"snapshotVersion\": 99")
        every { contentResolver.openInputStream(uri) } returns ByteArrayInputStream(newer.toByteArray())
        every { backupRestoreService.validateSnapshotJson(newer) } throws NewerBackupVersionException("newer")
        viewModel.loadFeatherlineImport(uri, null)
        advanceUntilIdle()
        val newerFailure = viewModel.externalImportEvents.replayCache.single() as ExternalImportEvent.Failure
        assertEquals(ImportFailure.NEWER_VERSION, importFailureOf(newerFailure.error))
        assertNull(viewModel.uiState.value.pendingFeatherlineImport)
    }

    @Test
    fun loadImport_featherlinePicked_goesToItsConfirm_notTheSiteImport() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = importFixtureText()
        val validated: ValidatedBackupSnapshot = mockk()
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(json.toByteArray()) }
        every { backupRestoreService.validateSnapshotJson(json) } returns validated

        viewModel.loadImport(uri, "featherline-export.json", ImportSource.FEATHERLINE)
        advanceUntilIdle()

        assertEquals("featherline-export.json", viewModel.uiState.value.pendingFeatherlineImport?.displayName)
        assertNull(viewModel.uiState.value.pendingExternalImportPreview)
        coVerify(exactly = 0) { externalImportService.buildPreview(any(), any(), any()) }
        assertTrue(viewModel.externalImportEvents.replayCache.isEmpty())
    }

    @Test
    fun loadImport_aSitePicked_goesToTheReviewSheet_withThePick() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"meta":{"version":1},"events":[]}"""
        val preview = sampleExternalImportPreview()
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(json.toByteArray()) }
        coEvery { externalImportService.buildPreview(json, any(), ImportSource.OYAMA) } returns preview

        viewModel.loadImport(uri, "export.json", ImportSource.OYAMA)
        advanceUntilIdle()

        assertSame(preview, viewModel.uiState.value.pendingExternalImportPreview)
        assertNull(viewModel.uiState.value.pendingFeatherlineImport)
        verify(exactly = 0) { backupRestoreService.validateSnapshotJson(any()) }
    }

    @Test
    fun loadImport_aNewerFeatherlineFileIsRefused() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val newer = importFixtureText().replace("\"snapshotVersion\": 8", "\"snapshotVersion\": 99")
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(newer.toByteArray()) }
        every { backupRestoreService.validateSnapshotJson(newer) } throws NewerBackupVersionException("newer")

        viewModel.loadImport(uri, null, ImportSource.FEATHERLINE)
        advanceUntilIdle()

        val failure = viewModel.externalImportEvents.replayCache.single() as ExternalImportEvent.Failure
        assertEquals(ImportFailure.NEWER_VERSION, importFailureOf(failure.error))
        assertNull(viewModel.uiState.value.pendingFeatherlineImport)
        coVerify(exactly = 0) { externalImportService.buildPreview(any(), any(), any()) }
    }

    @Test
    fun loadImport_featherlinePicked_aSiteFileIsTheWrongSource() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream("""{"events":[]}""".toByteArray()) }

        viewModel.loadImport(uri, null, ImportSource.FEATHERLINE)
        advanceUntilIdle()

        val failure = viewModel.externalImportEvents.replayCache.single() as ExternalImportEvent.Failure
        assertEquals(ImportFailure.FAILED, importFailureOf(failure.error))
        assertEquals(ImportSource.FEATHERLINE, (failure.error as WrongImportSourceException).source)
        verify(exactly = 0) { backupRestoreService.validateSnapshotJson(any()) }
        coVerify(exactly = 0) { externalImportService.buildPreview(any(), any(), any()) }
    }

    @Test
    fun backupToFile_aSlowSaveCancelled_freesThePageAtOnce_andItsFileGoesWhenItLands() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val fileUri: Uri = mockk()
        val written = CompletableDeferred<Unit>()
        stubStoredKey()
        stubPrepare()
        coEvery { backupExportService.exportPreparedBackup(fileUri, preparedBackupExport) } coAnswers { written.await() }
        coEvery { backupExportService.deleteAbandonedExport(fileUri) } just Runs
        viewModel.onBackupToFileClick()
        advanceUntilIdle()
        viewModel.consumeBackupExportEvent()

        viewModel.onBackupFileChosen(fileUri)
        advanceUntilIdle()
        // The write is stuck in its provider: the page says what it is doing.
        assertEquals(BackupSlowIo.SAVING_BACKUP, viewModel.uiState.value.slowIo)
        assertTrue(viewModel.uiState.value.isBackupExportInProgress)

        viewModel.cancelSlowIo()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.slowIo)
        assertFalse(viewModel.uiState.value.isBackupExportInProgress)
        assertNull(viewModel.uiState.value.pendingPreparedBackupExport)
        coVerify(exactly = 0) { backupExportService.deleteAbandonedExport(any()) }

        // The write ends on its own time: its file is deleted and nothing is said.
        written.complete(Unit)
        advanceUntilIdle()
        coVerify(exactly = 1) { backupExportService.deleteAbandonedExport(fileUri) }
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
    }

    @Test
    fun restoreFile_readAndChecked_opensItsDialog_andAFailedReadSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val bytes = byteArrayOf(1, 2, 3)
        coEvery { backupRestoreService.documentDisplayName(uri) } returns "old.hrtbackup"
        coEvery { backupRestoreService.loadEncryptedBackupBytes(uri) } returns bytes
        coEvery { backupRestoreService.validateBackupBytes(bytes) } just Runs

        viewModel.openRestoreFile(uri)
        advanceUntilIdle()

        val pending = checkNotNull(viewModel.uiState.value.pendingRestoreRequest)
        assertEquals("old.hrtbackup", pending.displayName)
        assertSame(bytes, pending.encryptedBytes)
        assertNull(viewModel.uiState.value.slowIo)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
        viewModel.clearPendingRestoreRequest()

        val failure = IncompatibleBackupFileException("not a backup")
        coEvery { backupRestoreService.loadEncryptedBackupBytes(uri) } throws failure
        viewModel.openRestoreFile(uri)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
        assertEquals(listOf(BackupRestoreEvent.Failure(failure)), viewModel.backupRestoreEvents.replayCache)
    }

    @Test
    fun restoreFile_aSlowReadCancelled_opensNothing_andItsBytesAreZeroedWhenTheyArrive() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val bytes = byteArrayOf(1, 2, 3)
        val read = CompletableDeferred<Unit>()
        coEvery { backupRestoreService.documentDisplayName(uri) } returns "old.hrtbackup"
        coEvery { backupRestoreService.loadEncryptedBackupBytes(uri) } coAnswers {
            read.await()
            bytes
        }
        coEvery { backupRestoreService.validateBackupBytes(bytes) } just Runs

        viewModel.openRestoreFile(uri)
        advanceUntilIdle()
        assertEquals(BackupSlowIo.OPENING_BACKUP, viewModel.uiState.value.slowIo)
        assertTrue(viewModel.uiState.value.isBackupRestoreInProgress)

        viewModel.cancelSlowIo()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.slowIo)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)

        read.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertArrayEquals(ByteArray(3), bytes)
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())
    }

    @Test
    fun importFile_read_opensItsReviewAndFreesThePage() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"events":[]}"""
        val preview = sampleExternalImportPreview()
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(json.toByteArray()) }
        coEvery { externalImportService.buildPreview(json, any(), any()) } returns preview
        coEvery { backupRestoreService.documentDisplayName(uri) } returns "export.json"

        viewModel.openExternalImportFile(uri, ImportSource.TRANSMTF)
        // The read runs on Dispatchers.IO: wait for what it leaves.
        val state = viewModel.uiState.first { it.pendingExternalImportPreview != null && !it.isExternalImportInProgress }

        assertSame(preview, state.pendingExternalImportPreview)
        assertNull(state.slowIo)
    }

    @Test
    fun loadExternalImportPreview_storesPreviewAndPerformsNoWrites() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"events":[]}"""
        val preview = sampleExternalImportPreview()
        every { contentResolver.openInputStream(uri) } returns
                ByteArrayInputStream(json.toByteArray())
        coEvery { externalImportService.buildPreview(json, any(), any()) } returns preview

        val result = viewModel.loadExternalImportPreview(uri)
        advanceUntilIdle()

        assertSame(preview, result)
        assertSame(preview, viewModel.uiState.value.pendingExternalImportPreview)
        coVerify(exactly = 1) { externalImportService.buildPreview(json, any(), any()) }
        coVerify(exactly = 0) { externalImportService.commit(any(), any()) }
    }

    @Test
    fun loadExternalImportPreviewFatalFailure_emitsImportFailureEvent() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"unknown":true}"""
        val failure = ExternalImportFatalException("Unknown external import JSON shape.")
        every { contentResolver.openInputStream(uri) } returns
                ByteArrayInputStream(json.toByteArray())
        coEvery { externalImportService.buildPreview(json, any(), any()) } throws failure
        val event = backgroundScope.async { viewModel.externalImportEvents.first() }

        val thrown = try {
            viewModel.loadExternalImportPreview(uri)
            null
        } catch (error: ExternalImportFatalException) {
            error
        }
        advanceUntilIdle()

        assertNotNull(thrown)
        assertEquals(failure.message, thrown?.message)
        val failureEvent = event.await() as ExternalImportEvent.Failure
        assertTrue(failureEvent.error is ExternalImportFatalException)
        assertEquals(failure.message, failureEvent.error.message)
        assertNull(viewModel.uiState.value.pendingExternalImportPreview)
    }

    @Test
    fun requestExternalImport_delegatesToServiceAndClearsPreviewAfterSuccess() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"events":[]}"""
        val preview = sampleExternalImportPreview()
        val commitResult = sampleExternalImportCommitResult()
        every { contentResolver.openInputStream(uri) } returns
                ByteArrayInputStream(json.toByteArray())
        coEvery { externalImportService.buildPreview(json, any(), any()) } returns preview
        coEvery { externalImportService.commit(preview, any()) } returns commitResult
        viewModel.loadExternalImportPreview(uri)
        advanceUntilIdle()
        val event = backgroundScope.async { viewModel.externalImportEvents.first() }

        viewModel.requestExternalImport()
        // Quick work: the sheet stays, waiting, for the spinner's minimum.
        advanceTimeBy(UPDATING_MIN_HOLD_MILLIS - 1)
        runCurrent()
        assertNotNull(viewModel.uiState.value.pendingExternalImportPreview)
        assertTrue(viewModel.uiState.value.isExternalImportInProgress)
        advanceUntilIdle()

        val successEvent = event.await() as ExternalImportEvent.Success
        assertSame(commitResult, successEvent.result)
        assertNull(viewModel.uiState.value.pendingExternalImportPreview)
        assertFalse(viewModel.uiState.value.isExternalImportInProgress)
        coVerify(exactly = 1) { externalImportService.commit(preview, any()) }
        // An imported patch still on is armed its removal reminder.
        coVerify(exactly = 1) { medicationReminderScheduler.reschedulePatchRemovals(any()) }
    }

    @Test
    fun requestExternalImport_whenTheCommitFails_closesTheSheetAndSaysUnableToImport() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"events":[]}"""
        val preview = sampleExternalImportPreview()
        every { contentResolver.openInputStream(uri) } returns
                ByteArrayInputStream(json.toByteArray())
        coEvery { externalImportService.buildPreview(json, any(), any()) } returns preview
        coEvery { externalImportService.commit(preview, any()) } throws IOException("disk full")
        viewModel.loadExternalImportPreview(uri)
        advanceUntilIdle()
        val event = backgroundScope.async { viewModel.externalImportEvents.first() }

        viewModel.requestExternalImport()
        advanceUntilIdle()

        // The snackbar's "Unable to import this file", as a failed Featherline import says.
        val failure = event.await() as ExternalImportEvent.Failure
        assertEquals(ImportFailure.FAILED, importFailureOf(failure.error))
        assertNull(viewModel.uiState.value.pendingExternalImportPreview)
        assertFalse(viewModel.uiState.value.isExternalImportInProgress)
    }

    @Test
    fun clearPendingExternalImportPreview_clearsPreviewAndWritesNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri: Uri = mockk()
        val json = """{"events":[]}"""
        val preview = sampleExternalImportPreview()
        every { contentResolver.openInputStream(uri) } returns
                ByteArrayInputStream(json.toByteArray())
        coEvery { externalImportService.buildPreview(json, any(), any()) } returns preview

        viewModel.loadExternalImportPreview(uri)
        advanceUntilIdle()
        viewModel.clearPendingExternalImportPreview()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingExternalImportPreview)
        coVerify(exactly = 0) { externalImportService.commit(any(), any()) }
    }

    @Test
    fun requestBackupRestore_keepsPendingRequestWhileRestoreIsInFlight() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val uri = mockk<Uri>()
        val restoreStarted = CompletableDeferred<Unit>()
        val allowRestoreToFinish = CompletableDeferred<Unit>()
        coEvery {
            backupRestoreService.restoreBackupBytes(any(), "password")
        } coAnswers {
            restoreStarted.complete(Unit)
            allowRestoreToFinish.await()
            BackupRestoreOutcome.RESTORED
        }

        viewModel.setPendingRestoreRequest(
            fileUri = uri,
            displayName = "backup.json",
            encryptedBytes = byteArrayOf(1),
        )
        advanceUntilIdle()

        viewModel.requestBackupRestore("password")
        advanceUntilIdle()
        restoreStarted.await()

        assertNotNull(viewModel.uiState.value.pendingRestoreRequest)
        assertTrue(viewModel.uiState.value.isBackupRestoreInProgress)

        allowRestoreToFinish.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
    }

    @Test
    fun requestBackupRestore_reportsRestoredDataWhenOnlyAFollowUpFailed() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery {
            backupRestoreService.restoreBackupBytes(any(), "password")
        } returns BackupRestoreOutcome.FOLLOW_UP_FAILED
        viewModel.setPendingRestoreRequest(
            fileUri = mockk(),
            displayName = "backup.json",
            encryptedBytes = byteArrayOf(1),
        )
        advanceUntilIdle()

        viewModel.requestBackupRestore("password")
        // Quick work: the sheet stays, waiting, for the spinner's minimum.
        advanceTimeBy(UPDATING_MIN_HOLD_MILLIS - 1)
        runCurrent()
        assertNotNull(viewModel.uiState.value.pendingRestoreRequest)
        assertTrue(viewModel.uiState.value.isBackupRestoreInProgress)
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())
        advanceUntilIdle()

        assertEquals(
            listOf(BackupRestoreEvent.FollowUpFailed),
            viewModel.backupRestoreEvents.replayCache,
        )
    }

    @Test
    fun requestBackupRestore_keepsTheFileOnAWrongPassword_andTheFieldAloneSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val bytes = byteArrayOf(1)
        coEvery {
            backupRestoreService.restoreBackupBytes(any(), "wrong")
        } throws BackupDecryptionException("wrong password", RuntimeException())
        coEvery { backupRestoreService.restoreBackupBytes(any(), "right") } returns BackupRestoreOutcome.RESTORED
        viewModel.setPendingRestoreRequest(fileUri = mockk(), displayName = "backup.json", encryptedBytes = bytes)
        advanceUntilIdle()

        viewModel.requestBackupRestore("wrong")
        advanceUntilIdle()

        // The page stays with its error and the file isn't wiped; no snackbar.
        assertTrue(viewModel.uiState.value.pendingRestoreRequest!!.isWrongPassword)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
        assertEquals(1.toByte(), bytes[0])
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())

        viewModel.onRestorePasswordEdited()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.pendingRestoreRequest!!.isWrongPassword)

        viewModel.requestBackupRestore("right")
        advanceUntilIdle()

        assertEquals(listOf(BackupRestoreEvent.Success), viewModel.backupRestoreEvents.replayCache)
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertEquals(0.toByte(), bytes[0])
    }

    @Test
    fun requestBackupRestore_damagedPasswordFile_closesThePageAndSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupRestoreService.restoreBackupBytes(any(), "password") } throws
                DamagedBackupFileException(RuntimeException())
        viewModel.setPendingRestoreRequest(fileUri = mockk(), displayName = "backup.json", encryptedBytes = byteArrayOf(1))
        advanceUntilIdle()

        viewModel.requestBackupRestore("password")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        val event = viewModel.backupRestoreEvents.replayCache.single() as BackupRestoreEvent.Failure
        assertEquals(R.string.settings_backup_restore_damaged, event.messageRes())
    }

    @Test
    fun requestBackupRestore_reportsACancellationExceptionThatIsNotACancelAsAFailure() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val failure = CancellationException("datastore scope")
        coEvery { backupRestoreService.restoreBackupBytes(any(), "password") } throws failure
        viewModel.setPendingRestoreRequest(
            fileUri = mockk(),
            displayName = "backup.json",
            encryptedBytes = byteArrayOf(1),
        )
        advanceUntilIdle()

        viewModel.requestBackupRestore("password")
        advanceUntilIdle()

        // viewModelScope is still active, so the dialog closes with a message, not silently.
        val event = viewModel.backupRestoreEvents.replayCache.single() as BackupRestoreEvent.Failure
        assertSame(failure, event.error)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
    }

    @Test
    fun backupToFile_cancelledReportsNoFailure() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubStoredKey()
        val prepareStarted = CompletableDeferred<Unit>()
        coEvery { backupExportService.prepareBackupExport(any(), any(), any()) } coAnswers {
            prepareStarted.complete(Unit)
            awaitCancellation()
        }

        viewModel.onBackupToFileClick()
        advanceUntilIdle()
        assertTrue("the export runs in the ViewModel", prepareStarted.isCompleted)
        // The ViewModel is cleared mid-export: its activity finished.
        viewModel.viewModelScope.cancel()
        advanceUntilIdle()

        assertEquals(
            "events of a cancelled export",
            emptyList<BackupExportEvent>(),
            viewModel.backupExportEvents.replayCache,
        )
    }

    @Test
    fun newBackupOff_backupToFileAsksForAPassword_thenForTheFile() = runTest {
        val viewModel = createViewModel(isNewBackupOn = false)
        advanceUntilIdle()
        coEvery { backupExportService.prepareBackupExport("password", any()) } returns preparedBackupExport

        viewModel.onBackupToFileClick()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isBackupPasswordShown)
        assertNull(viewModel.uiState.value.keySetup)

        viewModel.confirmBackupPassword("password")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isBackupPasswordShown)
        assertEquals(preparedBackupExport.tempFilePath, viewModel.uiState.value.pendingPreparedBackupExport?.tempFilePath)
        assertEquals(
            listOf(BackupExportEvent.ChooseBackupFile(preparedBackupExport.displayName)),
            viewModel.backupExportEvents.replayCache,
        )
    }

    @Test
    fun newBackupOff_aPasswordBackupThatFailsClosesThePageAndSaysSo() = runTest {
        val viewModel = createViewModel(isNewBackupOn = false)
        advanceUntilIdle()
        coEvery { backupExportService.prepareBackupExport("password", any()) } throws IOException("disk full")

        viewModel.onBackupToFileClick()
        viewModel.confirmBackupPassword("password")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isBackupPasswordShown)
        assertNull(viewModel.uiState.value.pendingPreparedBackupExport)
        assertEquals(listOf(BackupExportEvent.Failure), viewModel.backupExportEvents.replayCache)
    }

    @Test
    fun newBackupOff_aKeyBackupReadsAsANewerVersions() = runTest {
        val viewModel = createViewModel(isNewBackupOn = false)
        advanceUntilIdle()
        val uri: Uri = mockk()
        val bytes = byteArrayOf(1, 2, 3)
        coEvery { backupRestoreService.documentDisplayName(uri) } returns "new.flbackup"
        coEvery { backupRestoreService.loadEncryptedBackupBytes(uri) } returns bytes
        coEvery { backupRestoreService.validateBackupBytes(bytes) } just Runs
        coEvery { backupRestoreService.peekRestoreKeyring(bytes) } returns "{}"

        viewModel.openRestoreFile(uri)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        val event = viewModel.backupRestoreEvents.replayCache.single()
        assertEquals(R.string.settings_backup_restore_newer_version, event.messageRes())
    }

    @Test
    fun backupToFile_aRepeatTapStartsNoSecondExport() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubStoredKey()
        val finishPreparing = CompletableDeferred<Unit>()
        coEvery { backupExportService.prepareBackupExport(any(), any(), any()) } coAnswers {
            finishPreparing.await()
            preparedBackupExport
        }

        // A second tap before the next frame: the row still looks idle.
        viewModel.onBackupToFileClick()
        viewModel.onBackupToFileClick()
        advanceUntilIdle()
        finishPreparing.complete(Unit)
        advanceUntilIdle()
        // Prepared and waiting for the save dialog: still no second export.
        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        coVerify(exactly = 1) { backupExportService.prepareBackupExport(any(), any(), any()) }
    }

    @Test
    fun exportJson_theSheetThenTheScreenLock_thenTheSaveDialog_withoutABackupKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onExportJsonClick()
        runCurrent()
        assertEquals(JsonExportStep.CONFIRM, viewModel.uiState.value.jsonExport)
        viewModel.confirmExportJson()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.jsonExport)
        assertEquals(R.string.settings_backup_export_json, viewModel.uiState.value.encryptionKey.pendingPrompt?.titleRes)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()

        val event = viewModel.backupExportEvents.replayCache.single() as BackupExportEvent.ChooseJsonFile
        assertTrue(event.fileName, event.fileName.matches(Regex("""featherline-export-\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}\.json""")))
        // It needs no key: before setup it works the same.
        coVerify(exactly = 0) { backupKeyStore.masterKey() }
    }

    @Test
    fun exportJson_withNoScreenLock_goesStraightToTheSaveDialog() = runTest {
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onExportJsonClick()
        viewModel.confirmExportJson()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertTrue(viewModel.backupExportEvents.replayCache.single() is BackupExportEvent.ChooseJsonFile)
    }

    @Test
    fun exportJson_aCancelledPromptSaysNothing_anotherErrorSaysWhy() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        every { appLockSecurityManager.promptErrorMessageRes(any()) } returns null
        viewModel.onExportJsonClick()
        viewModel.confirmExportJson()
        viewModel.onKeyCredentialError(10)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.messageRes)
        // A late success after the cancel does nothing.
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())

        every { appLockSecurityManager.promptErrorMessageRes(any()) } returns R.string.screen_lock_auth_failed
        viewModel.onExportJsonClick()
        viewModel.confirmExportJson()
        viewModel.onKeyCredentialError(7)
        advanceUntilIdle()
        assertEquals(R.string.screen_lock_auth_failed, viewModel.uiState.value.encryptionKey.messageRes)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())

        // No secure lock this phone can use: said before any prompt.
        every { appLockSecurityManager.availabilityErrorMessageRes() } returns R.string.screen_lock_auth_failed
        viewModel.consumeEncryptionKeyMessage()
        viewModel.onExportJsonClick()
        viewModel.confirmExportJson()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertEquals(R.string.screen_lock_auth_failed, viewModel.uiState.value.encryptionKey.messageRes)
    }

    @Test
    fun exportJson_theSheetsCancelEndsIt() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onExportJsonClick()
        viewModel.dismissExportJson()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.jsonExport)
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
    }

    @Test
    fun exportJson_aSlowWriteCancelled_freesThePageAtOnce_andItsFileGoesWhenItLands() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val fileUri: Uri = mockk()
        val write = CompletableDeferred<Unit>()
        coEvery { backupExportService.writePlainExport(fileUri, any()) } coAnswers { write.await() }
        coEvery { backupExportService.deleteAbandonedExport(fileUri) } just Runs

        viewModel.onExportJsonFileChosen(fileUri)
        advanceUntilIdle()
        assertEquals(BackupSlowIo.EXPORTING_DATA, viewModel.uiState.value.slowIo)

        viewModel.cancelSlowIo()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.slowIo)
        assertNull(viewModel.uiState.value.jsonExport)
        coVerify(exactly = 0) { backupExportService.deleteAbandonedExport(any()) }

        write.complete(Unit)
        advanceUntilIdle()
        coVerify(exactly = 1) { backupExportService.deleteAbandonedExport(fileUri) }
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
    }

    @Test
    fun exportJson_theChosenFileIsWritten_aCancelledDialogWritesNothing_aFailureSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val fileUri: Uri = mockk()

        viewModel.onExportJsonFileChosen(null)
        advanceUntilIdle()
        coVerify(exactly = 0) { backupExportService.writePlainExport(any(), any()) }
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())

        val write = CompletableDeferred<Unit>()
        coEvery { backupExportService.writePlainExport(fileUri, any()) } coAnswers { write.await() }
        viewModel.onExportJsonFileChosen(fileUri)
        runCurrent()
        assertEquals(JsonExportStep.WRITING, viewModel.uiState.value.jsonExport)
        // A second answer while it writes starts nothing.
        viewModel.onExportJsonFileChosen(fileUri)
        write.complete(Unit)
        advanceUntilIdle()
        coVerify(exactly = 1) { backupExportService.writePlainExport(fileUri, any()) }
        assertNull(viewModel.uiState.value.jsonExport)
        assertEquals(listOf(BackupExportEvent.JsonSaved), viewModel.backupExportEvents.replayCache)

        coEvery { backupExportService.writePlainExport(fileUri, any()) } throws IOException("disk full")
        viewModel.onExportJsonFileChosen(fileUri)
        advanceUntilIdle()
        assertEquals(listOf(BackupExportEvent.JsonFailure), viewModel.backupExportEvents.replayCache)
        assertNull(viewModel.uiState.value.jsonExport)

        // A file that already exists was left as it was, and says so.
        coEvery { backupExportService.writePlainExport(fileUri, any()) } throws ChosenFileExistsException()
        viewModel.onExportJsonFileChosen(fileUri)
        advanceUntilIdle()
        assertEquals(listOf(BackupExportEvent.FileExists), viewModel.backupExportEvents.replayCache)
    }

    @Test
    fun onBackupFileChosen_writesThePreparedBackupAndSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val fileUri: Uri = mockk()
        stubStoredKey()
        stubPrepare()
        coEvery { backupExportService.exportPreparedBackup(fileUri, preparedBackupExport) } just Runs
        viewModel.onBackupToFileClick()
        advanceUntilIdle()
        viewModel.consumeBackupExportEvent()

        viewModel.onBackupFileChosen(fileUri)
        advanceUntilIdle()

        assertEquals(
            listOf(BackupExportEvent.Success),
            viewModel.backupExportEvents.replayCache,
        )
        assertNull(viewModel.uiState.value.pendingPreparedBackupExport)
        assertFalse(viewModel.uiState.value.isBackupExportInProgress)
    }

    @Test
    fun backupToFile_aSaveDialogThatFailsToOpenDiscardsTheExport() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubStoredKey()
        stubPrepare()
        coEvery { backupExportService.discardPreparedBackup(preparedBackupExport) } returns true
        // The screen answers at once: the save dialog failed to open, so it hands the
        // prepared backup back.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.backupExportEvents.collect { event ->
                if (event is BackupExportEvent.ChooseBackupFile) {
                    viewModel.onBackupFileChosen(null)
                }
            }
        }

        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        assertNull(
            "the prepared export the picker never got",
            viewModel.uiState.value.pendingPreparedBackupExport,
        )
        coVerify(exactly = 1) { backupExportService.discardPreparedBackup(preparedBackupExport) }
    }

    @Test
    fun onCleared_discardsAPreparedExportThePickerNeverAnswered() = runTest {
        val tempFile = File.createTempFile("prepared-backup-", ".tmp").apply { deleteOnExit() }
        stubStoredKey()
        coEvery { backupExportService.prepareBackupExport(any(), any(), any()) } returns
                preparedBackupExport.copy(tempFilePath = tempFile.absolutePath)
        val store = ViewModelStore()
        val viewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    createViewModel() as T
            },
        )[BackupSettingsViewModel::class.java]
        advanceUntilIdle()
        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        // The activity finishes while the save dialog is open.
        store.clear()

        assertFalse("the prepared backup no screen can finish", tempFile.exists())
    }

    @Test
    fun backupToFile_atKey_preparesWithStoredKeyAndShowsNoDialog() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val mk = ByteArray(32) { 7 }
        coEvery { backupKeyStore.masterKey() } returns mk
        coEvery { backupKeyStore.keyringJson() } returns "keyring"
        val prepareCalls = stubPrepare()

        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        assertEquals(
            listOf(BackupExportEvent.ChooseBackupFile(preparedBackupExport.displayName)),
            viewModel.backupExportEvents.replayCache,
        )
        assertArrayEquals(ByteArray(32) { 7 }, prepareCalls.single().first)
        assertEquals("keyring", prepareCalls.single().second)
        assertArrayEquals(ByteArray(32), mk)
        assertNull(viewModel.uiState.value.keySetup)
        assertEquals(
            preparedBackupExport.tempFilePath,
            viewModel.uiState.value.pendingPreparedBackupExport?.tempFilePath,
        )
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun backupToFile_atNoKey_doesNothing_setUpIsTheWayIn() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val prepareCalls = stubPrepare()
        coEvery { backupKeyStore.masterKey() } returns null

        // The main page shows Back up off at No key; a tap that still lands does nothing.
        viewModel.onBackupToFileClick()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.keySetup)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
        assertTrue(prepareCalls.isEmpty())

        viewModel.onSetUpClick()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isIntroShown)
        assertTrue(prepareCalls.isEmpty())
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun setup_passwordManager_installsNothingUntilItSaves_thenSetupDoneWithNoExport() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val prepareCalls = stubPrepare()
        val installs = stubInstall()
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } just Runs
        val setup = startKeySetup(viewModel)
        assertEquals(setup.recoveryKey, RecoveryKey.parse(setup.recoveryKey))
        // Every row; those this phone can't use dimmed, saying why.
        assertEquals(SetupChoice.entries, setup.choices)
        assertEquals(
            mapOf(
                SetupChoice.PASSKEY to R.string.settings_backup_passkey_no_provider,
                SetupChoice.SECURITY_KEY to R.string.settings_backup_security_key_unavailable,
            ),
            setup.unavailable,
        )
        assertEquals(4, setup.stepCount)
        val heldMk = checkNotNull(viewModel.keySetupMasterKey)
        val mk = heldMk.copyOf()

        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        // Choose: nothing written yet.
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isChoosing)
        assertTrue(installs.isEmpty())

        viewModel.chooseSetupPasswordManager(activity)
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        advanceUntilIdle()

        // The key as the page showed it, under the one entry.
        coVerify(exactly = 1) { recoveryKeyPasswordManager.save(activity, setup.recoveryKey, any()) }
        val (installedMk, recoveryKey, keyringJson) = installs.single()
        // Automatic backup stopped at a key error runs again; a first key deletes nothing.
        coVerify(exactly = 1) { scheduledBackupScheduler.onKeyInstalled() }
        coVerify(exactly = 0) { scheduledBackupScheduler.onKeyReplaced() }
        assertArrayEquals(mk, installedMk)
        assertEquals(setup.recoveryKey, recoveryKey)
        val keyring = keyringCrypto.decode(keyringJson)
        assertEquals(listOf("recovery"), keyring.slots.map { it.type })
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(keyring, setup.recoveryKey))
        // Its entry carries the id the installed keyring's recovery slot gives the key.
        coVerify(exactly = 1) { recoveryKeyPasswordManager.save(any(), any(), checkNotNull(keyring.recoveryKeyId)) }
        assertEquals(SetupChoice.PASSWORD_MANAGER, done.choice)
        assertNull(viewModel.uiState.value.keySetup)
        assertArrayEquals(ByteArray(32), heldMk)
        // Set up is not a backup.
        assertTrue(prepareCalls.isEmpty())
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())

        viewModel.dismissSetupDone()
        runCurrent()
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)
    }

    @Test
    fun setup_cannotFinishWithoutAChoice_backFromChooseStepsToTheIntro_whereDiscardInstallsNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubInstall()
        startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        // Confirm again, or any other way on: still Choose, nothing written.
        viewModel.confirmKeySetup()
        viewModel.onKeySavedClick()
        advanceUntilIdle()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isChoosing)
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)

        // Back, a step at a time: Confirm with the key still entered, the key, the intro.
        val key = checkNotNull(viewModel.uiState.value.keySetup).recoveryKey
        viewModel.backKeySetup()
        runCurrent()
        var back = checkNotNull(viewModel.uiState.value.keySetup)
        assertFalse(back.isChoosing)
        assertEquals(key, back.confirm?.input?.let(RecoveryKey::parse))
        viewModel.backKeySetup()
        runCurrent()
        back = checkNotNull(viewModel.uiState.value.keySetup)
        assertNull(back.confirm)
        assertFalse(back.isIntroShown)
        viewModel.backKeySetup()
        runCurrent()
        back = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(back.isIntroShown)
        assertFalse(back.isDiscardShown)
        assertEquals(key, back.recoveryKey)
        // Back on the intro asks first, the key having been shown; Go back stays.
        viewModel.backKeySetup()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isDiscardShown)
        viewModel.dismissDiscardKeySetup()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isIntroShown)
        viewModel.backKeySetup()
        viewModel.cancelKeySetup()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.keySetup)
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)
        assertArrayEquals(ByteArray(32), mk)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }
    }

    @Test
    fun setup_passkey_installsTheKeyWithItsPasskeySlot() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        failedAaguid = SAMSUNG_AAGUID
        val setup = startKeySetup(viewModel)
        assertTrue(setup.canUse(SetupChoice.PASSWORD_MANAGER) && setup.canUse(SetupChoice.PASSKEY))
        assertFalse(setup.canUse(SetupChoice.SECURITY_KEY))
        val mk = checkNotNull(viewModel.keySetupMasterKey).copyOf()
        coEvery { passkeySlots.create(activity, any(), any()) } returns createdPasskey()
        coEvery { passkeySlots.finish(activity, any(), any()) } coAnswers { passkeySlot(thirdArg<ByteArray>().copyOf()) }

        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.chooseSetupPasskey(activity)
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)

        val keyring = keyringCrypto.decode(installs.single().third)
        assertEquals(listOf("recovery", KeyringCrypto.SLOT_TYPE_PASSKEY), keyring.slots.map { it.type })
        // The passkey opens the MK that went in.
        assertArrayEquals(mk, keyringCrypto.unwrapPasskeySlot(keyring.slots[1], prfOutput))
        assertArrayEquals(mk, installs.single().first)
        assertEquals(SetupDoneUiState(SetupChoice.PASSKEY, stepCount = 4), done.copy(slot = null))
        // Setup done names the passkey just added, the same slot that went into the keyring.
        assertEquals(keyring.slots[1].id, done.slot?.id)
        // A passkey that worked forgets the provider that failed before.
        assertNull(failedAaguid)
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }
        coVerify(exactly = 0) { backupKeyStore.replaceKeyring(any()) }
    }

    @Test
    fun setup_securityKey_pinThenTouch_installsTheKeyWithItsSlot_noCredentialFirst() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey).copyOf()
        coEvery { securityKeySlots.add(activity, any(), any()) } coAnswers { securityKeySlot(secondArg<ByteArray>().copyOf()) }

        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.chooseSetupSecurityKey()
        runCurrent()
        var state = viewModel.uiState.value
        assertNull(state.encryptionKey.pendingPrompt)
        assertTrue(checkNotNull(state.encryptionKey.securityKeyPrompt).needsPin)
        assertEquals(SetupChoice.SECURITY_KEY, state.keySetup?.busyChoice)
        // The other rows wait.
        viewModel.chooseSetupPasswordManager(activity)
        runCurrent()
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }

        viewModel.submitSecurityKeyPin(activity, "1234")
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        advanceUntilIdle()
        state = viewModel.uiState.value
        assertEquals(SetupChoice.SECURITY_KEY, done.choice)
        assertNull(state.encryptionKey.securityKeyPrompt)
        val keyring = keyringCrypto.decode(installs.single().third)
        assertEquals(listOf("recovery", KeyringCrypto.SLOT_TYPE_SECURITY_KEY), keyring.slots.map { it.type })
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(keyring.slots[1], hmacOutput))
    }

    @Test
    fun setup_aFailedOrCancelledChoiceInstallsNothingAndStaysOnChoose() = runTest {
        every { passkeySlots.canOffer() } returns true
        every { securityKeySlots.isAvailable() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubInstall()
        startKeySetup(viewModel)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        fun choose() = checkNotNull(viewModel.uiState.value.keySetup).also {
            assertTrue(it.isChoosing)
            assertNull(it.busyChoice)
        }

        // Password manager: a closed sheet says nothing, a failure says so in the snackbar.
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws SavedKeyCancelledException(IOException())
        viewModel.chooseSetupPasswordManager(activity)
        advanceUntilIdle()
        choose()
        assertNull(viewModel.takeKeyMessage())
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws IOException("provider error")
        viewModel.chooseSetupPasswordManager(activity)
        advanceUntilIdle()
        choose()
        assertEquals(R.string.settings_backup_key_save_failed, viewModel.takeKeyMessage())
        assertTrue(choose().canUse(SetupChoice.PASSWORD_MANAGER))

        // Passkey: a cancel says nothing and leaves the row; a failure says why, in the snackbar.
        listOf(
            PasskeyCancelledException(IOException()) to null,
            IOException("other") to R.string.settings_backup_passkey_failed,
        ).forEach { (error, messageRes) ->
            coEvery { passkeySlots.create(activity, any(), any()) } throws error
            viewModel.chooseSetupPasskey(activity)
            advanceUntilIdle()
            choose()
            assertEquals(messageRes, viewModel.takeKeyMessage())
            assertTrue(choose().canUse(SetupChoice.PASSKEY))
        }
        // No PRF: the row stays, dimmed, saying why in its place; a tap on it does nothing.
        coEvery { passkeySlots.create(activity, any(), any()) } throws PasskeyPrfUnsupportedException(SAMSUNG_AAGUID)
        viewModel.chooseSetupPasskey(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_passkey_no_prf, choose().unavailable[SetupChoice.PASSKEY])
        assertTrue(SetupChoice.PASSKEY in choose().choices)
        assertNull(viewModel.takeKeyMessage())
        // No PRF names the password manager, for its next passkey.
        assertEquals(SAMSUNG_AAGUID, failedAaguid)
        viewModel.chooseSetupPasskey(activity)
        runCurrent()
        assertNull(choose().busyChoice)
        // Cancelled, failed, no PRF: the tap on the dimmed row asked nothing.
        coVerify(exactly = 3) { passkeySlots.create(activity, any(), any()) }
        // Change password manager makes it usable again; no provider dims it with that reason.
        viewModel.onChangePasswordManager()
        runCurrent()
        assertTrue(choose().canUse(SetupChoice.PASSKEY))
        coEvery { passkeySlots.create(activity, any(), any()) } throws PasskeyProviderUnavailableException(IOException())
        viewModel.chooseSetupPasskey(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_passkey_no_provider, choose().unavailable[SetupChoice.PASSKEY])
        // Only no PRF is undone by Change password manager.
        viewModel.onChangePasswordManager()
        runCurrent()
        assertFalse(choose().canUse(SetupChoice.PASSKEY))

        // Security key: Cancel on the sheet frees the row; a key that can't do it says so.
        viewModel.chooseSetupSecurityKey()
        runCurrent()
        viewModel.cancelSecurityKey()
        runCurrent()
        choose()
        assertNull(viewModel.takeKeyMessage())
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        coEvery { securityKeySlots.add(activity, any(), any()) } throws SecurityKeyUnsupportedException()
        viewModel.chooseSetupSecurityKey()
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()
        choose()
        assertEquals(R.string.settings_backup_security_key_unsupported, viewModel.takeKeyMessage())
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)

        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)
        assertNotNull(viewModel.keySetupMasterKey)
    }

    @Test
    fun setup_whenTheInstallFails_staysOnChooseSayingSo_andATryAgainInstalls() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } just Runs
        coEvery { backupKeyStore.install(any(), any(), any()) } throws IOException("keyring.json")
        startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()

        viewModel.chooseSetupPasswordManager(activity)
        val failedState = viewModel.uiState.first { it.encryptionKey.messageRes != null }
        val failed = checkNotNull(failedState.keySetup)
        assertEquals(R.string.settings_backup_setup_failed, failedState.encryptionKey.messageRes)
        assertTrue(failed.isChoosing)
        assertNull(failed.busyChoice)
        assertFalse(failed.isInstalling)
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)
        // The key is still held for another try.
        assertSame(mk, viewModel.keySetupMasterKey)
        assertNotEquals(ByteArray(32).toList(), mk.toList())

        val installs = stubInstall()
        viewModel.chooseSetupPasswordManager(activity)
        viewModel.uiState.first { it.encryptionKey.setupDone != null }
        assertEquals(1, installs.size)
    }

    @Test
    fun setup_withNoWayToUnlockOnThisPhone_skipsChoose_andInstallsTheRecoveryKeyOnly() = runTest {
        every { recoveryKeyPasswordManager.canOffer() } returns false
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        val setup = startKeySetup(viewModel)
        assertTrue(setup.choices.isEmpty())
        assertEquals(3, setup.stepCount)

        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        // "Recovery key · Kept by you", on a bar of 3 steps.
        assertNull(done.choice)
        assertEquals(3, done.stepCount)
        assertEquals(listOf("recovery"), keyringCrypto.decode(installs.single().third).slots.map { it.type })
        assertNull(viewModel.uiState.value.keySetup)
    }

    @Test
    fun setup_whenThePasswordManagerTurnsOutMissing_itsRowStaysDimmedSayingWhy_andNothingGoesIn() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        startKeySetup(viewModel)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        // Logcat's saved_key_save_failed type=TYPE_NO_CREATE_OPTIONS.
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws SavedKeyUnavailableException(IOException())

        viewModel.chooseSetupPasswordManager(activity)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isPasswordManagerOffered)
        val choose = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(choose.isChoosing)
        assertNull(choose.busyChoice)
        assertTrue(SetupChoice.PASSWORD_MANAGER in choose.choices)
        assertEquals(R.string.settings_backup_password_manager_unavailable, choose.unavailable[SetupChoice.PASSWORD_MANAGER])
        assertNull(viewModel.uiState.value.encryptionKey.messageRes)
        assertTrue(installs.isEmpty())
        // Not tappable now; Not now still finishes the setup.
        viewModel.chooseSetupPasswordManager(activity)
        advanceUntilIdle()
        coVerify(exactly = 1) { recoveryKeyPasswordManager.save(any(), any(), any()) }
        viewModel.skipSetupChoice()
        assertNull(checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone).choice)
        assertEquals(1, installs.size)

        // The next setup this session: no Choose with no row usable; with a passkey,
        // the password manager's row is dimmed from the start, saying why.
        assertTrue(startKeySetup(viewModel).choices.isEmpty())
        viewModel.cancelKeySetup()
        every { passkeySlots.canOffer() } returns true
        startKeySetup(viewModel)
        assertEquals(
            R.string.settings_backup_password_manager_unavailable,
            checkNotNull(viewModel.uiState.value.keySetup).unavailable[SetupChoice.PASSWORD_MANAGER],
        )
    }

    @Test
    fun setup_aChoiceAtWorkHoldsTheFlow() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val saving = CompletableDeferred<Unit>()
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } coAnswers { saving.await() }
        val installs = stubInstall()
        startKeySetup(viewModel)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()

        viewModel.chooseSetupPasswordManager(activity)
        runCurrent()
        assertEquals(SetupChoice.PASSWORD_MANAGER, viewModel.uiState.value.keySetup?.busyChoice)
        viewModel.backKeySetup()
        viewModel.cancelKeySetup()
        viewModel.chooseSetupPasswordManager(activity)
        runCurrent()
        val busy = checkNotNull(viewModel.uiState.value.keySetup)
        assertFalse(busy.isDiscardShown)
        assertTrue(busy.isChoosing)
        coVerify(exactly = 1) { recoveryKeyPasswordManager.save(any(), any(), any()) }

        saving.complete(Unit)
        viewModel.uiState.first { it.encryptionKey.setupDone != null }
        assertEquals(1, installs.size)
    }

    @Test
    fun setup_notNowAsksFirst_goBackKeepsChoose_notNowInstalls() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        startKeySetup(viewModel)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()

        // Not now on the page only asks.
        viewModel.requestSkipSetupChoice()
        advanceUntilIdle()
        val asked = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(asked.isNotNowShown)
        assertTrue(asked.isChoosing)
        assertFalse(asked.isInstalling)
        assertTrue(installs.isEmpty())

        // Go back: Choose as it was.
        viewModel.dismissSkipSetupChoice()
        advanceUntilIdle()
        val back = checkNotNull(viewModel.uiState.value.keySetup)
        assertFalse(back.isNotNowShown)
        assertTrue(back.isChoosing)
        assertTrue(installs.isEmpty())

        // Not now in the sheet: the recovery key only, as before.
        viewModel.requestSkipSetupChoice()
        viewModel.skipSetupChoice()
        assertFalse(checkNotNull(viewModel.uiState.value.keySetup).isNotNowShown)
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        advanceUntilIdle()
        assertNull(done.choice)
        assertEquals(listOf("recovery"), keyringCrypto.decode(installs.single().third).slots.map { it.type })
    }

    @Test
    fun setup_notNowOnChoose_installsTheRecoveryKeyOnly_keptByYou() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        val setup = startKeySetup(viewModel)
        val heldMk = checkNotNull(viewModel.keySetupMasterKey)
        val mk = heldMk.copyOf()
        // Not on Confirm: Choose's only.
        typeShownKey(viewModel)
        viewModel.skipSetupChoice()
        advanceUntilIdle()
        assertTrue(installs.isEmpty())
        viewModel.confirmKeySetup()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isChoosing)

        // A second tap finds it at work.
        viewModel.skipSetupChoice()
        viewModel.skipSetupChoice()
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        advanceUntilIdle()
        // "Recovery key · Kept by you", the bar full at 4 steps.
        assertNull(done.choice)
        assertEquals(4, done.stepCount)
        val (installedMk, recoveryKey, keyringJson) = installs.single()
        assertArrayEquals(mk, installedMk)
        assertEquals(setup.recoveryKey, recoveryKey)
        assertEquals(listOf("recovery"), keyringCrypto.decode(keyringJson).slots.map { it.type })
        assertNull(viewModel.uiState.value.keySetup)
        assertArrayEquals(ByteArray(32), heldMk)
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }
    }

    @Test
    fun setup_notNowWaitsWhileAChoiceIsAtWork() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val saving = CompletableDeferred<Unit>()
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } coAnswers { saving.await() }
        val installs = stubInstall()
        startKeySetup(viewModel)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()

        viewModel.chooseSetupPasswordManager(activity)
        runCurrent()
        viewModel.skipSetupChoice()
        runCurrent()
        assertEquals(SetupChoice.PASSWORD_MANAGER, viewModel.uiState.value.keySetup?.busyChoice)
        assertTrue(installs.isEmpty())

        saving.complete(Unit)
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        assertEquals(SetupChoice.PASSWORD_MANAGER, done.choice)
        assertEquals(1, installs.size)
    }

    @Test
    fun replaceKey_hasNoChoose_confirmInstallsTheRecoveryKeyOnly_thenNewKeyActive() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val installs = stubInstall()
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson

        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        val setup = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(setup.isReplace)
        // No Choose: New key active offers the password manager and keeps the old keys.
        assertTrue(setup.choices.isEmpty())
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        val active = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        val (_, recoveryKey, keyringJson) = installs.single()
        assertEquals(setup.recoveryKey, recoveryKey)
        assertEquals(listOf("recovery"), keyringCrypto.decode(keyringJson).slots.map { it.type })
        // The password manager still holds the old key: its row offers the new one.
        assertTrue(active.hasPasswordManagerRow)
        assertEquals(4, active.stepCount)
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)
        assertNull(viewModel.uiState.value.keySetup)
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }
    }

    @Test
    fun confirm_takesTypedInput_seeKeyAgainKeepsTheKey_useSavedKeyNeverFillsIt() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val setup = startKeySetup(viewModel)
        viewModel.onKeySavedClick()
        runCurrent()

        // Use saved key is Unlock's only: on Confirm it doesn't ask the password manager.
        viewModel.useSavedRecoveryKey(activity)
        advanceUntilIdle()
        coVerify(exactly = 0) { recoveryKeyPasswordManager.read(any()) }
        assertEquals(BackupKeyConfirmUiState(), viewModel.uiState.value.keySetup?.confirm)

        // Typed a symbol at a time: a key not yet whole says so at Confirm.
        val typed = RecoveryKey.fieldSymbols(setup.recoveryKey.lowercase())
        typed.indices.forEach { viewModel.onKeyConfirmInputChanged(typed.substring(0, it + 1)) }
        viewModel.onKeyConfirmInputChanged(typed.dropLast(1))
        viewModel.confirmKeySetup()
        runCurrent()
        assertEquals(1, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)
        // Typing again clears it.
        viewModel.onKeyConfirmInputChanged(typed)
        runCurrent()
        assertEquals(BackupKeyConfirmUiState(input = typed), viewModel.uiState.value.keySetup?.confirm)

        // Back: the key page, the same key; I saved it opens Confirm with what was typed.
        viewModel.backKeySetup()
        runCurrent()
        val back = checkNotNull(viewModel.uiState.value.keySetup)
        assertNull(back.confirm)
        assertEquals(setup.recoveryKey, back.recoveryKey)
        viewModel.onKeySavedClick()
        runCurrent()
        assertEquals(BackupKeyConfirmUiState(input = typed), viewModel.uiState.value.keySetup?.confirm)

        // Paste fills it, dashes and case aside.
        viewModel.onKeyConfirmInputChanged(RecoveryKey.fieldSymbols(RecoveryKey.format(setup.recoveryKey).lowercase()))
        viewModel.confirmKeySetup()
        runCurrent()
        val choosing = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(choosing.isChoosing)
        // On Choose the field is behind: nothing changes it.
        viewModel.onKeyConfirmInputChanged("")
        runCurrent()
        assertEquals(choosing, viewModel.uiState.value.keySetup)
    }

    @Test
    fun setup_passkeyWithoutPrfAtCreation_oneMoreStep_stopIsBackOnChoose_usePasskeyInstalls() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val installs = stubInstall()
        startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey).copyOf()
        val created = createdPasskey(withPrf = false)
        coEvery { passkeySlots.create(activity, any(), any()) } returns created
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()

        viewModel.chooseSetupPasskey(activity)
        advanceUntilIdle()
        assertEquals(PasskeyVerifyUiState(isSetup = true), viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertNull(viewModel.uiState.value.keySetup?.busyChoice)
        coVerify(exactly = 0) { passkeySlots.finish(any(), any(), any()) }

        // X asks; Stop is back on Choose with nothing written.
        viewModel.stopPasskeyVerify()
        runCurrent()
        assertNotNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        viewModel.requestLeavePasskeyVerify()
        runCurrent()
        viewModel.stopPasskeyVerify()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isChoosing)
        assertTrue(installs.isEmpty())

        // A cancel at the second sheet stays on the step and says nothing; a failure stays,
        // and the snackbar says so.
        viewModel.chooseSetupPasskey(activity)
        advanceUntilIdle()
        coEvery { passkeySlots.finish(activity, created, any()) } throws PasskeyCancelledException(IOException())
        viewModel.verifyPasskey(activity)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyInProgress)
        assertNull(viewModel.takeKeyMessage())
        coEvery { passkeySlots.finish(activity, created, any()) } throws IOException("provider")
        viewModel.verifyPasskey(activity)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertEquals(R.string.settings_backup_passkey_failed, viewModel.takeKeyMessage())
        assertTrue(installs.isEmpty())

        // Use passkey: the second sheet, then the key goes in with its slot.
        coEvery { passkeySlots.finish(activity, created, any()) } coAnswers { passkeySlot(thirdArg<ByteArray>().copyOf()) }
        viewModel.verifyPasskey(activity)
        val done = checkNotNull(viewModel.uiState.first { it.encryptionKey.setupDone != null }.encryptionKey.setupDone)
        advanceUntilIdle()
        assertEquals(SetupChoice.PASSKEY, done.choice)
        assertNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyInProgress)
        val keyring = keyringCrypto.decode(installs.single().third)
        assertArrayEquals(mk, keyringCrypto.unwrapPasskeySlot(keyring.slots.single { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }, prfOutput))
    }

    @Test
    fun setup_oneMoreStepWithoutPrfAfterAll_isBackOnChooseSayingSo() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubInstall()
        startKeySetup(viewModel)
        coEvery { passkeySlots.create(activity, any(), any()) } returns createdPasskey(withPrf = false)
        coEvery { passkeySlots.finish(activity, any(), any()) } throws PasskeyPrfUnsupportedException(SAMSUNG_AAGUID)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.chooseSetupPasskey(activity)
        advanceUntilIdle()
        viewModel.verifyPasskey(activity)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        val choose = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(choose.isChoosing)
        assertEquals(R.string.settings_backup_passkey_no_prf, choose.unavailable[SetupChoice.PASSKEY])
        assertEquals(SAMSUNG_AAGUID, failedAaguid)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun confirm_aWrongKeyInstallsNothingAndSaysSo_theKeyShownOpensChoose() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val setup = startKeySetup(viewModel)
        // Another key: the same one with its last symbol changed.
        val wrong = setup.recoveryKey.dropLast(1) + if (setup.recoveryKey.last() == 'Z') 'Y' else 'Z'

        viewModel.onKeySavedClick()
        viewModel.onKeyConfirmInputChanged(wrong)
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        val confirm = checkNotNull(viewModel.uiState.value.keySetup?.confirm)
        assertEquals(wrong, confirm.input)
        assertEquals(1, confirm.wrongAttempts)
        assertFalse(checkNotNull(viewModel.uiState.value.keySetup).isChoosing)

        // A new paste clears the line.
        viewModel.onKeyConfirmInputChanged(setup.recoveryKey)
        runCurrent()
        assertEquals(0, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isChoosing)
        assertNotNull(viewModel.keySetupMasterKey)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun keySetup_hasItsLastStepWhereThereIsOne() = runTest {
        // The setup: Choose, with the rows this phone can use.
        every { passkeySlots.canOffer() } returns true
        every { securityKeySlots.isAvailable() } returns true
        var viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(SetupChoice.entries, startKeySetup(viewModel).choices)
        viewModel.cancelKeySetup()
        every { passkeySlots.canOffer() } returns false
        every { securityKeySlots.isAvailable() } returns false
        every { recoveryKeyPasswordManager.canOffer() } returns false
        viewModel = createViewModel()
        advanceUntilIdle()
        val none = startKeySetup(viewModel)
        assertTrue(none.choices.isEmpty())
        assertFalse(none.hasLastStep)
        viewModel.cancelKeySetup()

        // Replace without Choose: Keep, where the phone holds a passkey to keep.
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        every { passkeySlots.canOffer() } returns true
        every { backupKeyStore.keyState } returns MutableStateFlow(
            BackupKeyState.Key(recoveryCreatedAt = 1L, passkeySlots = listOf(passkeySlot(fileMk)))
        )
        viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).hasLastStep)
    }

    @Test
    fun cancelKeySetup_installsNothingAndZeroesTheMasterKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey)

        viewModel.cancelKeySetup()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.keySetup)
        assertArrayEquals(ByteArray(32), mk)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        coVerify(exactly = 0) { backupExportService.prepareBackupExport(any(), any(), any()) }
        // The next tap makes a new key.
        assertNotNull(startKeySetup(viewModel))
    }

    @Test
    fun keySetup_backOnTheIntroBeforeTheKeyIsShown_leavesWithoutAsking() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } returns null
        viewModel.onSetUpClick()
        advanceUntilIdle()
        val mk = checkNotNull(viewModel.keySetupMasterKey)

        viewModel.backKeySetup()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.keySetup)
        assertArrayEquals(ByteArray(32), mk)
    }

    @Test
    fun keySetup_backFromTheKeyIsTheIntro_leavingThereAsksToDiscard_goBackKeepsTheKey_discardWritesNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val setup = startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey)

        // Back on the key: the intro, nothing asked yet.
        viewModel.backKeySetup()
        runCurrent()
        val intro = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(intro.isIntroShown)
        assertFalse(intro.isDiscardShown)
        // Back there leaves the flow: the key was shown, so it asks.
        viewModel.backKeySetup()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isDiscardShown)
        // Go back: the same key, still held; Continue shows it again.
        viewModel.dismissDiscardKeySetup()
        viewModel.continueKeySetupIntro()
        runCurrent()
        val kept = checkNotNull(viewModel.uiState.value.keySetup)
        assertFalse(kept.isDiscardShown)
        assertFalse(kept.isIntroShown)
        assertEquals(setup.recoveryKey, kept.recoveryKey)
        assertSame(mk, viewModel.keySetupMasterKey)
        assertNotEquals(ByteArray(32).toList(), mk.toList())

        // Discard: nothing written, the MK zeroed.
        viewModel.backKeySetup()
        viewModel.backKeySetup()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isDiscardShown)
        viewModel.cancelKeySetup()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.keySetup)
        assertArrayEquals(ByteArray(32), mk)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun iSavedIt_installsNothingAndOpensConfirm_backKeepsTheSameKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubPrepare()
        val setup = startKeySetup(viewModel)
        val mk = checkNotNull(viewModel.keySetupMasterKey)

        viewModel.onKeySavedClick()
        advanceUntilIdle()
        assertEquals(BackupKeyConfirmUiState(), viewModel.uiState.value.keySetup?.confirm)
        assertFalse(viewModel.uiState.value.isBackupExportInProgress)
        // Confirm with nothing typed says so and installs nothing.
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)

        // Back: the key page, the same key, still held; what was typed waits for Confirm.
        viewModel.onKeyConfirmInputChanged("K7QM")
        viewModel.backKeySetup()
        advanceUntilIdle()
        val back = checkNotNull(viewModel.uiState.value.keySetup)
        assertNull(back.confirm)
        assertEquals(setup.recoveryKey, back.recoveryKey)
        assertSame(mk, viewModel.keySetupMasterKey)
        assertNotEquals(ByteArray(32).toList(), mk.toList())
        // On the key page Confirm has nothing to confirm.
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        viewModel.onKeySavedClick()
        advanceUntilIdle()
        assertEquals(BackupKeyConfirmUiState(input = "K7QM"), viewModel.uiState.value.keySetup?.confirm)
        // Gone with the flow.
        viewModel.backKeySetup()
        viewModel.backKeySetup()
        viewModel.cancelKeySetup()
        advanceUntilIdle()
        viewModel.onSetUpClick()
        viewModel.continueKeySetupIntro()
        viewModel.onKeySavedClick()
        advanceUntilIdle()
        assertEquals(BackupKeyConfirmUiState(), viewModel.uiState.value.keySetup?.confirm)

        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        coVerify(exactly = 0) { backupExportService.prepareBackupExport(any(), any(), any()) }
    }

    @Test
    fun replaceKey_confirmWithAWrongKeyInstallsNothing_theKeyShownInstalls() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        coEvery { backupKeyStore.install(any(), any(), any()) } just Runs
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson

        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        viewModel.continueKeySetupIntro()
        runCurrent()
        val setup = checkNotNull(viewModel.uiState.value.keySetup)
        // I saved it alone installs nothing.
        viewModel.onKeySavedClick()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.keySetup?.confirm)
        // The old key is not the new one.
        viewModel.onKeyConfirmInputChanged(fileRecoveryKey)
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        // Back and again: the same new key, what was typed kept for Confirm.
        viewModel.backKeySetup()
        advanceUntilIdle()
        assertEquals(setup.copy(keptConfirmInput = fileRecoveryKey), viewModel.uiState.value.keySetup)

        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.uiState.first { it.encryptionKey.newKeyActive != null }
        coVerify(exactly = 1) { backupKeyStore.install(any(), setup.recoveryKey, any()) }
        assertNull(viewModel.uiState.value.keySetup)
    }

    @Test
    fun saveToPasswordManager_onTheRecoveryKeyPage_readsSavedUntilThePageCloses() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        coEvery { backupKeyStore.recoveryKey() } returns fileRecoveryKey
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } just Runs
        // No key page open: nothing to save.
        viewModel.saveRecoveryKeyToPasswordManager(activity)
        advanceUntilIdle()
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }

        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()
        viewModel.saveRecoveryKeyToPasswordManager(activity)
        advanceUntilIdle()
        coVerify(exactly = 1) { recoveryKeyPasswordManager.save(activity, fileRecoveryKey, any()) }
        assertTrue(viewModel.uiState.value.encryptionKey.isShownRecoveryKeySaved)

        viewModel.dismissShownRecoveryKey()
        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.encryptionKey.isShownRecoveryKeySaved)
    }

    @Test
    fun saveToPasswordManager_onTheRecoveryKeyPage_failuresSayWhyInTheSnackbar() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        coEvery { backupKeyStore.recoveryKey() } returns fileRecoveryKey
        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()

        // Any other failure: said in the snackbar; the button stays for another try.
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws IllegalStateException()
        viewModel.saveRecoveryKeyToPasswordManager(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_key_save_failed, viewModel.takeKeyMessage())
        assertFalse(viewModel.uiState.value.encryptionKey.isShownRecoveryKeyPasswordManagerMissing)
        assertTrue(viewModel.uiState.value.isPasswordManagerOffered)

        // No password manager: said there, and the button is no longer offered (it stays, dimmed).
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws SavedKeyUnavailableException(IOException())
        viewModel.saveRecoveryKeyToPasswordManager(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_password_manager_unavailable, viewModel.takeKeyMessage())
        assertTrue(viewModel.uiState.value.encryptionKey.isShownRecoveryKeyPasswordManagerMissing)
        assertFalse(viewModel.uiState.value.isPasswordManagerOffered)

        // Closing the page clears it.
        viewModel.dismissShownRecoveryKey()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.encryptionKey.isShownRecoveryKeyPasswordManagerMissing)
    }

    @Test
    fun useSavedKey_onUnlock_fillsTheFieldWithoutUnlocking_noneFoundSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        openV4Restore(viewModel, phoneMk = null)

        coEvery { recoveryKeyPasswordManager.read(activity) } returns null
        viewModel.useSavedRecoveryKey(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_key_no_saved, viewModel.takeKeyMessage())

        coEvery { recoveryKeyPasswordManager.read(activity) } returns RecoveryKey.format(fileRecoveryKey)
        viewModel.useSavedRecoveryKey(activity)
        advanceUntilIdle()
        val filled = checkNotNull(viewModel.uiState.value.restoreKey)
        assertEquals(fileRecoveryKey, filled.input)
        assertNull(viewModel.takeKeyMessage())
        assertFalse(filled.isUnlocking)
        assertFalse(filled.isUnlocked)
        assertNull(viewModel.restoreMasterKey)

        // Unlock is still the user's tap.
        assertTrue(unlock(viewModel, filled.input).isUnlocked)
    }

    @Test
    fun addPasskey_namesThePasskeyByASlotIdWhoseIdIsFreeOnThisPhone() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        // The first ID made is taken here, by a recovery key or another passkey.
        val asked = mutableListOf<String>()
        every { backupKeyStore.isKeyIdFree(any()) } answers { asked += firstArg<String>(); asked.size > 1 }
        val slotIds = mutableListOf<String>()
        coEvery { passkeySlots.create(activity, capture(slotIds), any()) } returns createdPasskey()
        coEvery { passkeySlots.finish(activity, any(), any()) } returns passkeySlot(fileMk)
        stubReplaceKeyring()

        viewModel.onAddPasskeyClick()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()

        assertEquals(2, asked.size)
        assertEquals(asked[1], RecoveryKey.passkeyId(slotIds.single()))
    }

    @Test
    fun addPasskey_anAddedPasskeyShowsItsSheetAtOnce_aCancelNeverDoes() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        val added = passkeySlot(fileMk)
        coEvery { passkeySlots.create(activity, any(), any()) } returns createdPasskey()
        coEvery { passkeySlots.finish(activity, any(), any()) } returns added
        val written = stubReplaceKeyring()

        val addedAt = testScheduler.currentTime
        viewModel.onAddPasskeyClick()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        var state = viewModel.uiState.value.encryptionKey
        assertEquals(added, state.addedSlot)
        assertFalse(state.isAddPasskeyNoticeShown)
        assertFalse(state.isPasskeyInProgress)
        assertNull(state.messageRes)
        assertEquals(1, written.size)
        assertEquals(addedAt, testScheduler.currentTime)
        viewModel.dismissAddedSlot()
        runCurrent()
        assertNull(viewModel.uiState.value.encryptionKey.addedSlot)

        coEvery { passkeySlots.create(any(), any(), any()) } throws PasskeyCancelledException(IOException())
        viewModel.onAddPasskeyClick()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        state = viewModel.uiState.value.encryptionKey
        assertNull(state.addedSlot)
        assertFalse(state.isPasskeyInProgress)
    }

    @Test
    fun backupToFile_whenKeystoreReadThrows_startsKeySetup() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } throws BackupKeyUnreadableException(IOException("Keystore"))

        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.keySetup)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
        coVerify(exactly = 0) { backupExportService.prepareBackupExport(any(), any(), any()) }
    }

    @Test
    fun backupToFile_whenTheKeyringFileReadThrows_failsWithoutKeySetup() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        // A plain file error out of masterKey() is not the Keystore case.
        coEvery { backupKeyStore.masterKey() } throws IOException("keyring.json")

        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        assertEquals(listOf(BackupExportEvent.Failure), viewModel.backupExportEvents.replayCache)
        assertNull(viewModel.uiState.value.keySetup)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun backupToFile_whenTheKeystoreFailsForNow_saysSoWithoutKeySetup() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } throws BackupKeyReadFailedException(IllegalStateException("Keystore"))

        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        assertEquals(listOf(BackupExportEvent.KeyReadFailed), viewModel.backupExportEvents.replayCache)
        assertNull(viewModel.uiState.value.keySetup)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        assertEquals(
            R.string.settings_backup_key_unreadable,
            BackupRestoreEvent.Failure(BackupKeyReadFailedException(IllegalStateException())).messageRes(),
        )
    }

    @Test
    fun backupToFile_whenKeyringReadThrows_failsWithoutKeySetup() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } returns ByteArray(32)
        coEvery { backupKeyStore.keyringJson() } throws IOException("keyring.json")

        viewModel.onBackupToFileClick()
        advanceUntilIdle()

        assertEquals(listOf(BackupExportEvent.Failure), viewModel.backupExportEvents.replayCache)

        assertNull(viewModel.uiState.value.keySetup)
        coVerify(exactly = 0) { backupExportService.prepareBackupExport(any(), any(), any()) }
    }

    @Test
    fun restoreV2V3_showsThePasswordDialog() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.setPendingRestoreRequest(mockk(), "old.hrtbackup", byteArrayOf(1))
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.pendingRestoreRequest)
        assertNull(viewModel.uiState.value.restoreKey)
        assertNull(viewModel.restoreMasterKey)
    }

    @Test
    fun restoreV4_onThePhoneThatMadeIt_goesStraightToPlainConfirmAndNeverAdopts() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val restoredWith = stubKeyRestore()

        val state = openV4Restore(viewModel, phoneMk = fileMk)
        assertTrue(state.isUnlocked)
        assertFalse(state.canAdopt)
        val heldMk = checkNotNull(viewModel.restoreMasterKey)
        assertArrayEquals(fileMk, heldMk)

        viewModel.requestBackupRestore()
        advanceUntilIdle()

        assertArrayEquals(fileMk, restoredWith.single())
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoreMasterKey)
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertNull(viewModel.uiState.value.restoreKey)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun restoreV4_detailsOnTheConfirm_thisDeviceByItsId_anotherByItsName_noneForAnOlderFile() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()

        // This install made it: "This device", whatever name it carried.
        coEvery { backupRestoreService.peekBackupDetails(any(), any()) } returns
            BackupDetails(exportedAtEpochMillis = 5L, deviceName = "Pixel 10 Pro XL", deviceId = THIS_DEVICE_ID)
        assertEquals(
            RestoreDetailsUiState(deviceName = "Pixel 10 Pro XL", isThisDevice = true, exportedAtEpochMillis = 5L),
            openV4Restore(viewModel, phoneMk = fileMk).details,
        )
        viewModel.clearPendingRestoreRequest()

        // Another phone's, opened at C1: its name, and only once unlocked.
        coEvery { backupRestoreService.peekBackupDetails(any(), any()) } returns
            BackupDetails(exportedAtEpochMillis = 6L, deviceName = "Galaxy S26", deviceId = "0f0f0f0f")
        assertNull(openV4Restore(viewModel, phoneMk = null).details)
        assertEquals(
            RestoreDetailsUiState(deviceName = "Galaxy S26", isThisDevice = false, exportedAtEpochMillis = 6L),
            unlock(viewModel, fileRecoveryKey).details,
        )
        viewModel.clearPendingRestoreRequest()

        // A file from before 1.7b: no details, the sheet keeps its file name.
        coEvery { backupRestoreService.peekBackupDetails(any(), any()) } returns null
        assertNull(openV4Restore(viewModel, phoneMk = fileMk).details)
    }

    @Test
    fun restoreV4_aDamagedPayloadSaysSoBeforeTheConfirm_andHoldsNoKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        coEvery { backupRestoreService.peekBackupDetails(any(), any()) } throws DamagedBackupFileException(IOException("tag"))

        openV4Restore(viewModel, phoneMk = null)
        viewModel.onUnlockInputChanged(RecoveryKey.symbols(fileRecoveryKey))
        viewModel.unlockBackupRestore()
        advanceUntilIdle()
        viewModel.uiState.first { it.pendingRestoreRequest == null }

        val event = viewModel.backupRestoreEvents.replayCache.single() as BackupRestoreEvent.Failure
        assertEquals(R.string.settings_backup_restore_damaged, event.messageRes())
        assertNull(viewModel.restoreMasterKey)
        coVerify(exactly = 0) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
    }

    @Test
    fun restoreV4_aKeyringThatIsNotWhatThisAppWrites_isDamagedBeforeUnlock() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } returns null
        val keyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val recovery = keyring.slots.single()
        val passkey = passkeySlot(fileMk)
        listOf(
            // Cut short: not JSON.
            fileKeyringJson.dropLast(1),
            // A byte in the recovery slot that base64 can't hold.
            keyringCrypto.encode(keyring.copy(slots = listOf(recovery.copy(wrapped = "#" + recovery.wrapped.drop(1))))),
            // No recovery slot.
            keyringCrypto.encode(keyring.copy(slots = listOf(passkey))),
        ).forEach { damaged ->
            coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns damaged

            val error = runCatching {
                viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
            }.exceptionOrNull()
            advanceUntilIdle()

            // "The backup file is corrupted" on the main page; no Unlock to type a key into.
            assertTrue(damaged, error is DamagedBackupFileException)
            assertEquals(R.string.settings_backup_restore_damaged, BackupRestoreEvent.Failure(checkNotNull(error)).messageRes())
            assertNull(viewModel.uiState.value.pendingRestoreRequest)
            assertNull(viewModel.uiState.value.restoreKey)
        }
        // A slot type from a newer build, or a passkey slot this build can't use,
        // is skipped: the recovery key still opens the file, and no passkey is offered.
        listOf(
            keyringCrypto.encode(keyring.copy(slots = keyring.slots + recovery.copy(type = "futureKey", wrapped = "?"))),
            keyringCrypto.encode(keyring.copy(slots = listOf(recovery, passkey.copy(wrapped = passkey.wrapped.take(8))))),
            keyringCrypto.encode(keyring).dropLast(2) + ",{\"type\":\"passkey\",\"wrapped\":7}]}",
        ).forEach { keyringJson ->
            coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns keyringJson
            viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
            advanceUntilIdle()
            assertNotNull(keyringJson, viewModel.uiState.value.restoreKey)
            assertEquals(keyringJson, emptyList<KeyringSlot>(), viewModel.uiState.value.restoreKey?.passkeySlots)
            viewModel.clearPendingRestoreRequest()
        }
    }

    @Test
    fun openingAFileWithANewerKeyringVersion_saysWhatANewerFileVersionSays() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } returns null
        val newer = keyringCrypto.encode(keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L))
            .replace("\"version\":1", "\"version\":2")
        // A newer version that also changed the slot list says the same.
        listOf(
            newer,
            """{"version":2}""",
            """{"version":2,"slots":{}}""",
            newer.replace("\"type\":\"recovery\",", ""),
        ).forEach { keyringJson ->
            coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns keyringJson

            val error = runCatching {
                viewModel.setPendingRestoreRequest(mockk(), "backup.flbackup", byteArrayOf(4))
            }.exceptionOrNull()
            advanceUntilIdle()

            assertTrue(keyringJson, error is NewerBackupVersionException)
            assertEquals(
                BackupRestoreEvent.Failure(NewerBackupVersionException("Backup file version 5 is newer.")).messageRes(),
                BackupRestoreEvent.Failure(checkNotNull(error)).messageRes(),
            )
            assertEquals(R.string.settings_backup_restore_newer_version, BackupRestoreEvent.Failure(error).messageRes())
            assertNull(viewModel.uiState.value.pendingRestoreRequest)
            assertNull(viewModel.uiState.value.restoreKey)
        }
    }

    @Test
    fun usePasskeyAtUnlock_aSlotThatOpensOnADamagedBodyIsCorrupted_oneThatDoesntIsTheKey() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val slot = passkeySlot(fileMk)
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns
                keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + slot))
        coEvery { backupKeyStore.masterKey() } returns null
        suspend fun open() {
            viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
            advanceUntilIdle()
        }

        // Another passkey's PRF output: its slot doesn't open, and Unlock says so, staying.
        coEvery { passkeySlots.unlock(activity, any()) } coAnswers {
            slot to keyringCrypto.unwrapPasskeySlot(slot, ByteArray(32) { 1 })
        }
        open()
        viewModel.unlockBackupRestoreWithPasskey(activity)
        advanceUntilIdle()
        val state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertFalse(state.isUnlocked)
        assertEquals(R.string.settings_backup_passkey_failed, viewModel.takeKeyMessage())
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())

        // The slot opens (the key is right) but the body fails its tag: corrupted, Unlock closes.
        coEvery { passkeySlots.unlock(activity, any()) } coAnswers {
            slot to keyringCrypto.unwrapPasskeySlot(slot, prfOutput)
        }
        coEvery { backupRestoreService.peekBackupDetails(any(), any()) } throws DamagedBackupFileException(IOException("tag"))
        viewModel.unlockBackupRestoreWithPasskey(activity)
        advanceUntilIdle()

        val event = viewModel.backupRestoreEvents.replayCache.single() as BackupRestoreEvent.Failure
        assertEquals(R.string.settings_backup_restore_damaged, event.messageRes())
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertNull(viewModel.restoreMasterKey)
    }

    @Test
    fun useSavedKey_withNoPasswordManager_staysAndSaysSoEachTime() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        openV4Restore(viewModel, phoneMk = null)
        coEvery { recoveryKeyPasswordManager.read(activity) } throws SavedKeyUnavailableException(IOException())

        viewModel.useSavedRecoveryKey(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_password_manager_unavailable, viewModel.takeKeyMessage())

        // Asked again, it answers again: not hidden after the first miss.
        viewModel.useSavedRecoveryKey(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_password_manager_unavailable, viewModel.takeKeyMessage())
        coVerify(exactly = 2) { recoveryKeyPasswordManager.read(activity) }

        // A cancelled sheet says nothing.
        coEvery { recoveryKeyPasswordManager.read(activity) } throws SavedKeyCancelledException(IOException())
        viewModel.useSavedRecoveryKey(activity)
        advanceUntilIdle()
        assertNull(viewModel.takeKeyMessage())
    }

    @Test
    fun restoreV4_withADifferentKey_unlocksThenConfirmsWithoutTheBoxAndNeverAdopts() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()

        val state = openV4Restore(viewModel, phoneMk = ByteArray(32) { 9 })
        assertFalse(state.isUnlocked)
        assertFalse(state.canAdopt)
        assertNull(viewModel.restoreMasterKey)

        val unlocked = unlock(viewModel, fileRecoveryKey)
        assertTrue(unlocked.isUnlocked)
        assertFalse(unlocked.canAdopt)
        viewModel.requestBackupRestore()
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        // Nothing to keep: no "Backup restored" page, the snackbar as before.
        assertFalse(viewModel.uiState.value.isRestoredShown)
        assertEquals(listOf(BackupRestoreEvent.Success), viewModel.backupRestoreEvents.replayCache)
    }

    @Test
    fun restoreV4_onANoKeyPhone_unlocksAndAdoptsTheVerbatimKeyringAfterTheRestore() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val restoredWith = stubKeyRestore()
        lateinit var installedMk: ByteArray
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers {
            installedMk = firstArg<ByteArray>().copyOf()
        }

        val state = openV4Restore(viewModel, phoneMk = null)
        assertFalse(state.isUnlocked)
        assertTrue(state.canAdopt)
        // Typed the lenient way.
        val unlocked = unlock(viewModel, RecoveryKey.format(fileRecoveryKey).lowercase())
        assertTrue(unlocked.isUnlocked)
        assertTrue(unlocked.canAdopt)
        val heldMk = checkNotNull(viewModel.restoreMasterKey)
        assertArrayEquals(fileMk, heldMk)

        viewModel.requestBackupRestore()
        advanceUntilIdle()

        // Restored; "Backup restored" asks, with the key held until it closes.
        assertArrayEquals(fileMk, restoredWith.single())
        assertTrue(viewModel.uiState.value.isRestoredShown)
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertNull(viewModel.restoreMasterKey)
        assertArrayEquals(fileMk, checkNotNull(viewModel.restoredKey).mk)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())

        viewModel.finishRestored(adopt = true)
        advanceUntilIdle()

        coVerifyOrder {
            backupRestoreService.restoreBackupBytes(any(), any<ByteArray>())
            backupKeyStore.install(any(), fileRecoveryKey, fileKeyringJson)
        }
        assertArrayEquals(fileMk, installedMk)
        // An adopted key didn't leak: this phone's older scheduled backups age out instead.
        coVerify(exactly = 0) { scheduledBackupScheduler.onKeyReplaced() }
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoreMasterKey)
        assertNull(viewModel.restoredKey)
        assertFalse(viewModel.uiState.value.isRestoredShown)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
        // Said on the page left too, by the snackbar.
        assertEquals(listOf(BackupRestoreEvent.Success), viewModel.backupRestoreEvents.replayCache)
    }

    @Test
    fun restoreV4_whenTheKeystoreReadThrows_offersToAdopt() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns fileKeyringJson
        coEvery { backupKeyStore.masterKey() } throws BackupKeyUnreadableException(IOException("Keystore"))

        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()

        val state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertFalse(state.isUnlocked)
        assertTrue(state.canAdopt)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        coVerify(exactly = 0) { backupKeyStore.clear() }
    }

    @Test
    fun restoreV4_whenTheKeyringFileReadThrowsAtOpen_isARestoreFailureNotNoKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns fileKeyringJson
        coEvery { backupKeyStore.masterKey() } throws IOException("keyring.json")

        val error = runCatching {
            viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        }.exceptionOrNull()
        advanceUntilIdle()

        assertTrue(error is IOException)
        assertNull(viewModel.uiState.value.restoreKey)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun restoreV4_whenTheKeyCheckBeforeAdoptFails_restoresWithoutInstallingAndSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns fileKeyringJson
        coEvery { backupKeyStore.masterKey() } throws BackupKeyUnreadableException(IOException("Keystore"))
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        unlock(viewModel, fileRecoveryKey)
        // A file error at the re-check: the phone may hold a key, so no install, and the
        // key not kept is said, not dropped silently.
        coEvery { backupKeyStore.masterKey() } throws IOException("keyring.json")

        viewModel.requestBackupRestore()
        advanceUntilIdle()
        viewModel.finishRestored(adopt = true)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        assertEquals(
            R.string.settings_backup_restore_adopt_key_failed,
            viewModel.uiState.value.encryptionKey.messageRes,
        )
    }

    @Test
    fun restoreV4_whenKeepingTheFilesKeyFails_saysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        coEvery { backupKeyStore.install(any(), any(), any()) } throws IOException("Keystore")

        viewModel.requestBackupRestore()
        advanceUntilIdle()
        viewModel.finishRestored(adopt = true)
        advanceUntilIdle()

        // The restore itself went through; only the key wasn't kept.
        assertFalse(viewModel.uiState.value.isRestoredShown)
        assertFalse(viewModel.uiState.value.isBackupRestoreInProgress)
        assertEquals(
            R.string.settings_backup_restore_adopt_key_failed,
            viewModel.uiState.value.encryptionKey.messageRes,
        )
        // That alone, not Backup restored after it.
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())
    }

    @Test
    fun pageStart_offersAPasswordManagerSetUpSinceACallFoundNone() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws SavedKeyUnavailableException(IOException())
        every { recoveryKeyPasswordManager.retry() } just Runs
        startKeySetup(viewModel)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        advanceUntilIdle()
        viewModel.chooseSetupPasswordManager(activity)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isPasswordManagerOffered)
        assertEquals(
            R.string.settings_backup_password_manager_unavailable,
            checkNotNull(viewModel.uiState.value.keySetup).unavailable[SetupChoice.PASSWORD_MANAGER],
        )

        // Still none: the row stays as it is.
        every { recoveryKeyPasswordManager.canOffer() } returns false
        viewModel.onPageStart()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isPasswordManagerOffered)

        // One was set up while the app was in the background.
        every { recoveryKeyPasswordManager.canOffer() } returns true
        viewModel.onPageStart()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isPasswordManagerOffered)
        assertNull(checkNotNull(viewModel.uiState.value.keySetup).unavailable[SetupChoice.PASSWORD_MANAGER])
    }

    @Test
    fun restoreV4_whenTheKeystoreThrowOnlyAtOpen_doesNotReplaceThePhonesKeyAndSaysSo() = runTest {
        val viewModel = useAfterTheKeystoreRecovers(ownMk = ByteArray(32) { 7 })

        // The phone kept its own key, not the file's as asked: that alone, not Backup restored.
        assertEquals(
            R.string.settings_backup_restore_adopt_key_failed,
            viewModel.uiState.value.encryptionKey.messageRes,
        )
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())
    }

    @Test
    fun restoreV4_whenThePhonesRecoveredKeyIsTheFiles_saysBackupRestored() = runTest {
        val viewModel = useAfterTheKeystoreRecovers(ownMk = fileMk.copyOf())

        assertNull(viewModel.uiState.value.encryptionKey.messageRes)
        assertEquals(listOf(BackupRestoreEvent.Success), viewModel.backupRestoreEvents.replayCache)
    }

    private suspend fun TestScope.useAfterTheKeystoreRecovers(ownMk: ByteArray): BackupSettingsViewModel {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns fileKeyringJson
        coEvery { backupKeyStore.masterKey() } throws BackupKeyUnreadableException(IOException("Keystore"))
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        unlock(viewModel, fileRecoveryKey)
        // The Keystore recovers before Done: the phone has its own key.
        coEvery { backupKeyStore.masterKey() } returns ownMk

        viewModel.requestBackupRestore()
        advanceUntilIdle()
        viewModel.finishRestored(adopt = true)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        return viewModel
    }

    @Test
    fun restoreV4_noKeepsNoKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        val heldMk = checkNotNull(viewModel.restoredKey).mk

        assertTrue(viewModel.uiState.value.isRestoredShown)
        viewModel.finishRestored(adopt = false)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoredKey)
        assertFalse(viewModel.uiState.value.isRestoredShown)
        // Skip says it as Use does.
        assertEquals(listOf(BackupRestoreEvent.Success), viewModel.backupRestoreEvents.replayCache)
    }

    // Yes keeps the key once: a second close (Back after Yes) does nothing more.
    @Test
    fun restoreV4_yesThenAnotherClose_installsOnce() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        coEvery { backupKeyStore.install(any(), any(), any()) } just Runs
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        viewModel.requestBackupRestore()
        advanceUntilIdle()

        viewModel.finishRestored(adopt = true)
        viewModel.finishRestored(adopt = false)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupKeyStore.install(any(), fileRecoveryKey, fileKeyringJson) }
        assertFalse(viewModel.uiState.value.isRestoredShown)
    }

    // A restore whose follow-up failed still asks; its message comes once the page closes.
    @Test
    fun restoreV4_followUpFailed_asksThenSaysSo() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) } returns
                BackupRestoreOutcome.FOLLOW_UP_FAILED
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isRestoredShown)
        assertTrue(viewModel.backupRestoreEvents.replayCache.isEmpty())

        viewModel.finishRestored(adopt = false)
        advanceUntilIdle()

        assertEquals(listOf(BackupRestoreEvent.FollowUpFailed), viewModel.backupRestoreEvents.replayCache)
    }

    // Cleared on the page (the screen left for good): the held key is zeroed, nothing installed.
    @Test
    fun restoreV4_clearedOnRestored_zeroesTheKeyAndAdoptsNothing() = runTest {
        val store = ViewModelStore()
        val viewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    createViewModel() as T
            },
        )[BackupSettingsViewModel::class.java]
        advanceUntilIdle()
        stubKeyRestore()
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        val heldMk = checkNotNull(viewModel.restoredKey).mk

        store.clear()

        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoredKey)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun restoreV4_wrongKey_keepsUnlockOpenAndHoldsNoKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        openV4Restore(viewModel, phoneMk = null)
        val wrongKey = if (fileRecoveryKey.startsWith("0")) "1" + fileRecoveryKey.drop(1)
        else "0" + fileRecoveryKey.drop(1)

        val state = unlock(viewModel, wrongKey)

        assertFalse(state.isUnlocked)
        assertEquals(1, state.wrongAttempts)
        // The field says it; the snackbar doesn't too.
        assertNull(viewModel.takeKeyMessage())
        assertNull(viewModel.restoreMasterKey)
        assertNotNull(viewModel.uiState.value.pendingRestoreRequest)
        // No attempt limit: the right key still opens it.
        assertTrue(unlock(viewModel, fileRecoveryKey).isUnlocked)
    }

    @Test
    fun restoreV4_keyWithSymbolOutsideAlphabet_saysWrongKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        openV4Restore(viewModel, phoneMk = null)

        val state = unlock(viewModel, "U" + fileRecoveryKey.drop(1))

        assertFalse(state.isUnlocked)
        assertEquals(1, state.wrongAttempts)
        // Tried again as it is: counted again, so the field shakes again.
        viewModel.unlockBackupRestore()
        runCurrent()
        assertEquals(2, viewModel.uiState.value.restoreKey?.wrongAttempts)
        viewModel.onUnlockInputChanged("U")
        runCurrent()
        assertEquals(0, viewModel.uiState.value.restoreKey?.wrongAttempts)
        assertTrue(unlock(viewModel, fileRecoveryKey).isUnlocked)
    }

    @Test
    fun restoreV4_failedRestore_installsNothingAndZeroesTheKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) } throws IOException("damaged")
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        val heldMk = checkNotNull(viewModel.restoreMasterKey)
        val event = backgroundScope.async { viewModel.backupRestoreEvents.first() }

        viewModel.requestBackupRestore()
        advanceUntilIdle()

        assertTrue(event.await() is BackupRestoreEvent.Failure)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoreMasterKey)
        assertNull(viewModel.uiState.value.restoreKey)
    }

    @Test
    fun restoreV4_cancelAtUnlockOrConfirm_installsNothingAndZeroesTheKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        openV4Restore(viewModel, phoneMk = null)
        viewModel.clearPendingRestoreRequest()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.restoreKey)

        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        val heldMk = checkNotNull(viewModel.restoreMasterKey)
        viewModel.clearPendingRestoreRequest()
        advanceUntilIdle()

        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoreMasterKey)
        assertNull(viewModel.uiState.value.restoreKey)
        coVerify(exactly = 0) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun restoreV4_confirmCancelOverUnlock_goesBackToUnlockWithTheKeyTyped_andZeroesTheMk() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        stubKeyRestore()
        openV4Restore(viewModel, phoneMk = null)
        val typed = RecoveryKey.symbols(fileRecoveryKey)
        val unlocked = unlock(viewModel, fileRecoveryKey)
        assertTrue(unlocked.isUnlocked)
        assertTrue(unlocked.needsUnlock)
        val heldMk = checkNotNull(viewModel.restoreMasterKey)

        viewModel.dismissRestoreConfirm()
        advanceUntilIdle()

        // Back on Unlock with what was typed; the file is still held, the MK isn't.
        val state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertFalse(state.isUnlocked)
        assertEquals(typed, state.input)
        assertNotNull(viewModel.uiState.value.pendingRestoreRequest)
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoreMasterKey)
        // Nothing restores from Unlock without unlocking again.
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        coVerify(exactly = 0) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }

        // Unlock again, then Restore.
        assertTrue(unlock(viewModel, fileRecoveryKey).isUnlocked)
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        coVerify(exactly = 1) { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) }
    }

    @Test
    fun restoreV4_confirmCancelWhenThisPhonesKeyOpenedIt_dropsTheFile() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val state = openV4Restore(viewModel, phoneMk = fileMk)
        assertTrue(state.isUnlocked)
        assertFalse(state.needsUnlock)
        val heldMk = checkNotNull(viewModel.restoreMasterKey)

        viewModel.dismissRestoreConfirm()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertNull(viewModel.uiState.value.restoreKey)
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.restoreMasterKey)
    }

    @Test
    fun restoreV4_confirmCancelWhileRestoring_doesNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val restore = CompletableDeferred<Unit>()
        coEvery { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) } coAnswers {
            restore.await()
            BackupRestoreOutcome.RESTORED
        }
        openV4Restore(viewModel, phoneMk = null)
        unlock(viewModel, fileRecoveryKey)
        viewModel.requestBackupRestore()
        runCurrent()

        viewModel.dismissRestoreConfirm()
        runCurrent()
        assertTrue(checkNotNull(viewModel.uiState.value.restoreKey).isUnlocked)
        assertNotNull(viewModel.restoreMasterKey)

        restore.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
    }

    @Test
    fun restoreV4_withoutAKeyring_isIncompatibleAndHoldsNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } throws
                IncompatibleBackupFileException("Backup file has no keyring.")

        val error = runCatching {
            viewModel.setPendingRestoreRequest(mockk(), "cloud.hrtbackup", byteArrayOf(4))
        }.exceptionOrNull()
        advanceUntilIdle()

        assertTrue(error is IncompatibleBackupFileException)
        assertNull(viewModel.uiState.value.pendingRestoreRequest)
        assertNull(viewModel.uiState.value.restoreKey)
    }

    @Test
    fun showRecoveryKey_needsTheCredentialUnlessThereIsNoScreenLock() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.recoveryKey() } returns fileRecoveryKey

        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertNull(viewModel.uiState.value.encryptionKey.shownRecoveryKey)
        coVerify(exactly = 0) { backupKeyStore.recoveryKey() }
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertEquals(fileRecoveryKey, viewModel.uiState.value.encryptionKey.shownRecoveryKey)
        viewModel.dismissShownRecoveryKey()

        every { appLockSecurityManager.isScreenLockMissing() } returns true
        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertEquals(fileRecoveryKey, viewModel.uiState.value.encryptionKey.shownRecoveryKey)
    }

    @Test
    fun replaceKey_fromTheRecoveryKeyPage_startsWithoutASecondPromptAndKeepsThePageThroughTheIntro() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.recoveryKey() } returns fileRecoveryKey
        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.shownRecoveryKey)

        // The page opened behind the credential: Replace goes straight to its intro.
        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isReplace)
        // The page stays under the flow's window through the intro: Back there returns to it.
        assertNotNull(viewModel.uiState.value.encryptionKey.shownRecoveryKey)
        viewModel.backKeySetup()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.keySetup)
        assertNotNull(viewModel.uiState.value.encryptionKey.shownRecoveryKey)
        // Continue closes it, under the flow's window.
        viewModel.onReplaceKeyClick()
        viewModel.continueKeySetupIntro()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.shownRecoveryKey)
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isReplace)
    }

    @Test
    fun showRecoveryKey_whenTheReadThrows_showsTheErrorAndNothingElse() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        coEvery { backupKeyStore.recoveryKey() } throws BackupKeyUnreadableException(IllegalStateException())

        viewModel.onShowRecoveryKeyClick()
        advanceUntilIdle()

        val state = viewModel.uiState.value.encryptionKey
        assertEquals(R.string.settings_backup_key_read_failed, state.messageRes)
        assertNull(state.shownRecoveryKey)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        coVerify(exactly = 0) { backupKeyStore.clear() }
    }

    // The install runs on after the ViewModel is cleared, and onCleared()
    // zeroes the held key meanwhile: the store still gets the key the page showed.
    @Test
    fun replaceKey_clearedDuringTheInstall_installsTheRealKey() = runTest {
        val store = ViewModelStore()
        val viewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    createViewModel() as T
            },
        )[BackupSettingsViewModel::class.java]
        advanceUntilIdle()
        val installed = CompletableDeferred<Pair<ByteArray, String>>()
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers {
            installed.complete(firstArg<ByteArray>().copyOf() to thirdArg())
        }
        val oldKeyring = keyringCrypto.encode(keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L))
        var clearOnRead = false
        coEvery { backupKeyStore.keyringJson() } coAnswers {
            // The install's read of the old slots: the activity finishes here.
            if (clearOnRead) store.clear()
            oldKeyring
        }
        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        val setup = checkNotNull(viewModel.uiState.value.keySetup)
        val heldMk = checkNotNull(viewModel.keySetupMasterKey)
        val mk = heldMk.copyOf()
        typeShownKey(viewModel)
        clearOnRead = true

        viewModel.confirmKeySetup()
        runCurrent()
        val (installedMk, installedKeyring) = installed.await()

        assertArrayEquals(ByteArray(32), heldMk)
        assertArrayEquals(mk, installedMk)
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(keyringCrypto.decode(installedKeyring), setup.recoveryKey))
        // New key active's copy isn't made on a cleared ViewModel: nothing would zero it.
        advanceUntilIdle()
        assertNull(viewModel.relinkMasterKey)
    }

    @Test
    fun replaceKey_afterTheCredential_installsANewKeyOnceWithoutAnExport() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        lateinit var installedMk: ByteArray
        lateinit var installedKeyring: String
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers {
            installedMk = firstArg<ByteArray>().copyOf()
            installedKeyring = thirdArg()
        }
        coEvery { backupKeyStore.keyringJson() } returns keyringCrypto.encode(
            keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        )

        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertNull(viewModel.uiState.value.keySetup)
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        val setup = checkNotNull(viewModel.uiState.value.keySetup)
        assertTrue(setup.isReplace)
        // Its intro first; no passkeys or security keys on this phone to keep, and no Choose:
        // New key active offers the password manager, its 4th step.
        assertTrue(setup.isIntroShown)
        assertTrue(setup.choices.isEmpty())
        assertEquals(4, setup.stepCount)
        assertNotEquals(fileRecoveryKey, setup.recoveryKey)
        assertEquals(setup.recoveryKey, RecoveryKey.parse(setup.recoveryKey))
        val mk = checkNotNull(viewModel.keySetupMasterKey).copyOf()
        val heldMk = checkNotNull(viewModel.keySetupMasterKey)
        // The old key stays until Confirm takes the new one.
        typeShownKey(viewModel)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }

        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.uiState.first { it.encryptionKey.newKeyActive != null }
        // No Setup done for Replace, and the password manager is New key active's to offer.
        coVerify(exactly = 0) { recoveryKeyPasswordManager.save(any(), any(), any()) }
        assertNull(viewModel.uiState.value.encryptionKey.setupDone)

        coVerify(exactly = 1) { backupKeyStore.install(any(), setup.recoveryKey, any()) }
        // Scheduled backups delete this phone's files under the old key after the next one.
        coVerifyOrder {
            backupKeyStore.install(any(), setup.recoveryKey, any())
            scheduledBackupScheduler.onKeyReplaced()
        }
        assertArrayEquals(mk, installedMk)
        val keyring = keyringCrypto.decode(installedKeyring)
        assertEquals(keyringCrypto.mkCheck(mk), keyring.mkCheck)
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(keyring, setup.recoveryKey))
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.keySetupMasterKey)
        assertNull(viewModel.uiState.value.keySetup)
        coVerify(exactly = 0) { backupExportService.prepareBackupExport(any(), any(), any()) }

        // No old keys to keep: Done leaves at once, with no backup.
        viewModel.leaveNewKeyActive()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
    }

    @Test
    fun replaceKey_newKeyActiveOffersThePasswordManager_saveWritesTheNewKey() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val installs = stubInstall()
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson

        viewModel.onReplaceKeyClick()
        advanceUntilIdle()
        val setup = checkNotNull(viewModel.uiState.value.keySetup)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        var page = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        assertEquals(setup.recoveryKey, installs.single().second)
        // The password manager still holds the old key: its row, which isn't a key to remove.
        assertTrue(page.hasPasswordManagerRow)
        assertTrue(page.hasRows)
        assertTrue(page.unkept.isEmpty())

        // Save: the new key, from the store, over the one entry.
        coEvery { backupKeyStore.recoveryKey() } returns setup.recoveryKey
        val saving = CompletableDeferred<Unit>()
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } coAnswers { saving.await() }
        viewModel.saveNewKeyToPasswordManager(activity)
        runCurrent()
        page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertEquals(NewKeyActiveUiState.PASSWORD_MANAGER_ROW_ID, page.keepingId)
        // At work, the page holds still.
        viewModel.leaveNewKeyActive()
        runCurrent()
        assertNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        saving.complete(Unit)
        advanceUntilIdle()
        page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertTrue(page.isPasswordManagerSaved)
        assertNull(page.keepingId)
        coVerify(exactly = 1) { recoveryKeyPasswordManager.save(activity, setup.recoveryKey, any()) }

        // Nothing to remove: Done leaves at once.
        viewModel.leaveNewKeyActive()
        runCurrent()
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
    }

    @Test
    fun replaceKey_newKeyActivesPasswordManagerRow_onlyWhereOneIsOffered_aFailureSaysSoInTheRow() = runTest {
        every { passkeySlots.canOffer() } returns true
        every { recoveryKeyPasswordManager.canOffer() } returns false
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        stubInstall()
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson

        // No password manager to offer: no row, and with no old keys to keep a 3-step flow.
        viewModel.onReplaceKeyClick()
        runCurrent()
        assertEquals(3, checkNotNull(viewModel.uiState.value.keySetup).stepCount)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        var page = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        assertFalse(page.hasPasswordManagerRow)
        assertFalse(page.hasRows)
        assertEquals(3, page.stepCount)
        // Passkeys but no security keys on this phone: the slots' heading is the Keys page's "Passkeys".
        assertEquals(R.string.settings_backup_passkeys_only, page.slotsTitleRes)
        viewModel.leaveNewKeyActive()
        advanceUntilIdle()

        // One offered: the row, and a failed Save says so in the snackbar.
        every { recoveryKeyPasswordManager.canOffer() } returns true
        every { recoveryKeyPasswordManager.retry() } just Runs
        viewModel.onPageStart()
        viewModel.onReplaceKeyClick()
        runCurrent()
        assertEquals(4, checkNotNull(viewModel.uiState.value.keySetup).stepCount)
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        page = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        assertTrue(page.hasPasswordManagerRow)
        assertEquals(4, page.stepCount)
        coEvery { backupKeyStore.recoveryKey() } returns fileRecoveryKey
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws IOException("provider error")
        viewModel.saveNewKeyToPasswordManager(activity)
        advanceUntilIdle()
        page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertNull(page.keepingId)
        assertEquals(R.string.settings_backup_key_save_failed, viewModel.takeKeyMessage())
        assertFalse(page.isPasswordManagerSaved)
        // No password manager after all: the row stays, and the snackbar says so.
        coEvery { recoveryKeyPasswordManager.save(any(), any(), any()) } throws SavedKeyUnavailableException(IOException())
        viewModel.saveNewKeyToPasswordManager(activity)
        advanceUntilIdle()
        page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertTrue(page.hasPasswordManagerRow)
        assertEquals(R.string.settings_backup_password_manager_unavailable, viewModel.takeKeyMessage())
    }

    @Test
    fun replaceKey_stopsWhenTheOldSlotsCantBeReadJustNow_andGoesOnWhenTheKeyIsLost() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        coEvery { backupKeyStore.install(any(), any(), any()) } just Runs

        // It may pass: installing now would drop every passkey without asking.
        coEvery { backupKeyStore.keyringJson() } throws BackupKeyReadFailedException(IllegalStateException("Keystore"))
        viewModel.onReplaceKeyClick()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        val failed = viewModel.uiState.first { it.encryptionKey.messageRes != null }
        assertEquals(R.string.settings_backup_replace_key_failed, failed.encryptionKey.messageRes)
        // Still on Confirm.
        assertNotNull(checkNotNull(failed.keySetup).confirm)
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
        viewModel.cancelKeySetup()
        advanceUntilIdle()

        // Lost for good: nothing to re-link, and the new key goes in.
        coEvery { backupKeyStore.keyringJson() } throws BackupKeyUnreadableException(IOException("Keystore"))
        viewModel.onReplaceKeyClick()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        val newKeyActive = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        assertTrue(newKeyActive.slots.isEmpty())
        coVerify(exactly = 1) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun replaceKey_cancelledAtThePromptOrBeforeISavedIt_changesNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.promptErrorMessageRes(any()) } returns null

        viewModel.onReplaceKeyClick()
        viewModel.onKeyCredentialError(10)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertNull(viewModel.uiState.value.encryptionKey.messageRes)
        assertNull(viewModel.uiState.value.keySetup)
        // A late success after the cancel does nothing.
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.keySetup)

        every { appLockSecurityManager.isScreenLockMissing() } returns true
        viewModel.onReplaceKeyClick()
        val mk = checkNotNull(viewModel.keySetupMasterKey)
        viewModel.cancelKeySetup()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.keySetup)
        assertArrayEquals(ByteArray(32), mk)
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        coVerify(exactly = 0) { backupKeyStore.install(any(), any(), any()) }
    }

    @Test
    fun confirmWrongKey_countsEachTry_typingClearsIt() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val setup = startKeySetup(viewModel)
        viewModel.onKeySavedClick()
        viewModel.onKeyConfirmInputChanged(RecoveryKey.fieldSymbols(setup.recoveryKey).dropLast(1))
        viewModel.confirmKeySetup()
        runCurrent()
        assertEquals(1, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)
        viewModel.confirmKeySetup()
        runCurrent()
        assertEquals(2, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)
        viewModel.onKeyConfirmInputChanged("A")
        runCurrent()
        assertEquals(0, viewModel.uiState.value.keySetup?.confirm?.wrongAttempts)
    }

    @Test
    fun scanAtUnlock_aRecoveryKeyUnlocksAtOnce_anythingElseIsNotAKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        openV4Restore(viewModel, phoneMk = null)

        viewModel.onUnlockScanned(null)
        advanceUntilIdle()
        assertEquals("", viewModel.uiState.value.restoreKey?.input)
        viewModel.onUnlockScanned("https://example.com")
        advanceUntilIdle()
        // Nothing was typed, so nothing is wrong in the field: the snackbar's.
        var state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertEquals(R.string.settings_backup_key_not_a_key, viewModel.takeKeyMessage())
        assertEquals(0, state.wrongAttempts)
        assertFalse(state.isUnlocking)

        viewModel.onUnlockScanned(fileRecoveryKey)
        advanceUntilIdle()
        state = checkNotNull(viewModel.uiState.first { it.restoreKey?.isUnlocking != true }.restoreKey)
        assertEquals(fileRecoveryKey, state.input)
        assertTrue(state.isUnlocked)
        assertNotNull(viewModel.restoreMasterKey)
    }

    @Test
    fun addPasskey_noticeWithoutCredentialThenAppendsTheSlot() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val phoneKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns keyringCrypto.encode(phoneKeyring)
        lateinit var addedWith: ByteArray
        val sharedSalts = mutableListOf<String?>()
        val added = passkeySlot(fileMk)
        coEvery { passkeySlots.create(activity, any(), any()) } coAnswers {
            sharedSalts += thirdArg<String?>()
            createdPasskey()
        }
        coEvery { passkeySlots.finish(activity, any(), any()) } coAnswers {
            addedWith = thirdArg<ByteArray>().copyOf()
            added
        }
        val written = stubReplaceKeyring()

        viewModel.onAddPasskeyClick()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertTrue(viewModel.uiState.value.encryptionKey.isAddPasskeyNoticeShown)
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()

        assertArrayEquals(fileMk, addedWith)
        val keyring = keyringCrypto.decode(written.single())
        assertEquals(phoneKeyring.slots + added, keyring.slots)
        assertEquals(phoneKeyring.recoveryKeyWrapped, keyring.recoveryKeyWrapped)
        val state = viewModel.uiState.value.encryptionKey
        assertFalse(state.isAddPasskeyNoticeShown)
        assertFalse(state.isPasskeyInProgress)
        assertNull(state.messageRes)

        // The keyring's first passkey makes its own salt; the next one takes
        // it, so unlock can ask for both in one sheet.
        coEvery { backupKeyStore.keyringJson() } returns written.single()
        viewModel.onAddPasskeyClick()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        assertEquals(listOf(null, added.prfSalt), sharedSalts)
    }

    @Test
    fun addPasskey_failuresShowTheirMessageAndWriteNothing() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        listOf(
            PasskeyProviderUnavailableException(IOException()) to R.string.settings_backup_passkey_no_provider,
            PasskeyPrfUnsupportedException() to R.string.settings_backup_passkey_no_prf,
            PasskeyCancelledException(IOException()) to null,
            IOException("other") to R.string.settings_backup_passkey_failed,
        ).forEach { (error, messageRes) ->
            coEvery { passkeySlots.create(any(), any(), any()) } throws error
            viewModel.onAddPasskeyClick()
            viewModel.confirmAddPasskey(activity)
            advanceUntilIdle()
            assertEquals(messageRes, viewModel.uiState.value.encryptionKey.messageRes)
            assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyInProgress)
            viewModel.consumeEncryptionKeyMessage()
        }
        coVerify(exactly = 0) { backupKeyStore.replaceKeyring(any()) }
    }

    @Test
    fun addPasskey_oneMoreStepIsASheet_usePasskeyAdds_stopClosesIt() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        coEvery { passkeySlots.create(activity, any(), any()) } returns createdPasskey(withPrf = false)
        val added = passkeySlot(fileMk)
        coEvery { passkeySlots.finish(activity, any(), any()) } returns added
        val written = stubReplaceKeyring()

        viewModel.onAddPasskeyClick()

        runCurrent()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        assertEquals(PasskeyVerifyUiState(isSetup = false), viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertTrue(written.isEmpty())
        viewModel.verifyPasskey(activity)
        advanceUntilIdle()
        assertEquals(added, viewModel.uiState.value.encryptionKey.addedSlot)
        assertNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertEquals(1, written.size)
        viewModel.dismissAddedSlot()
        runCurrent()

        viewModel.onAddPasskeyClick()
        runCurrent()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        viewModel.requestLeavePasskeyVerify()
        runCurrent()
        viewModel.stopPasskeyVerify()
        advanceUntilIdle()
        val state = viewModel.uiState.value.encryptionKey
        assertNull(state.passkeyVerify)
        assertNull(state.addedSlot)
        assertNull(state.messageRes)
        assertEquals(1, written.size)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())
    }

    @Test
    fun passkeyPrfFailure_remembersTheProvider_theNoteShows_anAddForgetsIt() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        stubReplaceKeyring()

        // Creation fails at once (enabled false, a known or remembered provider).
        coEvery { passkeySlots.create(activity, any(), any()) } throws PasskeyPrfUnsupportedException(SAMSUNG_AAGUID)
        viewModel.onAddPasskeyClick()
        runCurrent()
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyProviderFailed)
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_passkey_no_prf, viewModel.uiState.value.encryptionKey.messageRes)
        assertEquals(SAMSUNG_AAGUID, failedAaguid)
        viewModel.consumeEncryptionKeyMessage()
        runCurrent()
        viewModel.onAddPasskeyClick()
        runCurrent()
        assertTrue(viewModel.uiState.value.encryptionKey.isPasskeyProviderFailed)
        // Change password manager opened from the notice: the note goes and Continue is usable.
        viewModel.onChangePasswordManager()
        runCurrent()
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyProviderFailed)
        assertTrue(viewModel.uiState.value.encryptionKey.isAddPasskeyNoticeShown)

        // An added passkey forgets it.
        coEvery { passkeySlots.create(activity, any(), any()) } returns createdPasskey()
        coEvery { passkeySlots.finish(activity, any(), any()) } returns passkeySlot(fileMk)
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        assertNull(failedAaguid)
        viewModel.dismissAddedSlot()
        runCurrent()
        viewModel.onAddPasskeyClick()
        runCurrent()
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyProviderFailed)
        viewModel.dismissAddPasskeyNotice()
        runCurrent()

        // No PRF at the second sheet either: the sheet closes saying so, and it's remembered.
        coEvery { passkeySlots.create(activity, any(), any()) } returns createdPasskey(withPrf = false)
        coEvery { passkeySlots.finish(activity, any(), any()) } throws PasskeyPrfUnsupportedException(SAMSUNG_AAGUID)
        viewModel.onAddPasskeyClick()
        runCurrent()
        viewModel.confirmAddPasskey(activity)
        advanceUntilIdle()
        viewModel.verifyPasskey(activity)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.passkeyVerify)
        assertEquals(R.string.settings_backup_passkey_no_prf, viewModel.uiState.value.encryptionKey.messageRes)
        assertEquals(SAMSUNG_AAGUID, failedAaguid)
    }

    @Test
    fun removePasskey_credentialThenConfirmRewritesWithoutTheSlot() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val phoneKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val slot = passkeySlot(fileMk)
        // A newer build's member and slot, which this build doesn't model.
        val stored = keyringCrypto.encode(phoneKeyring.copy(slots = phoneKeyring.slots + slot))
            .replace("\"slots\":[", "\"sync\":{\"epoch\":1.50},\"slots\":[{\"type\":\"futureKey\",\"id\":\"f\",\"createdAt\":1,\"wrapped\":\"\",\"x\":[1e3]},")
        coEvery { backupKeyStore.keyringJson() } returns stored
        val written = stubReplaceKeyring()

        viewModel.onRemoveSlotClick(slot)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertNull(viewModel.uiState.value.encryptionKey.removeSlot?.id)
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        assertEquals(slot.id, viewModel.uiState.value.encryptionKey.removeSlot?.id)
        viewModel.confirmRemoveSlot()
        advanceUntilIdle()

        assertEquals(phoneKeyring.slots, keyringCrypto.decode(written.single()).slots.filter { it.type != "futureKey" })
        // Everything but the slot, as stored.
        assertEquals(stored.replace("," + KeyringJson.parse(stored).slots.last(), ""), written.single())
        assertNull(viewModel.uiState.value.encryptionKey.removeSlot?.id)
        // The snackbar says it is done.
        assertEquals(R.string.settings_backup_passkey_removed, viewModel.uiState.value.encryptionKey.doneMessageRes)
    }

    @Test
    fun usePasskeyAtUnlock_holdsTheMkAndDerivesTheRecoveryKeyForTheAdopt() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val slot = passkeySlot(fileMk)
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val keyringJson = keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + slot))
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns keyringJson
        coEvery { backupKeyStore.masterKey() } returns null
        coEvery { backupKeyStore.install(any(), any(), any()) } just Runs
        stubKeyRestore()
        coEvery { passkeySlots.unlock(activity, listOf(slot)) } coAnswers {
            slot to keyringCrypto.unwrapPasskeySlot(slot, prfOutput)
        }
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        assertEquals(listOf(slot), viewModel.uiState.value.restoreKey?.passkeySlots)

        viewModel.unlockBackupRestoreWithPasskey(activity)
        advanceUntilIdle()

        assertTrue(checkNotNull(viewModel.uiState.value.restoreKey).isUnlocked)
        assertArrayEquals(fileMk, viewModel.restoreMasterKey)
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        viewModel.finishRestored(adopt = true)
        advanceUntilIdle()
        coVerify { backupKeyStore.install(any(), fileRecoveryKey, keyringJson) }
    }

    @Test
    fun usePasskeyAtUnlock_withNoneOfTheFilesPasskeysHere_saysNoMatchingPasskey() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns
                keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + passkeySlot(fileMk)))
        coEvery { backupKeyStore.masterKey() } returns null
        coEvery { passkeySlots.unlock(any(), any()) } throws PasskeyNotFoundException(IOException())
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()

        viewModel.unlockBackupRestoreWithPasskey(activity)
        advanceUntilIdle()

        // Not "No passkey provider": the phone may well have one, without this backup's passkey.
        assertEquals(R.string.settings_backup_passkey_not_found, viewModel.uiState.value.encryptionKey.messageRes)
    }

    @Test
    fun unlock_hidesPasskeysWhereThisPhoneCantUseThem_andNamesTheFilesRecoveryKey() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns
                keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + passkeySlot(fileMk)))
        coEvery { backupKeyStore.masterKey() } returns null

        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()

        val state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertTrue(state.passkeySlots.isEmpty())
        assertEquals(RecoveryKey.id(baseKeyring.slots.single().id), state.recoveryKeyId)
    }

    @Test
    fun usePasskeyAtUnlock_cancelOrNoProviderStaysAtC1() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns
                keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + passkeySlot(fileMk)))
        coEvery { backupKeyStore.masterKey() } returns null
        coEvery { passkeySlots.unlock(any(), any()) } throws PasskeyProviderUnavailableException(IOException())
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()

        viewModel.unlockBackupRestoreWithPasskey(activity)
        advanceUntilIdle()

        val state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertFalse(state.isUnlocked)
        assertFalse(state.isUnlocking)
        assertNull(viewModel.restoreMasterKey)
        // The Unlock page stays; its snackbar says why.
        assertEquals(R.string.settings_backup_passkey_no_provider, viewModel.uiState.value.encryptionKey.messageRes)
    }

    @Test
    fun replaceKey_keepLinksAnOldPasskey_removeDropsTheRestThenZeroesTheNewMk() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val oldKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val linked = passkeySlot(fileMk)
        val skipped = passkeySlot(fileMk, credentialId = "c2tpcA")
        var currentKeyring = keyringCrypto.encode(oldKeyring.copy(slots = oldKeyring.slots + linked + skipped))
        coEvery { backupKeyStore.keyringJson() } answers { currentKeyring }
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers { currentKeyring = thirdArg() }
        coEvery { backupKeyStore.replaceKeyring(any()) } coAnswers { currentKeyring = firstArg() }
        lateinit var rewrapMk: ByteArray
        val rewrapped = CompletableDeferred<Unit>()
        coEvery { passkeySlots.rewrap(activity, linked, any()) } coAnswers {
            rewrapMk = thirdArg<ByteArray>().copyOf()
            rewrapped.await()
            passkeySlot(rewrapMk)
        }

        viewModel.onReplaceKeyClick()
        val newMk = checkNotNull(viewModel.keySetupMasterKey).copyOf()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        var page = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        // Both old passkeys on one page, neither kept yet: no dialog per key.
        assertEquals(listOf(linked, skipped), page.slots)
        assertEquals(listOf(linked, skipped), page.unkept)
        val heldMk = checkNotNull(viewModel.relinkMasterKey)

        viewModel.keepSlot(activity, linked)
        runCurrent()
        // At work: the row spins, and nothing else on the page runs or leaves.
        assertEquals(linked.id, viewModel.uiState.value.encryptionKey.newKeyActive?.keepingId)
        viewModel.keepSlot(activity, skipped)
        runCurrent()
        viewModel.leaveNewKeyActive()
        runCurrent()
        assertEquals(false, viewModel.uiState.value.encryptionKey.newKeyActive?.isLeaveShown)
        coVerify(exactly = 0) { passkeySlots.rewrap(activity, skipped, any()) }
        rewrapped.complete(Unit)
        advanceUntilIdle()
        assertArrayEquals(newMk, rewrapMk)
        page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertEquals(setOf(linked.id), page.keptIds)
        assertNull(page.keepingId)
        assertEquals(listOf(skipped), page.unkept)

        // Done with one not kept asks first; Cancel goes back to the page.
        viewModel.leaveNewKeyActive()
        runCurrent()
        assertEquals(true, viewModel.uiState.value.encryptionKey.newKeyActive?.isLeaveShown)
        viewModel.dismissLeaveNewKeyActive()
        runCurrent()
        assertEquals(false, viewModel.uiState.value.encryptionKey.newKeyActive?.isLeaveShown)
        assertNotNull(viewModel.relinkMasterKey)
        // Remove: the page closes, nothing more is written, and the new MK is zeroed.
        viewModel.leaveNewKeyActive()
        runCurrent()
        val written = currentKeyring
        viewModel.confirmLeaveNewKeyActive()
        advanceUntilIdle()

        assertEquals(written, currentKeyring)
        val keyring = keyringCrypto.decode(currentKeyring)
        assertEquals(keyringCrypto.mkCheck(newMk), keyring.mkCheck)
        assertEquals(listOf("recovery", "passkey"), keyring.slots.map { it.type })
        assertArrayEquals(newMk, keyringCrypto.unwrapPasskeySlot(keyring.slots.last(), prfOutput))
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.relinkMasterKey)
        coVerify(exactly = 0) { backupExportService.prepareBackupExport(any(), any(), any()) }
    }

    @Test
    fun replaceKey_leavingNewKeyActive_asksWithAKeyNotKept_andNotWhenAllKept() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val oldKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val old = passkeySlot(fileMk)
        var currentKeyring = keyringCrypto.encode(oldKeyring.copy(slots = oldKeyring.slots + old))
        lateinit var installedMk: ByteArray
        coEvery { backupKeyStore.keyringJson() } answers { currentKeyring }
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers {
            installedMk = firstArg<ByteArray>().copyOf()
            currentKeyring = thirdArg()
        }
        coEvery { backupKeyStore.replaceKeyring(any()) } coAnswers { currentKeyring = firstArg() }
        coEvery { backupKeyStore.masterKey() } answers { installedMk.copyOf() }
        val prepareCalls = stubPrepare()

        // Done with the key not kept: "Remove passkey?" first, then the page closes, with no backup.
        viewModel.onReplaceKeyClick()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.uiState.first { it.encryptionKey.newKeyActive != null }
        viewModel.leaveNewKeyActive()
        runCurrent()
        assertEquals(true, viewModel.uiState.value.encryptionKey.newKeyActive?.isLeaveShown)
        viewModel.confirmLeaveNewKeyActive()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertTrue(viewModel.backupExportEvents.replayCache.isEmpty())

        // Every key kept: Done (and Back, which is Done) leaves without asking.
        currentKeyring = keyringCrypto.encode(oldKeyring.copy(slots = oldKeyring.slots + old))
        coEvery { passkeySlots.rewrap(activity, old, any()) } coAnswers { passkeySlot(thirdArg<ByteArray>().copyOf()) }
        viewModel.onReplaceKeyClick()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.uiState.first { it.encryptionKey.newKeyActive != null }
        viewModel.keepSlot(activity, old)
        advanceUntilIdle()
        assertTrue(checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive).unkept.isEmpty())
        viewModel.leaveNewKeyActive()
        runCurrent()
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertNull(viewModel.relinkMasterKey)
        assertTrue(prepareCalls.isEmpty())
    }

    @Test
    fun replaceKey_aFailedKeepSaysWhyInItsRowAndCanBeTriedAgain() = runTest {
        every { passkeySlots.canOffer() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val oldKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val old = passkeySlot(fileMk)
        var currentKeyring = keyringCrypto.encode(oldKeyring.copy(slots = oldKeyring.slots + old))
        coEvery { backupKeyStore.keyringJson() } answers { currentKeyring }
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers { currentKeyring = thirdArg() }
        coEvery { backupKeyStore.replaceKeyring(any()) } coAnswers { currentKeyring = firstArg() }
        viewModel.onReplaceKeyClick()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.uiState.first { it.encryptionKey.newKeyActive != null }

        coEvery { passkeySlots.rewrap(activity, old, any()) } throws PasskeyProviderUnavailableException(IOException())
        viewModel.keepSlot(activity, old)
        advanceUntilIdle()
        var page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertNull(page.keepingId)
        // In the page's snackbar.
        assertEquals(R.string.settings_backup_passkey_no_provider, viewModel.takeKeyMessage())

        // A cancel says nothing.
        coEvery { passkeySlots.rewrap(activity, old, any()) } throws PasskeyCancelledException(IOException())
        viewModel.keepSlot(activity, old)
        advanceUntilIdle()
        page = checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertNull(viewModel.takeKeyMessage())
        assertNull(page.keepingId)
        assertTrue(page.keptIds.isEmpty())
        coVerify(exactly = 0) { backupKeyStore.replaceKeyring(any()) }
    }

    @Test
    fun addSecurityKey_credentialThenSheetThenAppendsTheSlot() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(AddKeyChoice.SECURITY_KEY, viewModel.addKeyChoice)
        val phoneKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns keyringCrypto.encode(phoneKeyring)
        lateinit var addedWith: ByteArray
        val added = securityKeySlot(fileMk)
        lateinit var pinSeen: String
        lateinit var pinPassed: CharArray
        coEvery { securityKeySlots.add(activity, any(), any()) } coAnswers {
            addedWith = secondArg<ByteArray>().copyOf()
            pinPassed = thirdArg()
            pinSeen = String(pinPassed)
            added
        }
        val written = stubReplaceKeyring()

        viewModel.onAddKeyClick()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.pendingPrompt)
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        viewModel.onKeyCredentialAuthenticated()
        advanceUntilIdle()
        // The PIN step first; nothing talks to the key before Continue.
        assertEquals(
            SecurityKeyPromptUiState(needsPin = true),
            viewModel.uiState.value.encryptionKey.securityKeyPrompt,
        )
        coVerify(exactly = 0) { securityKeySlots.add(any<Activity>(), any(), any()) }
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()

        assertArrayEquals(fileMk, addedWith)
        assertEquals("1234", pinSeen)
        assertTrue(pinPassed.all { it == ' ' })
        val keyring = keyringCrypto.decode(written.single())
        assertEquals(phoneKeyring.slots + added, keyring.slots)
        assertEquals("c2FsdA==", keyring.slots.last().hmacSalt)
        // The sheet stays and turns into "Security key added"; Done closes it.
        var state = viewModel.uiState.value.encryptionKey
        assertNotNull(state.securityKeyPrompt)
        assertEquals(added, state.addedSlot)
        assertFalse(state.isPasskeyInProgress)
        assertNull(state.messageRes)
        viewModel.dismissAddedSlot()
        runCurrent()
        state = viewModel.uiState.value.encryptionKey
        assertNull(state.securityKeyPrompt)
        assertNull(state.addedSlot)
    }

    @Test
    fun addSecurityKey_namesItByItsModel_numberedWhereAnotherKeyHasIt_doneSavesTheField() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val phoneKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val other = securityKeySlot(fileMk, "b3RoZXI", aaguid = YUBIKEY_5_NFC)
        val keyState = MutableStateFlow<BackupKeyState?>(
            BackupKeyState.Key(recoveryCreatedAt = 1L, securityKeySlots = listOf(other)),
        )
        every { backupKeyStore.keyState } returns keyState
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns keyringCrypto.encode(phoneKeyring.copy(slots = phoneKeyring.slots + other))
        val added = securityKeySlot(fileMk, aaguid = YUBIKEY_5_NFC)
        coEvery { securityKeySlots.add(activity, any(), any()) } returns added
        val written = stubReplaceKeyring()

        viewModel.onAddSecurityKeyClick()
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()

        // Sealed in its meta: the keyring itself names no key.
        assertFalse(written.single().contains("YubiKey"))
        val slots = keyringCrypto.withOpenedMeta(keyringCrypto.decode(written.single()).slots, fileMk)
        assertEquals("YubiKey 5 Series with NFC-2", slots.last().name)
        assertNull(slots[1].name)
        assertEquals(added.copy(name = "YubiKey 5 Series with NFC-2"), viewModel.uiState.value.encryptionKey.addedSlot)

        // Done with the field as prefilled writes nothing more; a new name is saved, trimmed.
        keyState.value = BackupKeyState.Key(recoveryCreatedAt = 1L, securityKeySlots = slots.drop(1))
        coEvery { backupKeyStore.keyringJson() } returns written.single()
        viewModel.dismissAddedSlot("YubiKey 5 Series with NFC-2")
        advanceUntilIdle()
        assertEquals(1, written.size)
        viewModel.onAddSecurityKeyClick()
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()
        written.clear()
        coEvery { backupKeyStore.keyringJson() } returns keyringCrypto.encode(phoneKeyring.copy(slots = phoneKeyring.slots + other + added))
        viewModel.dismissAddedSlot("  Desk key ")
        advanceUntilIdle()
        assertEquals("Desk key", keyringCrypto.withOpenedMeta(keyringCrypto.decode(written.single()).slots, fileMk).last().name)
        assertNull(viewModel.uiState.value.encryptionKey.messageRes)
    }

    @Test
    fun renameSecurityKey_writesThatSlotOnly_numberedAgainstTheOthers_aBlankNameChangesNothing() = runTest {
        val phoneKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val first = securityKeySlot(fileMk, "Zmlyc3Q", aaguid = YUBIKEY_5_NFC)
        val second = securityKeySlot(fileMk, "c2Vjb25k")
        val passkey = passkeySlot(fileMk)
        val keyringJson = keyringCrypto.encode(phoneKeyring.copy(slots = phoneKeyring.slots + first + second + passkey))
        every { backupKeyStore.keyState } returns MutableStateFlow(
            BackupKeyState.Key(
                recoveryCreatedAt = 1L,
                passkeySlots = listOf(passkey),
                securityKeySlots = listOf(first, second.copy(name = "Desk key")),
            ),
        )
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns keyringJson
        val written = stubReplaceKeyring()

        // A passkey has no Rename.
        viewModel.onRenameSlotClick(passkey)
        runCurrent()
        assertNull(viewModel.uiState.value.encryptionKey.renameSlot)
        viewModel.onRenameSlotClick(first)
        runCurrent()
        assertEquals(first, viewModel.uiState.value.encryptionKey.renameSlot)
        viewModel.confirmRenameSlot("desk KEY")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.encryptionKey.renameSlot)
        val before = keyringCrypto.decode(keyringJson).slots
        val after = keyringCrypto.decode(written.single()).slots
        assertEquals(before.filter { it.id != first.id }, after.filter { it.id != first.id })
        assertEquals("desk KEY-2", keyringCrypto.withOpenedMeta(after, fileMk).single { it.id == first.id }.name)
        assertArrayEquals(fileMk, keyringCrypto.unwrapSecurityKeySlot(after.single { it.id == first.id }, hmacOutput))

        // Blank: no name, so nothing is written and the key keeps "Desk key".
        written.clear()
        viewModel.onRenameSlotClick(second)
        viewModel.confirmRenameSlot(" ")
        advanceUntilIdle()
        assertTrue(written.isEmpty())
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyInProgress)
    }

    @Test
    fun addSecurityKey_wrongPinShowsTheFieldAgainWithRetries() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        val pins = mutableListOf<String>()
        coEvery { securityKeySlots.add(activity, any(), any()) } coAnswers {
            val pin = String(thirdArg<CharArray>()).also(pins::add)
            if (pin != "1234") throw SecurityKeyWrongPinException(retries = 7, cause = Exception())
            securityKeySlot(fileMk)
        }
        val written = stubReplaceKeyring()

        viewModel.onAddSecurityKeyClick()
        viewModel.submitSecurityKeyPin(activity, "0000")
        advanceUntilIdle()
        assertEquals(
            SecurityKeyPromptUiState(needsPin = true, isWrongPin = true, pinRetries = 7),
            viewModel.uiState.value.encryptionKey.securityKeyPrompt,
        )
        assertFalse(viewModel.uiState.value.encryptionKey.isPasskeyInProgress)
        assertTrue(written.isEmpty())
        // Never retried on its own.
        assertEquals(listOf("0000"), pins)
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()

        assertEquals(listOf("0000", "1234"), pins)
        assertEquals(1, written.size)
        assertNotNull(viewModel.uiState.value.encryptionKey.addedSlot)
    }

    @Test
    fun addSecurityKey_pinNotSetOrBlockedEndsWithItsMessage() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson

        for ((error, messageRes) in listOf(
            SecurityKeyPinNotSetException() to R.string.settings_backup_security_key_pin_not_set,
            SecurityKeyPinBlockedException(Exception()) to R.string.settings_backup_security_key_pin_blocked,
        )) {
            coEvery { securityKeySlots.add(any<Activity>(), any(), any()) } throws error
            viewModel.onAddSecurityKeyClick()
            viewModel.submitSecurityKeyPin(activity, "1234")
            advanceUntilIdle()
            assertEquals(messageRes, viewModel.uiState.value.encryptionKey.messageRes)
            assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
            viewModel.consumeEncryptionKeyMessage()
        }
        coVerify(exactly = 0) { backupKeyStore.replaceKeyring(any()) }
    }

    @Test
    fun addKey_choiceSheetOnlyWhenBothKindsCanWork() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        every { passkeySlots.canOffer() } returns true
        val both = createViewModel()
        advanceUntilIdle()
        both.onAddKeyClick()
        assertTrue(both.uiState.first { it.encryptionKey.isKeyChoiceShown }.encryptionKey.isKeyChoiceShown)
        both.onAddPasskeyClick()
        advanceUntilIdle()
        assertFalse(both.uiState.value.encryptionKey.isKeyChoiceShown)
        assertTrue(both.uiState.value.encryptionKey.isAddPasskeyNoticeShown)

        every { securityKeySlots.isAvailable() } returns false
        val passkeyOnly = createViewModel()
        advanceUntilIdle()
        assertEquals(AddKeyChoice.PASSKEY, passkeyOnly.addKeyChoice)
        passkeyOnly.onAddKeyClick()
        advanceUntilIdle()
        assertFalse(passkeyOnly.uiState.value.encryptionKey.isKeyChoiceShown)
        assertTrue(passkeyOnly.uiState.value.encryptionKey.isAddPasskeyNoticeShown)
        assertNull(passkeyOnly.uiState.value.encryptionKey.pendingPrompt)

        // Neither kind works here: nothing to add, and Add does nothing.
        every { passkeySlots.canOffer() } returns false
        val neither = createViewModel()
        advanceUntilIdle()
        assertNull(neither.addKeyChoice)
        neither.onAddKeyClick()
        advanceUntilIdle()
        assertFalse(neither.uiState.value.encryptionKey.isKeyChoiceShown)
        assertFalse(neither.uiState.value.encryptionKey.isAddPasskeyNoticeShown)
        assertNull(neither.uiState.value.encryptionKey.pendingPrompt)
    }

    @Test
    fun addSecurityKey_unsupportedOrCancelWritesNothing() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson

        coEvery { securityKeySlots.add(any<Activity>(), any(), any()) } throws SecurityKeyUnsupportedException()
        viewModel.onAddSecurityKeyClick()
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()
        assertEquals(R.string.settings_backup_security_key_unsupported, viewModel.uiState.value.encryptionKey.messageRes)
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        viewModel.consumeEncryptionKeyMessage()

        lateinit var mkSeen: ByteArray
        coEvery { securityKeySlots.add(any<Activity>(), any(), any()) } coAnswers {
            mkSeen = secondArg()
            awaitCancellation()
        }
        // Cancel at the PIN step: nothing ran.
        viewModel.onAddSecurityKeyClick()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        viewModel.cancelSecurityKey()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        // Only the unsupported try above reached the key.
        coVerify(exactly = 1) { securityKeySlots.add(any<Activity>(), any(), any()) }
        // Cancel while waiting for the key.
        viewModel.onAddSecurityKeyClick()
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()
        assertEquals(SecurityKeyPromptUiState(), viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        viewModel.cancelSecurityKey()
        advanceUntilIdle()

        val state = viewModel.uiState.value.encryptionKey
        assertNull(state.securityKeyPrompt)
        assertFalse(state.isPasskeyInProgress)
        assertNull(state.messageRes)
        assertNull(state.addedSlot)
        assertArrayEquals(ByteArray(32), mkSeen)
        coVerify(exactly = 0) { backupKeyStore.replaceKeyring(any()) }
    }

    @Test
    fun securityKeyWait_appStopped_cancelsOnlyWhileWaitingForTheKey() = runTest {
        val status = MutableStateFlow<SecurityKeyStatus?>(null)
        every { securityKeySlots.status } returns status
        every { securityKeySlots.isAvailable() } returns true
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        coEvery { backupKeyStore.masterKey() } answers { fileMk.copyOf() }
        coEvery { backupKeyStore.keyringJson() } returns fileKeyringJson
        coEvery { securityKeySlots.add(any<Activity>(), any(), any()) } coAnswers { awaitCancellation() }

        // Nothing running: nothing changes.
        viewModel.onSecurityKeyWaitStopped()
        runCurrent()
        assertEquals(BackupEncryptionKeyUiState(), viewModel.uiState.value.encryptionKey)
        // The PIN step stays: the PIN may be copied from a password manager.
        viewModel.onAddSecurityKeyClick()
        runCurrent()
        viewModel.onSecurityKeyWaitStopped()
        runCurrent()
        assertEquals(true, viewModel.uiState.value.encryptionKey.securityKeyPrompt?.needsPin)
        // Once the key has answered (its status cleared), the work stays: its result is in hand.
        viewModel.submitSecurityKeyPin(activity, "1234")
        runCurrent()
        status.value = null
        viewModel.onSecurityKeyWaitStopped()
        runCurrent()
        assertEquals(SecurityKeyPromptUiState(), viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        assertTrue(viewModel.uiState.value.encryptionKey.isPasskeyInProgress)

        // Waiting for the key: cancelled as Cancel does.
        status.value = SecurityKeyStatus.WAITING
        viewModel.onSecurityKeyWaitStopped()
        advanceUntilIdle()
        val state = viewModel.uiState.value.encryptionKey
        assertNull(state.securityKeyPrompt)
        assertFalse(state.isPasskeyInProgress)
        assertNull(state.messageRes)
        coVerify(exactly = 0) { backupKeyStore.replaceKeyring(any()) }
    }

    @Test
    fun removeSecurityKey_credentialThenConfirmRewritesWithoutTheSlot() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        val phoneKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val slot = securityKeySlot(fileMk)
        coEvery { backupKeyStore.keyringJson() } returns
                keyringCrypto.encode(phoneKeyring.copy(slots = phoneKeyring.slots + slot))
        val written = stubReplaceKeyring()

        viewModel.onRemoveSlotClick(slot)
        advanceUntilIdle()
        assertEquals(
            R.string.settings_backup_remove_security_key,
            viewModel.uiState.value.encryptionKey.pendingPrompt?.titleRes,
        )
        viewModel.onKeyCredentialAuthenticated()
        viewModel.confirmRemoveSlot()
        advanceUntilIdle()

        assertEquals(phoneKeyring.slots, keyringCrypto.decode(written.single()).slots)
        assertEquals(R.string.settings_backup_security_key_removed, viewModel.uiState.value.encryptionKey.doneMessageRes)
    }

    @Test
    fun useSecurityKeyAtUnlock_holdsTheMkAndDerivesTheRecoveryKey() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val slot = securityKeySlot(fileMk)
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val keyringJson = keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + slot))
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns keyringJson
        coEvery { backupKeyStore.masterKey() } returns null
        coEvery { backupKeyStore.install(any(), any(), any()) } just Runs
        val restoredWith = stubKeyRestore()
        val pins = mutableListOf<String>()
        coEvery { securityKeySlots.unlock(activity, listOf(slot), any()) } coAnswers {
            val pin = String(thirdArg<CharArray>()).also(pins::add)
            if (pin != "1234") throw SecurityKeyWrongPinException(retries = 2, cause = Exception())
            slot to keyringCrypto.unwrapSecurityKeySlot(slot, hmacOutput)
        }
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        val opened = checkNotNull(viewModel.uiState.value.restoreKey)
        assertEquals(listOf(slot), opened.securityKeySlots)
        assertTrue(opened.passkeySlots.isEmpty())

        viewModel.unlockBackupRestoreWithSecurityKey()
        advanceUntilIdle()
        assertEquals(SecurityKeyPromptUiState(needsPin = true), viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        viewModel.submitSecurityKeyPin(activity, "0000")
        advanceUntilIdle()
        assertEquals(
            SecurityKeyPromptUiState(needsPin = true, isWrongPin = true, pinRetries = 2),
            viewModel.uiState.value.encryptionKey.securityKeyPrompt,
        )
        assertFalse(checkNotNull(viewModel.uiState.value.restoreKey).isUnlocking)
        assertNull(viewModel.uiState.value.encryptionKey.messageRes)
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()

        assertEquals(listOf("0000", "1234"), pins)
        assertTrue(checkNotNull(viewModel.uiState.value.restoreKey).isUnlocked)
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        assertArrayEquals(fileMk, viewModel.restoreMasterKey)
        val held = checkNotNull(viewModel.restoreMasterKey)
        viewModel.requestBackupRestore()
        advanceUntilIdle()
        assertArrayEquals(fileMk, restoredWith.single())
        viewModel.finishRestored(adopt = true)
        advanceUntilIdle()
        coVerify { backupKeyStore.install(any(), fileRecoveryKey, keyringJson) }
        assertArrayEquals(ByteArray(32), held)
    }

    @Test
    fun unlock_bothKindsOfferTheChoiceAndHideSecurityKeysWhereUnavailable() = runTest {
        every { passkeySlots.canOffer() } returns true
        every { securityKeySlots.isAvailable() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        val baseKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val passkey = passkeySlot(fileMk)
        val securityKey = securityKeySlot(fileMk)
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns
                keyringCrypto.encode(baseKeyring.copy(slots = baseKeyring.slots + passkey + securityKey))
        coEvery { backupKeyStore.masterKey() } returns null
        coEvery { securityKeySlots.unlock(any<Activity>(), any(), any()) } throws SecurityKeyNotLinkedException()
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        val state = checkNotNull(viewModel.uiState.value.restoreKey)
        assertEquals(listOf(passkey), state.passkeySlots)
        assertEquals(listOf(securityKey), state.securityKeySlots)

        viewModel.onUseKeyClick()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.encryptionKey.isKeyChoiceShown)
        viewModel.unlockBackupRestoreWithSecurityKey()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.encryptionKey.isKeyChoiceShown)
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()
        assertFalse(checkNotNull(viewModel.uiState.value.restoreKey).isUnlocked)
        assertEquals(R.string.settings_backup_security_key_not_linked, viewModel.takeKeyMessage())

        every { securityKeySlots.isAvailable() } returns false
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        assertTrue(checkNotNull(viewModel.uiState.value.restoreKey).securityKeySlots.isEmpty())
        assertEquals(listOf(passkey), viewModel.uiState.value.restoreKey?.passkeySlots)
    }

    @Test
    fun replaceKey_keepAnOldSecurityKeyWithItsPin() = runTest {
        every { securityKeySlots.isAvailable() } returns true
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val oldKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        val linked = securityKeySlot(fileMk)
        val skipped = securityKeySlot(fileMk, credentialId = "c2tpcA")
        var currentKeyring = keyringCrypto.encode(oldKeyring.copy(slots = oldKeyring.slots + linked + skipped))
        coEvery { backupKeyStore.keyringJson() } answers { currentKeyring }
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers { currentKeyring = thirdArg() }
        coEvery { backupKeyStore.replaceKeyring(any()) } coAnswers { currentKeyring = firstArg() }
        val pins = mutableListOf<String>()
        coEvery { securityKeySlots.rewrap(activity, linked, any(), any()) } coAnswers {
            val pin = String(arg<CharArray>(3)).also(pins::add)
            if (pin != "1234") throw SecurityKeyWrongPinException(retries = 5, cause = Exception())
            securityKeySlot(thirdArg<ByteArray>().copyOf())
        }

        viewModel.onReplaceKeyClick()
        val newMk = checkNotNull(viewModel.keySetupMasterKey).copyOf()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        val page = checkNotNull(viewModel.uiState.first { it.encryptionKey.newKeyActive != null }.encryptionKey.newKeyActive)
        assertEquals(listOf(linked, skipped), page.slots)
        val heldMk = checkNotNull(viewModel.relinkMasterKey)

        viewModel.keepSlot(activity, linked)
        advanceUntilIdle()
        assertEquals(SecurityKeyPromptUiState(needsPin = true), viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        assertEquals(linked.id, viewModel.uiState.value.encryptionKey.newKeyActive?.keepingId)
        coVerify(exactly = 0) { securityKeySlots.rewrap(any<Activity>(), any(), any(), any()) }
        viewModel.submitSecurityKeyPin(activity, "0000")
        advanceUntilIdle()
        assertEquals(
            SecurityKeyPromptUiState(needsPin = true, isWrongPin = true, pinRetries = 5),
            viewModel.uiState.value.encryptionKey.securityKeyPrompt,
        )
        assertEquals(linked.id, viewModel.uiState.value.encryptionKey.newKeyActive?.keepingId)
        viewModel.submitSecurityKeyPin(activity, "1234")
        advanceUntilIdle()
        assertEquals(listOf("0000", "1234"), pins)
        assertNull(viewModel.uiState.value.encryptionKey.securityKeyPrompt)
        assertEquals(setOf(linked.id), viewModel.uiState.value.encryptionKey.newKeyActive?.keptIds)

        // The second one: its PIN sheet's Cancel puts its Keep back.
        viewModel.keepSlot(activity, skipped)
        runCurrent()
        assertEquals(skipped.id, viewModel.uiState.value.encryptionKey.newKeyActive?.keepingId)
        viewModel.cancelSecurityKey()
        runCurrent()
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive?.keepingId)
        viewModel.leaveNewKeyActive()
        runCurrent()
        viewModel.confirmLeaveNewKeyActive()
        advanceUntilIdle()

        val keyring = keyringCrypto.decode(currentKeyring)
        assertEquals(listOf("recovery", "securityKey"), keyring.slots.map { it.type })
        assertArrayEquals(newMk, keyringCrypto.unwrapSecurityKeySlot(keyring.slots.last(), hmacOutput))
        assertNull(viewModel.uiState.value.encryptionKey.newKeyActive)
        assertArrayEquals(ByteArray(32), heldMk)
        assertNull(viewModel.relinkMasterKey)
    }

    @Test
    fun replaceKey_dropsSecurityKeySlotsWhereNoKeyCanConnect() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        every { appLockSecurityManager.isScreenLockMissing() } returns true
        val oldKeyring = keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
        var currentKeyring = keyringCrypto.encode(oldKeyring.copy(slots = oldKeyring.slots + securityKeySlot(fileMk)))
        coEvery { backupKeyStore.keyringJson() } answers { currentKeyring }
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers { currentKeyring = thirdArg() }

        viewModel.onReplaceKeyClick()
        typeShownKey(viewModel)
        viewModel.confirmKeySetup()
        runCurrent()
        viewModel.uiState.first { it.encryptionKey.newKeyActive != null }

        assertTrue(checkNotNull(viewModel.uiState.value.encryptionKey.newKeyActive).slots.isEmpty())
        assertEquals(listOf("recovery"), keyringCrypto.decode(currentKeyring).slots.map { it.type })
    }

    private val activity: Activity = mockk()
    private val prfOutput = ByteArray(32) { 5 }
    private val hmacOutput = ByteArray(32) { 6 }

    private fun securityKeySlot(mk: ByteArray, credentialId: String = "a2V5", aaguid: String? = null) =
        keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", credentialId, "c2FsdA==", now = 3L, aaguid = aaguid)

    private fun passkeySlot(mk: ByteArray, credentialId: String = "Y3JlZA") =
        keyringCrypto.wrapPasskeySlot(mk, prfOutput, "featherline.asterismlabs.io", credentialId, "c2FsdA==", now = 2L)

    // A passkey as Google Password Manager makes it: with its PRF result. Without
    // one (Samsung Pass), Add stops on "One more step".
    private fun createdPasskey(withPrf: Boolean = true) = CreatedPasskey(
        slotId = "00000000-0000-4000-8000-000000000001",
        credentialId = "Y3JlZA",
        prfSalt = ByteArray(32),
        aaguid = SAMSUNG_AAGUID,
        prfOutput = if (withPrf) prfOutput.copyOf() else null,
    )

    private fun stubReplaceKeyring(): MutableList<String> {
        val calls = mutableListOf<String>()
        coEvery { backupKeyStore.replaceKeyring(any()) } coAnswers { calls += firstArg<String>() }
        return calls
    }

    private val fileMk = ByteArray(32) { 3 }
    private val fileRecoveryKey = RecoveryKey.generate()

    // A field this build doesn't model, to prove the adopt is verbatim.
    private val fileKeyringJson = keyringCrypto.encode(
        keyringCrypto.newKeyring(fileMk, fileRecoveryKey, now = 1L)
    ).replaceFirst("{", "{\"futureField\":\"x\",")

    // Records the MK each v4 restore saw: the ViewModel zeroes it right after.
    private fun stubKeyRestore(): MutableList<ByteArray> {
        val calls = mutableListOf<ByteArray>()
        coEvery { backupRestoreService.restoreBackupBytes(any(), any<ByteArray>()) } coAnswers {
            calls += secondArg<ByteArray>().copyOf()
            BackupRestoreOutcome.RESTORED
        }
        return calls
    }

    private suspend fun TestScope.openV4Restore(
        viewModel: BackupSettingsViewModel,
        phoneMk: ByteArray?,
    ): BackupRestoreKeyUiState {
        coEvery { backupRestoreService.peekRestoreKeyring(any()) } returns fileKeyringJson
        coEvery { backupKeyStore.masterKey() } answers { phoneMk?.copyOf() }
        viewModel.setPendingRestoreRequest(mockk(), "backup.hrtbackup", byteArrayOf(4))
        advanceUntilIdle()
        return checkNotNull(viewModel.uiState.value.restoreKey)
    }

    // The unwrap runs on Dispatchers.Default, so wait for its result.
    private suspend fun TestScope.unlock(
        viewModel: BackupSettingsViewModel,
        input: String,
    ): BackupRestoreKeyUiState {
        viewModel.onUnlockInputChanged(RecoveryKey.symbols(input))
        viewModel.unlockBackupRestore()
        advanceUntilIdle()
        return checkNotNull(viewModel.uiState.first { it.restoreKey?.isUnlocking != true }.restoreKey)
    }

    private fun autoBackupRepository() =
        AutoBackupRepository(scheduledBackupStore, backupFolders, backupDevice, repositoryScope)

    private fun createViewModel(
        autoBackupRepository: AutoBackupRepository = autoBackupRepository(),
        isNewBackupOn: Boolean = true,
    ): BackupSettingsViewModel {
        return BackupSettingsViewModel(
            applicationContext = applicationContext,
            backupExportService = backupExportService,
            backupRestoreService = backupRestoreService,
            externalImportService = externalImportService,
            medicationReminderScheduler = medicationReminderScheduler,
            backupKeyStore = backupKeyStore,
            keyringCrypto = keyringCrypto,
            passkeySlots = passkeySlots,
            securityKeySlots = securityKeySlots,
            recoveryKeyPasswordManager = recoveryKeyPasswordManager,
            appLockSecurityManager = appLockSecurityManager,
            backupDevice = backupDevice,
            autoBackupRepository = autoBackupRepository,
            scheduledBackupScheduler = scheduledBackupScheduler,
            scheduledBackupStore = scheduledBackupStore,
            backupFolders = backupFolders,
            newBackupFlag = NewBackupFlag(isNewBackupOn),
            appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 12, 2, 12, 0)),
            appMessages = appMessages,
            appScope = appScope,
        )
    }

    // Records what prepareBackupExport saw: the caller zeroes its MK right after.
    private fun stubPrepare(): MutableList<Pair<ByteArray, String>> {
        val calls = mutableListOf<Pair<ByteArray, String>>()
        coEvery { backupExportService.prepareBackupExport(any(), any(), any()) } coAnswers {
            calls += firstArg<ByteArray>().copyOf() to secondArg<String>()
            preparedBackupExport
        }
        return calls
    }

    // Key setup's keyring (Argon2id) is built on Dispatchers.Default: wait for the export to settle.
    private suspend fun TestScope.awaitExportIdle(viewModel: BackupSettingsViewModel) {
        runCurrent()
        viewModel.uiState.first { !it.isBackupExportInProgress }
        advanceUntilIdle()
    }

    // Flow B: a key on this phone.
    private fun stubStoredKey() {
        coEvery { backupKeyStore.masterKey() } answers { ByteArray(32) { 7 } }
        coEvery { backupKeyStore.keyringJson() } returns "keyring"
    }

    private suspend fun TestScope.startKeySetup(viewModel: BackupSettingsViewModel): BackupKeySetupUiState {
        coEvery { backupKeyStore.masterKey() } returns null
        viewModel.onSetUpClick()
        advanceUntilIdle()
        // The intro comes first, then the key.
        assertTrue(checkNotNull(viewModel.uiState.value.keySetup).isIntroShown)
        viewModel.continueKeySetupIntro()
        runCurrent()
        return checkNotNull(viewModel.uiState.value.keySetup).also { assertFalse(it.isIntroShown) }
    }

    // Records each install: MK (copied, the caller zeroes it), recovery key, keyring.
    private fun stubInstall(): MutableList<Triple<ByteArray, String?, String>> {
        val calls = mutableListOf<Triple<ByteArray, String?, String>>()
        coEvery { backupKeyStore.install(any(), any(), any()) } coAnswers {
            calls += Triple(firstArg<ByteArray>().copyOf(), secondArg(), thirdArg())
        }
        return calls
    }

    // Confirm with the key shown entered, then Choose's password manager row,
    // the one the default stubs offer: the key goes in with its recovery slot.
    // I saved it, then the key that was shown typed or pasted on the Confirm page.
    private fun TestScope.typeShownKey(viewModel: BackupSettingsViewModel) {
        runCurrent()
        viewModel.onKeySavedClick()
        viewModel.onKeyConfirmInputChanged(checkNotNull(viewModel.uiState.value.keySetup).recoveryKey)
    }

    private fun importFixtureText(): String =
        requireNotNull(javaClass.getResource("/import/featherline-export-v8.json")).readText()

    private fun sampleExternalImportPreview(): ExternalImportPreview {
        val parseResult = ExternalImportParseResult(
            sourceApp = ExternalTrackerSourceApp.NOMTF,
            exportVersion = "1",
            exportedAt = "2026-06-14T00:00:00Z",
            medicationDoses = emptyList(),
            labResults = emptyList(),
            warnings = emptyList(),
        )
        return ExternalImportPreview(
            parseResult = parseResult,
            sourceAppLabel = "NoMTF",
            medicationRowsToCreate = 1,
            medicationRowsToUpdate = 0,
            medicationRowsUnchanged = 0,
            labRowsToCreate = 0,
            labRowsToUpdate = 0,
            labRowsUnchanged = 0,
            importedMedicinesToCreate = emptyList(),
            importedMedicinesToReuse = emptyList(),
            warnings = emptyList(),
        )
    }

    private fun sampleExternalImportCommitResult(): ExternalImportCommitResult {
        return ExternalImportCommitResult(
            sourceAppLabel = "NoMTF",
            medicationRowsCreated = 1,
            medicationRowsUpdated = 0,
            medicationRowsUnchanged = 0,
            labRowsCreated = 0,
            labRowsUpdated = 0,
            labRowsUnchanged = 0,
            importedMedicinesCreated = 0,
            importedMedicinesReused = 0,
            warnings = emptyList(),
        )
    }
}

// Samsung Pass ("SAMSUNG" in ASCII): no PRF result at creation, PRF on get.
private const val THIS_DEVICE_ID = "a1b2c3d4"
private const val SAMSUNG_AAGUID = "53414d53-554e-4700-0000-000000000000"
private const val YUBIKEY_5_NFC = "2fc0579f-8113-47ea-b116-bb5a8db9202a"
