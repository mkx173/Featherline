package com.mkx.hrttracker.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.view.WindowCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.data.backup.RecoveryKey
import com.mkx.hrttracker.data.backup.SecurityKeyStatus
import com.mkx.hrttracker.ui.components.BackupPasswordValidationError
import com.mkx.hrttracker.ui.components.HazeModalBottomSheet
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.hiddenUnderAppLock
import com.mkx.hrttracker.ui.components.rememberModalWindowAllowed
import com.mkx.hrttracker.ui.components.validateBackupPasswordInput
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor

// ---------------------------------------------------------------------------
// Full-screen pages: an X at top left (a Back arrow on Confirm, none on New
// key active), one primary button at the bottom. Secure windows, gated and hidden under the app lock.
// ---------------------------------------------------------------------------

/**
 * Flow A: the new recovery key; E2 Replace reuses it titled "Your new
 * recovery key" ([BackupKeySetupUiState.isReplace]). X and Back ask
 * "Discard this key?" ([onClose]). I saved it opens [confirmPage] over it,
 * which goes back to this page and the same key.
 * [onSaveToPasswordManager] null: no password manager, no button.
 */
@Composable
internal fun BackupKeyRevealPage(
    state: BackupKeySetupUiState,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    onDiscard: () -> Unit,
    onKeepKey: () -> Unit,
    onSaveToPasswordManager: (() -> Unit)? = null,
    confirmPage: @Composable () -> Unit = {},
) {
    BackupFullScreenPage(
        onBack = onClose,
        closeLabel = stringResource(R.string.cancel),
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_key_saved),
                onClick = onSaved,
                modifier = Modifier.weight(1f),
            )
        },
        overlay = {
            confirmPage()
            if (state.isDiscardShown) {
                BackupConfirmSheet(
                    title = stringResource(R.string.settings_backup_key_discard_title),
                    icon = Icons.Rounded.WarningAmber,
                    confirmLabel = stringResource(R.string.unsaved_changes_discard),
                    onConfirm = onDiscard,
                    onDismiss = onKeepKey,
                ) {
                    BackupSheetLine(stringResource(R.string.settings_backup_key_discard_message))
                }
            }
        },
    ) {
        BackupPageTitle(
            stringResource(
                if (state.isReplace) R.string.settings_backup_key_replace_reveal_title else R.string.settings_backup_key_reveal_title
            )
        )
        Text(
            text = stringResource(
                if (state.isReplace) R.string.settings_backup_key_replace_reveal_message else R.string.settings_backup_key_reveal_message
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RecoveryKeyCard(recoveryKey = state.recoveryKey)
        onSaveToPasswordManager?.let { SaveToPasswordManagerButton(state.isSavedToPasswordManager, it) }
        BackupKeyNote(
            painter = rememberVectorPainter(Icons.Outlined.Shield),
            text = stringResource(R.string.settings_backup_key_reveal_save_hint),
        )
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_lock),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
    }
}

/**
 * After I saved it, on a new key (Flow A and E2 Replace): the key typed or
 * taken from the password manager, then Confirm. Back goes to the key page;
 * nothing closes while Confirm runs. [onUseSavedKey] null: no password
 * manager, no chip.
 */
@Composable
internal fun BackupKeyConfirmPage(
    state: BackupKeyConfirmUiState,
    isInProgress: Boolean,
    onInputChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    onUseSavedKey: (() -> Unit)? = null,
) {
    val canConfirm = RecoveryKey.parse(state.input) != null && !isInProgress
    BackupFullScreenPage(
        onBack = { if (!isInProgress) onBack() },
        closeLabel = stringResource(R.string.navigate_back),
        closeIcon = Icons.AutoMirrored.Rounded.ArrowBack,
        closeEnabled = !isInProgress,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_key_confirm),
                onClick = onConfirm,
                enabled = canConfirm || isInProgress,
                isInProgress = isInProgress,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_key_confirm_title))
        RecoveryKeyField(
            value = state.input,
            onValueChange = onInputChange,
            errorMessage = state.errorRes?.let { stringResource(it) },
            onDone = { if (canConfirm) onConfirm() },
            // Not a password field here: Autofill would open its own sheet and offer to save
            // whatever was typed, a wrong key included. Save to password manager does the saving.
            isPasswordField = false,
        )
        RecoveryKeyFieldChips(enabled = !isInProgress, onInputChange = onInputChange, onUseSavedKey = onUseSavedKey)
    }
}

/** E1 Show: the recovery key with its QR, for adding a device (Flow D). */
@Composable
internal fun BackupRecoveryKeyPage(
    recoveryKey: String,
    createdLabel: String?,
    onDone: () -> Unit,
    isSavedToPasswordManager: Boolean = false,
    // Null: no password manager, no button.
    onSaveToPasswordManager: (() -> Unit)? = null,
) {
    BackupFullScreenPage(
        onBack = onDone,
        closeLabel = stringResource(R.string.settings_backup_key_done),
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_key_done),
                onClick = onDone,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BackupPageTitle(stringResource(R.string.settings_backup_recovery_key))
            createdLabel?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        RecoveryKeyCard(recoveryKey = recoveryKey, showQr = true)
        onSaveToPasswordManager?.let { SaveToPasswordManagerButton(isSavedToPasswordManager, it) }
        BackupKeyNote(
            painter = rememberVectorPainter(Icons.Rounded.QrCodeScanner),
            text = stringResource(R.string.settings_backup_key_show_hint),
        )
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_lock),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
    }
}

/**
 * E2 done: the new key is in. Each old passkey or security key can be kept
 * ([onKeep]); a row at work holds every other button. No X: Back is Done.
 * [overlay] carries the sheets that open over the page.
 */
