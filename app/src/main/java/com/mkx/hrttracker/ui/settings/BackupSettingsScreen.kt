// LoadingIndicator, the spinner of every row and button at work.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import android.content.Context
import android.content.Intent
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.BackUpNowStatus
import com.mkx.hrttracker.data.backup.BackupExportService
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.data.backup.BackupRestoreOutcome
import com.mkx.hrttracker.data.importer.ImportFailure
import com.mkx.hrttracker.data.importer.ImportSource
import com.mkx.hrttracker.data.importer.importFailureOf
import com.mkx.hrttracker.data.backup.OpenBackupFolder
import com.mkx.hrttracker.data.backup.ScheduledBackupError
import com.mkx.hrttracker.data.backup.internalStorageRootUri
import com.mkx.hrttracker.data.backup.showsBackupCheck
import com.mkx.hrttracker.data.backup.isScheduledBackupStale
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.CheckPermissionsSheet
import com.mkx.hrttracker.ui.components.SplitSwitchListItem
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.HrtSheetHost
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.STATUS_LINE_MIN_MILLIS
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.rememberShownAfter
import com.mkx.hrttracker.ui.components.rememberShownAtLeast
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.security.AppAuthenticationPromptEffect
import com.mkx.hrttracker.ui.security.AppLockViewModel
import com.mkx.hrttracker.ui.security.AuthenticationPromptRequest
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.AppTimeSnapshot
import com.mkx.hrttracker.util.SLOW_IO_SHEET_DELAY_MILLIS
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.rememberAppLocale
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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

