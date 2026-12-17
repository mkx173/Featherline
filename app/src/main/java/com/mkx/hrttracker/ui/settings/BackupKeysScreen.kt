package com.mkx.hrttracker.ui.settings

import android.widget.Toast
import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenu
import com.mkx.hrttracker.ui.components.HrtDropdownMenuItem
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.security.AppLockViewModel
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme

/** E3: the keyring's passkey and security-key slots, Add and Remove. Shares the Backup page's ViewModel. */
@Composable
fun BackupKeysScreen(
    onNavigateBack: () -> Unit,
    // Posts a failure to the app's snackbar, led by the error icon.
    onErrorMessage: (String) -> Unit,
    // Posts something done, led by the check.
    onDoneMessage: (String) -> Unit,
    viewModel: BackupSettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupKeyState by viewModel.backupKeyState.collectAsStateWithLifecycle()
    val latestContext by rememberUpdatedState(LocalContext.current)
    val activity = LocalActivity.current
    val appLockViewModel: AppLockViewModel = hiltViewModel(
        viewModelStoreOwner = activity as ComponentActivity,
    )
    val encryptionKey = uiState.encryptionKey
    val securityKeyStatus by viewModel.securityKeyStatus.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onSecurityKeyWaitStopped() }

    // A passkey being added or a slot being removed has no window over the page: Back, the
    // arrow and deep links wait for it.
    NavigationLockEffect(active = encryptionKey.isPasskeyInProgress)
    val messageRes = encryptionKey.messageRes
    LaunchedEffect(messageRes) {
        messageRes ?: return@LaunchedEffect
        val message = latestContext.getString(messageRes)
        // One more step stays open on Use passkey's failure: no snackbar on a sheet, a Toast.
        if (encryptionKey.passkeyVerify != null) {
            Toast.makeText(latestContext, message, Toast.LENGTH_LONG).show()
        } else {
            onErrorMessage(message)
        }
        viewModel.consumeEncryptionKeyMessage()
    }
    val doneMessageRes = encryptionKey.doneMessageRes
    LaunchedEffect(doneMessageRes) {
        doneMessageRes ?: return@LaunchedEffect
        onDoneMessage(latestContext.getString(doneMessageRes))
        viewModel.consumeEncryptionKeyMessage()
    }
    BackupKeyCredentialPromptEffect(
        request = encryptionKey.pendingPrompt,
        appLockViewModel = appLockViewModel,
        onAuthenticated = viewModel::onKeyCredentialAuthenticated,
        onError = viewModel::onKeyCredentialError,
    )

    val key = backupKeyState as? BackupKeyState.Key
    BackupKeysScreenContent(
        slots = (key?.passkeySlots.orEmpty() + key?.securityKeySlots.orEmpty()).sortedBy { it.createdAt },
        addKeyChoice = viewModel.addKeyChoice,
        isInProgress = encryptionKey.isPasskeyInProgress,
        onNavigateBack = onNavigateBack,
        onAddClick = { viewModel.onAddKeyClick() },
        onRemoveSlotClick = viewModel::onRemoveSlotClick,
        onRenameSlotClick = viewModel::onRenameSlotClick,
        modifier = modifier,
    )

    if (encryptionKey.isKeyChoiceShown) {
        BackupKeyChoiceSheet(
            title = stringResource(R.string.settings_backup_add_passkey_or_security_key),
            onPasskey = viewModel::onAddPasskeyClick,
            onSecurityKey = { viewModel.onAddSecurityKeyClick() },
            onDismiss = viewModel::dismissKeyChoice,
        )
    }
    // Adding ends on "Passkey added" or "Security key added": the waiting sheet turns into it.
    val addedSlot = encryptionKey.addedSlot
    val securityKeyPrompt = encryptionKey.securityKeyPrompt
    if (securityKeyPrompt != null) {
        BackupSecurityKeySheet(
            status = securityKeyStatus,
            prompt = securityKeyPrompt,
            onSubmitPin = { pin -> viewModel.submitSecurityKeyPin(activity, pin) },
            onCancel = viewModel::cancelSecurityKey,
            added = addedSlot,
            onAddedDone = viewModel::dismissAddedSlot,
        )
    } else if (addedSlot != null) {
        BackupKeyAddedSheet(slot = addedSlot, onDone = viewModel::dismissAddedSlot)
    }

    if (encryptionKey.isAddPasskeyNoticeShown) {
        BackupAddPasskeyNoticeSheet(
            isProviderFailed = encryptionKey.isPasskeyProviderFailed,
            onContinue = { viewModel.confirmAddPasskey(activity) },
            onCancel = viewModel::dismissAddPasskeyNotice,
            onChangePasswordManager = viewModel::onChangePasswordManager,
        )
    }
    encryptionKey.passkeyVerify?.takeIf { !it.isSetup }?.let { verify ->
        BackupPasskeyVerifySheet(
            state = verify,
            isInProgress = encryptionKey.isPasskeyInProgress,
            onUsePasskey = { viewModel.verifyPasskey(activity) },
            onLeave = viewModel::requestLeavePasskeyVerify,
            onStop = viewModel::stopPasskeyVerify,
            onDismissLeave = viewModel::dismissLeavePasskeyVerify,
        )
    }
    encryptionKey.renameSlot?.let { slot ->
        BackupRenameSlotSheet(slot = slot, onSave = viewModel::confirmRenameSlot, onCancel = viewModel::dismissRenameSlot)
    }
    encryptionKey.removeSlot?.let { slot ->
        BackupRemoveSlotSheet(
            slot = slot,
            onRemove = viewModel::confirmRemoveSlot,
            onCancel = viewModel::dismissRemoveSlot,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupKeysScreenContent(
    slots: List<KeyringSlot>,
    // Null: neither kind can be added on this phone, so no Add row.
    addKeyChoice: AddKeyChoice?,
    isInProgress: Boolean,
    onNavigateBack: () -> Unit,
    onAddClick: () -> Unit,
    onRemoveSlotClick: (KeyringSlot) -> Unit,
    // A security key's; a passkey keeps the name its password manager gave it.
    onRenameSlotClick: (KeyringSlot) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = rememberTopAppBarState()
    )
    val pageTitleText = stringResource(backupPasskeysTitleRes(addKeyChoice))
    val pageTitle = rememberPageTitleState()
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
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
            ) {
                PageTitle(text = pageTitleText, state = pageTitle)
                val addTitle = addKeyChoice?.let {
                    stringResource(
                        when (it) {
                            AddKeyChoice.BOTH -> R.string.settings_backup_add_passkey_or_security_key
                            AddKeyChoice.SECURITY_KEY -> R.string.settings_backup_add_security_key
                            AddKeyChoice.PASSKEY -> R.string.settings_backup_add_passkey
                        }
                    )
                }
                // None yet: Add as the page's card, with what one is for here.
                if (slots.isEmpty()) {
                    addTitle?.let { title ->
                        BackupActionCard(
                            icon = ImageVector.vectorResource(
                                if (addKeyChoice == AddKeyChoice.SECURITY_KEY) R.drawable.ic_security_key else R.drawable.ic_passkey
                            ),
                            title = title,
                            detail = stringResource(R.string.settings_backup_add_key_detail),
                            buttonLabel = stringResource(R.string.add),
                            isBlocked = isInProgress,
                            onClick = onAddClick,
                        )
                    }
                } else {
                    HrtSection(title = null, topPadding = false) {
                        slots.forEach { slot ->
                            item {
                                BackupSlotListItem(slot) {
                                    BackupSlotMenu(
                                        slot = slot,
                                        isBlocked = isInProgress,
                                        onRenameClick = onRenameSlotClick,
                                        onRemoveClick = onRemoveSlotClick,
                                    )
                                }
                            }
                        }
                    }
                    // Under the list: "+ Add", the page's one action.
                    if (addTitle != null) {
                        HrtFilledTonalButton(
                            text = stringResource(R.string.add),
                            onClick = { if (!isInProgress) onAddClick() },
                            icon = ImageVector.vectorResource(R.drawable.ic_add),
                            // As the plan editor's Add: full width, 8dp under the list.
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A key row's ⋮: Rename (a security key's only) and Remove. Blocked, it keeps its look and does nothing. */
@Composable
private fun BackupSlotMenu(
    slot: KeyringSlot,
    isBlocked: Boolean,
    onRenameClick: (KeyringSlot) -> Unit,
    onRemoveClick: (KeyringSlot) -> Unit,
) {
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { if (!isBlocked) isExpanded = true }) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.settings_backup_key_more_options, backupSlotTitle(slot)),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HrtDropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
            items = listOfNotNull(
                HrtDropdownMenuItem(
                    text = stringResource(R.string.rename),
                    onClick = { onRenameClick(slot) },
                ).takeIf { slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY },
                HrtDropdownMenuItem(
                    text = stringResource(R.string.remove),
                    onClick = { onRemoveClick(slot) },
                ),
            ),
        )
    }
}

