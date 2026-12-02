// LoadingIndicator, the spinner of every row and button at work.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.mkx.hrttracker.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.rememberShownAtLeast
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.security.AppAuthenticationPromptEffect
import com.mkx.hrttracker.ui.security.AppLockViewModel
import com.mkx.hrttracker.ui.security.AuthenticationPromptRequest
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.rememberAppLocale
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The key actions' toast, on the Backup page: over a key page
 * a snackbar would sit behind that window.
 */
@Composable
internal fun BackupKeyToastEffect(@StringRes toastRes: Int?, onShown: () -> Unit) {
    val latestContext by rememberUpdatedState(LocalContext.current)
    LaunchedEffect(toastRes) {
        toastRes ?: return@LaunchedEffect
        Toast.makeText(latestContext, toastRes, Toast.LENGTH_SHORT).show()
        onShown()
    }
}

/** The key actions' device credential, on the Backup page or E3. */
@Composable
internal fun BackupKeyCredentialPromptEffect(
    request: AuthenticationPromptRequest?,
    appLockViewModel: AppLockViewModel,
    onAuthenticated: () -> Unit,
    onError: (Int) -> Unit,
) {
    // Below API 30 its PIN screen stops MainActivity: tell the app lock it isn't a leave.
    val promptId = request?.id
    DisposableEffect(promptId) {
        if (promptId != null) {
            appLockViewModel.onOtherPromptStarted()
        }
        onDispose {
            if (promptId != null) {
                appLockViewModel.onOtherPromptEnded(succeeded = false)
            }
        }
    }
    AppAuthenticationPromptEffect(
        request = request,
        onAuthenticated = {
            appLockViewModel.onOtherPromptEnded(succeeded = true)
            onAuthenticated()
        },
        onError = { errorCode ->
            appLockViewModel.onOtherPromptEnded(succeeded = false)
            onError(errorCode)
        },
    )
}