@Composable
fun BackupSettingsScreen(
    onNavigateBack: () -> Unit,
    onPasskeysClick: () -> Unit,
    onBackupsClick: () -> Unit,
    // Information with no icon, as Automatic backup turned off.
    onInfoMessage: (String) -> Unit,
    // Posts a failure to the app's snackbar, led by the error icon; it outlives this page.
    onErrorMessage: (String) -> Unit,
    // The same for something done, led by a check.
    onDoneMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupKeyState by viewModel.backupKeyState.collectAsStateWithLifecycle()
    val backupKeyReadFailed by viewModel.backupKeyReadFailed.collectAsStateWithLifecycle()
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
    val isBackupExportInProgress = uiState.isBackupExportInProgress
    val isBackupRestoreInProgress = uiState.isBackupRestoreInProgress
    val pendingRestoreRequest = uiState.pendingRestoreRequest
    val keySetup = uiState.keySetup
    val encryptionKey = uiState.encryptionKey
    val isBackupFlowPending = uiState.pendingPreparedBackupExport != null || keySetup != null ||
            uiState.isBackupPasswordShown ||
            encryptionKey.setupDone != null || encryptionKey.newKeyActive != null ||
            encryptionKey.passkeyVerify?.isSetup == true
    val isBackupActionBlocked = isBackupExportInProgress || isBackupRestoreInProgress ||
            isBackupFlowPending || uiState.isExternalImportInProgress ||
            uiState.jsonExport != null
    // A picked folder or file still being read or written after a second gets its sheet, with
    // Cancel; it stays at least a moment, and the last one's words stay with it meanwhile.
    val slowIo = uiState.slowIo
    var shownSlowIo by remember { mutableStateOf(slowIo) }
    if (slowIo != null) shownSlowIo = slowIo
    // Closed by the user: gone once it has slid away, not held for its moment. Cancelled at
    // the tap, the work ends at once, so it is kept meanwhile ([isSlowIoSheetClosing]).
    var isSlowIoSheetClosed by remember { mutableStateOf(false) }
    var isSlowIoSheetClosing by remember { mutableStateOf(false) }
    LaunchedEffect(slowIo != null) {
        if (slowIo != null) {
            isSlowIoSheetClosed = false
            isSlowIoSheetClosing = false
        }
    }
    val isSlowIoSheetShown = !isSlowIoSheetClosed && (
        isSlowIoSheetClosing || rememberShownAtLeast(rememberShownAfter(slowIo != null, SLOW_IO_SHEET_DELAY_MILLIS))
    )
    // Work that runs with no window over the page: a backup or JSON export being prepared or
    // written, a picked file being read, a restore under its confirm sheet, the key kept after one. Back, the top
    // bar's arrow and deep links wait for it, as they do under the flow's full-screen pages,
    // until the slow sheet is up: closing that cancels. Only flags a finally block clears: the
    // open system picker and the device credential prompt end on a system callback.
    NavigationLockEffect(
        active = (isBackupExportInProgress || isBackupRestoreInProgress || uiState.isExternalImportInProgress ||
                uiState.jsonExport == JsonExportStep.WRITING) && !isSlowIoSheetShown,
    )
    if (isSlowIoSheetShown) {
        shownSlowIo?.let { shown ->
            BackupSlowIoSheet(
                slowIo = shown,
                onCancel = {
                    isSlowIoSheetClosing = true
                    viewModel.cancelSlowIo()
                },
                onClosed = {
                    // Not a newer read's sheet: its start cleared the flag.
                    if (isSlowIoSheetClosing) {
                        isSlowIoSheetClosing = false
                        isSlowIoSheetClosed = true
                    }
                },
            )
        }
    }
    val backupRestoreUnableMessage = stringResource(R.string.settings_backup_restore_unable)
    val externalImportFailedMessage = stringResource(R.string.external_import_failed)

    LaunchedEffect(viewModel) {
        viewModel.externalImportEvents.collect { event ->
            val context = latestContext
            val (message, isDone) = when (event) {
                is ExternalImportEvent.Success -> context.getString(R.string.external_import_success) to true
                // A Featherline import is a restore: its follow-ups can fail as a restore's do.
                is ExternalImportEvent.FeatherlineImported -> when (event.outcome) {
                    BackupRestoreOutcome.RESTORED -> context.getString(R.string.external_import_success) to true
                    BackupRestoreOutcome.FOLLOW_UP_FAILED ->
                        context.getString(BackupRestoreEvent.FollowUpFailed.messageRes()) to false
                }
                is ExternalImportEvent.Failure -> externalImportFailureMessage(context, event) to false
            }
            (if (isDone) latestOnDoneMessage else latestOnErrorMessage)(message)
            viewModel.consumeExternalImportEvent()
        }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onPageStart()
        onStopOrDispose { }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onSecurityKeyWaitStopped() }
    val keyMessageRes = encryptionKey.messageRes
    // Confirm's or Not now's install, as their button holds it: a fast failure's message
    // comes as the button comes back, not before. A Choose row's has no hold.
    val isInstallHeld = rememberShownAtLeast(keySetup?.let { it.isInstalling && it.busyChoice == null } == true)
    LaunchedEffect(keyMessageRes, isInstallHeld) {
        keyMessageRes ?: return@LaunchedEffect
        if (isInstallHeld) return@LaunchedEffect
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
    // The key's ID alone: the name its password manager entry carries. The Recovery key row shows it,
    // the Recovery key page before the date.
    val keyIdLabel = (backupKeyState as? BackupKeyState.Key)?.recoveryKeyId
    val keyPageLabel = listOfNotNull(keyIdLabel, keyCreatedLabel).joinToString(" · ").ifEmpty { null }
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
    val autoBackup by viewModel.autoBackup.collectAsStateWithLifecycle()
    val timeSnapshot by viewModel.timeSnapshot.collectAsStateWithLifecycle()
    val backUpNowStatus by viewModel.backUpNowStatus.collectAsStateWithLifecycle()
    // Leaving the page ends what Back up now's line says about its run.
    DisposableEffect(viewModel) {
        onDispose { viewModel.clearBackUpNowStatus() }
    }
    val autoBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = OpenBackupFolder()
    ) { folderUri ->
        // Cancelled: the switch stays off.
        viewModel.onAutoBackupFolderChosen(folderUri)
    }
    // Read again on each return: the folder may have changed in Files, the exemption in Settings.
    var isBatteryOptimizationExempt by remember { mutableStateOf(true) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAutoBackup()
        viewModel.retryBackupKeyRead()
        isBatteryOptimizationExempt = context.isIgnoringBatteryOptimizations()
        onPauseOrDispose {}
    }
    val autoBackupMessageRes = autoBackup.messageRes
    LaunchedEffect(autoBackupMessageRes) {
        autoBackupMessageRes ?: return@LaunchedEffect
        latestOnErrorMessage(latestContext.getString(autoBackupMessageRes))
        viewModel.consumeAutoBackupMessage()
    }
    val autoBackupTurnedOffMessage = stringResource(R.string.settings_backup_auto_turned_off)
    val autoBackupFolderErrorMessage = stringResource(R.string.settings_backup_auto_error_folder)
    // A save dialog, not a folder picker: it can save straight into Downloads, which Android
    // lets no app pick as a folder, and it asks for no access to a folder's other files.
    val backupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupExportService.BACKUP_MIME_TYPE)
    ) { fileUri ->
        viewModel.onBackupFileChosen(fileUri)
    }
    val exportJsonFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PLAIN_EXPORT_MIME_TYPE)
    ) { fileUri ->
        // Cancelled: nothing is said.
        viewModel.onExportJsonFileChosen(fileUri)
    }
    // The export runs in the ViewModel, so it survives a recreation; its replayed
    // events reach whichever composition is current.
    LaunchedEffect(viewModel) {
        viewModel.backupExportEvents.collect { event ->
            val message = when (event) {
                is BackupExportEvent.ChooseBackupFile -> try {
                    backupFileLauncher.launch(event.fileName)
                    null
                } catch (_: Exception) {
                    viewModel.onBackupFileChosen(null)
                    latestContext.getString(R.string.settings_backup_export_failed)
                }

                // The save dialog's document says nothing reliable about its folder, so none
                // is named, here or for the JSON export below.
                BackupExportEvent.Success ->
                    latestContext.getString(R.string.settings_backup_saved)

                BackupExportEvent.Failure ->
                    latestContext.getString(R.string.settings_backup_export_failed)

                BackupExportEvent.KeyReadFailed ->
                    latestContext.getString(R.string.settings_backup_key_unreadable)

                is BackupExportEvent.ChooseJsonFile -> try {
                    exportJsonFileLauncher.launch(event.fileName)
                    null
                } catch (_: Exception) {
                    latestContext.getString(R.string.settings_backup_export_json_failed)
                }

                BackupExportEvent.JsonSaved ->
                    latestContext.getString(R.string.settings_backup_export_json_done)

                BackupExportEvent.JsonFailure ->
                    latestContext.getString(R.string.settings_backup_export_json_failed)

                // Picked in the save dialog, and left as it was: the user names a new file.
                BackupExportEvent.FileExists ->
                    latestContext.getString(R.string.settings_backup_file_exists)
            }
            val isDone = event is BackupExportEvent.Success || event is BackupExportEvent.JsonSaved
            message?.let(if (isDone) latestOnDoneMessage else latestOnErrorMessage)
            viewModel.consumeBackupExportEvent()
        }
    }
    val restoreBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { fileUri ->
        if (fileUri == null || isBackupExportInProgress || isBackupRestoreInProgress) {
            return@rememberLauncherForActivityResult
        }
        viewModel.openRestoreFile(fileUri)
    }
    // Import external data: the source is picked first, and kept across the file picker.
    var showImportSource by rememberSaveable { mutableStateOf(false) }
    var importSource by rememberSaveable { mutableStateOf<ImportSource?>(null) }
    val externalImportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { fileUri ->
        val source = importSource
        importSource = null
        if (
            fileUri == null ||
            source == null ||
            isBackupActionBlocked ||
            uiState.isExternalImportInProgress
        ) {
            return@rememberLauncherForActivityResult
        }
        viewModel.openExternalImportFile(fileUri, source)
    }

    BackupSettingsScreenContent(
        keyRows = when (backupKeyState) {
            null -> BackupKeyRows.LOADING
            // Lost for good: Set up again, as with no key.
            BackupKeyState.NoKey, BackupKeyState.Lost -> BackupKeyRows.NO_KEY
            is BackupKeyState.Key -> BackupKeyRows.KEY
        },
        keyIdLabel = keyIdLabel,
        passkeysLabel = passkeysLabel,
        passkeysTitleRes = backupPasskeysTitleRes(viewModel.addKeyChoice),
        // Where neither kind works on this phone, only for keys kept from another one.
        isPasskeysRowShown = viewModel.addKeyChoice != null || passkeyCount + securityKeyCount > 0,
        isBlocked = isBackupActionBlocked,
        autoBackup = autoBackupRows(autoBackup, backUpNowStatus, isBatteryOptimizationExempt, timeSnapshot.instant()),
        // A key read that failed isn't waited for: Restore from file needs no key on this device.
        isLoading = viewModel.isNewBackupOn && ((backupKeyState == null && !backupKeyReadFailed) || !autoBackup.isLoaded),
        isNewBackupOn = viewModel.isNewBackupOn,
        onAutoBackupChange = { on ->
            if (isBackupActionBlocked) return@BackupSettingsScreenContent
            if (on) {
                try {
                    autoBackupFolderLauncher.launch(internalStorageRootUri())
                } catch (_: Exception) {
                    onErrorMessage(autoBackupFolderErrorMessage)
                }
            } else {
                viewModel.turnOffAutoBackup()
                onInfoMessage(autoBackupTurnedOffMessage)
            }
        },
        onBackUpNowClick = { if (!isBackupActionBlocked) viewModel.backUpNow() },
        onBackupsClick = { if (!isBackupActionBlocked) onBackupsClick() },
        onDismissChecks = viewModel::dismissChecks,
        onBackgroundActivityClick = {
            try {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                // No such screen on this phone: the row stays, and the catch-up on app open still runs.
            }
        },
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
        onExportJsonClick = { if (!isBackupActionBlocked) viewModel.onExportJsonClick() },
        onImportExternalTrackerClick = {
            if (!isBackupActionBlocked && !uiState.isExternalImportInProgress) showImportSource = true
        },
        modifier = modifier,
    )

    if (showImportSource) {
        ImportSourceSheet(
            onPick = { source ->
                showImportSource = false
                importSource = source
                try {
                    externalImportFileLauncher.launch(EXTERNAL_IMPORT_MIME_TYPES)
                } catch (_: Exception) {
                    importSource = null
                    onErrorMessage(externalImportFailedMessage)
                }
            },
            onDismiss = { showImportSource = false },
        )
    }

    if (uiState.jsonExport == JsonExportStep.CONFIRM) {
        ExportJsonConfirmSheet(
            onExport = viewModel::confirmExportJson,
            onCancel = viewModel::dismissExportJson,
        )
    }

    // Each import's sheet slides away as it was, still importing: the import's end clears it.
    HrtSheetHost(uiState.pendingFeatherlineImport?.let { it to uiState.isExternalImportInProgress }) { (pending, isImporting) ->
        FeatherlineImportConfirmSheet(
            displayName = pending.displayName,
            isInProgress = isImporting,
            onImport = viewModel::requestFeatherlineImport,
            onCancel = viewModel::dismissFeatherlineImport,
        )
    }

    HrtSheetHost(uiState.pendingExternalImportPreview?.let { it to uiState.isExternalImportInProgress }) { (preview, isImporting) ->
        ExternalImportReviewSheet(
            preview = preview,
            isImporting = isImporting,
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

    // Before the flow, whose Replace intro opens over this page: a recreated activity shows
    // them again in this order. While it closes, as it was: Done clears the key and what was said of its save together.
    BackupWindow(encryptionKey.takeIf { it.shownRecoveryKey != null }) { shown ->
        // Save to password manager: shown where one can be offered, and kept, dimmed, on the page
        // whose save just found none.
        val passwordManagerActivity = activity.takeIf {
            uiState.isPasswordManagerOffered || shown.isShownRecoveryKeyPasswordManagerMissing
        }
        BackupRecoveryKeyPage(
            recoveryKey = checkNotNull(shown.shownRecoveryKey),
            createdLabel = keyPageLabel,
            onDone = viewModel::dismissShownRecoveryKey,
            isSavedToPasswordManager = shown.isShownRecoveryKeySaved,
            isSaveToPasswordManagerEnabled = uiState.isPasswordManagerOffered,
            onSaveToPasswordManager = passwordManagerActivity?.let {
                { viewModel.saveRecoveryKeyToPasswordManager(it) }
            },
            onReplace = viewModel::onReplaceKeyClick,
        )
    }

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
        onConfirmPasteEmpty = {
            latestOnErrorMessage(latestContext.getString(R.string.settings_backup_key_clipboard_empty))
        },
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
        isAutoBackupOn = autoBackup.isOn,
        addKeyChoice = viewModel.addKeyChoice,
        onDismissLeave = viewModel::dismissLeaveNewKeyActive,
        onRenameSetupKey = viewModel::onRenameSlotClick,
        overlay = {
            if (encryptionKey.newKeyActive != null || keySetup?.isChoosing == true) securityKeySheet()
            // Setup done's edit button; the Passkeys page shows its own.
            if (encryptionKey.setupDone != null) encryptionKey.renameSlot?.let { slot ->
                BackupRenameSlotSheet(slot = slot, onSave = viewModel::confirmRenameSlot, onCancel = viewModel::dismissRenameSlot)
            }
        },
    )

    // Closes as it was, still encrypting.
    BackupWindow(isBackupExportInProgress.takeIf { uiState.isBackupPasswordShown }) { isInProgress ->
        BackupPasswordPage(
            isInProgress = isInProgress,
            minimumPasswordLength = MINIMUM_BACKUP_PASSWORD_LENGTH,
            onContinue = viewModel::confirmBackupPassword,
            onCancel = viewModel::dismissBackupPassword,
        )
    }

    BackupRestorePages(
        viewModel = viewModel,
        onErrorMessage = onErrorMessage,
        onDoneMessage = onDoneMessage,
    )
}