@Composable
private fun BackupKeysScreenPreviewContent(
    slots: List<KeyringSlot>,
    addKeyChoice: AddKeyChoice = AddKeyChoice.BOTH,
) {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeysScreenContent(
            slots = slots,
            addKeyChoice = addKeyChoice,
            isInProgress = false,
            onNavigateBack = {},
            onAddClick = {},
            onRemoveSlotClick = {},
            onRenameSlotClick = {},
        )
    }
}

@Preview(name = "Passkeys & security keys · empty", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun BackupKeysScreenEmptyPreview() {
    BackupKeysScreenPreviewContent(slots = emptyList())
}

@Preview(name = "Passkeys & security keys · empty, passkeys only", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun BackupKeysScreenPasskeyOnlyPreview() {
    BackupKeysScreenPreviewContent(slots = emptyList(), addKeyChoice = AddKeyChoice.PASSKEY)
}

@Preview(name = "Passkeys & security keys · passkeys", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun BackupKeysScreenPasskeysPreview() {
    BackupKeysScreenPreviewContent(
        slots = listOf(
            previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY, "p1"),
            previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY, "p2"),
        )
    )
}

@Preview(name = "Passkeys & security keys · security keys", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun BackupKeysScreenSecurityKeysPreview() {
    BackupKeysScreenPreviewContent(
        slots = listOf(previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY)),
    )
}

@Preview(name = "Passkeys & security keys · both", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun BackupKeysScreenBothPreview() {
    BackupKeysScreenPreviewContent(
        slots = listOf(
            previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY),
            previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY),
        )
    )
}