@Composable
fun BackupSettingsScreen(
    onNavigateBack: () -> Unit,
    onPasskeysClick: () -> Unit,
    // Posts a failure to the app's snackbar, led by the error icon; it outlives this page.
    onErrorMessage: (String) -> Unit,
    // The same for something done, led by a check.
    onDoneMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupKeyState by viewModel.backupKeyState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The long-lived LaunchedEffect(viewModel) collectors below never
    // restart, so they read the latest localized context at emit time (see
    // SettingsScreen).
    val latestContext by rememberUpdatedState(context)
    val latestOnErrorMessage by rememberUpdatedState(onErrorMessage)
    val latestOnDoneMessage by rememberUpdatedState(onDoneMessage)
    val activity = LocalActivity.current
    val appLockViewModel: AppLockViewModel = hiltViewModel(
        viewModelStoreOwner = activity as ComponentActivity,
    )
    val coroutineScope = rememberCoroutineScope()
    val pickerResultScope = remember(activity, coroutineScope) {
        (activity as? ComponentActivity)?.lifecycleScope ?: coroutineScope
    }
    val isBackupExportInProgress = uiState.isBackupExportInProgress
    val isBackupRestoreInProgress = uiState.isBackupRestoreInProgress
    val pendingRestoreRequest = uiState.pendingRestoreRequest
    val keySetup = uiState.keySetup
    val encryptionKey = uiState.encryptionKey
    val isBackupFlowPending = uiState.pendingPreparedBackupExport != null || keySetup != null ||
            encryptionKey.setupDone != null || encryptionKey.newKeyActive != null ||
            encryptionKey.passkeyVerify?.isSetup == true
    val isBackupActionBlocked = isBackupExportInProgress || isBackupRestoreInProgress ||
            isBackupFlowPending || uiState.isExternalImportInProgress
    val backupRestoreUnableMessage = stringResource(R.string.settings_backup_restore_unable)
    val externalImportFailedMessage = stringResource(R.string.external_import_failed)

    // Restore runs in viewModelScope so it survives an activity recreate
    // (the restored app locale applies in place, without one). Results come
    // back through this replaying SharedFlow so the new composition still
    // shows the message.
    LaunchedEffect(viewModel) {
        viewModel.backupRestoreEvents.collect { event ->
            // A restore that went through leads with the check, as Backup saved does.
            val post = if (event == BackupRestoreEvent.Success) latestOnDoneMessage else latestOnErrorMessage
            post(latestContext.getString(event.messageRes()))
            viewModel.consumeBackupRestoreEvent()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.externalImportEvents.collect { event ->
            val messageRes = when (event) {
                is ExternalImportEvent.Success -> R.string.external_import_success
                is ExternalImportEvent.Failure -> R.string.external_import_failed
            }
            val post = if (event is ExternalImportEvent.Success) latestOnDoneMessage else latestOnErrorMessage
            post(latestContext.getString(messageRes))
            viewModel.consumeExternalImportEvent()
        }
    }
    BackupKeyToastEffect(encryptionKey.toastRes, viewModel::consumeEncryptionKeyToast)
    val keyMessageRes = encryptionKey.messageRes
    LaunchedEffect(keyMessageRes) {
        keyMessageRes ?: return@LaunchedEffect
        latestOnErrorMessage(latestContext.getString(keyMessageRes))
        viewModel.consumeEncryptionKeyMessage()
    }
    BackupKeyCredentialPromptEffect(
        request = encryptionKey.pendingPrompt,
        appLockViewModel = appLockViewModel,
        onAuthenticated = viewModel::onKeyCredentialAuthenticated,
        onError = viewModel::onKeyCredentialError,
    )
    val keyCreatedLabel = (backupKeyState as? BackupKeyState.Key)?.recoveryCreatedAt?.let { createdAt ->
        stringResource(R.string.settings_backup_recovery_key_created, backupKeyDateLabel(createdAt))
    }
    val passkeyCount = (backupKeyState as? BackupKeyState.Key)?.passkeySlots?.size ?: 0
    val securityKeyCount = (backupKeyState as? BackupKeyState.Key)?.securityKeySlots?.size ?: 0
    val passkeysLabel = listOfNotNull(
        passkeyCount.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.settings_backup_passkeys_count, it, it)
        },
        securityKeyCount.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.settings_backup_security_keys_count, it, it)
        },
    ).joinToString(" · ").ifEmpty { stringResource(R.string.settings_backup_passkeys_none) }
    val securityKeyStatus by viewModel.securityKeyStatus.collectAsStateWithLifecycle()
    val backupDirectoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { directoryUri ->
        viewModel.onBackupDirectoryChosen(directoryUri)
    }
    // The export runs in the ViewModel, so it survives a recreation; its replayed
    // events reach whichever composition is current.
    LaunchedEffect(viewModel) {
        viewModel.backupExportEvents.collect { event ->
            val message = when (event) {
                BackupExportEvent.ChooseDirectory -> try {
                    backupDirectoryLauncher.launch(null)
                    null
                } catch (_: Exception) {
                    viewModel.onBackupDirectoryChosen(null)
                    latestContext.getString(R.string.settings_backup_export_failed)
                }

                // The file name is the snackbar's second line. A hyphen before a digit is no
                // line break, so a name too long for the line broke inside ".hrtbackup"; a
                // zero-width space lets it break before the extension instead.
                is BackupExportEvent.Success ->
                    latestContext.getString(R.string.settings_backup_saved) + "\n" +
                        event.displayName.replace(Regex("""\.(?=[^.]*$)"""), "​.")

                BackupExportEvent.Failure ->
                    latestContext.getString(R.string.settings_backup_export_failed)

                BackupExportEvent.KeyReadFailed ->
                    latestContext.getString(R.string.settings_backup_key_unreadable)
            }
            message?.let(if (event is BackupExportEvent.Success) latestOnDoneMessage else latestOnErrorMessage)
            viewModel.consumeBackupExportEvent()
        }
    }
    val restoreBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { fileUri ->
        if (fileUri == null || isBackupExportInProgress || isBackupRestoreInProgress) {
            return@rememberLauncherForActivityResult
        }
        pickerResultScope.launch {
            viewModel.setBackupRestoreInProgress(true)
            try {
                // Load the file bytes once here (while the picker's read
                // grant is still fresh) and stash them in the pending
                // request. The password step can then decrypt from
                // memory without re-opening the URI — that re-open used
                // to fail intermittently on the first attempt after a
                // fresh install because the temporary SAF grant could
                // lapse before the user finished typing.
                //
                // Resolve the display name before we load the bytes so a
                // failure in that lookup can't strand the encrypted bytes
                // outside the ViewModel's ownership.
                val displayName = resolveDocumentDisplayName(context, fileUri)
                val encryptedBytes = viewModel.loadAndValidateBackupBytes(fileUri)
                var transferredOwnership = false
                try {
                    viewModel.setPendingRestoreRequest(
                        fileUri = fileUri,
                        displayName = displayName,
                        encryptedBytes = encryptedBytes,
                    )
                    transferredOwnership = true
                } finally {
                    if (!transferredOwnership) {
                        encryptedBytes.fill(0)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                latestOnErrorMessage(latestContext.getString(BackupRestoreEvent.Failure(error).messageRes()))
            } finally {
                viewModel.setBackupRestoreInProgress(false)
            }
        }
    }
    // C1 Scan. The library asks for the camera; back returns no contents,
    // which leaves C1 as it was.
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val intent = result.originalIntent
        when {
            // Camera denied, in its dialog or for good: the scanner closes without its own dialog; say why here.
            intent?.getBooleanExtra(Intents.Scan.MISSING_CAMERA_PERMISSION, false) == true ->
                Toast.makeText(latestContext, R.string.settings_backup_scan_no_camera, Toast.LENGTH_SHORT).show()
            intent?.getBooleanExtra(RecoveryKeyScanActivity.EXTRA_CAMERA_FAILED, false) == true ->
                viewModel.onUnlockScanFailed()
            else -> viewModel.onUnlockScanned(result.contents)
        }
    }
    val externalImportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { fileUri ->
        if (
            fileUri == null ||
            isBackupActionBlocked ||
            uiState.isExternalImportInProgress
        ) {
            return@rememberLauncherForActivityResult
        }
        pickerResultScope.launch {
            viewModel.setExternalImportInProgress(true)
            try {
                viewModel.loadExternalImportPreview(fileUri)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // loadExternalImportPreview emits the failure event consumed above,
                // keeping all external-import result messages in one replaying flow.
            } finally {
                viewModel.setExternalImportInProgress(false)
            }
        }
    }

    BackupSettingsScreenContent(
        keyRows = when (backupKeyState) {
            null -> BackupKeyRows.LOADING
            BackupKeyState.NoKey -> BackupKeyRows.NO_KEY
            else -> BackupKeyRows.KEY
        },
        keyCreatedLabel = keyCreatedLabel,
        passkeysLabel = passkeysLabel,
        passkeysTitleRes = backupPasskeysTitleRes(viewModel.addKeyChoice),
        busyRow = when {
            // Backup to file has no spinner: the folder picker opening is its answer.
            isBackupRestoreInProgress -> BackupBusyRow.RESTORE
            uiState.isExternalImportInProgress -> BackupBusyRow.IMPORT
            else -> null
        },
        isBlocked = isBackupActionBlocked,
        onPasskeysClick = {
            if (!isBackupActionBlocked) onPasskeysClick()
        },
        onRecoveryKeyClick = {
            if (!isBackupActionBlocked) viewModel.onShowRecoveryKeyClick()
        },
        onNavigateBack = onNavigateBack,
        onBackupToFileClick = {
            if (!isBackupActionBlocked) {
                viewModel.onBackupToFileClick()
            }
        },
        onSetUpClick = {
            if (!isBackupActionBlocked) viewModel.onSetUpClick()
        },
        onRestoreFromFileClick = {
            if (!isBackupActionBlocked) {
                try {
                    restoreBackupFileLauncher.launch(arrayOf("*/*"))
                } catch (_: Exception) {
                    onErrorMessage(backupRestoreUnableMessage)
                }
            }
        },
        onImportExternalTrackerClick = {
            if (!isBackupActionBlocked && !uiState.isExternalImportInProgress) {
                try {
                    externalImportFileLauncher.launch(EXTERNAL_IMPORT_MIME_TYPES)
                } catch (_: Exception) {
                    onErrorMessage(externalImportFailedMessage)
                }
            }
        },
        modifier = modifier,
    )

    uiState.pendingExternalImportPreview?.let { preview ->
        ExternalImportReviewSheet(
            preview = preview,
            isImporting = uiState.isExternalImportInProgress,
            isFailed = uiState.isExternalImportFailed,
            onDismissRequest = viewModel::clearPendingExternalImportPreview,
            onImportClick = viewModel::requestExternalImport,
        )
    }

    // E4, over the page it was opened from (Unlock or New key active).
    val securityKeySheet: @Composable () -> Unit = {
        encryptionKey.securityKeyPrompt?.let { prompt ->
            BackupSecurityKeySheet(
                status = securityKeyStatus,
                prompt = prompt,
                onSubmitPin = { pin -> activity?.let { viewModel.submitSecurityKeyPin(it, pin) } },
                onCancel = viewModel::cancelSecurityKey,
            )
        }
    }

    // Save to password manager: shown where one can be offered, and kept, dimmed, on the page
    // whose save just found none, with the reason under it.
    val isPasswordManagerMissingOnPage =
        encryptionKey.shownRecoveryKeySaveErrorRes == R.string.settings_backup_password_manager_unavailable
    val passwordManagerActivity = activity.takeIf { uiState.isPasswordManagerOffered || isPasswordManagerMissingOnPage }
    // Null where Credential Manager can't reach one at all; otherwise it stays and
    // answers No saved key found when there is none.
    val useSavedKey: (() -> Unit)? = activity.takeIf { viewModel.isSavedKeyOffered }?.let { { viewModel.useSavedRecoveryKey(it) } }

    // The setup and E2 Replace, in one window from the intro to its last page.
    BackupKeyFlow(
        keySetup = keySetup,
        isPasskeyInProgress = encryptionKey.isPasskeyInProgress,
        setupDone = encryptionKey.setupDone,
        newKeyActive = encryptionKey.newKeyActive,
        passkeyVerify = encryptionKey.passkeyVerify,
        keyCreatedLabel = keyCreatedLabel,
        onIntroContinue = viewModel::continueKeySetupIntro,
        onBack = viewModel::backKeySetup,
        onCancelSetup = viewModel::cancelKeySetup,
        onKeepKey = viewModel::dismissDiscardKeySetup,
        onSaved = viewModel::onKeySavedClick,
        onConfirmInputChange = viewModel::onKeyConfirmInputChanged,
        onConfirm = viewModel::confirmKeySetup,
        onNotNowRequest = viewModel::requestSkipSetupChoice,
        onDismissNotNow = viewModel::dismissSkipSetupChoice,
        onNotNow = viewModel::skipSetupChoice,
        onChoose = { choice ->
            activity?.let {
                when (choice) {
                    SetupChoice.PASSWORD_MANAGER -> viewModel.chooseSetupPasswordManager(it)
                    SetupChoice.PASSKEY -> viewModel.chooseSetupPasskey(it)
                    SetupChoice.SECURITY_KEY -> viewModel.chooseSetupSecurityKey()
                }
            }
        },
        onSetupDone = viewModel::dismissSetupDone,
        onUsePasskey = { activity?.let { viewModel.verifyPasskey(it) } },
        onLeavePasskeyVerify = viewModel::requestLeavePasskeyVerify,
        onStopPasskeyVerify = viewModel::stopPasskeyVerify,
        onDismissLeavePasskeyVerify = viewModel::dismissLeavePasskeyVerify,
        onKeep = { slot -> activity?.let { viewModel.keepSlot(it, slot) } },
        onLeaveNewKeyActive = viewModel::leaveNewKeyActive,
        onConfirmLeave = viewModel::confirmLeaveNewKeyActive,
        onSaveNewKey = { activity?.let { viewModel.saveNewKeyToPasswordManager(it) } },
        onChangePasswordManager = viewModel::onChangePasswordManager,
        onDismissLeave = viewModel::dismissLeaveNewKeyActive,
        overlay = { if (encryptionKey.newKeyActive != null || keySetup?.isChoosing == true) securityKeySheet() },
    )

    encryptionKey.shownRecoveryKey?.let { recoveryKey ->
        BackupRecoveryKeyPage(
            recoveryKey = recoveryKey,
            createdLabel = keyCreatedLabel,
            onDone = viewModel::dismissShownRecoveryKey,
            isSavedToPasswordManager = encryptionKey.isShownRecoveryKeySaved,
            isSaveToPasswordManagerEnabled = uiState.isPasswordManagerOffered,
            saveToPasswordManagerError = encryptionKey.shownRecoveryKeySaveErrorRes?.let { stringResource(it) },
            onSaveToPasswordManager = passwordManagerActivity?.let {
                { viewModel.saveRecoveryKeyToPasswordManager(it) }
            },
            onReplace = viewModel::onReplaceKeyClick,
        )
    }

    uiState.restored?.let { restored ->
        BackupRestoredPage(
            state = restored,
            onAdoptChange = viewModel::onAdoptRestoreKeyChanged,
            onDone = viewModel::finishRestored,
        )
    }

    val restoreKey = uiState.restoreKey
    pendingRestoreRequest?.let { restoreRequest ->
        if (restoreKey == null) {
            BackupRestorePasswordPage(
                displayName = restoreRequest.displayName,
                isInProgress = isBackupRestoreInProgress,
                minimumPasswordLength = MINIMUM_BACKUP_PASSWORD_LENGTH,
                onCancel = viewModel::clearPendingRestoreRequest,
                // Routed through the ViewModel so the restore and its message
                // outlive the activity recreate that the restored app-locale
                // setting triggers. See backupRestoreEvents collector above.
                onRestore = viewModel::requestBackupRestore,
                isWrongPassword = restoreRequest.isWrongPassword,
                onPasswordEdited = viewModel::onRestorePasswordEdited,
                deviceRecords = uiState.restoreDeviceRecords,
            )
            return@let
        }
        val restoreConfirmSheet: @Composable () -> Unit = {
            if (restoreKey.isUnlocked) {
                BackupRestoreConfirmSheet(
                    displayName = restoreRequest.displayName,
                    state = restoreKey,
                    isInProgress = isBackupRestoreInProgress,
                    onRestore = { viewModel.requestBackupRestore() },
                    onCancel = viewModel::dismissRestoreConfirm,
                    deviceRecords = uiState.restoreDeviceRecords,
                )
            }
        }
        if (!restoreKey.needsUnlock) {
            // This device's own key opens the file: the confirm over the main page.
            restoreConfirmSheet()
            return@let
        }
        BackupUnlockPage(
            displayName = restoreRequest.displayName,
            state = restoreKey,
            isRestoring = isBackupRestoreInProgress,
            onInputChange = viewModel::onUnlockInputChanged,
            onUnlock = viewModel::unlockBackupRestore,
            onScan = {
                try {
                    scanLauncher.launch(
                        ScanOptions()
                            .setCaptureActivity(RecoveryKeyScanActivity::class.java)
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setOrientationLocked(false)
                            .setBeepEnabled(false)
                            // The key page draws its code in onSurface: light on dark in a dark theme.
                            .addExtra(Intents.Scan.SCAN_TYPE, Intents.Scan.MIXED_SCAN)
                            .addExtra(Intents.Scan.SHOW_MISSING_CAMERA_PERMISSION_DIALOG, false)
                    )
                } catch (_: Exception) {
                    // No scanner activity: said under the field; Paste and typing remain.
                    viewModel.onUnlockScanFailed()
                }
            },
            onCancel = viewModel::clearPendingRestoreRequest,
            onUsePasskey = { activity?.let(viewModel::unlockBackupRestoreWithPasskey) },
            onUseSecurityKey = viewModel::unlockBackupRestoreWithSecurityKey,
            onUseKeyChoice = viewModel::onUseKeyClick,
            onUseSavedKey = useSavedKey,
            isPasswordManagerMissing = !uiState.isPasswordManagerOffered,
            overlay = {
                if (encryptionKey.isKeyChoiceShown) {
                    BackupKeyChoiceSheet(
                        title = stringResource(R.string.settings_backup_use_passkey_or_security_key),
                        securityKeyDetail = stringResource(R.string.settings_backup_choice_security_key_detail),
                        onPasskey = { activity?.let(viewModel::unlockBackupRestoreWithPasskey) },
                        onSecurityKey = viewModel::unlockBackupRestoreWithSecurityKey,
                        onDismiss = viewModel::dismissKeyChoice,
                    )
                }
                securityKeySheet()
                restoreConfirmSheet()
            },
        )
    }
}