/**
 * The restore once a file is chosen, from the main page or a row of the Manage
 * backups page: Unlock (or the v2/v3 password page), the confirm sheet, "Backup restored",
 * and the restore's message.
 */
@Composable
internal fun BackupRestorePages(
    viewModel: BackupSettingsViewModel,
    onErrorMessage: (String) -> Unit,
    onDoneMessage: (String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestContext by rememberUpdatedState(LocalContext.current)
    val latestOnErrorMessage by rememberUpdatedState(onErrorMessage)
    val latestOnDoneMessage by rememberUpdatedState(onDoneMessage)
    val activity = LocalActivity.current
    val encryptionKey = uiState.encryptionKey
    val isBackupRestoreInProgress = uiState.isBackupRestoreInProgress
    val pendingRestoreRequest = uiState.pendingRestoreRequest
    val securityKeyStatus by viewModel.securityKeyStatus.collectAsStateWithLifecycle()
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
    // C1 Scan. The library asks for the camera; back returns no contents,
    // which leaves C1 as it was. No scan at all is the snackbar's, over Unlock.
    val onScanFailed = { latestOnErrorMessage(latestContext.getString(R.string.settings_backup_scan_failed)) }
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val intent = result.originalIntent
        when {
            // Camera denied, in its dialog or for good: the scanner closes without its own dialog; the
            // snackbar over Unlock says why.
            intent?.getBooleanExtra(Intents.Scan.MISSING_CAMERA_PERMISSION, false) == true ->
                latestOnErrorMessage(latestContext.getString(R.string.settings_backup_scan_no_camera))
            intent?.getBooleanExtra(RecoveryKeyScanActivity.EXTRA_CAMERA_FAILED, false) == true ->
                onScanFailed()
            else -> viewModel.onUnlockScanned(result.contents)
        }
    }
    // E4, over Unlock.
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
    // Null where Credential Manager can't reach one at all; otherwise it stays and
    // answers No saved key found when there is none.
    val useSavedKey: (() -> Unit)? = activity.takeIf { viewModel.isSavedKeyOffered }?.let { { viewModel.useSavedRecoveryKey(it) } }

    BackupWindow(Unit.takeIf { uiState.isRestoredShown }) {
        BackupRestoredPage(onFinish = viewModel::finishRestored)
    }

    val restoreKey = uiState.restoreKey
    // Each window closes as it was, still restoring: the restore's end clears the request too.
    BackupWindow(pendingRestoreRequest?.takeIf { restoreKey == null }?.let { it to isBackupRestoreInProgress }) { (request, isInProgress) ->
        BackupRestorePasswordPage(
            displayName = request.displayName,
            isInProgress = isInProgress,
            minimumPasswordLength = MINIMUM_BACKUP_PASSWORD_LENGTH,
            onCancel = viewModel::clearPendingRestoreRequest,
            // Routed through the ViewModel so the restore and its message
            // outlive the activity recreate that the restored app-locale
            // setting triggers. See backupRestoreEvents collector above.
            onRestore = viewModel::requestBackupRestore,
            isWrongPassword = request.isWrongPassword,
            onPasswordEdited = viewModel::onRestorePasswordEdited,
        )
    }
    val unlock = pendingRestoreRequest?.let { request ->
        restoreKey?.takeIf { it.needsUnlock }?.let { Triple(request, it, isBackupRestoreInProgress) }
    }
    // Backup restored comes after it, not the page below.
    BackupWindow(unlock, hasNext = uiState.isRestoredShown) { (request, key, isRestoring) ->
        BackupUnlockPage(
            displayName = request.displayName,
            state = key,
            isRestoring = isRestoring,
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
                    // No scanner activity: Paste and typing remain.
                    onScanFailed()
                }
            },
            onCancel = viewModel::clearPendingRestoreRequest,
            onUsePasskey = { activity?.let(viewModel::unlockBackupRestoreWithPasskey) },
            onUseSecurityKey = viewModel::unlockBackupRestoreWithSecurityKey,
            onUseKeyChoice = viewModel::onUseKeyClick,
            onUseSavedKey = useSavedKey,
            onPasteEmpty = {
                latestOnErrorMessage(latestContext.getString(R.string.settings_backup_key_clipboard_empty))
            },
            overlay = {
                if (encryptionKey.isKeyChoiceShown) {
                    BackupKeyChoiceSheet(
                        title = stringResource(R.string.settings_backup_use_passkey_or_security_key),
                        onPasskey = { activity?.let(viewModel::unlockBackupRestoreWithPasskey) },
                        onSecurityKey = viewModel::unlockBackupRestoreWithSecurityKey,
                        onDismiss = viewModel::dismissKeyChoice,
                    )
                }
                securityKeySheet()
                // The confirm below is over this page: its snackbar is held, as under its own sheets.
                NavigationLockEffect(active = key.isUnlocked, busy = false)
            },
        )
    }
    // Over Unlock, or over the main page where this device's own key opens the file. Not one of
    // Unlock's own sheets, which go at once as its window closes: this one slides away with it.
    val confirm = pendingRestoreRequest?.let { request ->
        restoreKey?.takeIf { it.isUnlocked }?.let { Triple(request, it, isBackupRestoreInProgress) }
    }
    HrtSheetHost(confirm) { (request, key, isRestoring) ->
        BackupRestoreConfirmSheet(
            displayName = request.displayName,
            state = key,
            isInProgress = isRestoring,
            onRestore = { viewModel.requestBackupRestore() },
            onCancel = viewModel::dismissRestoreConfirm,
        )
    }
}