@Composable
internal fun BackupNewKeyActivePage(
    state: NewKeyActiveUiState,
    onKeep: (KeyringSlot) -> Unit,
    onDone: () -> Unit,
    onBackUpNow: () -> Unit,
    overlay: @Composable () -> Unit = {},
) {
    val isBusy = state.keepingId != null
    BackupFullScreenPage(
        onBack = { if (!isBusy) onDone() },
        closeLabel = null,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_key_done),
                onClick = onDone,
                enabled = !isBusy,
                tonal = true,
                modifier = Modifier.weight(1f),
            )
            BackupButton(
                text = stringResource(R.string.settings_backup_new_key_back_up_now),
                onClick = onBackUpNow,
                enabled = !isBusy,
                modifier = Modifier.weight(1f),
            )
        },
        overlay = overlay,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 36.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BackupStateIcon(Icons.Rounded.Check)
            Text(
                text = stringResource(R.string.settings_backup_new_key_active_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.settings_backup_new_key_active_message),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (state.slots.isNotEmpty()) {
            HrtSection(title = stringResource(R.string.settings_backup_passkeys)) {
                state.slots.forEach { slot ->
                    item {
                        NewKeyActiveSlotRow(
                            slot = slot,
                            isKept = slot.id in state.keptIds,
                            isKeeping = slot.id == state.keepingId,
                            isEnabled = !isBusy,
                            errorRes = state.failedMessageRes.takeIf { slot.id == state.failedId },
                            onKeep = { onKeep(slot) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewKeyActiveSlotRow(
    slot: KeyringSlot,
    isKept: Boolean,
    isKeeping: Boolean,
    isEnabled: Boolean,
    errorRes: Int?,
    onKeep: () -> Unit,
) {
    val isSecurityKey = slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY
    PreferenceSegmentedListItem(
        title = stringResource(if (isSecurityKey) R.string.settings_backup_security_key else R.string.settings_backup_passkey),
        // A failed Keep says why in the date's place.
        supportingText = errorRes?.let { stringResource(it) }
            ?: stringResource(R.string.settings_backup_passkey_added, backupKeyDateLabel(slot.createdAt)),
        supportingTextColor = if (errorRes != null) MaterialTheme.colorScheme.error else null,
        leadingContent = {
            SettingsLeadingIconSlot(icon = if (isSecurityKey) Icons.Outlined.Key else Icons.Outlined.Fingerprint)
        },
        trailingContent = {
            when {
                isKept -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.settings_backup_new_key_kept),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 10.dp),
                )

                isKeeping -> {
                    val workingLabel = stringResource(R.string.settings_backup_new_key_keeping)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .size(22.dp)
                            .semantics { contentDescription = workingLabel },
                        strokeWidth = 2.dp,
                    )
                }

                else -> BackupChipButton(
                    text = stringResource(R.string.settings_backup_new_key_keep),
                    onClick = onKeep,
                    enabled = isEnabled,
                )
            }
        },
    )
}

/**
 * New key active, leaving with keys not kept: "Remove N keys?". With one
 * key left it reads as Remove passkey / security key.
 */
@Composable
internal fun BackupRemoveKeysSheet(
    unkept: List<KeyringSlot>,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    val single = unkept.singleOrNull()
    val passkeys = unkept.count { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }
    val securityKeys = unkept.size - passkeys
    BackupConfirmSheet(
        title = when {
            single == null -> pluralStringResource(R.plurals.settings_backup_remove_keys_title, unkept.size, unkept.size)
            single.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY -> stringResource(R.string.settings_backup_remove_security_key_title)
            else -> stringResource(R.string.settings_backup_remove_passkey_title)
        },
        subtitle = if (single != null) {
            stringResource(R.string.settings_backup_passkey_added, backupKeyDateLabel(single.createdAt))
        } else {
            listOfNotNull(
                passkeys.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.settings_backup_passkeys_count, it, it) },
                securityKeys.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.settings_backup_security_keys_count, it, it) },
            ).joinToString(" · ")
        },
        icon = Icons.Outlined.Delete,
        confirmLabel = stringResource(R.string.remove),
        onConfirm = onRemove,
        onDismiss = onCancel,
    ) {
        BackupSheetLine(
            stringResource(if (single != null) R.string.settings_backup_remove_key_message else R.string.settings_backup_remove_keys_message)
        )
    }
}

/**
 * Flow C1: opens a v4 file with its recovery key, which its field shows as
 * typed, or with a passkey or security key from its keyring. Nothing closes
 * while it unlocks; [overlay] carries the sheets over it (C2's confirm among them).
 */
@Composable
internal fun BackupUnlockPage(
    displayName: String?,
    state: BackupRestoreKeyUiState,
    isRestoring: Boolean,
    onInputChange: (String) -> Unit,
    onUnlock: () -> Unit,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onUsePasskey: () -> Unit = {},
    onUseSecurityKey: () -> Unit = {},
    // Both kinds in the keyring: the two-choice sheet.
    onUseKeyChoice: () -> Unit = {},
    // Null: no password manager, no chip.
    onUseSavedKey: (() -> Unit)? = null,
    overlay: @Composable () -> Unit = {},
) {
    val isBusy = state.isUnlocking || isRestoring
    val canUnlock = RecoveryKey.parse(state.input) != null && !isBusy
    val cancel = { if (!isBusy) onCancel() }
    BackupFullScreenPage(
        onBack = cancel,
        closeLabel = stringResource(R.string.cancel),
        closeEnabled = !isBusy,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_unlock),
                onClick = onUnlock,
                enabled = canUnlock || state.isUnlocking,
                isInProgress = state.isUnlocking,
                modifier = Modifier.weight(1f),
            )
        },
        overlay = overlay,
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_unlock_title))
        displayName?.let { BackupFileName(it) }
        val hasPasskey = state.passkeySlots.isNotEmpty()
        val hasSecurityKey = state.securityKeySlots.isNotEmpty()
        val hasKeys = hasPasskey || hasSecurityKey
        if (hasKeys) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // One button names what the keyring has.
                BackupButton(
                    text = stringResource(
                        when {
                            hasPasskey && hasSecurityKey -> R.string.settings_backup_use_passkey_or_security_key
                            hasSecurityKey -> R.string.settings_backup_use_security_key
                            else -> R.string.settings_backup_use_passkey
                        }
                    ),
                    onClick = when {
                        hasPasskey && hasSecurityKey -> onUseKeyChoice
                        hasSecurityKey -> onUseSecurityKey
                        else -> onUsePasskey
                    },
                    enabled = !isBusy,
                    tonal = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.keyErrorRes?.let { BackupErrorLine(stringResource(it)) }
            }
            Text(
                text = stringResource(R.string.settings_backup_unlock_or_recovery_key),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        RecoveryKeyField(
            value = state.input,
            onValueChange = onInputChange,
            // Under "or recovery key" the field needs no label or helper of its own.
            showLabel = !hasKeys,
            errorMessage = when {
                state.isNotAKey -> stringResource(R.string.settings_backup_key_not_a_key)
                state.isWrongKey -> stringResource(R.string.settings_backup_unlock_wrong_key)
                state.isNoSavedKey -> stringResource(R.string.settings_backup_key_no_saved)
                else -> null
            },
            onDone = { if (canUnlock) onUnlock() },
        )
        RecoveryKeyFieldChips(
            enabled = !isBusy,
            onInputChange = onInputChange,
            onUseSavedKey = onUseSavedKey,
            onScan = onScan,
        )
    }
}