/** The Passkeys & security keys page's title and row: "Passkeys" where security keys can't be added. */
@StringRes
internal fun backupPasskeysTitleRes(addKeyChoice: AddKeyChoice): Int =
    if (addKeyChoice == AddKeyChoice.PASSKEY) R.string.settings_backup_passkeys_only else R.string.settings_backup_passkeys

/** What the Encryption key group shows: rows not read yet, before the first backup, or the key's. */
internal enum class BackupKeyRows { LOADING, NO_KEY, KEY }

/** The row whose work is running: it spins, the others wait. */
internal enum class BackupBusyRow { RESTORE, IMPORT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSettingsScreenContent(
    onNavigateBack: () -> Unit,
    onBackupToFileClick: () -> Unit,
    onRestoreFromFileClick: () -> Unit,
    onImportExternalTrackerClick: () -> Unit,
    modifier: Modifier = Modifier,
    keyRows: BackupKeyRows = BackupKeyRows.KEY,
    keyCreatedLabel: String? = null,
    passkeysLabel: String? = null,
    // The Passkeys & security keys row: "Passkeys" where no security key can talk to this phone.
    @StringRes passkeysTitleRes: Int = R.string.settings_backup_passkeys,
    busyRow: BackupBusyRow? = null,
    // Something runs or a flow is open: every row but [busyRow] waits.
    isBlocked: Boolean = busyRow != null,
    onPasskeysClick: () -> Unit = {},
    onRecoveryKeyClick: () -> Unit = {},
    onSetUpClick: () -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = rememberTopAppBarState()
    )
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                title = {
                    Text(text = stringResource(R.string.settings_backup_restore))
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.navigate_back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding)),
            ) {
                // No key: setting one up comes first, and Back up waits for it.
                val hasNoKey = keyRows == BackupKeyRows.NO_KEY
                if (hasNoKey) {
                    BackupSetUpCard(isBlocked = isBlocked, onSetUp = onSetUpClick)
                }
                HrtSection(title = stringResource(R.string.settings_backup_section_backups), topPadding = false) {
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_backup_to_file),
                            supportingText = stringResource(R.string.settings_backup_set_up_first).takeIf { hasNoKey },
                            painter = painterResource(R.drawable.ic_file_export),
                            accent = !hasNoKey,
                            isBlocked = isBlocked,
                            isUnavailable = hasNoKey,
                            onClick = onBackupToFileClick,
                        )
                    }
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_restore_from_file),
                            painter = painterResource(R.drawable.ic_settings_backup_restore),
                            accent = true,
                            busyLabel = stringResource(R.string.settings_backup_restoring)
                                .takeIf { busyRow == BackupBusyRow.RESTORE },
                            isBlocked = isBlocked,
                            onClick = onRestoreFromFileClick,
                        )
                    }
                }

                // Before the first backup there is no key, and no group for it.
                if (keyRows != BackupKeyRows.NO_KEY) {
                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                    HrtSection(title = stringResource(R.string.settings_backup_encryption_key)) {
                        when (keyRows) {
                            // Not read yet: placeholders, so the key's rows never flash.
                            // As many as the key's rows (Recovery key, Passkeys), each with its line.
                            BackupKeyRows.LOADING -> repeat(2) {
                                item { BackupSkeletonRow(hasSubtitle = true) }
                            }

                            BackupKeyRows.NO_KEY -> Unit

                            BackupKeyRows.KEY -> {
                                item {
                                    BackupActionRow(
                                        title = stringResource(R.string.settings_backup_recovery_key),
                                        supportingText = keyCreatedLabel,
                                        icon = ImageVector.vectorResource(R.drawable.ic_key),
                                        isBlocked = isBlocked,
                                        onClick = onRecoveryKeyClick,
                                    )
                                }
                                item {
                                    BackupActionRow(
                                        title = stringResource(passkeysTitleRes),
                                        supportingText = passkeysLabel,
                                        icon = ImageVector.vectorResource(R.drawable.ic_fingerprint),
                                        isBlocked = isBlocked,
                                        onClick = onPasskeysClick,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_backup_section_import)) {
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_import_external_tracker_json),
                            painter = painterResource(R.drawable.ic_file_download),
                            iconSize = 20.dp,
                            busyLabel = stringResource(R.string.settings_backup_importing)
                                .takeIf { busyRow == BackupBusyRow.IMPORT },
                            isBlocked = isBlocked,
                            onClick = onImportExternalTrackerClick,
                        )
                    }
                }
            }
        }
    }
}