/** The Passkeys & security keys page's title and row: "Passkeys" where security keys can't be added. */
@StringRes
internal fun backupPasskeysTitleRes(addKeyChoice: AddKeyChoice?): Int =
    if (addKeyChoice == AddKeyChoice.PASSKEY) R.string.settings_backup_passkeys_only else R.string.settings_backup_passkeys

/** What the Encryption key group shows: rows not read yet, before the first backup, or the key's. */
internal enum class BackupKeyRows { LOADING, NO_KEY, KEY }


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSettingsScreenContent(
    onNavigateBack: () -> Unit,
    onBackupToFileClick: () -> Unit,
    onRestoreFromFileClick: () -> Unit,
    onImportExternalTrackerClick: () -> Unit,
    modifier: Modifier = Modifier,
    keyRows: BackupKeyRows = BackupKeyRows.KEY,
    // The Recovery key row's line: "Key ID …".
    keyIdLabel: String? = null,
    passkeysLabel: String? = null,
    // The Passkeys & security keys row: "Passkeys" where no security key can talk to this phone.
    @StringRes passkeysTitleRes: Int = R.string.settings_backup_passkeys,
    isPasskeysRowShown: Boolean = true,
    // Something runs or a flow is open: every row waits, keeping its look.
    isBlocked: Boolean = false,
    onPasskeysClick: () -> Unit = {},
    onRecoveryKeyClick: () -> Unit = {},
    onExportJsonClick: () -> Unit = {},
    onSetUpClick: () -> Unit = {},
    autoBackup: AutoBackupRows = AutoBackupRows(),
    isLoading: Boolean = keyRows == BackupKeyRows.LOADING,
    onAutoBackupChange: (Boolean) -> Unit = {},
    onBackUpNowClick: () -> Unit = {},
    onBackupsClick: () -> Unit = {},
    onBackgroundActivityClick: () -> Unit = {},
    // Dismiss, Open App info, or "Don’t remind me again" ([forever]) on the backup failure sheet.
    onDismissChecks: (forever: Boolean) -> Unit = {},
    // Off: no setup, automatic backup or key rows, and Back up to file needs no key.
    isNewBackupOn: Boolean = true,
) {
    val scrollState = rememberScrollState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = rememberTopAppBarState()
    )
    val pageTitleText = stringResource(R.string.settings_backup_restore)
    val pageTitle = rememberPageTitleState()
    val showLoading = rememberShownAtLeast(isLoading)
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                title = {
                    Text(
                        text = pageTitleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                pageTitle = pageTitle,
                barTitleShown = showLoading,
                navigationIcon = {
                    TopAppBarNavigation {
                        TopAppBarButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.navigate_back),
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            // As the calibration page: a spinner until the key and automatic backup have both
            // been read, so no row shows a default that then flips.
            if (showLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
                return@AppContentContainer
            }
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
            ) {
                PageTitle(text = pageTitleText, state = pageTitle)
                // No key: setting one up comes first, and Back up waits for it.
                val hasNoKey = isNewBackupOn && keyRows == BackupKeyRows.NO_KEY
                if (hasNoKey) {
                    BackupActionCard(
                        icon = ImageVector.vectorResource(R.drawable.ic_encrypted),
                        title = stringResource(R.string.settings_backup_set_up_title),
                        detail = stringResource(R.string.settings_backup_set_up_detail),
                        buttonLabel = stringResource(R.string.settings_backup_set_up),
                        isBlocked = isBlocked,
                        onClick = onSetUpClick,
                    )
                }
                if (isNewBackupOn) {
                    AutoBackupSection(
                        rows = autoBackup,
                        hasNoKey = hasNoKey,
                        isBlocked = isBlocked,
                        onAutoBackupChange = onAutoBackupChange,
                        onBackUpNowClick = onBackUpNowClick,
                        onBackupsClick = onBackupsClick,
                        onBackgroundActivityClick = onBackgroundActivityClick,
                        onDismissChecks = onDismissChecks,
                    )

                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                }

                HrtSection(title = stringResource(R.string.settings_backup_section_backups)) {
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_backup_to_file),
                            supportingText = stringResource(R.string.settings_backup_set_up_first).takeIf { hasNoKey },
                            painter = painterResource(R.drawable.ic_file_export),
                            isBlocked = isBlocked,
                            isUnavailable = hasNoKey,
                            onClick = onBackupToFileClick,
                        )
                    }
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_restore_from_file),
                            painter = painterResource(R.drawable.ic_settings_backup_restore),
                            isBlocked = isBlocked,
                            onClick = onRestoreFromFileClick,
                        )
                    }
                }

                // Before the first backup there is no key, and no group for it; nor when its read failed.
                if (isNewBackupOn && keyRows == BackupKeyRows.KEY) {
                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                    HrtSection(title = stringResource(R.string.settings_backup_encryption_key)) {
                        when (keyRows) {
                            // Not read yet: the page shows its spinner instead (isLoading).
                            BackupKeyRows.LOADING, BackupKeyRows.NO_KEY -> Unit

                            BackupKeyRows.KEY -> {
                                item {
                                    BackupActionRow(
                                        title = stringResource(R.string.settings_backup_recovery_key),
                                        supportingText = keyIdLabel,
                                        icon = ImageVector.vectorResource(R.drawable.ic_key),
                                        isBlocked = isBlocked,
                                        onClick = onRecoveryKeyClick,
                                    )
                                }
                                if (isPasskeysRowShown) {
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
                }

                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))

                HrtSection(title = stringResource(R.string.settings_backup_section_export_import)) {
                    // Needs no backup key: it works before setup.
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_backup_export_json),
                            painter = painterResource(R.drawable.ic_data_object),
                            // No spinner while it writes: a slow save shows its sheet.
                            isBlocked = isBlocked,
                            onClick = onExportJsonClick,
                        )
                    }
                    item {
                        BackupActionRow(
                            title = stringResource(R.string.settings_import_external_tracker_json),
                            painter = painterResource(R.drawable.ic_file_download),
                            isBlocked = isBlocked,
                            onClick = onImportExternalTrackerClick,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Back up now's icon: one cloud that stays still, with a glyph cut out of it: the upload
 * arrow; the sync arrows, turning, while its run is at work; the check once it wrote its
 * copy (ICONS.md). Only the glyph changes: the old one fills back in as the new one opens.
 */
@Composable
private fun BackUpNowIcon(isRunning: Boolean, isDone: Boolean) {
    val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val upload by animateFloatAsState(if (!isRunning && !isDone) 1f else 0f, spec, label = "backUpNowUpload")
    val sync by animateFloatAsState(if (isRunning) 1f else 0f, spec, label = "backUpNowSync")
    val done by animateFloatAsState(if (!isRunning && isDone) 1f else 0f, spec, label = "backUpNowDone")
    // Turns while it shows, fading out included; read only when drawing.
    val rotation = if (sync > 0f) {
        rememberInfiniteTransition(label = "backUpNow").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                // One turn per shortest "Backing up…", as Health Connect's sync.
                animation = tween(durationMillis = STATUS_LINE_MIN_MILLIS.toInt(), easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "backUpNowRotation",
        )
    } else {
        null
    }
    val uploadGlyph = painterResource(R.drawable.ic_cloud_glyph_upload)
    val syncGlyph = painterResource(R.drawable.ic_cloud_glyph_sync)
    val doneGlyph = painterResource(R.drawable.ic_cloud_glyph_done)
    SettingsLeadingIconSlot(
        painter = painterResource(R.drawable.ic_cloud),
        modifier = Modifier
            // Its own layer, so a cut clears the cloud and not the row behind it.
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                cutOut(uploadGlyph, upload)
                // About the glyph's center, (480, 512) of 960; counter-clockwise, like its arrows.
                cutOut(syncGlyph, sync, degrees = -(rotation?.value ?: 0f))
                cutOut(doneGlyph, done)
            },
    )
}

// Clears [glyph] out of what is drawn, by [amount]: 0 leaves it whole, 1 cuts the glyph clean.
private fun DrawScope.cutOut(glyph: Painter, amount: Float, degrees: Float = 0f) {
    if (amount <= 0f) return
    drawIntoCanvas { canvas ->
        canvas.saveLayer(size.toRect(), Paint().apply { blendMode = BlendMode.DstOut; alpha = amount })
        rotate(degrees, pivot = Offset(size.width * SYNC_GLYPH_CENTER_X, size.height * SYNC_GLYPH_CENTER_Y)) {
            // Opaque, whatever tint the vector carries: the cut is as deep as [amount] says.
            with(glyph) { draw(size, colorFilter = ColorFilter.tint(Color.Black)) }
        }
        canvas.restore()
    }
}

private const val SYNC_GLYPH_CENTER_X = 480f / 960f
private const val SYNC_GLYPH_CENTER_Y = 512f / 960f

/** What the Automatic backup rows show, resolved for this screen. */
internal data class AutoBackupRows(
    val isOn: Boolean = false,
    // Back up now's line: the key's error, or when the last backup was.
    val statusLine: String? = null,
    // An error: the line in the error colour.
    val isStatusError: Boolean = false,
    // Backups that stopped running, with nothing failing: when the last one was, in bold.
    val isStatusStale: Boolean = false,
    // Manage backups' line: the folder's name and how many backups, or the folder's error.
    val listLine: String? = null,
    // Back up now's own run is at work: its icon's sync badge spins.
    val isRunning: Boolean = false,
    // Back up now's own run wrote its copy: its icon is a cloud with a check.
    val isDone: Boolean = false,
    val showBackgroundRow: Boolean = false,
    // The folder can't be reached: Manage backups' line is the error, in the error colour.
    val isFolderUnreachable: Boolean = false,
    // The daily work stopped running: Back up automatically's line says "Check permissions".
    val showCheck: Boolean = false,
)

/**
 * Automatic backup's line while on: an error, in the error colour, or when the last backup was,
 * in bold when [isStale]: status, not an error.
 */
internal class AutoBackupStatus(val line: String?, val isError: Boolean, val isStale: Boolean)

/** Back up now's line, and the Settings row's while automatic backup is on. */
@Composable
internal fun autoBackupStatus(
    lastSuccessAt: Instant?,
    onSince: Instant?,
    error: ScheduledBackupError?,
    // The app's clock (AppTimeSource), so the line moves on with each minute.
    now: Instant,
    // Back up now leaves the folder's error to Manage backups, and shows when the last backup was.
    withFolderError: Boolean = true,
): AutoBackupStatus {
    val isStale = isScheduledBackupStale(lastSuccessAt, onSince, error != null, now)
    val errorLine = when (error) {
        ScheduledBackupError.FOLDER -> stringResource(R.string.settings_backup_auto_error_folder).takeIf { withFolderError }
        ScheduledBackupError.KEY -> stringResource(R.string.settings_backup_auto_error_key)
        null -> null
    }
    val lastLine = lastSuccessAt?.let { stringResource(R.string.settings_backup_auto_last, backupRelativeTime(it, now)) }
    return AutoBackupStatus(line = errorLine ?: lastLine, isError = errorLine != null, isStale = isStale)
}

@Composable
internal fun autoBackupRows(
    state: AutoBackupUiState,
    backUpNow: BackUpNowStatus?,
    isBatteryOptimizationExempt: Boolean,
    now: Instant,
): AutoBackupRows {
    val status = autoBackupStatus(state.lastSuccessAt, state.onSince, state.error, now, withFolderError = false)
    val isFolderUnreachable = state.error == ScheduledBackupError.FOLDER
    val isStale = state.isOn && status.isStale
    // Back up now's own run, as Health Connect's Sync now: "Backing up…" held as long as
    // "Syncing…", then what it did, until the page is left.
    val isRunningShown = rememberShownAtLeast(backUpNow == BackUpNowStatus.RUNNING, STATUS_LINE_MIN_MILLIS)
    val isStatusShown = !isRunningShown && backUpNow != BackUpNowStatus.WRITTEN && backUpNow != BackUpNowStatus.FAILED
    val (line, isError) = when {
        isRunningShown -> stringResource(R.string.settings_backup_auto_now_running) to false
        backUpNow == BackUpNowStatus.WRITTEN -> stringResource(R.string.settings_backup_auto_now_done) to false
        // The key's error when one was recorded, else that it didn't go through: the
        // Manage backups row says when the folder is why.
        backUpNow == BackUpNowStatus.FAILED ->
            (status.line.takeIf { state.error == ScheduledBackupError.KEY }
                ?: stringResource(R.string.settings_backup_auto_now_failed)) to true
        else -> status.line to status.isError
    }
    val listLine = if (isFolderUnreachable) {
        stringResource(R.string.settings_backup_auto_error_folder)
    } else {
        // "Featherline · 10 backups"; the name alone until the folder is listed.
        listOfNotNull(
            state.folderName,
            state.files?.size?.let { pluralStringResource(R.plurals.settings_backup_auto_count, it, it) },
        ).joinToString(" · ").ifEmpty { null }
    }
    // The folder is listed again as soon as the backup is written: its count (or its error, and
    // its colour) changes as "Backing up…" leaves, not under it. A new folder starts afresh, so the
    // old one's line isn't held for it.
    var shownList by remember(state.folderUri) { mutableStateOf(listLine to isFolderUnreachable) }
    if (!isRunningShown) shownList = listLine to isFolderUnreachable
    return AutoBackupRows(
        isOn = state.isOn,
        statusLine = line,
        isStatusError = isError,
        isStatusStale = isStatusShown && status.isStale,
        listLine = shownList.first,
        isRunning = isRunningShown,
        isDone = !isRunningShown && backUpNow == BackUpNowStatus.WRITTEN,
        showBackgroundRow = isStale && !isBatteryOptimizationExempt,
        isFolderUnreachable = shownList.second,
        showCheck = showsBackupCheck(
            isOn = state.isOn,
            dailyWorkRanAt = state.dailyWorkRanAt,
            onSince = state.onSince,
            dailyWorkLate = state.dailyWorkLate,
            checkDismissedAt = state.checkDismissedAt,
            failureLineHidden = state.failureLineHidden,
            now = now,
        ),
    )
}

/** A stale "Last backed up …": the line's own style and colour, in bold. */
@Composable
internal fun staleStatusStyle(): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)