/**
 * Under the recovery key field: Use saved key (where a password manager can
 * answer), Paste, and Scan on Unlock. They wrap on a narrow page.
 */
@Composable
private fun RecoveryKeyFieldChips(
    enabled: Boolean,
    onInputChange: (String) -> Unit,
    onUseSavedKey: (() -> Unit)?,
    onScan: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        onUseSavedKey?.let {
            BackupChipButton(
                text = stringResource(R.string.settings_backup_key_use_saved),
                icon = Icons.Rounded.Password,
                enabled = enabled,
                onClick = it,
            )
        }
        BackupChipButton(
            text = stringResource(R.string.settings_backup_key_paste),
            icon = Icons.Rounded.ContentPaste,
            enabled = enabled,
            onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    // Its text only: coerceToText would read a whole
                    // content URI's document here, on the main thread.
                    ?.text
                    ?.let { onInputChange(RecoveryKey.fieldSymbols(it)) }
            },
        )
        onScan?.let {
            BackupChipButton(
                text = stringResource(R.string.settings_backup_key_scan),
                icon = Icons.Rounded.QrCodeScanner,
                enabled = enabled,
                onClick = it,
            )
        }
    }
}

/**
 * Flow C for a v2/v3 file: its password, then Restore. The page is secure,
 * as Show password puts it on screen. Nothing closes while it restores.
 */
@Composable
internal fun BackupRestorePasswordPage(
    displayName: String?,
    isInProgress: Boolean,
    minimumPasswordLength: Int,
    onRestore: (String) -> Unit,
    onCancel: () -> Unit,
    isWrongPassword: Boolean = false,
    onPasswordEdited: () -> Unit = {},
) {
    // Not saveable: a password never goes into the saved-state bundle.
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showValidationError by remember { mutableStateOf(false) }
    val validationError = validateBackupPasswordInput(password, minimumPasswordLength)
    val submit = {
        if (!isInProgress) {
            if (validationError == null) onRestore(password) else showValidationError = true
        }
    }
    val cancel = { if (!isInProgress) onCancel() }
    BackupFullScreenPage(
        onBack = cancel,
        closeLabel = stringResource(R.string.cancel),
        closeEnabled = !isInProgress,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_restore_confirm),
                onClick = submit,
                isInProgress = isInProgress,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_restore_password_title))
        displayName?.let { BackupFileName(it) }
        Text(
            text = stringResource(R.string.settings_backup_restore_key_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val errorMessage = when (validationError.takeIf { showValidationError }) {
            BackupPasswordValidationError.REQUIRED -> stringResource(R.string.settings_backup_password_required)
            BackupPasswordValidationError.TOO_SHORT ->
                stringResource(R.string.settings_backup_password_min_length, minimumPasswordLength)
            null -> if (isWrongPassword) stringResource(R.string.settings_backup_restore_failed) else null
        }
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                showValidationError = false
                onPasswordEdited()
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.settings_backup_password_label)) },
            singleLine = true,
            enabled = !isInProgress,
            isError = errorMessage != null,
            // No helper line: an error adds its own.
            supportingText = errorMessage?.let { message -> { Text(text = message) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(
                            if (passwordVisible) R.string.settings_backup_password_hide else R.string.settings_backup_password_show
                        ),
                    )
                }
            },
        )
    }
}

/**
 * A secure full-screen window: screenshots, recording and the recents
 * thumbnail are blocked on this window only; the activity's own "hide screen
 * content" setting is untouched. Hidden, not closed, under the app lock, as the
 * Haze modals are. [closeLabel] null drops the X ([closeIcon]); [onBack] is system Back.
 * [overlay] composes inside the window, so its sheets open above the page.
 */
@Composable
private fun BackupFullScreenPage(
    onBack: () -> Unit,
    closeLabel: String?,
    bottomBar: @Composable RowScope.() -> Unit,
    closeEnabled: Boolean = true,
    closeIcon: ImageVector = Icons.Rounded.Close,
    overlay: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    // Previews never resume, so the window gate would hide it: draw inline.
    if (LocalInspectionMode.current) {
        BackupFullScreenPageLayout(onBack, closeLabel, closeIcon, closeEnabled, bottomBar, content)
        overlay()
        return
    }
    if (!rememberModalWindowAllowed(onDismissRequest = onBack)) {
        return
    }
    NavigationLockEffect(active = true)
    Dialog(onDismissRequest = onBack, properties = SecureFullScreenDialogProperties) {
        // The dialog window draws behind the bars with its own appearance,
        // which defaults to light icons; match the surface instead.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val lightBars = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            dialogWindow?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        BackupFullScreenPageLayout(
            onBack, closeLabel, closeIcon, closeEnabled, bottomBar, content, Modifier.hiddenUnderAppLock(),
        )
        overlay()
    }
}

@Composable
private fun BackupFullScreenPageLayout(
    onClose: () -> Unit,
    closeLabel: String?,
    closeIcon: ImageVector,
    closeEnabled: Boolean,
    bottomBar: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding(),
        ) {
            if (closeLabel != null) {
                IconButton(onClick = onClose, enabled = closeEnabled, modifier = Modifier.padding(4.dp)) {
                    Icon(imageVector = closeIcon, contentDescription = closeLabel)
                }
            } else {
                Spacer(modifier = Modifier.height(56.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = dimensionResource(R.dimen.padding_large)),
                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium)),
                content = content,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = dimensionResource(R.dimen.padding_large),
                        end = dimensionResource(R.dimen.padding_large),
                        top = dimensionResource(R.dimen.padding_medium),
                        bottom = dimensionResource(R.dimen.padding_large),
                    ),
                horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
                verticalAlignment = Alignment.CenterVertically,
                content = bottomBar,
            )
        }
    }
}