/** No key yet: "Set up encrypted backups", needed once, and its Set up. */
@Composable
private fun BackupSetUpCard(isBlocked: Boolean, onSetUp: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = dimensionResource(R.dimen.padding_large)),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_encrypted),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.settings_backup_set_up_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.settings_backup_set_up_detail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Button(
                // Blocked while something runs: it keeps its look and does nothing.
                onClick = { if (!isBlocked) onSetUp() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.settings_backup_set_up))
            }
        }
    }
}

/**
 * A main-page row. [busyLabel] marks the row at work, with a spinner held for at
 * least a moment. While [isBlocked] (another row at work) it keeps its look and
 * does nothing; only [isUnavailable] (no key yet) looks disabled.
 */
@Composable
private fun BackupActionRow(
    title: String,
    isBlocked: Boolean,
    onClick: () -> Unit,
    supportingText: String? = null,
    icon: ImageVector? = null,
    painter: Painter? = null,
    iconSize: Dp? = null,
    accent: Boolean = false,
    busyLabel: String? = null,
    isUnavailable: Boolean = false,
) {
    val isBusyShown = rememberShownAtLeast(busyLabel != null)
    var shownBusyLabel by remember { mutableStateOf(busyLabel) }
    if (busyLabel != null) shownBusyLabel = busyLabel
    SettingsSegmentedListItem(
        title = title,
        supportingText = supportingText,
        enabled = !isUnavailable,
        onClick = { if (!isBlocked && !isBusyShown) onClick() },
        modifier = Modifier.backupRowDimmed(isUnavailable),
        leadingContent = {
            SettingsLeadingIconSlot(
                icon = icon,
                painter = painter,
                iconSize = iconSize,
                tint = if (accent) MaterialTheme.colorScheme.primary else null,
            )
        },
        // A chevron like the rest of Settings, the spinner in its place while at work.
        trailingContent = {
            if (isBusyShown) {
                val label = shownBusyLabel.orEmpty()
                LoadingIndicator(
                    modifier = Modifier
                        .size(22.dp)
                        .semantics { contentDescription = label },
                )
            } else {
                SettingsChevronTrailingIcon()
            }
        },
    )
}