// "just now", "2 hours ago", in the app's language. Under a minute, or after the clock
// went back, is "just now" rather than "1 minute ago".
@Composable
private fun backupRelativeTime(at: Instant, now: Instant): String {
    val formatter = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(rememberAppLocale()))
    val minutes = Duration.between(at, now).toMinutes()
    return when {
        minutes < 1 -> stringResource(R.string.settings_backup_auto_just_now)
        minutes < 60 -> formatter.format(minutes.toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.MINUTES)
        minutes < 24 * 60 -> formatter.format((minutes / 60).toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.HOURS)
        else -> formatter.format((minutes / (24 * 60)).toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.DAYS)
    }
}

/** The app clock's minute as an instant, for "how long ago". */
internal fun AppTimeSnapshot.instant(): Instant = minute.atZone(zone).toInstant()

private fun Context.isIgnoringBatteryOptimizations(): Boolean =
    getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) != false

/**
 * Automatic backup, above Manual backup: the switch; once on, Back up now with its line
 * and the Manage backups page; Allow background activity while backups have stopped.
 * Before the first key it waits like Back up, but a switch left on can be turned off.
 */
@Composable
private fun AutoBackupSection(
    rows: AutoBackupRows,
    hasNoKey: Boolean,
    isBlocked: Boolean,
    onAutoBackupChange: (Boolean) -> Unit,
    onBackUpNowClick: () -> Unit,
    onBackupsClick: () -> Unit,
    onBackgroundActivityClick: () -> Unit,
    onDismissChecks: (forever: Boolean) -> Unit,
) {
    var showCheckSheet by rememberSaveable { mutableStateOf(false) }
    if (showCheckSheet) {
        CheckPermissionsSheet(
            forBackup = true,
            onDismissCheck = onDismissChecks,
            onDismiss = { showCheckSheet = false },
        )
    }
    HrtSection(title = stringResource(R.string.settings_backup_auto_section), topPadding = false) {
        item {
            // Before the first key it can't be turned on: its switch looks it, the row keeps
            // its look and takes no tap. While something else runs taps do nothing.
            val isUnavailable = hasNoKey && !rows.isOn
            // Split while the line says "Check permissions": the text side opens the sheet, the
            // switch side only toggles. One row either way, so the switch animates as it turns on
            // or off.
            SplitSwitchListItem(
                title = stringResource(R.string.settings_backup_auto),
                checked = rows.isOn,
                onCheckedChange = { if (!isBlocked) onAutoBackupChange(it) },
                onClick = if (rows.showCheck) { { if (!isBlocked) showCheckSheet = true } } else null,
                enabled = !isUnavailable,
                supportingText = when {
                    rows.showCheck -> stringResource(R.string.check_permissions)
                    hasNoKey && !rows.isOn -> stringResource(R.string.settings_backup_set_up_first)
                    rows.isOn -> stringResource(R.string.settings_backup_auto_summary_on)
                    else -> stringResource(R.string.settings_backup_auto_summary_off)
                },
                // Status, not loss: bold ink, never the error colour.
                supportingTextStyle = if (rows.showCheck) staleStatusStyle() else null,
                supportingTextColor = if (rows.showCheck) MaterialTheme.colorScheme.onSurface else null,
                leadingContent = {
                    SettingsLeadingIconSlot(
                        painter = painterResource(R.drawable.ic_autorenew),
                    )
                },
            )
        }
        // On opens these rows below the switch and off folds them away, so the sections
        // under them slide instead of jumping.
        animatedItem(visible = rows.isOn) {
            BackupActionRow(
                title = stringResource(R.string.settings_backup_auto_now),
                supportingText = rows.statusLine,
                supportingTextColor = MaterialTheme.colorScheme.error.takeIf { rows.isStatusError },
                supportingTextStyle = staleStatusStyle().takeIf { rows.isStatusStale },
                isBlocked = isBlocked,
                isUnavailable = hasNoKey,
                onClick = onBackUpNowClick,
                leadingContent = { BackUpNowIcon(rows.isRunning, rows.isDone) },
            )
        }
        animatedItem(visible = rows.isOn) {
            // A folder out of reach keeps it tappable: its page is where the folder is chosen again.
            BackupActionRow(
                title = stringResource(R.string.settings_backup_auto_list),
                supportingText = rows.listLine,
                supportingTextColor = MaterialTheme.colorScheme.error.takeIf { rows.isFolderUnreachable },
                painter = painterResource(R.drawable.ic_history),
                isBlocked = isBlocked,
                onClick = onBackupsClick,
            )
        }
        animatedItem(visible = rows.isOn && rows.showBackgroundRow) {
            BackupActionRow(
                title = stringResource(R.string.settings_backup_auto_background),
                supportingText = stringResource(R.string.settings_backup_auto_background_detail),
                painter = painterResource(R.drawable.ic_smartphone),
                isBlocked = isBlocked,
                onClick = onBackgroundActivityClick,
            )
        }
    }
}

