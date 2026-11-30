package com.mkx.hrttracker.ui.settings

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.BackupKeyState
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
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
    // Posts a message to the app's snackbar.
    onMessage: (String) -> Unit,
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

    val messageRes = encryptionKey.messageRes
    LaunchedEffect(messageRes) {
        messageRes ?: return@LaunchedEffect
        onMessage(latestContext.getString(messageRes))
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
        modifier = modifier,
    )

    if (encryptionKey.isKeyChoiceShown) {
        BackupKeyChoiceSheet(
            title = stringResource(R.string.settings_backup_add_passkey_or_security_key),
            securityKeyDetail = stringResource(R.string.settings_backup_choice_security_key_detail_with_pin),
            onPasskey = viewModel::onAddPasskeyClick,
            onSecurityKey = { viewModel.onAddSecurityKeyClick() },
            onDismiss = viewModel::dismissKeyChoice,
        )
    }
    encryptionKey.securityKeyPrompt?.let { prompt ->
        BackupSecurityKeySheet(
            status = securityKeyStatus,
            prompt = prompt,
            onSubmitPin = { pin -> viewModel.submitSecurityKeyPin(activity, pin) },
            onCancel = viewModel::cancelSecurityKey,
        )
    }

    // Back for a moment once the passkey is in, saying so.
    if (encryptionKey.isAddPasskeyNoticeShown || encryptionKey.isPasskeyAddedShown) {
        BackupAddPasskeyNoticeSheet(
            onContinue = { viewModel.confirmAddPasskey(activity) },
            onCancel = viewModel::dismissAddPasskeyNotice,
            isAdded = encryptionKey.isPasskeyAddedShown,
        )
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
private fun BackupKeysScreenContent(
    slots: List<KeyringSlot>,
    addKeyChoice: AddKeyChoice,
    isInProgress: Boolean,
    onNavigateBack: () -> Unit,
    onAddClick: () -> Unit,
    onRemoveSlotClick: (KeyringSlot) -> Unit,
    modifier: Modifier = Modifier,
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
                title = { Text(text = stringResource(R.string.settings_backup_passkeys)) },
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
                HrtSection(title = null, topPadding = false) {
                    slots.forEach { slot ->
                        val isSecurityKey = slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY
                        item {
                            PreferenceSegmentedListItem(
                                title = stringResource(
                                    if (isSecurityKey) R.string.settings_backup_security_key else R.string.settings_backup_passkey
                                ),
                                supportingText = stringResource(
                                    R.string.settings_backup_passkey_added,
                                    backupKeyDateLabel(slot.createdAt),
                                ),
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        icon = if (isSecurityKey) Icons.Outlined.Key else Icons.Outlined.Fingerprint
                                    )
                                },
                                trailingContent = {
                                    IconButton(
                                        onClick = { onRemoveSlotClick(slot) },
                                        enabled = !isInProgress,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = stringResource(
                                                if (isSecurityKey) R.string.settings_backup_remove_security_key else R.string.settings_backup_remove_passkey
                                            ),
                                        )
                                    }
                                }
                            )
                        }
                    }
                    item {
                        SettingsSegmentedListItem(
                            title = stringResource(
                                when (addKeyChoice) {
                                    AddKeyChoice.BOTH -> R.string.settings_backup_add_passkey_or_security_key
                                    AddKeyChoice.SECURITY_KEY -> R.string.settings_backup_add_security_key
                                    AddKeyChoice.PASSKEY -> R.string.settings_backup_add_passkey
                                }
                            ),
                            enabled = !isInProgress,
                            onClick = onAddClick,
                            titleColor = MaterialTheme.colorScheme.primary,
                            leadingContent = {
                                SettingsLeadingIconSlot(icon = Icons.Rounded.Add, tint = MaterialTheme.colorScheme.primary)
                            },
                        )
                    }
                }
            }
        }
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