@Composable
private fun BackupSkeletonRow(hasSubtitle: Boolean) {
    val placeholder = MaterialTheme.colorScheme.surfaceContainerHighest
    EditorSegmentedListItem(modifier = Modifier.clearAndSetSemantics {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(placeholder),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(width = 140.dp, height = 12.dp)
                        .clip(CircleShape)
                        .background(placeholder),
                )
                if (hasSubtitle) {
                    Box(
                        modifier = Modifier
                            .size(width = 96.dp, height = 10.dp)
                            .clip(CircleShape)
                            .background(placeholder),
                    )
                }
            }
        }
    }
}

@Preview(
    name = "Backup Settings Screen · before the first backup",
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Composable
private fun BackupSettingsScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSettingsScreenContent(
            keyRows = BackupKeyRows.NO_KEY,
            onNavigateBack = { },
            onBackupToFileClick = { },
            onRestoreFromFileClick = { },
            onImportExternalTrackerClick = { },
        )
    }
}

@Preview(
    name = "Backup Settings Screen · with key",
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Composable
private fun BackupSettingsScreenWithKeyPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSettingsScreenContent(
            keyCreatedLabel = stringResource(R.string.settings_backup_recovery_key_created, "12 Oct 2026"),
            passkeysLabel = pluralStringResource(R.plurals.settings_backup_passkeys_count, 1, 1),
            onNavigateBack = { },
            onBackupToFileClick = { },
            onRestoreFromFileClick = { },
            onImportExternalTrackerClick = { },
        )
    }
}