/**
 * A page's first step as a card: [icon], [title] over [detail], and its button. The Backup
 * page's "Set up encrypted backups" with no key; the Passkeys page's Add with none added.
 */
@Composable
internal fun BackupActionCard(
    icon: ImageVector,
    title: String,
    detail: String,
    buttonLabel: String,
    isBlocked: Boolean,
    onClick: () -> Unit,
) {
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
                        // A highlight: secondary container, never primary (DESIGN.md, The Quiet Icon Rule).
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Button(
                // Blocked while something runs: it keeps its look and does nothing.
                onClick = { if (!isBlocked) onClick() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = buttonLabel)
            }
        }
    }
}

/**
 * A main-page row. While [isBlocked] (something at work) it keeps its look and does
 * nothing; [isUnavailable] (no key yet) takes no tap at all (no ripple), and only its
 * chevron looks disabled. A row's work shows on its own page or sheet, never in the row.
 */
@Composable
private fun BackupActionRow(
    title: String,
    isBlocked: Boolean,
    onClick: () -> Unit,
    supportingText: String? = null,
    icon: ImageVector? = null,
    painter: Painter? = null,
    supportingTextColor: Color? = null,
    supportingTextStyle: TextStyle? = null,
    isUnavailable: Boolean = false,
    // In place of [icon] or [painter].
    leadingContent: (@Composable () -> Unit)? = null,
) {
    SettingsSegmentedListItem(
        title = title,
        supportingText = supportingText,
        supportingTextColor = supportingTextColor,
        supportingTextStyle = supportingTextStyle,
        onClick = if (isUnavailable) null else { { if (!isBlocked) onClick() } },
        leadingContent = {
            if (leadingContent != null) {
                leadingContent()
            } else {
                SettingsLeadingIconSlot(icon = icon, painter = painter)
            }
        },
        // A chevron like the rest of Settings.
        trailingContent = { Box(Modifier.backupRowDimmed(isUnavailable)) { SettingsChevronTrailingIcon() } },
    )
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
            keyIdLabel = "Maple-7ad",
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
            keyIdLabel = "Maple-7ad",
            passkeysLabel = pluralStringResource(R.plurals.settings_backup_passkeys_count, 2, 2),
            isBlocked = true,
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

// After the file is picked: why it didn't import.
private fun externalImportFailureMessage(context: Context, event: ExternalImportEvent.Failure): String =
    when (importFailureOf(event.error)) {
        ImportFailure.NEWER_VERSION -> context.getString(R.string.external_import_newer_version)
        ImportFailure.FAILED -> context.getString(R.string.external_import_failed)
    }
private const val PLAIN_EXPORT_MIME_TYPE = "application/json"
private val EXTERNAL_IMPORT_MIME_TYPES = arrayOf(
    "application/json",
    "text/json",
    "text/plain",
    "*/*",
)
