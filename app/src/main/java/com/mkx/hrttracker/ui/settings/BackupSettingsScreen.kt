package com.mkx.hrttracker.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.BackupPasswordDialog
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.hideBottomSheet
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSettingsScreen(
    onNavigateBack: () -> Unit,
    onPasskeysClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupKeyState by viewModel.backupKeyState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The long-lived LaunchedEffect(viewModel) toast collectors below never
    // restart, so they read the latest localized context at emit time (see
    // SettingsScreen).
    val latestContext by rememberUpdatedState(context)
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
    val isBackupFlowPending = uiState.pendingPreparedBackupExport != null || keySetup != null ||
            uiState.encryptionKey.isPasskeyOfferShown
    val backupRestoreUnableMessage = stringResource(R.string.settings_backup_restore_unable)
    val externalImportFailedMessage = stringResource(R.string.external_import_failed)
    val isBackupActionBlocked = isBackupExportInProgress || isBackupRestoreInProgress ||
            isBackupFlowPending || uiState.isExternalImportInProgress
    val externalImportReviewSheetState =
        rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Restore runs in viewModelScope so it survives an activity recreate
    // (the restored app locale applies in place, without one). Results come
    // back through this replaying SharedFlow so the new composition still
    // shows the toast.
    LaunchedEffect(viewModel) {
        viewModel.backupRestoreEvents.collect { event ->
            Toast.makeText(
                latestContext,
                latestContext.getString(event.messageRes()),
                Toast.LENGTH_SHORT,
            ).show()
            viewModel.consumeBackupRestoreEvent()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.externalImportEvents.collect { event ->
            val messageRes = when (event) {
                is ExternalImportEvent.Success -> R.string.external_import_success
                is ExternalImportEvent.Failure -> R.string.external_import_failed
            }
            Toast.makeText(
                latestContext,
                latestContext.getString(messageRes),
                Toast.LENGTH_SHORT,
            ).show()
            viewModel.consumeExternalImportEvent()
        }
    }
    val keyMessageRes = uiState.encryptionKey.messageRes
    LaunchedEffect(keyMessageRes) {
        keyMessageRes ?: return@LaunchedEffect
        Toast.makeText(latestContext, latestContext.getString(keyMessageRes), Toast.LENGTH_LONG).show()
        viewModel.consumeEncryptionKeyMessage()
    }
    BackupKeyCredentialPromptEffect(
        request = uiState.encryptionKey.pendingPrompt,
        appLockViewModel = appLockViewModel,
        onAuthenticated = viewModel::onKeyCredentialAuthenticated,
        onError = viewModel::onKeyCredentialError,
    )
    var isReplaceKeyDialogShown by rememberSaveable { mutableStateOf(false) }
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

                is BackupExportEvent.Success -> latestContext.getString(
                    R.string.settings_backup_export_success,
                    event.displayName,
                )

                BackupExportEvent.Failure ->
                    latestContext.getString(R.string.settings_backup_export_failed)

                BackupExportEvent.KeyReadFailed ->
                    latestContext.getString(R.string.settings_backup_key_unreadable)
            }
            message?.let { Toast.makeText(latestContext, it, Toast.LENGTH_SHORT).show() }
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
                // request. The password dialog can then decrypt from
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
                Toast.makeText(
                    context,
                    latestContext.getString(BackupRestoreEvent.Failure(error).messageRes()),
                    Toast.LENGTH_SHORT
                ).show()
            } finally {
                viewModel.setBackupRestoreInProgress(false)
            }
        }
    }
    // C1 Scan. The library asks for the camera; a denial or back returns no
    // contents, which leaves C1 as it was.
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        viewModel.onUnlockScanned(result.contents)
    }
    val scanPrompt = stringResource(R.string.settings_backup_key_scan_prompt)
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
                // keeping all external-import result toasts in one replaying flow.
            } finally {
                viewModel.setExternalImportInProgress(false)
            }
        }
    }

    BackupSettingsScreenContent(
        showNoKeyFooter = backupKeyState == BackupKeyState.NoKey,
        showEncryptionKeyGroup = backupKeyState is BackupKeyState.Key,
        keyCreatedLabel = keyCreatedLabel,
        passkeysLabel = passkeysLabel,
        onPasskeysClick = {
            if (!isBackupActionBlocked) onPasskeysClick()
        },
        onRecoveryKeyClick = {
            if (!isBackupActionBlocked) viewModel.onShowRecoveryKeyClick()
        },
        onReplaceKeyClick = {
            if (!isBackupActionBlocked) isReplaceKeyDialogShown = true
        },
        onNavigateBack = onNavigateBack,
        onBackupToFileClick = {
            if (!isBackupActionBlocked) {
                viewModel.onBackupToFileClick()
            }
        },
        onRestoreFromFileClick = {
            if (!isBackupActionBlocked) {
                try {
                    restoreBackupFileLauncher.launch(arrayOf("*/*"))
                } catch (_: Exception) {
                    Toast.makeText(
                        context,
                        backupRestoreUnableMessage,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        },
        onImportExternalTrackerClick = {
            if (!isBackupActionBlocked && !uiState.isExternalImportInProgress) {
                try {
                    externalImportFileLauncher.launch(EXTERNAL_IMPORT_MIME_TYPES)
                } catch (_: Exception) {
                    Toast.makeText(
                        context,
                        externalImportFailedMessage,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        modifier = modifier,
    )

    uiState.pendingExternalImportPreview?.let { preview ->
        ExternalImportReviewSheet(
            preview = preview,
            isImporting = uiState.isExternalImportInProgress,
            sheetState = externalImportReviewSheetState,
            onDismissRequest = {
                hideBottomSheet(coroutineScope, externalImportReviewSheetState) {
                    viewModel.clearPendingExternalImportPreview()
                }
            },
            onImportClick = {
                viewModel.requestExternalImport()
            },
        )
    }

    keySetup?.let { setup ->
        BackupKeySetupDialog(
            state = setup,
            isInProgress = isBackupExportInProgress,
            onCancel = viewModel::cancelKeySetup,
            onSaved = {
                if (setup.isReplace) {
                    viewModel.confirmReplaceKey()
                } else {
                    viewModel.confirmKeySetup()
                }
            },
        )
    }

    if (uiState.encryptionKey.isPasskeyOfferShown) {
        BackupPasskeyOfferDialog(
            isInProgress = uiState.encryptionKey.isPasskeyInProgress,
            onNotNow = viewModel::declinePasskeyOffer,
            onAdd = { activity?.let { coroutineScope.launch { viewModel.acceptPasskeyOffer(it) } } },
        )
    }

    if (isReplaceKeyDialogShown) {
        BackupReplaceKeyDialog(
            onReplace = {
                isReplaceKeyDialogShown = false
                viewModel.onReplaceKeyClick()
            },
            onCancel = { isReplaceKeyDialogShown = false },
        )
    }

    uiState.encryptionKey.shownRecoveryKey?.let { recoveryKey ->
        BackupRecoveryKeyDialog(
            recoveryKey = recoveryKey,
            createdLabel = keyCreatedLabel,
            onDone = viewModel::dismissShownRecoveryKey,
        )
    }

    uiState.encryptionKey.relinkSlot?.let { slot ->
        BackupRelinkSlotDialog(
            addedLabel = backupKeyDateLabel(slot.createdAt),
            isSecurityKey = slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY,
            isInProgress = uiState.encryptionKey.isPasskeyInProgress,
            onLink = { activity?.let(viewModel::linkSlot) },
            onSkip = viewModel::skipSlotLink,
        )
    }

    if (uiState.encryptionKey.isNewKeyActive) {
        BackupNewKeyActiveDialog(
            onBackUpNow = {
                viewModel.dismissNewKeyActive()
                viewModel.onBackupToFileClick()
            },
            onDone = viewModel::dismissNewKeyActive,
        )
    }

    // E4, for C1 and re-link.
    uiState.encryptionKey.securityKeyPrompt?.let { prompt ->
        BackupSecurityKeySheet(
            status = securityKeyStatus,
            prompt = prompt,
            onSubmitPin = { pin -> activity?.let { viewModel.submitSecurityKeyPin(it, pin) } },
            onCancel = viewModel::cancelSecurityKey,
        )
    }

    val restoreKey = uiState.restoreKey
    pendingRestoreRequest?.let { restoreRequest ->
        if (restoreKey != null) {
            if (restoreKey.isUnlocked) {
                BackupRestoreConfirmDialog(
                    displayName = restoreRequest.displayName,
                    state = restoreKey,
                    isInProgress = isBackupRestoreInProgress,
                    onAdoptChange = viewModel::onAdoptRestoreKeyChanged,
                    onRestore = { viewModel.requestBackupRestore() },
                    onCancel = viewModel::clearPendingRestoreRequest,
                )
            } else {
                BackupUnlockDialog(
                    displayName = restoreRequest.displayName,
                    state = restoreKey,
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
                                    .setPrompt(scanPrompt)
                            )
                        } catch (_: Exception) {
                            // ponytail: no scanner activity; Paste and typing remain.
                        }
                    },
                    onCancel = viewModel::clearPendingRestoreRequest,
                    onUsePasskey = { activity?.let(viewModel::unlockBackupRestoreWithPasskey) },
                    onUseSecurityKey = viewModel::unlockBackupRestoreWithSecurityKey,
                    onUseKeyChoice = viewModel::onUseKeyClick,
                )
                if (uiState.encryptionKey.isKeyChoiceShown) {
                    BackupKeyChoiceSheet(
                        title = stringResource(R.string.settings_backup_use_passkey_or_security_key),
                        onPasskey = { activity?.let(viewModel::unlockBackupRestoreWithPasskey) },
                        onSecurityKey = viewModel::unlockBackupRestoreWithSecurityKey,
                        onDismiss = viewModel::dismissKeyChoice,
                    )
                }
            }
            return@let
        }
        val restorePasswordMessage = if (restoreRequest.displayName != null) {
            stringResource(
                R.string.settings_backup_restore_password_message_with_name,
                restoreRequest.displayName,
            )
        } else {
            stringResource(R.string.settings_backup_restore_password_message)
        }
        BackupPasswordDialog(
            title = stringResource(R.string.settings_backup_restore_confirm_title),
            message = restorePasswordMessage,
            confirmLabel = stringResource(R.string.settings_backup_restore_confirm),
            passwordLabel = stringResource(R.string.settings_backup_password_label),
            isInProgress = isBackupRestoreInProgress,
            minimumPasswordLength = MINIMUM_BACKUP_PASSWORD_LENGTH,
            onDismiss = {
                viewModel.clearPendingRestoreRequest()
            },
            onConfirm = { password ->
                // Routed through the ViewModel so the restore + result toast
                // outlive the activity recreate that the restored app-locale
                // setting triggers. See backupRestoreEvents collector above.
                viewModel.requestBackupRestore(password)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSettingsScreenContent(
    onNavigateBack: () -> Unit,
    onBackupToFileClick: () -> Unit,
    onRestoreFromFileClick: () -> Unit,
    onImportExternalTrackerClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Null key state (not read yet) hides it, so it never flashes at Key.
    showNoKeyFooter: Boolean = false,
    // Key state only; null (not read yet) hides it too.
    showEncryptionKeyGroup: Boolean = false,
    keyCreatedLabel: String? = null,
    passkeysLabel: String? = null,
    onPasskeysClick: () -> Unit = {},
    onRecoveryKeyClick: () -> Unit = {},
    onReplaceKeyClick: () -> Unit = {},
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
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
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
                HrtSection(
                    title = stringResource(R.string.settings_backup_file),
                    topPadding = false
                ) {
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_backup_to_file),
                            onClick = onBackupToFileClick,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_file_export)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }

                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_restore_from_file),
                            onClick = onRestoreFromFileClick,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_settings_backup_restore)
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }
                }
                if (showNoKeyFooter) {
                    Text(
                        text = stringResource(R.string.settings_backup_file_no_key_footer),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = dimensionResource(R.dimen.padding_medium),
                            end = dimensionResource(R.dimen.padding_medium),
                            top = 10.dp,
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                if (showEncryptionKeyGroup) {
                    HrtSection(title = stringResource(R.string.settings_backup_encryption_key)) {
                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_backup_recovery_key),
                                supportingText = keyCreatedLabel,
                                onClick = onRecoveryKeyClick,
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        icon = Icons.Outlined.Key
                                    )
                                },
                                trailingContent = {
                                    SettingsChevronTrailingIcon()
                                }
                            )
                        }

                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_backup_passkeys),
                                supportingText = passkeysLabel,
                                onClick = onPasskeysClick,
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        icon = Icons.Outlined.Fingerprint
                                    )
                                },
                                trailingContent = {
                                    SettingsChevronTrailingIcon()
                                }
                            )
                        }

                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_backup_replace_key),
                                onClick = onReplaceKeyClick,
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        icon = Icons.Rounded.Autorenew
                                    )
                                },
                                trailingContent = {
                                    SettingsChevronTrailingIcon()
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                }

                HrtSection(title = stringResource(R.string.settings_backup_import)) {
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(R.string.settings_import_external_tracker_json),
                            onClick = onImportExternalTrackerClick,
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(R.drawable.ic_download),
                                    iconSize = 20.dp
                                )
                            },
                            trailingContent = {
                                SettingsChevronTrailingIcon()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Preview(
    name = "Backup Settings Screen",
    showBackground = true,
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun BackupSettingsScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSettingsScreenContent(
            showNoKeyFooter = true,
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
    widthDp = 420,
    heightDp = 920
)
@Composable
private fun BackupSettingsScreenWithKeyPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSettingsScreenContent(
            showEncryptionKeyGroup = true,
            keyCreatedLabel = stringResource(R.string.settings_backup_recovery_key_created, "12 Oct 2026"),
            passkeysLabel = pluralStringResource(R.plurals.settings_backup_passkeys_count, 1, 1),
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