@Composable
private fun BackupPageTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun BackupStateIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun BackupFileName(displayName: String) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Description,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The key in its groups, with Copy, and its QR on Show. Below Android 13,
 * which confirms a copy itself, "Recovery key copied" shows under Copy:
 * a snackbar would sit under this window.
 */
@Composable
private fun RecoveryKeyCard(recoveryKey: String, showQr: Boolean = false) {
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val formattedKey = RecoveryKey.format(recoveryKey)
    var copied by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showQr) {
                RecoveryKeyQrCode(recoveryKey = recoveryKey)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = formattedKey },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                formattedKey.split('-').forEach { group ->
                    Text(
                        text = group,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            BackupChipButton(
                text = stringResource(R.string.settings_backup_key_copy),
                iconPainter = painterResource(R.drawable.ic_content_copy),
                onClick = {
                    clipboard?.setPrimaryClip(recoveryKeyClip(formattedKey))
                    copied = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                },
            )
            if (copied) {
                Text(
                    text = stringResource(R.string.settings_backup_key_copied),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Under the key card. Saved: the password manager has this key, and the button rests. */
@Composable
private fun SaveToPasswordManagerButton(isSaved: Boolean, onClick: () -> Unit) {
    BackupButton(
        text = stringResource(
            if (isSaved) R.string.settings_backup_key_saved_to_password_manager else R.string.settings_backup_key_save_to_password_manager
        ),
        icon = if (isSaved) Icons.Rounded.Check else Icons.Rounded.Password,
        onClick = onClick,
        enabled = !isSaved,
        tonal = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Black on white in both themes with the quiet zone inside the white, since
 * some scanners fail on inverted codes. Fills the card width up to a cap.
 */
@Composable
private fun RecoveryKeyQrCode(
    recoveryKey: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(recoveryKey) { recoveryKeyQrMatrix(recoveryKey) }
    val description = stringResource(R.string.settings_backup_key_qr_description)
    Canvas(
        modifier = modifier
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .semantics { contentDescription = description },
    ) {
        // Whole pixels per module, centered, so modules don't blur or seam.
        val module = floor(size.width / matrix.width)
        val origin = (size.width - module * matrix.width) / 2f
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(origin + x * module, origin + y * module),
                        size = Size(module, module),
                    )
                }
            }
        }
    }
}

/**
 * The QR for E1: only the 16 canonical characters, which alphanumeric mode
 * fits in version 1 (21x21) at error correction M, plus a 4-module quiet zone.
 */
internal fun recoveryKeyQrMatrix(recoveryKey: String): BitMatrix = QRCodeWriter().encode(
    recoveryKey,
    BarcodeFormat.QR_CODE,
    0,
    0,
    mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to QR_QUIET_ZONE_MODULES,
    ),
)

private const val QR_QUIET_ZONE_MODULES = 4

@Composable
private fun BackupKeyNote(
    painter: Painter,
    text: String,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BackupErrorLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

/** Paste, Scan, Copy and Keep: a labelled tonal button. */
@Composable
private fun BackupChipButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
) {
    FilledTonalButton(onClick = onClick, enabled = enabled) {
        val iconModifier = Modifier.size(18.dp)
        when {
            icon != null -> Icon(imageVector = icon, contentDescription = null, modifier = iconModifier)
            iconPainter != null -> Icon(painter = iconPainter, contentDescription = null, modifier = iconModifier)
        }
        if (icon != null || iconPainter != null) Spacer(modifier = Modifier.width(8.dp))
        Text(text = text)
    }
}

/**
 * A page's or sheet's action button. At work it shows a spinner and its tap
 * does nothing, so a second tap can't start the work again.
 */
@Composable
private fun BackupButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isInProgress: Boolean = false,
    tonal: Boolean = false,
    icon: ImageVector? = null,
) {
    val guardedClick = { if (!isInProgress) onClick() }
    val label: @Composable RowScope.() -> Unit = {
        if (isInProgress) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
            )
        } else {
            icon?.let {
                Icon(imageVector = it, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(text = text)
        }
    }
    if (tonal) {
        FilledTonalButton(onClick = guardedClick, enabled = enabled, modifier = modifier, content = label)
    } else {
        Button(onClick = guardedClick, enabled = enabled, modifier = modifier, content = label)
    }
}

/**
 * The recovery key input for unlock (C1). Not masked, since typos have to be
 * visible. The value is the bare symbols ([RecoveryKey.fieldSymbols]);
 * [RecoveryKeyVisualTransformation] shows the groups. [errorMessage] takes the
 * helper's place, or adds a line where there is none ([showLabel] false).
 */
@Composable
internal fun RecoveryKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    errorMessage: String? = null,
    onDone: () -> Unit = {},
    isPasswordField: Boolean = true,
) {
    val label = stringResource(R.string.settings_backup_key_field_label)
    val helper = stringResource(R.string.settings_backup_key_field_helper)
    val monospace = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(RecoveryKey.fieldSymbols(it)) },
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                if (isPasswordField) contentType = ContentType.Password
                if (!showLabel) contentDescription = label
            },
        label = if (showLabel) {
            { Text(text = label) }
        } else {
            null
        },
        placeholder = { Text(text = RECOVERY_KEY_PLACEHOLDER, style = monospace) },
        textStyle = monospace,
        singleLine = true,
        isError = errorMessage != null,
        supportingText = (errorMessage ?: helper.takeIf { showLabel })?.let { text -> { Text(text = text) } },
        // Password keeps the keyboard from learning or suggesting the key.
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        visualTransformation = RecoveryKeyVisualTransformation,
    )
}

private const val RECOVERY_KEY_PLACEHOLDER = "XXXX-XXXX-XXXX-XXXX"

/** Shows `XXXX-XXXX-XXXX-XXXX` while the value stays the bare symbols. */
internal object RecoveryKeyVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val length = text.length
        return TransformedText(
            AnnotatedString(RecoveryKey.format(text.text)),
            object : OffsetMapping {
                // A dash follows every 4th symbol that has one after it; a
                // cursor right after a group stays before its dash.
                override fun originalToTransformed(offset: Int): Int =
                    offset + if (offset > 0) (offset - 1) / GROUP_LENGTH else 0

                // Each group plus its dash is 5 characters wide.
                override fun transformedToOriginal(offset: Int): Int =
                    (offset - offset / (GROUP_LENGTH + 1)).coerceAtMost(length)
            },
        )
    }

    private const val GROUP_LENGTH = 4
}