@Preview(
    name = "Backup Settings Screen · key not read yet",
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Composable
private fun BackupSettingsScreenLoadingPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSettingsScreenContent(
            keyRows = BackupKeyRows.LOADING,
            onNavigateBack = { },
            onBackupToFileClick = { },
            onRestoreFromFileClick = { },
            onImportExternalTrackerClick = { },
        )
    }
}

@Preview(
    name = "Backup Settings Screen · backing up",
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Composable
private fun BackupSettingsScreenBusyPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSettingsScreenContent(
            keyCreatedLabel = stringResource(R.string.settings_backup_recovery_key_created, "12 Oct 2026"),
            passkeysLabel = pluralStringResource(R.plurals.settings_backup_passkeys_count, 2, 2),
            busyRow = BackupBusyRow.RESTORE,
            onNavigateBack = { },
            onBackupToFileClick = { },
            onRestoreFromFileClick = { },
            onImportExternalTrackerClick = { },
        )
    }
}

/** A key or slot creation date, as the Encryption key rows show it. */
@Composable
internal fun backupKeyDateLabel(createdAt: Long): String {
    val createdDate = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
    return dateLabelFormatter(rememberAppLocale(), LocalDate.now())(createdDate)
}

private const val MINIMUM_BACKUP_PASSWORD_LENGTH = 6
private val EXTERNAL_IMPORT_MIME_TYPES = arrayOf(
    "application/json",
    "text/json",
    "text/plain",
    "*/*",
)

private fun resolveDocumentDisplayName(
    context: Context,
    uri: Uri,
): String? {
    return context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        val nameColumnIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameColumnIndex >= 0 && cursor.moveToFirst()) {
            cursor.getString(nameColumnIndex)
        } else {
            null
        }
    }
}