private const val RECOVERY_KEY_CLIP_LABEL = "featherline-recovery-key"

// The sensitive extra keeps clipboard previews and keyboard clipboard history
// from showing the key. Below API 33 the constant doesn't exist; the literal
// is what it resolves to and what keyboards check.
private fun recoveryKeyClip(text: String): ClipData =
    ClipData.newPlainText(RECOVERY_KEY_CLIP_LABEL, text).apply {
        description.extras = PersistableBundle().apply {
            putBoolean(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ClipDescription.EXTRA_IS_SENSITIVE
                } else {
                    "android.content.extra.IS_SENSITIVE"
                },
                true,
            )
        }
    }

private val SecureFullScreenDialogProperties = DialogProperties(
    securePolicy = SecureFlagPolicy.SecureOn,
    usePlatformDefaultWidth = false,
    // Edge to edge like the activity; the content pads for the bars.
    decorFitsSystemWindows = false,
)

// ---------------------------------------------------------------------------
// Sheets: a one-tap question; closing one is Cancel and loses nothing. While
// its action runs, its button spins and the sheet doesn't close.
// ---------------------------------------------------------------------------

/**
 * Flow A, after the key is confirmed: offers a passkey before the folder
 * picker. Back is Not now. [isAdded]: "Passkey added" for a moment.
 */
@Composable
internal fun BackupPasskeyOfferSheet(
    isInProgress: Boolean,
    messageRes: Int?,
    onNotNow: () -> Unit,
    onAdd: () -> Unit,
    isAdded: Boolean = false,
) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_passkey_offer_title),
        icon = Icons.Outlined.Fingerprint,
        dismissLabel = stringResource(R.string.settings_backup_passkey_offer_not_now),
        confirmLabel = stringResource(R.string.settings_backup_add_passkey),
        doneLabel = stringResource(R.string.settings_backup_passkey_add_success).takeIf { isAdded },
        isInProgress = isInProgress,
        onConfirm = onAdd,
        onDismiss = onNotNow,
    ) {
        BackupSheetLine(stringResource(R.string.settings_backup_passkey_offer_message))
        BackupKeyNote(
            painter = rememberVectorPainter(Icons.Outlined.Shield),
            text = stringResource(R.string.settings_backup_add_passkey_notice),
        )
        messageRes?.let { BackupErrorLine(stringResource(it)) }
    }
}

/** E2: what Replace does, before the device credential. */
@Composable
internal fun BackupReplaceKeySheet(
    onReplace: () -> Unit,
    onCancel: () -> Unit,
) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_replace_key_title),
        icon = Icons.Rounded.Autorenew,
        confirmLabel = stringResource(R.string.settings_backup_replace_key_confirm),
        onConfirm = onReplace,
        onDismiss = onCancel,
    ) {
        BackupSheetLine(stringResource(R.string.settings_backup_replace_key_message))
    }
}

/** E3 Add passkey: who else can open the backups. [isAdded]: back for a moment, with "Passkey added". */
@Composable
internal fun BackupAddPasskeyNoticeSheet(
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    isAdded: Boolean = false,
) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_add_passkey),
        icon = Icons.Outlined.Fingerprint,
        confirmLabel = stringResource(R.string.settings_backup_add_passkey_continue),
        doneLabel = stringResource(R.string.settings_backup_passkey_add_success).takeIf { isAdded },
        onConfirm = onContinue,
        onDismiss = onCancel,
    ) {
        BackupKeyNote(
            painter = rememberVectorPainter(Icons.Outlined.Shield),
            text = stringResource(R.string.settings_backup_add_passkey_notice),
        )
    }
}

/** E3 Remove passkey or security key, after the credential. */
@Composable
internal fun BackupRemoveSlotSheet(
    slot: KeyringSlot,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    BackupConfirmSheet(
        title = stringResource(
            if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) {
                R.string.settings_backup_remove_security_key_title
            } else {
                R.string.settings_backup_remove_passkey_title
            }
        ),
        subtitle = stringResource(R.string.settings_backup_passkey_added, backupKeyDateLabel(slot.createdAt)),
        icon = Icons.Outlined.Delete,
        confirmLabel = stringResource(R.string.remove),
        onConfirm = onRemove,
        onDismiss = onCancel,
    ) {
        BackupSheetLine(stringResource(R.string.settings_backup_remove_key_message))
    }
}

/**
 * Flow C2: the v4 confirm. On a No-key device it offers to keep the file's
 * recovery key ([BackupRestoreKeyUiState.canAdopt]). Locked while restoring:
 * closing would wipe the bytes and MK the restore is still reading.
 */
@Composable
internal fun BackupRestoreConfirmSheet(
    displayName: String?,
    state: BackupRestoreKeyUiState,
    isInProgress: Boolean,
    onAdoptChange: (Boolean) -> Unit,
    onRestore: () -> Unit,
    onCancel: () -> Unit,
) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_restore_confirm_title),
        confirmLabel = stringResource(R.string.settings_backup_restore_confirm),
        isInProgress = isInProgress,
        onConfirm = onRestore,
        onDismiss = onCancel,
    ) {
        displayName?.let { BackupFileName(it) }
        BackupSheetLine(stringResource(R.string.settings_backup_restore_key_message))
        if (state.canAdopt) {
            HrtSection(title = null, topPadding = false) {
                item {
                    SettingsSegmentedListItem(
                        title = stringResource(R.string.settings_backup_restore_adopt_key),
                        supportingText = stringResource(
                            if (state.adopt) R.string.settings_backup_restore_adopt_key_on else R.string.settings_backup_restore_adopt_key_off
                        ),
                        enabled = !isInProgress,
                        onClick = { onAdoptChange(!state.adopt) },
                        trailingContent = {
                            Switch(checked = state.adopt, onCheckedChange = null, enabled = !isInProgress)
                        },
                    )
                }
            }
        }
    }
}

/** E3 Add or C1, when both kinds can work: Passkey or Security key. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupKeyChoiceSheet(
    title: String,
    securityKeyDetail: String,
    onPasskey: () -> Unit,
    onSecurityKey: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    BackupSheet(sheetState = sheetState, onDismiss = onDismiss) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = dimensionResource(R.dimen.padding_medium)),
        )
        val choices = listOf(
            Triple(Icons.Outlined.Fingerprint, R.string.settings_backup_passkey, stringResource(R.string.settings_backup_choice_passkey_detail)) to onPasskey,
            Triple(Icons.Outlined.Key, R.string.settings_backup_security_key, securityKeyDetail) to onSecurityKey,
        )
        HrtSection(title = null, topPadding = false) {
            choices.forEach { (labels, onClick) ->
                item {
                    SettingsSegmentedListItem(
                        title = stringResource(labels.second),
                        supportingText = labels.third,
                        onClick = { hideBottomSheet(scope, sheetState, onClick) },
                        leadingContent = {
                            SettingsLeadingIconSlot(icon = labels.first, tint = MaterialTheme.colorScheme.primary)
                        },
                    )
                }
            }
        }
    }
}

/**
 * E4 (Add, C1, Keep): the key's PIN first ([prompt]'s PIN step), then
 * discovery with [status]'s line. Back and Cancel cancel; the check stands
 * alone, without Cancel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSecurityKeySheet(
    status: SecurityKeyStatus?,
    prompt: SecurityKeyPromptUiState,
    onSubmitPin: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // The status is cleared a moment before the sheet closes (discovery stops,
    // the keyring is written): the last one stays meanwhile, so the check mark
    // doesn't fall back to "Waiting for your key…". Each PIN step starts over.
    val lastStatus = remember(prompt.needsPin) { arrayOfNulls<SecurityKeyStatus>(1) }
    if (status != null) lastStatus[0] = status
    @Suppress("NAME_SHADOWING")
    val status = status ?: lastStatus[0]
    BackupSheet(sheetState = sheetState, onDismiss = onCancel) {
        // Not saveable: a PIN never goes into the saved-state bundle.
        // Cleared each time the PIN step comes back (a wrong PIN).
        var pin by remember(prompt.needsPin) { mutableStateOf("") }
        if (prompt.needsPin) {
            BackupSheetHead(title = stringResource(R.string.settings_backup_security_key_prompt_title), icon = Icons.Outlined.Key)
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text(text = stringResource(R.string.settings_backup_security_key_pin_label)) },
                singleLine = true,
                isError = prompt.isWrongPin,
                supportingText = if (prompt.isWrongPin) {
                    {
                        Text(
                            text = prompt.pinRetries?.let { retries ->
                                pluralStringResource(R.plurals.settings_backup_security_key_wrong_pin, retries, retries)
                            } ?: stringResource(R.string.settings_backup_security_key_pin_failed)
                        )
                    }
                } else {
                    null
                },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (pin.isNotEmpty()) onSubmitPin(pin) }),
                modifier = Modifier.fillMaxWidth(),
            )
            BackupSheetButtons {
                BackupButton(
                    text = stringResource(R.string.cancel),
                    onClick = onCancel,
                    tonal = true,
                    modifier = Modifier.weight(1f),
                )
                BackupButton(
                    text = stringResource(R.string.settings_backup_add_passkey_continue),
                    onClick = { onSubmitPin(pin) },
                    enabled = pin.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Text(
                text = stringResource(R.string.settings_backup_security_key_prompt_title),
                style = MaterialTheme.typography.titleLarge,
            )
            SecurityKeyStatusBlock(status, isAdd = prompt.isAdd)
            if (status != SecurityKeyStatus.DONE) {
                BackupSheetButtons {
                    BackupButton(
                        text = stringResource(R.string.cancel),
                        onClick = onCancel,
                        tonal = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// The sheet's middle, from the moment it opens to the check, which says
// "Security key added" after Add ([isAdd]) and "Done" after C1 or Keep.
@Composable
private fun SecurityKeyStatusBlock(status: SecurityKeyStatus?, isAdd: Boolean) {
    val (lineRes, detailRes) = when (status) {
        SecurityKeyStatus.DONE ->
            (if (isAdd) R.string.settings_backup_security_key_add_success else R.string.settings_backup_key_done) to null
        SecurityKeyStatus.TOUCH -> R.string.settings_backup_security_key_touch to null
        SecurityKeyStatus.TOUCH_AGAIN -> R.string.settings_backup_security_key_touch_again to null
        SecurityKeyStatus.KEEP_HOLDING -> R.string.settings_backup_security_key_keep_holding to null
        SecurityKeyStatus.NFC_OFF -> R.string.settings_backup_security_key_nfc_off to
            R.string.settings_backup_security_key_nfc_off_message
        else -> R.string.settings_backup_security_key_waiting to R.string.settings_backup_security_key_prompt_message
    }
    BackupSheetState(
        icon = if (status == SecurityKeyStatus.DONE) Icons.Rounded.Check else Icons.Rounded.Nfc,
        line = stringResource(lineRes),
        detail = detailRes?.let { stringResource(it) },
        hasSpinner = status == null || status == SecurityKeyStatus.WAITING || status == SecurityKeyStatus.KEEP_HOLDING,
    )
}

// A sheet's centered state: the icon in its circle, a line, a detail under it.
@Composable
private fun BackupSheetState(icon: ImageVector, line: String, detail: String? = null, hasSpinner: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BackupStateIcon(icon)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasSpinner) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            Text(text = line, style = MaterialTheme.typography.titleMedium)
        }
        detail?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * A one-tap question: [icon] and [title] (with [subtitle]), [content], then
 * the dismiss and confirm buttons side by side. While [isInProgress] the
 * confirm spins and neither the buttons, Back, a scrim tap nor a drag close it.
 * [doneLabel]: the action is done, and the sheet shows only its title, a
 * check and this line until the caller closes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupConfirmSheet(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    subtitle: String? = null,
    dismissLabel: String = stringResource(R.string.cancel),
    isInProgress: Boolean = false,
    doneLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val locked by rememberUpdatedState(isInProgress || doneLabel != null)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !locked },
    )
    val scope = rememberCoroutineScope()
    val dismiss = { if (!locked) onDismiss() }
    BackupSheet(sheetState = sheetState, onDismiss = dismiss) {
        if (doneLabel != null) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            BackupSheetState(icon = Icons.Rounded.Check, line = doneLabel)
            return@BackupSheet
        }
        BackupSheetHead(title = title, icon = icon, subtitle = subtitle)
        content()
        BackupSheetButtons {
            BackupButton(
                text = dismissLabel,
                // Slides away as Back and a scrim tap do, then cancels.
                onClick = { if (!isInProgress) hideBottomSheet(scope, sheetState, onDismiss) },
                enabled = !isInProgress,
                tonal = true,
                modifier = Modifier.weight(1f),
            )
            BackupButton(
                text = confirmLabel,
                onClick = onConfirm,
                isInProgress = isInProgress,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BackupSheetHead(title: String, icon: ImageVector? = null, subtitle: String? = null) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun BackupSheetLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BackupSheetButtons(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = dimensionResource(R.dimen.padding_small)),
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupSheet(
    sheetState: androidx.compose.material3.SheetState,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val navigationBarBottomPadding = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }
    HazeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = dimensionResource(R.dimen.padding_large),
                    end = dimensionResource(R.dimen.padding_large),
                    bottom = dimensionResource(R.dimen.padding_large) + navigationBarBottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium)),
            content = content,
        )
    }
}

/** A main-page row at work is the one that spins; the rest wait, dimmed. */
internal fun Modifier.backupRowDimmed(dimmed: Boolean): Modifier = if (dimmed) alpha(0.38f) else this

// ---------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------

private const val PREVIEW_RECOVERY_KEY = "K7QM3XRT9F2BHW4D"
private const val PREVIEW_FILE_NAME = "featherline-backup-2026-10-12_23-31-04.hrtbackup"
private const val PREVIEW_DATE_LABEL = "12 Oct 2026"

internal fun previewKeyringSlot(type: String, id: String = type): KeyringSlot = KeyringSlot(
    type = type,
    id = id,
    createdAt = LocalDate.of(2026, 10, 12).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    wrapped = "",
)

@Preview(name = "Key reveal · first backup", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyRevealPagePreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyRevealPage(
            state = BackupKeySetupUiState(recoveryKey = PREVIEW_RECOVERY_KEY),
            onClose = {},
            onSaved = {},
            onDiscard = {},
            onKeepKey = {},
            onSaveToPasswordManager = {},
        )
    }
}

@Preview(name = "Key reveal · no password manager", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyRevealPageNoPasswordManagerPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyRevealPage(
            state = BackupKeySetupUiState(recoveryKey = PREVIEW_RECOVERY_KEY),
            onClose = {},
            onSaved = {},
            onDiscard = {},
            onKeepKey = {},
        )
    }
}

@Composable
private fun BackupKeyConfirmPagePreviewContent(
    state: BackupKeyConfirmUiState = BackupKeyConfirmUiState(),
    isInProgress: Boolean = false,
) {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyConfirmPage(
            state = state,
            isInProgress = isInProgress,
            onInputChange = {},
            onConfirm = {},
            onBack = {},
            onUseSavedKey = {},
        )
    }
}

@Preview(name = "Confirm key", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPagePreview() {
    BackupKeyConfirmPagePreviewContent()
}

@Preview(name = "Confirm key · not the key shown", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPageWrongPreview() {
    BackupKeyConfirmPagePreviewContent(
        BackupKeyConfirmUiState(input = PREVIEW_RECOVERY_KEY, errorRes = R.string.settings_backup_key_confirm_wrong)
    )
}

@Preview(name = "Confirm key · no saved key found", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPageNoSavedKeyPreview() {
    BackupKeyConfirmPagePreviewContent(BackupKeyConfirmUiState(errorRes = R.string.settings_backup_key_no_saved))
}

@Preview(name = "Confirm key · at work", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPageInProgressPreview() {
    BackupKeyConfirmPagePreviewContent(BackupKeyConfirmUiState(input = PREVIEW_RECOVERY_KEY), isInProgress = true)
}

@Preview(name = "Key reveal · replace, discard sheet", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyRevealPageDiscardPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyRevealPage(
            state = BackupKeySetupUiState(recoveryKey = PREVIEW_RECOVERY_KEY, isReplace = true, isDiscardShown = true),
            onClose = {},
            onSaved = {},
            onDiscard = {},
            onKeepKey = {},
        )
    }
}

@Preview(name = "Passkey offer", showBackground = true, widthDp = 390)
@Composable
private fun BackupPasskeyOfferSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupPasskeyOfferSheet(isInProgress = false, messageRes = null, onNotNow = {}, onAdd = {})
    }
}

@Preview(name = "Passkey offer · added", showBackground = true, widthDp = 390)
@Composable
private fun BackupPasskeyOfferSheetAddedPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupPasskeyOfferSheet(isInProgress = true, messageRes = null, onNotNow = {}, onAdd = {}, isAdded = true)
    }
}

@Preview(name = "Recovery key · show with QR", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupRecoveryKeyPagePreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRecoveryKeyPage(
            recoveryKey = PREVIEW_RECOVERY_KEY,
            createdLabel = stringResource(R.string.settings_backup_recovery_key_created, PREVIEW_DATE_LABEL),
            onDone = {},
            isSavedToPasswordManager = true,
            onSaveToPasswordManager = {},
        )
    }
}

@Composable
private fun BackupUnlockPagePreviewContent(state: BackupRestoreKeyUiState) {
    HrtTrackerTheme(dynamicColor = false) {
        BackupUnlockPage(
            displayName = PREVIEW_FILE_NAME,
            state = state,
            isRestoring = false,
            onInputChange = {},
            onUnlock = {},
            onScan = {},
            onCancel = {},
            onUseSavedKey = {},
        )
    }
}

@Preview(name = "Unlock (C1) · recovery key only", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPagePreview() {
    BackupUnlockPagePreviewContent(BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false))
}

@Preview(name = "Unlock (C1) · passkey or security key", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPageBothPreview() {
    BackupUnlockPagePreviewContent(
        BackupRestoreKeyUiState(
            isUnlocked = false,
            canAdopt = false,
            input = PREVIEW_RECOVERY_KEY,
            passkeySlots = listOf(previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY)),
            securityKeySlots = listOf(previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY)),
        )
    )
}

@Preview(name = "Unlock (C1) · use passkey, failed", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPagePasskeyFailedPreview() {
    BackupUnlockPagePreviewContent(
        BackupRestoreKeyUiState(
            isUnlocked = false,
            canAdopt = false,
            passkeySlots = listOf(previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY)),
            keyErrorRes = R.string.settings_backup_passkey_no_provider,
        )
    )
}

@Preview(name = "Unlock (C1) · wrong key", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPageWrongKeyPreview() {
    BackupUnlockPagePreviewContent(
        BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false, input = PREVIEW_RECOVERY_KEY, isWrongKey = true)
    )
}

@Preview(name = "Unlock (C1) · not a key", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPageNotAKeyPreview() {
    BackupUnlockPagePreviewContent(BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false, isNotAKey = true))
}

@Preview(name = "Unlock (C1) · no saved key found", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPageNoSavedKeyPreview() {
    BackupUnlockPagePreviewContent(BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false, isNoSavedKey = true))
}

@Preview(name = "Older backup · password", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupRestorePasswordPagePreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRestorePasswordPage(
            displayName = PREVIEW_FILE_NAME,
            isInProgress = false,
            minimumPasswordLength = 6,
            onRestore = {},
            onCancel = {},
        )
    }
}

@Preview(name = "Restore confirm (C2) · adopt key", showBackground = true, widthDp = 390)
@Composable
private fun BackupRestoreConfirmSheetAdoptPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRestoreConfirmSheet(
            displayName = PREVIEW_FILE_NAME,
            state = BackupRestoreKeyUiState(isUnlocked = true, canAdopt = true),
            isInProgress = false,
            onAdoptChange = {},
            onRestore = {},
            onCancel = {},
        )
    }
}

@Preview(name = "Restore confirm (C2)", showBackground = true, widthDp = 390)
@Composable
private fun BackupRestoreConfirmSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRestoreConfirmSheet(
            displayName = PREVIEW_FILE_NAME,
            state = BackupRestoreKeyUiState(isUnlocked = true, canAdopt = false),
            isInProgress = true,
            onAdoptChange = {},
            onRestore = {},
            onCancel = {},
        )
    }
}

@Preview(name = "Replace key", showBackground = true, widthDp = 390)
@Composable
private fun BackupReplaceKeySheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupReplaceKeySheet(onReplace = {}, onCancel = {})
    }
}

@Composable
private fun BackupNewKeyActivePagePreviewContent(state: NewKeyActiveUiState, overlay: @Composable () -> Unit = {}) {
    HrtTrackerTheme(dynamicColor = false) {
        BackupNewKeyActivePage(state = state, onKeep = {}, onDone = {}, onBackUpNow = {}, overlay = overlay)
    }
}

private val previewOldSlots = listOf(
    previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY, "p1"),
    previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY, "p2"),
    previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY, "s1"),
)

@Preview(name = "New key active · keys to keep", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupNewKeyActiveKeysPreview() {
    BackupNewKeyActivePagePreviewContent(NewKeyActiveUiState(slots = previewOldSlots))
}

@Preview(name = "New key active · one kept, one at work", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupNewKeyActiveKeptPreview() {
    BackupNewKeyActivePagePreviewContent(
        NewKeyActiveUiState(slots = previewOldSlots, keptIds = setOf("p1"), keepingId = "p2")
    )
}

@Preview(name = "New key active · no keys", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupNewKeyActivePreview() {
    BackupNewKeyActivePagePreviewContent(NewKeyActiveUiState(slots = emptyList()))
}

@Preview(name = "New key active · remove keys", showBackground = true, widthDp = 390)
@Composable
private fun BackupRemoveKeysSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRemoveKeysSheet(unkept = previewOldSlots.drop(1), onRemove = {}, onCancel = {})
    }
}

@Preview(name = "Add passkey notice", showBackground = true, widthDp = 390)
@Composable
private fun BackupAddPasskeyNoticeSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupAddPasskeyNoticeSheet(onContinue = {}, onCancel = {})
    }
}

@Preview(name = "Add passkey · added", showBackground = true, widthDp = 390)
@Composable
private fun BackupAddPasskeyAddedSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupAddPasskeyNoticeSheet(onContinue = {}, onCancel = {}, isAdded = true)
    }
}

@Preview(name = "Remove passkey", showBackground = true, widthDp = 390)
@Composable
private fun BackupRemoveSlotSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRemoveSlotSheet(slot = previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY), onRemove = {}, onCancel = {})
    }
}

@Preview(name = "Add key choice sheet", showBackground = true, widthDp = 390)
@Composable
private fun BackupKeyChoiceSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyChoiceSheet(
            title = stringResource(R.string.settings_backup_add_passkey_or_security_key),
            securityKeyDetail = stringResource(R.string.settings_backup_choice_security_key_detail_with_pin),
            onPasskey = {},
            onSecurityKey = {},
            onDismiss = {},
        )
    }
}

@Composable
private fun BackupSecurityKeySheetPreviewContent(
    status: SecurityKeyStatus? = null,
    prompt: SecurityKeyPromptUiState = SecurityKeyPromptUiState(),
) {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSecurityKeySheet(status = status, prompt = prompt, onSubmitPin = {}, onCancel = {})
    }
}

@Preview(name = "Security key (E4) · PIN", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetPinPreview() {
    BackupSecurityKeySheetPreviewContent(prompt = SecurityKeyPromptUiState(needsPin = true))
}

@Preview(name = "Security key (E4) · wrong PIN, retries left", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetWrongPinPreview() {
    BackupSecurityKeySheetPreviewContent(
        prompt = SecurityKeyPromptUiState(needsPin = true, isWrongPin = true, pinRetries = 2)
    )
}

@Preview(name = "Security key (E4) · waiting", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetWaitingPreview() {
    BackupSecurityKeySheetPreviewContent(status = SecurityKeyStatus.WAITING)
}

@Preview(name = "Security key (E4) · NFC off", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetNfcOffPreview() {
    BackupSecurityKeySheetPreviewContent(status = SecurityKeyStatus.NFC_OFF)
}

@Preview(name = "Security key (E4) · touch", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetTouchPreview() {
    BackupSecurityKeySheetPreviewContent(status = SecurityKeyStatus.TOUCH)
}

@Preview(name = "Security key (E4) · done after unlocking or keeping", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetDonePreview() {
    BackupSecurityKeySheetPreviewContent(status = SecurityKeyStatus.DONE)
}

@Preview(name = "Security key (E4) · added", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetAddedPreview() {
    BackupSecurityKeySheetPreviewContent(
        status = SecurityKeyStatus.DONE,
        prompt = SecurityKeyPromptUiState(isAdd = true),
    )
}
