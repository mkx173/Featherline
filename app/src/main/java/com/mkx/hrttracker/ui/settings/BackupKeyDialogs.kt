// LoadingIndicator, in the state circle of a sheet that waits.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.mkx.hrttracker.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.view.KeyEvent
import android.view.Window
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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
import com.mkx.hrttracker.data.backup.AuthenticatorNames
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.data.backup.PasskeySlots
import com.mkx.hrttracker.data.backup.RecoveryKey
import com.mkx.hrttracker.data.backup.SecurityKeyStatus
import com.mkx.hrttracker.ui.components.BackupPasswordValidationError
import com.mkx.hrttracker.ui.components.HazeModalBottomSheet
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.LocalChromeHazeState
import com.mkx.hrttracker.ui.components.hazeSourceArea
import com.mkx.hrttracker.ui.components.rememberChromeHazeState
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.HrtSectionHeader
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.SegmentedProgress
import com.mkx.hrttracker.ui.components.hiddenUnderAppLock
import com.mkx.hrttracker.ui.components.rememberModalWindowAllowed
import com.mkx.hrttracker.ui.components.rememberShownAtLeast
import com.mkx.hrttracker.ui.components.validateBackupPasswordInput
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.navigation.sharedAxisXEnterTransition
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitTransition
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// Full-screen pages: an X at top left, the buttons at the bottom. Secure windows, gated and hidden under the app lock.
// ---------------------------------------------------------------------------

/** A page of a full-screen flow; [step] orders it, for the slide's direction. */
private sealed interface BackupFlowPage {
    val step: Int

    data class Intro(val setup: BackupKeySetupUiState) : BackupFlowPage {
        override val step get() = 0
    }

    data class Key(val setup: BackupKeySetupUiState) : BackupFlowPage {
        override val step get() = 1
    }

    data class Confirm(val setup: BackupKeySetupUiState, val confirm: BackupKeyConfirmUiState) : BackupFlowPage {
        override val step get() = 2
    }

    data class Choose(val setup: BackupKeySetupUiState) : BackupFlowPage {
        override val step get() = 3
    }

    data class PasskeyVerify(val isInProgress: Boolean, val state: PasskeyVerifyUiState) : BackupFlowPage {
        override val step get() = 4
    }

    data class SetupDone(val state: SetupDoneUiState) : BackupFlowPage {
        override val step get() = 5
    }

    data class NewKeyActive(val state: NewKeyActiveUiState) : BackupFlowPage {
        override val step get() = 5
    }
}

/**
 * The setup (intro, key, confirm, Choose, Setup done) and Replace key (E2:
 * intro, new key, confirm, Choose, New key active) in one window: the Back
 * arrow (an X on the result pages) and the step bar stay, the page slides as
 * in onboarding. Shown while one of the states is set. [overlay] carries sheets of the caller's (E4 for Choose and Keep).
 */
@Composable
internal fun BackupKeyFlow(
    keySetup: BackupKeySetupUiState?,
    isPasskeyInProgress: Boolean,
    setupDone: SetupDoneUiState?,
    newKeyActive: NewKeyActiveUiState?,
    // The setup's "One more step"; a Keys page's is a sheet of its own.
    passkeyVerify: PasskeyVerifyUiState?,
    keyCreatedLabel: String?,
    onIntroContinue: () -> Unit,
    // The arrow and system Back until the key is installed: one step back; the intro leaves the flow.
    onBack: () -> Unit,
    // "Discard this key?"'s Discard.
    onCancelSetup: () -> Unit,
    onKeepKey: () -> Unit,
    onSaved: () -> Unit,
    onConfirmInputChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onChoose: (SetupChoice) -> Unit,
    // Choose's Not now: "Use only your recovery key?" first.
    onNotNowRequest: () -> Unit,
    onDismissNotNow: () -> Unit,
    // That sheet's Not now.
    onNotNow: () -> Unit,
    onSetupDone: () -> Unit,
    onUsePasskey: () -> Unit,
    onLeavePasskeyVerify: () -> Unit,
    onStopPasskeyVerify: () -> Unit,
    onDismissLeavePasskeyVerify: () -> Unit,
    onKeep: (KeyringSlot) -> Unit,
    onLeaveNewKeyActive: () -> Unit,
    onConfirmLeave: () -> Unit,
    onDismissLeave: () -> Unit,
    // New key active's password manager row.
    onSaveNewKey: () -> Unit = {},
    // Choose's Change password manager, under a passkey row no PRF disabled.
    onChangePasswordManager: () -> Unit = {},
    // Replace's intro, under its points: what happens to automatic backups, while they're on.
    replaceNote: String? = null,
    // Confirm's Paste found no key on the clipboard.
    onConfirmPasteEmpty: () -> Unit = {},
    // The window is on screen: a window it replaces (the Recovery key page's) can close.
    onShown: () -> Unit = {},
    overlay: @Composable () -> Unit = {},
) {
    val setupVerify = passkeyVerify?.takeIf { it.isSetup }
    val page: BackupFlowPage = when {
        keySetup != null -> when {
            keySetup.isIntroShown -> BackupFlowPage.Intro(keySetup)
            setupVerify != null -> BackupFlowPage.PasskeyVerify(isPasskeyInProgress, setupVerify)
            keySetup.isChoosing -> BackupFlowPage.Choose(keySetup)
            keySetup.confirm != null -> BackupFlowPage.Confirm(keySetup, keySetup.confirm)
            else -> BackupFlowPage.Key(keySetup)
        }

        setupDone != null -> BackupFlowPage.SetupDone(setupDone)
        newKeyActive != null -> BackupFlowPage.NewKeyActive(newKeyActive)
        else -> return
    }
    val isSetupBusy = keySetup != null && (keySetup.isInstalling || keySetup.busyChoice != null)
    // The top button, and system Back: one step back until the key is installed,
    // Done (an X) after it. Nothing is left behind by a step back, so only the
    // first page asks before the key is lost.
    val isResult = page is BackupFlowPage.SetupDone || page is BackupFlowPage.NewKeyActive
    val onClose: () -> Unit = when (page) {
        is BackupFlowPage.Intro, is BackupFlowPage.Key -> onBack
        is BackupFlowPage.Confirm, is BackupFlowPage.Choose -> { { if (!isSetupBusy) onBack() } }
        is BackupFlowPage.PasskeyVerify -> { { if (!page.isInProgress) onLeavePasskeyVerify() } }
        is BackupFlowPage.SetupDone -> onSetupDone
        is BackupFlowPage.NewKeyActive -> onLeaveNewKeyActive
    }
    val closeEnabled = when (page) {
        is BackupFlowPage.Confirm, is BackupFlowPage.Choose -> !isSetupBusy
        is BackupFlowPage.PasskeyVerify -> !page.isInProgress
        is BackupFlowPage.NewKeyActive -> page.state.keepingId == null
        else -> true
    }
    // The steps acted on; a result page shows the bar full. Choose is the 4th
    // where this phone offers a way to unlock; New key active's Keep stands in it.
    val (current, total) = when (page) {
        is BackupFlowPage.Intro -> page.step to page.setup.stepCount
        is BackupFlowPage.Key -> page.step to page.setup.stepCount
        is BackupFlowPage.Confirm -> page.step to page.setup.stepCount
        is BackupFlowPage.Choose -> page.step to page.setup.stepCount
        is BackupFlowPage.PasskeyVerify -> 3 to 4
        is BackupFlowPage.SetupDone -> page.state.stepCount to page.state.stepCount
        is BackupFlowPage.NewKeyActive -> if (page.state.hasRows) {
            3 to 4
        } else {
            page.state.stepCount to page.state.stepCount
        }
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    BackupSecureWindow(
        onBack = onClose,
        onShown = onShown,
        overlay = {
            if (keySetup?.isDiscardShown == true) {
                BackupConfirmSheet(
                    title = stringResource(R.string.settings_backup_key_discard_title),
                    confirmLabel = stringResource(R.string.unsaved_changes_discard),
                    isDestructive = true,
                    // "Go back", as on the flow's other sheets.
                    dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
                    onConfirm = onCancelSetup,
                    onDismiss = onKeepKey,
                ) {
                    BackupSheetLine(stringResource(R.string.settings_backup_key_discard_message))
                }
            }
            if (keySetup?.isNotNowShown == true) {
                BackupConfirmSheet(
                    title = stringResource(R.string.settings_backup_choose_not_now_title),
                    confirmLabel = stringResource(R.string.settings_backup_choose_not_now_confirm),
                    dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
                    onConfirm = onNotNow,
                    onDismiss = onDismissNotNow,
                ) {
                    BackupSheetLine(stringResource(R.string.settings_backup_choose_not_now_message))
                }
            }
            if (setupVerify?.isLeaveShown == true) {
                BackupStopPasskeySheet(onStop = onStopPasskeyVerify, onCancel = onDismissLeavePasskeyVerify)
            }
            if (newKeyActive?.isLeaveShown == true) {
                BackupRemoveKeysSheet(unkept = newKeyActive.unkept, onRemove = onConfirmLeave, onCancel = onDismissLeave)
            }
            overlay()
        },
    ) { modifier ->
        BackupPageFrame(
            onClose = onClose,
            closeLabel = stringResource(if (isResult) R.string.settings_backup_key_done else R.string.navigate_back),
            closeIcon = ImageVector.vectorResource(if (isResult) R.drawable.ic_close else R.drawable.ic_arrow_back),
            closeEnabled = closeEnabled,
            progress = current to total,
            modifier = modifier,
        ) {
            AnimatedContent(
                targetState = page,
                modifier = Modifier.weight(1f),
                contentKey = { it.step },
                transitionSpec = {
                    val forward = targetState.step > initialState.step
                    sharedAxisXEnterTransition(density, layoutDirection, forward) togetherWith
                            sharedAxisXExitTransition(density, layoutDirection, forward)
                },
                label = "backup-flow-page",
            ) { shown ->
                val pageModifier = Modifier.fillMaxSize()
                when (shown) {
                    is BackupFlowPage.Intro -> BackupIntroBody(
                        title = stringResource(
                            if (shown.setup.isReplace) R.string.settings_backup_replace_key else R.string.settings_backup_intro_title
                        ),
                        points = if (shown.setup.isReplace) {
                            ReplaceIntroPoints
                        } else {
                            FirstBackupIntroPoints.take(if (shown.setup.canUse(SetupChoice.PASSKEY)) 4 else 3)
                        },
                        note = replaceNote.takeIf { shown.setup.isReplace },
                        onContinue = onIntroContinue,
                        modifier = pageModifier,
                    )

                    is BackupFlowPage.Key -> BackupKeyRevealBody(
                        state = shown.setup,
                        onSaved = onSaved,
                        modifier = pageModifier,
                    )

                    is BackupFlowPage.Confirm -> BackupKeyConfirmBody(
                        state = shown.confirm,
                        recoveryKey = shown.setup.recoveryKey,
                        isInProgress = shown.setup.isInstalling,
                        onInputChange = onConfirmInputChange,
                        onConfirm = onConfirm,
                        onPasteEmpty = onConfirmPasteEmpty,
                        modifier = pageModifier,
                    )

                    is BackupFlowPage.Choose -> BackupChooseBody(
                        state = shown.setup,
                        onChoose = onChoose,
                        onNotNow = onNotNowRequest,
                        onChangePasswordManager = onChangePasswordManager,
                        modifier = pageModifier,
                    )

                    is BackupFlowPage.PasskeyVerify -> BackupPasskeyVerifyBody(
                        isInProgress = shown.isInProgress,
                        messageRes = shown.state.messageRes,
                        onUsePasskey = onUsePasskey,
                        modifier = pageModifier,
                    )

                    is BackupFlowPage.SetupDone -> BackupAddedBody(
                        title = stringResource(R.string.settings_backup_setup_done_title),
                        // A passkey or security key reads as on the Keys page: its name when known.
                        rowTitle = shown.state.slot?.let { backupSlotTitle(it) } ?: stringResource(
                            when (shown.state.choice) {
                                SetupChoice.PASSKEY -> R.string.settings_backup_passkey
                                SetupChoice.SECURITY_KEY -> R.string.settings_backup_security_key
                                else -> R.string.settings_backup_recovery_key
                            }
                        ),
                        rowDetail = shown.state.slot?.let { backupSlotDetail(it) } ?: when (shown.state.choice) {
                            null -> stringResource(R.string.settings_backup_setup_done_kept)
                            SetupChoice.PASSWORD_MANAGER -> stringResource(R.string.settings_backup_passkey_added_detail)
                            else -> stringResource(R.string.settings_backup_passkey_added, backupKeyDateLabel(shown.state.addedAt))
                        },
                        icon = ImageVector.vectorResource(
                            when (shown.state.choice) {
                                null -> R.drawable.ic_key
                                SetupChoice.PASSWORD_MANAGER -> R.drawable.ic_password
                                SetupChoice.PASSKEY -> R.drawable.ic_passkey
                                SetupChoice.SECURITY_KEY -> R.drawable.ic_security_key
                            }
                        ),
                        buttonLabel = stringResource(R.string.settings_backup_key_done),
                        onButton = onSetupDone,
                        modifier = pageModifier,
                    )

                    is BackupFlowPage.NewKeyActive -> if (!shown.state.hasRows) {
                        BackupAddedBody(
                            title = stringResource(R.string.settings_backup_new_key_active_title),
                            rowTitle = stringResource(R.string.settings_backup_recovery_key),
                            rowDetail = keyCreatedLabel,
                            icon = ImageVector.vectorResource(R.drawable.ic_key),
                            buttonLabel = stringResource(R.string.settings_backup_key_done),
                            onButton = onLeaveNewKeyActive,
                            modifier = pageModifier,
                        )
                    } else {
                        BackupNewKeyActiveBody(
                            state = shown.state,
                            onKeep = onKeep,
                            onSaveNewKey = onSaveNewKey,
                            onDone = onLeaveNewKeyActive,
                            modifier = pageModifier,
                        )
                    }
                }
            }
        }
    }
}

/** An intro point: icon, bold line, grey line under it. */
private class BackupIntroPoint(@DrawableRes val icon: Int, @StringRes val title: Int, @StringRes val detail: Int)

// The last one, the passkey, only where a passkey can be offered.
private val FirstBackupIntroPoints = listOf(
    BackupIntroPoint(R.drawable.ic_key, R.string.settings_backup_intro_key_title, R.string.settings_backup_intro_key_detail),
    BackupIntroPoint(R.drawable.ic_visibility_off, R.string.settings_backup_intro_private_title, R.string.settings_backup_intro_private_detail),
    BackupIntroPoint(R.drawable.ic_lock, R.string.settings_backup_intro_reset_title, R.string.settings_backup_intro_reset_detail),
    BackupIntroPoint(R.drawable.ic_fingerprint, R.string.settings_backup_intro_passkey_title, R.string.settings_backup_intro_passkey_detail),
)

private val ReplaceIntroPoints = listOf(
    BackupIntroPoint(R.drawable.ic_key, R.string.settings_backup_replace_intro_key_title, R.string.settings_backup_replace_intro_key_detail),
    BackupIntroPoint(R.drawable.ic_history, R.string.settings_backup_replace_intro_old_title, R.string.settings_backup_replace_intro_old_detail),
)

/** Before the key: what it is for, then Continue. */
@Composable
private fun BackupIntroBody(
    title: String,
    points: List<BackupIntroPoint>,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_add_passkey_continue),
                onClick = onContinue,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(title)
        Column(
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            points.forEach { point ->
                Row(
                    modifier = Modifier.semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(point.icon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.padding(top = 1.dp)) {
                        Text(
                            text = stringResource(point.title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(point.detail),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            note?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The setup's new recovery key, Copy under it; E2 Replace reuses it titled
 * "Your new recovery key" ([BackupKeySetupUiState.isReplace]). I saved it is
 * Confirm, which goes back to this page and the same key.
 */
@Composable
private fun BackupKeyRevealBody(
    state: BackupKeySetupUiState,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            BackupButton(
                // Continue, not "I saved it": the password manager comes after Confirm, on Choose.
                text = stringResource(R.string.settings_backup_add_passkey_continue),
                onClick = onSaved,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(
            stringResource(
                if (state.isReplace) R.string.settings_backup_key_replace_reveal_title else R.string.settings_backup_key_reveal_title
            )
        )
        RecoveryKeyCard(recoveryKey = state.recoveryKey)
        RecoveryKeyCopyButton(recoveryKey = state.recoveryKey)
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_visibility_off),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
    }
}

/**
 * After I saved it, on a new key (the setup and E2 Replace), as Signal does:
 * the key typed into its plate, or pasted with Paste, then Confirm. Back is
 * the key page again; the X asks to discard. Nothing closes while the install runs.
 */
@Composable
private fun BackupKeyConfirmBody(
    state: BackupKeyConfirmUiState,
    recoveryKey: String,
    isInProgress: Boolean,
    onInputChange: (String) -> Unit,
    onConfirm: () -> Unit,
    // Paste found no key on the clipboard: said under the plate until the plate changes.
    onPasteEmpty: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val canConfirm = RecoveryKey.parse(state.input) != null && !isInProgress
    val errorMessage = state.errorRes?.let { stringResource(it) }
    BackupPageBody(
        modifier = modifier,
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RecoveryKeyPlateField(
                value = state.input,
                onValueChange = onInputChange,
                wrongGroups = if (state.errorRes == R.string.settings_backup_key_confirm_wrong) {
                    recoveryKeyWrongGroups(state.input, recoveryKey)
                } else {
                    emptySet()
                },
                errorMessage = errorMessage,
                readOnly = isInProgress,
                onDone = { if (canConfirm) onConfirm() },
            )
            // The helper's line, which an error takes over: Paste stays where it is.
            if (errorMessage != null) {
                BackupErrorLine(errorMessage)
            } else {
                Text(
                    text = stringResource(R.string.settings_backup_key_field_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        BackupChipButton(
            text = stringResource(R.string.settings_backup_key_paste),
            icon = ImageVector.vectorResource(R.drawable.ic_content_paste),
            blocked = isInProgress,
            onClick = { clipboardRecoveryKey(context)?.let(onInputChange) ?: onPasteEmpty() },
        )
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_visibility_off),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
    }
}

/**
 * The setup's last choice: how the backups open besides the recovery key.
 * A row this phone can't use ([BackupKeySetupUiState.unavailable]) is dimmed,
 * with why in place of its detail. A row's tap starts it; while its system
 * sheet runs it spins and the others wait. Not now ([onNotNow] asks first)
 * installs the key with the recovery key only. [BackupKeySetupUiState.chooseMessageRes]: why the last
 * one failed, under the rows.
 */
@Composable
private fun BackupChooseBody(
    state: BackupKeySetupUiState,
    onChoose: (SetupChoice) -> Unit,
    onNotNow: () -> Unit,
    onChangePasswordManager: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = state.busyChoice != null || state.isInstalling
    // Not now's own install: no row at work.
    val isNotNowWorking = state.isInstalling && state.busyChoice == null
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_choose_not_now),
                onClick = onNotNow,
                blocked = isBusy && !isNotNowWorking,
                isInProgress = isNotNowWorking,
                tonal = true,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BackupPageTitle(stringResource(R.string.settings_backup_choose_title))
            BackupSheetLine(stringResource(R.string.settings_backup_choose_message))
        }
        HrtSection(title = null, topPadding = false) {
            state.choices.forEach { choice ->
                item {
                    val unavailableRes = state.unavailable[choice]
                    // Title and icon at the disabled alpha; the reason stays readable.
                    val disabledColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    SettingsSegmentedListItem(
                        title = stringResource(
                            when (choice) {
                                SetupChoice.PASSWORD_MANAGER -> R.string.settings_backup_password_manager
                                SetupChoice.PASSKEY -> R.string.settings_backup_passkey
                                SetupChoice.SECURITY_KEY -> R.string.settings_backup_security_key
                            }
                        ),
                        supportingText = stringResource(
                            unavailableRes ?: when (choice) {
                                SetupChoice.PASSWORD_MANAGER -> R.string.settings_backup_choose_password_manager_detail
                                SetupChoice.PASSKEY -> R.string.settings_backup_choose_passkey_detail
                                SetupChoice.SECURITY_KEY -> R.string.settings_backup_choose_security_key_detail
                            }
                        ),
                        // Only a row this phone can't use looks disabled; while one is at
                        // work the others keep their look and their taps do nothing.
                        enabled = unavailableRes == null,
                        onClick = { if (!isBusy && unavailableRes == null) onChoose(choice) },
                        titleColor = disabledColor.takeIf { unavailableRes != null },
                        leadingContent = {
                            SettingsLeadingIconSlot(
                                icon = ImageVector.vectorResource(
                                    when (choice) {
                                        SetupChoice.PASSWORD_MANAGER -> R.drawable.ic_password
                                        SetupChoice.PASSKEY -> R.drawable.ic_passkey
                                        SetupChoice.SECURITY_KEY -> R.drawable.ic_security_key
                                    }
                                ),
                                tint = if (unavailableRes != null) disabledColor else MaterialTheme.colorScheme.primary,
                            )
                        },
                        // A chevron as on the other rows that go somewhere; none on a disabled row.
                        // No spinner at work: the password manager's or the key's own sheet shows it.
                        trailingContent = if (unavailableRes == null) {
                            { SettingsChevronTrailingIcon() }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        state.chooseMessageRes?.let { messageRes -> BackupErrorLine(stringResource(messageRes)) }
        // A password manager without PRF dimmed the passkey row: switching it makes the row usable again.
        if (state.unavailable[SetupChoice.PASSKEY] == R.string.settings_backup_passkey_no_prf) {
            ChangePasswordManagerChip(blocked = isBusy, onOpened = onChangePasswordManager)
        }
    }
}

/**
 * The setup's "One more step": the password manager saved the passkey without
 * a PRF result, so Use passkey asks it once more (the second system sheet).
 * [messageRes]: why the last try failed.
 */
@Composable
private fun BackupPasskeyVerifyBody(
    isInProgress: Boolean,
    messageRes: Int?,
    onUsePasskey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_use_passkey),
                onClick = onUsePasskey,
                isInProgress = isInProgress,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_passkey_verify_title))
        HrtSection(title = null, topPadding = false) {
            item {
                PreferenceSegmentedListItem(
                    title = stringResource(R.string.settings_backup_passkey),
                    supportingText = stringResource(R.string.settings_backup_passkey_added_detail),
                    leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(R.drawable.ic_passkey)) },
                )
            }
        }
        BackupSheetLine(stringResource(R.string.settings_backup_passkey_verify_message))
        messageRes?.let { BackupErrorLine(stringResource(it)) }
    }
}

/** X, Back or Cancel on "One more step": Stop adds nothing; the passkey stays in the password manager. */
@Composable
private fun BackupStopPasskeySheet(onStop: () -> Unit, onCancel: () -> Unit) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_passkey_stop_title),
        confirmLabel = stringResource(R.string.settings_backup_passkey_stop),
        dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
        onConfirm = onStop,
        onDismiss = onCancel,
    ) {
        BackupSheetLine(stringResource(R.string.settings_backup_passkey_stop_message))
    }
}

// A password manager failed PRF before: change it before trying again.
@Composable
private fun BackupProviderFailedNote() {
    BackupKeyNote(
        painter = painterResource(R.drawable.ic_info_filled),
        text = stringResource(R.string.settings_backup_passkey_provider_failed),
    )
}

/** Opens the system's password manager settings; nothing below Android 14, which has none to open. */
@Composable
private fun ChangePasswordManagerChip(blocked: Boolean = false, onOpened: () -> Unit = {}) {
    if (!PasskeySlots.canOpenProviderSettings) return
    val context = LocalContext.current
    BackupChipButton(
        text = stringResource(R.string.settings_backup_change_password_manager),
        onClick = {
            PasskeySlots.openProviderSettings(context)
            onOpened()
        },
        blocked = blocked,
    )
}

/** A flow's result: [title], the one row it added with a check, and [buttonLabel]. */
@Composable
private fun BackupAddedBody(
    title: String,
    rowTitle: String,
    rowDetail: String?,
    icon: ImageVector,
    buttonLabel: String,
    onButton: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            BackupButton(text = buttonLabel, onClick = onButton, modifier = Modifier.weight(1f))
        },
    ) {
        BackupPageTitle(title)
        HrtSection(title = null, topPadding = false) {
            item {
                PreferenceSegmentedListItem(
                    title = rowTitle,
                    supportingText = rowDetail,
                    leadingContent = { SettingsLeadingIconSlot(icon = icon) },
                    trailingContent = {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle_filled),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 2.dp),
                        )
                    },
                )
            }
        }
    }
}

/**
 * E2 done, with something to carry over: the password manager's saved key,
 * which [onSaveNewKey] replaces with the new one, and old passkeys or
 * security keys, each of which can be kept ([onKeep]). A row at work holds
 * every other button, the X included.
 */
@Composable
private fun BackupNewKeyActiveBody(
    state: NewKeyActiveUiState,
    onKeep: (KeyringSlot) -> Unit,
    onSaveNewKey: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = state.keepingId != null
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            BackupButton(
                text = stringResource(R.string.settings_backup_key_done),
                onClick = onDone,
                blocked = isBusy,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_new_key_active_title))
        // Its own group: the saved key is replaced, not kept.
        if (state.hasPasswordManagerRow) {
            HrtSection(title = stringResource(R.string.settings_backup_password_manager), topPadding = false) {
                item {
                    val rowId = NewKeyActiveUiState.PASSWORD_MANAGER_ROW_ID
                    NewKeyActiveRow(
                        title = stringResource(R.string.settings_backup_recovery_key),
                        detail = stringResource(
                            if (state.isPasswordManagerSaved) {
                                R.string.settings_backup_new_key_password_manager_saved
                            } else {
                                R.string.settings_backup_new_key_password_manager_old
                            }
                        ),
                        icon = R.drawable.ic_password,
                        actionLabel = stringResource(R.string.save),
                        doneLabel = stringResource(R.string.settings_backup_new_key_password_manager_saved),
                        isDone = state.isPasswordManagerSaved,
                        isWorking = state.keepingId == rowId,
                        isEnabled = !isBusy,
                        errorRes = state.failedMessageRes.takeIf { state.failedId == rowId },
                        onAction = onSaveNewKey,
                    )
                }
            }
        }
        if (state.slots.isNotEmpty()) {
            // The figure and its line explain Keep, so they sit inside this
            // section, between its title and its rows.
            Column {
                HrtSectionHeader(text = stringResource(state.slotsTitleRes), topPadding = false)
                NewKeyActiveFigure(state)
                Spacer(Modifier.height(12.dp))
                BackupSheetLine(stringResource(R.string.settings_backup_new_key_keep_message))
            }
            HrtSection(title = null) {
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

/**
 * Old key → New key, each with its passkeys and security keys under it: the
 * ones not kept under Old, the kept ones under New, plus an empty place there
 * while any can still be kept. The two key icons line up, the arrow between them.
 */
@Composable
private fun NewKeyActiveFigure(state: NewKeyActiveUiState) {
    val description = stringResource(R.string.settings_backup_new_key_figure_description)
    val oldSlots = state.unkept
    val newSlots = state.slots.filter { it.id in state.keptIds }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .clearAndSetSemantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            NewKeyActiveFigureSide(
                label = stringResource(R.string.settings_backup_new_key_old),
                slots = oldSlots,
                isNew = false,
                hasEmptyPlace = false,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                // Centred on the 64dp key icons.
                modifier = Modifier
                    .padding(top = 20.dp)
                    .size(24.dp),
            )
            NewKeyActiveFigureSide(
                label = stringResource(R.string.settings_backup_new_key_new),
                slots = newSlots,
                isNew = true,
                hasEmptyPlace = oldSlots.isNotEmpty(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@DrawableRes
private fun figureSlotIcon(slot: KeyringSlot): Int =
    if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) R.drawable.ic_security_key else R.drawable.ic_passkey

@Composable
private fun NewKeyActiveFigureSide(
    label: String,
    slots: List<KeyringSlot>,
    isNew: Boolean,
    hasEmptyPlace: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (circle, tint) = if (isNew) {
        colors.primaryContainer to colors.onPrimaryContainer
    } else {
        colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(circle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_key),
                contentDescription = null,
                tint = if (isNew) tint else colors.outline,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isNew) FontWeight.SemiBold else null,
            color = if (isNew) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            // One line, so keeping a key never changes the card's height: as many as fit,
            // and past that the last place says +N.
            val perLine = ((maxWidth + FigureSlotGap) / (FigureSlotSize + FigureSlotGap)).toInt()
            val places = (perLine - if (hasEmptyPlace) 1 else 0).coerceAtLeast(1)
            val shown = if (slots.size <= places) slots else slots.take(places - 1)
            val more = slots.size - shown.size
            // A kept key fades out under Old key, the others closing up, and fades in under New
            // key. Lazy only for animateItem: the line never scrolls.
            val motion = MaterialTheme.motionScheme
            val fadeInSpec = motion.defaultEffectsSpec<Float>()
            val placementSpec = motion.defaultSpatialSpec<IntOffset>()
            val fadeOutSpec = motion.fastEffectsSpec<Float>()
            val itemModifier: LazyItemScope.() -> Modifier = {
                Modifier.animateItem(fadeInSpec = fadeInSpec, placementSpec = placementSpec, fadeOutSpec = fadeOutSpec)
            }
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FigureSlotSize),
                horizontalArrangement = Arrangement.spacedBy(FigureSlotGap, Alignment.CenterHorizontally),
                userScrollEnabled = false,
            ) {
                items(shown, key = { "slot:${it.id}" }) { slot ->
                    FigureSlotCircle(color = circle, modifier = itemModifier()) {
                        Icon(
                            imageVector = ImageVector.vectorResource(figureSlotIcon(slot)),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (more > 0) {
                    item(key = "more") {
                        FigureSlotCircle(color = circle, modifier = itemModifier()) {
                            Text(text = "+$more", style = MaterialTheme.typography.labelMedium, color = tint)
                        }
                    }
                }
                if (hasEmptyPlace) {
                    item(key = "empty") {
                        val outline = colors.outline
                        Canvas(modifier = itemModifier().size(FigureSlotSize)) {
                            val stroke = 1.5.dp.toPx()
                            drawCircle(
                                color = outline,
                                radius = (size.minDimension - stroke) / 2f,
                                alpha = 0.6f,
                                style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FigureSlotCircle(color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .size(FigureSlotSize)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private val FigureSlotSize = 34.dp
private val FigureSlotGap = 6.dp

@Composable
private fun NewKeyActiveSlotRow(
    slot: KeyringSlot,
    isKept: Boolean,
    isKeeping: Boolean,
    isEnabled: Boolean,
    errorRes: Int?,
    onKeep: () -> Unit,
) {
    NewKeyActiveRow(
        title = backupSlotTitle(slot),
        detail = backupSlotDetail(slot),
        icon = figureSlotIcon(slot),
        actionLabel = stringResource(R.string.settings_backup_new_key_keep),
        doneLabel = stringResource(R.string.settings_backup_new_key_kept),
        isDone = isKept,
        isWorking = isKeeping,
        isEnabled = isEnabled,
        errorRes = errorRes,
        onAction = onKeep,
    )
}

// A New key active row: its chip ([actionLabel]), a spinner while at work, a check once done.
@Composable
private fun NewKeyActiveRow(
    title: String,
    detail: String,
    @DrawableRes icon: Int,
    actionLabel: String,
    doneLabel: String,
    isDone: Boolean,
    isWorking: Boolean,
    isEnabled: Boolean,
    errorRes: Int?,
    onAction: () -> Unit,
) {
    PreferenceSegmentedListItem(
        title = title,
        // A failure says why in the detail's place.
        supportingText = errorRes?.let { stringResource(it) } ?: detail,
        supportingTextColor = if (errorRes != null) MaterialTheme.colorScheme.error else null,
        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(icon)) },
        trailingContent = {
            // Done: the chip gives way to the check, and the row's end narrows with it.
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = isDone,
                transitionSpec = { checkInTransition(motion) },
                contentAlignment = Alignment.CenterEnd,
                label = "new-key-row-action",
            ) { shownDone ->
                if (shownDone) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_check),
                        contentDescription = doneLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                } else {
                    // At work it stays, blocked: the passkey's or the key's own sheet shows progress.
                    BackupChipButton(text = actionLabel, onClick = onAction, blocked = !isEnabled || isWorking)
                }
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
        confirmLabel = stringResource(R.string.remove),
        isDestructive = true,
        dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
        onConfirm = onRemove,
        onDismiss = onCancel,
    ) {
        // A passkey also stays in the password manager.
        BackupSheetLine(
            stringResource(
                when {
                    single != null && passkeys > 0 -> R.string.settings_backup_remove_passkey_message
                    single != null -> R.string.settings_backup_remove_key_message
                    passkeys > 0 -> R.string.settings_backup_remove_keys_passkeys_message
                    else -> R.string.settings_backup_remove_keys_message
                }
            )
        )
    }
}

/** E1 Show: the recovery key with its QR, for adding a device (Flow D). */
@Composable
internal fun BackupRecoveryKeyPage(
    recoveryKey: String,
    createdLabel: String?,
    onDone: () -> Unit,
    isSavedToPasswordManager: Boolean = false,
    // False once a save found no password manager: the button stays, dimmed.
    isSaveToPasswordManagerEnabled: Boolean = true,
    // Why the last save failed, under the button.
    saveToPasswordManagerError: String? = null,
    // Null: no password manager, no button.
    onSaveToPasswordManager: (() -> Unit)? = null,
    // Replace recovery key, for a key someone else saw. Null: no row.
    onReplace: (() -> Unit)? = null,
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
        RecoveryKeyCard(recoveryKey = recoveryKey)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecoveryKeyCopyButton(recoveryKey = recoveryKey)
                onSaveToPasswordManager?.let { onSave ->
                    SaveToPasswordManagerButton(isSavedToPasswordManager, isSaveToPasswordManagerEnabled, onSave)
                }
            }
        }
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_qr_code_scanner),
            text = stringResource(R.string.settings_backup_key_show_hint),
        )
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_visibility_off),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
        // Replace lives here, beside the key it replaces: it is for a key that leaked.
        onReplace?.let { replace ->
            HrtSection(title = null, topPadding = false) {
                item {
                    SettingsSegmentedListItem(
                        title = stringResource(R.string.settings_backup_replace_key),
                        supportingText = stringResource(R.string.settings_backup_replace_key_detail),
                        onClick = replace,
                        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(R.drawable.ic_autorenew)) },
                        trailingContent = { SettingsChevronTrailingIcon() },
                    )
                }
            }
        }
        // Last on the page, so nothing above moves when it shows.
        saveToPasswordManagerError?.let { BackupErrorLine(it) }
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
    // A call this session found no password manager: Use saved key's miss says that, as Choose does.
    isPasswordManagerMissing: Boolean = false,
    // Paste found no key on the clipboard: said under the field until the field changes.
    onPasteEmpty: () -> Unit = {},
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
        // Which recovery key opens it, dated as the main page dates this phone's; the file's
        // name only where the keyring didn't say.
        val keyCreated = state.recoveryCreatedAt?.let { backupKeyDateLabel(it) }
        if (keyCreated != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BackupPageTitle(stringResource(R.string.settings_backup_unlock_title))
                Text(
                    // With the key's id: which entry to pick when the password manager holds several.
                    text = listOfNotNull(
                        stringResource(R.string.settings_backup_unlock_key_created, keyCreated),
                        state.recoveryKeyId?.let { stringResource(R.string.settings_backup_recovery_key_id, it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            BackupPageTitle(stringResource(R.string.settings_backup_unlock_title))
            displayName?.let { BackupFileName(it) }
        }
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
                    blocked = isBusy,
                    tonal = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // A failed passkey or security key says so in "or recovery key"'s line, held at
            // its height, so the field and chips below stay put.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                val keyError = state.keyErrorRes
                if (keyError != null) {
                    BackupErrorLine(stringResource(keyError))
                } else {
                    Text(
                        text = stringResource(R.string.settings_backup_unlock_or_recovery_key),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        RecoveryKeyField(
            value = state.input,
            onValueChange = onInputChange,
            // Under "or recovery key" the field needs no label of its own; its helper stays.
            showLabel = !hasKeys,
            // At most one is set, the latest.
            errorMessage = when {
                state.isNotAKey -> stringResource(R.string.settings_backup_key_not_a_key)
                // Not "the key created <date>": after a same-day Replace that date names this phone's key too.
                state.isWrongKey -> stringResource(R.string.settings_backup_unlock_wrong_key)
                state.isNoSavedKey -> stringResource(
                    if (isPasswordManagerMissing) R.string.settings_backup_password_manager_unavailable else R.string.settings_backup_key_no_saved
                )
                state.isPasteEmpty -> stringResource(R.string.settings_backup_key_clipboard_empty)
                state.isScanFailed -> stringResource(R.string.settings_backup_scan_failed)
                else -> null
            },
            onDone = { if (canUnlock) onUnlock() },
        )
        RecoveryKeyFieldChips(
            blocked = isBusy,
            onInputChange = onInputChange,
            onPasteEmpty = onPasteEmpty,
            onUseSavedKey = onUseSavedKey,
            onScan = onScan,
        )
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_visibility_off),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
    }
}

/**
 * Under the recovery key field: Use saved key (where a password manager can
 * answer), Paste, and Scan on Unlock. They wrap on a narrow page.
 */
@Composable
private fun RecoveryKeyFieldChips(
    blocked: Boolean,
    onInputChange: (String) -> Unit,
    onUseSavedKey: (() -> Unit)?,
    onScan: (() -> Unit)? = null,
    onPasteEmpty: () -> Unit = {},
) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        onUseSavedKey?.let {
            BackupChipButton(
                text = stringResource(R.string.settings_backup_key_use_saved),
                icon = ImageVector.vectorResource(R.drawable.ic_password),
                blocked = blocked,
                onClick = it,
            )
        }
        BackupChipButton(
            text = stringResource(R.string.settings_backup_key_paste),
            icon = ImageVector.vectorResource(R.drawable.ic_content_paste),
            blocked = blocked,
            onClick = { clipboardRecoveryKey(context)?.let(onInputChange) ?: onPasteEmpty() },
        )
        onScan?.let {
            BackupChipButton(
                text = stringResource(R.string.settings_backup_key_scan),
                icon = ImageVector.vectorResource(R.drawable.ic_qr_code_scanner),
                blocked = blocked,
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
            // Read-only while it restores, keeping its look.
            readOnly = isInProgress,
            isError = errorMessage != null,
            // No helper line: an error adds its own, last on the page, so nothing moves.
            supportingText = errorMessage?.let { message -> { BackupErrorText(message) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) ImageVector.vectorResource(R.drawable.ic_visibility_off) else ImageVector.vectorResource(R.drawable.ic_visibility),
                        contentDescription = stringResource(
                            if (passwordVisible) R.string.settings_backup_password_hide else R.string.settings_backup_password_show
                        ),
                    )
                }
            },
        )
    }
}

/** A page in its own [BackupSecureWindow]. [overlay] composes inside the window, so its sheets open above the page. */
@Composable
private fun BackupFullScreenPage(
    onBack: () -> Unit,
    closeLabel: String,
    bottomBar: @Composable RowScope.() -> Unit,
    closeEnabled: Boolean = true,
    closeIcon: ImageVector = ImageVector.vectorResource(R.drawable.ic_close),
    overlay: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BackupSecureWindow(onBack = onBack, overlay = overlay) { modifier ->
        BackupPageFrame(onBack, closeLabel, closeIcon, closeEnabled, modifier = modifier) {
            BackupPageBody(modifier = Modifier.weight(1f), bottomBar = bottomBar, content = content)
        }
    }
}

/**
 * A secure full-screen window: screenshots, recording and the recents
 * thumbnail are blocked on this window only; the activity's own "hide screen
 * content" setting is untouched. Hidden, not closed, under the app lock, as the
 * Haze modals are: [page] gets the modifier that hides it. System Back is [onBack].
 */
@Composable
private fun BackupSecureWindow(
    onBack: () -> Unit,
    overlay: @Composable () -> Unit,
    // Its first frame has been drawn.
    onShown: () -> Unit = {},
    page: @Composable (Modifier) -> Unit,
) {
    // Previews never resume, so the window gate would hide it: draw inline.
    if (LocalInspectionMode.current) {
        page(Modifier)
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
        EscapeAsBackEffect(onBack)
        val latestOnShown by rememberUpdatedState(onShown)
        LaunchedEffect(Unit) {
            // ponytail: two frames, the first drawn and handed to the compositor; a frame
            // commit callback is the exact signal if a window under it still shows through.
            repeat(2) { withFrameNanos { } }
            latestOnShown()
        }
        // Its own haze source: a sheet opened as [overlay] blurs this page, not the one under the window.
        val hazeState = rememberChromeHazeState()
        CompositionLocalProvider(LocalChromeHazeState provides hazeState) {
            page(Modifier.hiddenUnderAppLock().hazeSourceArea(hazeState))
            overlay()
        }
    }
}

/**
 * A hardware Esc in this dialog window (a page's, or a sheet's over it) is
 * [onBack], as system Back is, whatever the window would do with it: taken at
 * the window, before any view, down and up, so nothing else acts on the key.
 */
@Composable
private fun EscapeAsBackEffect(onBack: () -> Unit) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val latestOnBack by rememberUpdatedState(onBack)
    DisposableEffect(window) {
        val original = window.callback
        window.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_ESCAPE) return original.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) latestOnBack()
                return true
            }
        }
        onDispose { window.callback = original }
    }
}

/**
 * The page's X ([closeIcon], [closeLabel]) with a flow's step bar beside it
 * ([progress]: current step and step count), then [body] below.
 */
@Composable
private fun BackupPageFrame(
    onClose: () -> Unit,
    closeLabel: String,
    closeIcon: ImageVector,
    closeEnabled: Boolean,
    modifier: Modifier = Modifier,
    progress: Pair<Int, Int>? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                // The bars' size whether or not they show: a system sheet over the page (the
                // password manager's on HyperOS) hides the status bar, and the page would jump.
                .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility)
                .imePadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Blocked while something runs: it keeps its look and does nothing.
                IconButton(onClick = { if (closeEnabled) onClose() }, modifier = Modifier.padding(4.dp)) {
                    Icon(imageVector = closeIcon, contentDescription = closeLabel)
                }
                progress?.let { (current, total) ->
                    SegmentedProgress(
                        total = total,
                        current = current,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp, end = dimensionResource(R.dimen.padding_large))
                            .progressSemantics(
                                value = (current + 1).coerceAtMost(total).toFloat(),
                                valueRange = 1f..total.toFloat(),
                                steps = total - 2,
                            ),
                    )
                }
            }
            body()
        }
    }
}

/** A page's scrolling [content], then its buttons ([bottomBar]) at the bottom. */
@Composable
private fun BackupPageBody(
    modifier: Modifier,
    bottomBar: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier) {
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

@Composable
private fun BackupPageTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun BackupStateIcon(icon: ImageVector, isWaiting: Boolean = false) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        // A new face, the check above all, fades in and grows from 80% while the old one fades
        // out; the circle stays still.
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = icon to isWaiting,
            transitionSpec = { checkInTransition(motion) },
            // While it waits, a change of icon behind the indicator doesn't restart it.
            contentKey = { (shownIcon, shownWaiting) -> if (shownWaiting) null else shownIcon },
            contentAlignment = Alignment.Center,
            label = "backup-state-icon",
        ) { (shownIcon, shownWaiting) ->
            if (shownWaiting) {
                // At its own size, 48dp, in the icon's place: the circle is the indicator's container.
                LoadingIndicator()
            } else {
                Icon(
                    imageVector = shownIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

// The new content fades in and grows from 80% while the old fades out; a change of size eases
// rather than jumps. The state circle's icon and a New key active row's end share it.
private fun AnimatedContentTransitionScope<*>.checkInTransition(motion: MotionScheme): ContentTransform =
    (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f)) togetherWith
        fadeOut(motion.fastEffectsSpec()) using
        SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() }

// One line: the name shortens in its middle, the extension stays whole.
@Composable
private fun BackupFileName(displayName: String) {
    val dot = displayName.lastIndexOf('.').takeIf { it > 0 } ?: displayName.length
    BackupFileCard(icon = R.drawable.ic_description) {
        Row(modifier = Modifier.clearAndSetSemantics { contentDescription = displayName }) {
            listOf(displayName.substring(0, dot), displayName.substring(dot)).forEachIndexed { index, part ->
                Text(
                    text = part,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (index == 0) TextOverflow.MiddleEllipsis else TextOverflow.Clip,
                    // Shortened, the name is a little narrower than its room: at the end it
                    // meets the extension, the slack going before it.
                    textAlign = if (index == 0) TextAlign.End else TextAlign.Unspecified,
                    modifier = if (index == 0) Modifier.weight(1f, fill = false) else Modifier,
                )
            }
        }
    }
}

// What a v4 backup says about itself once unlocked: its device over its time.
@Composable
private fun BackupDetailsCard(details: RestoreDetailsUiState, deviceName: String) {
    BackupFileCard(icon = R.drawable.ic_smartphone) {
        Column {
            Text(
                text = deviceName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            details.exportedAtEpochMillis?.let { exportedAt ->
                val time = Instant.ofEpochMilli(exportedAt).atZone(ZoneId.systemDefault())
                    .format(rememberLocalizedShortTimeFormatter(rememberAppLocale()))
                Text(
                    text = stringResource(R.string.settings_backup_restore_details_time, backupKeyDateLabel(exportedAt), time),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
private fun BackupFileCard(@DrawableRes icon: Int, content: @Composable () -> Unit) {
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
                imageVector = ImageVector.vectorResource(icon),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            content()
        }
    }
}

/**
 * The key with its QR, on every page that shows a key: one plate, the code at the
 * start, the key beside it, its groups two by two.
 */
@Composable
private fun RecoveryKeyCard(recoveryKey: String) {
    val formattedKey = RecoveryKey.format(recoveryKey)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(RECOVERY_KEY_CARD_PADDING),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecoveryKeyQrCode(
                recoveryKey = recoveryKey,
                modifier = Modifier.size(RECOVERY_KEY_CARD_HEIGHT - RECOVERY_KEY_CARD_PADDING * 2),
            )
            // The key takes the rest, no larger than lets two groups fit a line.
            BoxWithConstraints(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = recoveryKeyGrid(recoveryKey),
                    style = recoveryKeyGridStyle(MaterialTheme.typography.headlineSmall, maxWidth),
                    modifier = Modifier.clearAndSetSemantics { contentDescription = formattedKey },
                )
            }
        }
    }
}

/**
 * The key's plate: a tonal surface, no outline, its content centred. [content]
 * gets the width inside the padding, for [recoveryKeyGridStyle].
 */
@Composable
private fun RecoveryKeyPlate(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(width: Dp) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            // As tall as the key card it follows, so the page doesn't jump between the two.
            modifier = Modifier
                .heightIn(min = RECOVERY_KEY_CARD_HEIGHT)
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            val width = maxWidth
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                content(width)
            }
        }
    }
}

/**
 * [base] in monospace for the key's grid, no larger than lets a line of two
 * groups fit [width], whatever the font scale.
 */
@Composable
private fun recoveryKeyGridStyle(base: TextStyle, width: Dp): TextStyle {
    val fitting = with(LocalDensity.current) { (width / RECOVERY_KEY_GRID_LINE_EMS).toSp() }
    val size = if (base.fontSize.value <= fitting.value) base.fontSize else fitting
    return base.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = size,
        lineHeight = size * 1.5f,
        letterSpacing = 0.08.em,
    )
}

// A line of the grid: 9 monospace cells of 0.6 em, 0.08 em spacing each, and
// the separator's extra 0.5 em, about 6.6 em; a little to spare.
private const val RECOVERY_KEY_GRID_LINE_EMS = 6.8f

/**
 * [slots] as the key's grid: groups of 4, two to a line with a wide space
 * between. [wrongGroups] take [wrongStyle]. [RecoveryKeyGridOffsets] maps a
 * cursor into it.
 */
internal fun recoveryKeyGrid(
    slots: String,
    wrongGroups: Set<Int> = emptySet(),
    wrongStyle: SpanStyle? = null,
): AnnotatedString = buildAnnotatedString {
    slots.chunked(RECOVERY_KEY_GROUP_LENGTH).forEachIndexed { group, text ->
        if (group % 2 == 1) {
            withStyle(SpanStyle(letterSpacing = 0.5.em)) { append(' ') }
        } else if (group > 0) {
            append('\n')
        }
        if (group in wrongGroups && wrongStyle != null) withStyle(wrongStyle) { append(text) } else append(text)
    }
}

/**
 * A cursor among [symbolCount] symbols to its slot in [recoveryKeyGrid] and
 * back: after a group's last symbol it stands at the next group's first slot,
 * where typing goes. A line is 4 slots, the space, 4 slots and the line break.
 */
internal class RecoveryKeyGridOffsets(private val symbolCount: Int, private val gridLength: Int) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int =
        minOf(offset / 8 * 10 + offset % 8 / RECOVERY_KEY_GROUP_LENGTH * 5 + offset % RECOVERY_KEY_GROUP_LENGTH, gridLength)

    override fun transformedToOriginal(offset: Int): Int {
        val column = offset % 10
        return minOf(offset / 10 * 8 + if (column <= RECOVERY_KEY_GROUP_LENGTH) column else column - 1, symbolCount)
    }
}

/** The groups of [input] that differ from [recoveryKey]'s, by index. */
internal fun recoveryKeyWrongGroups(input: String, recoveryKey: String): Set<Int> {
    val typed = input.chunked(RECOVERY_KEY_GROUP_LENGTH)
    val key = recoveryKey.chunked(RECOVERY_KEY_GROUP_LENGTH)
    return typed.indices.filterTo(mutableSetOf()) { typed[it] != key.getOrNull(it) }
}

// At least the key's 16, more for a longer paste; whole groups.
private fun recoveryKeySlotCount(symbolCount: Int): Int =
    maxOf(16, (symbolCount + RECOVERY_KEY_GROUP_LENGTH - 1) / RECOVERY_KEY_GROUP_LENGTH * RECOVERY_KEY_GROUP_LENGTH)

/**
 * Confirm's recovery key field, which is the key's plate: what was typed in
 * the grid of [RecoveryKeyCard] at its size, dots in the slots still empty,
 * the caret where the next symbol goes. [wrongGroups] in the error colour,
 * underlined. No outline in any state. As [RecoveryKeyField]: the text is the
 * bare symbols, a [value] set from outside (Paste) puts the cursor at the end,
 * and Autofill neither fills nor saves it.
 */
@Composable
private fun RecoveryKeyPlateField(
    value: String,
    onValueChange: (String) -> Unit,
    wrongGroups: Set<Int>,
    errorMessage: String?,
    readOnly: Boolean,
    onDone: () -> Unit,
) {
    val label = stringResource(R.string.settings_backup_key_field_label)
    // Not saveable: the key never goes into the saved-state bundle.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    val wrongStyle = SpanStyle(color = MaterialTheme.colorScheme.error, textDecoration = TextDecoration.Underline)
    val dotColor = MaterialTheme.colorScheme.outline
    BoxWithConstraints {
        // The plate's padding, as in RecoveryKeyPlate.
        val style = recoveryKeyGridStyle(MaterialTheme.typography.headlineLarge, maxWidth - 40.dp)
        BasicTextField(
            value = shown,
            onValueChange = { new ->
                // Folded as typed; the cursor stays after what was typed.
                val (symbols, cursor) = RecoveryKey.fieldInput(new.text, new.selection.end)
                field = if (symbols == new.text) new else TextFieldValue(symbols, TextRange(cursor))
                if (symbols != value) onValueChange(symbols)
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    // Every text field is autofillable unless it says otherwise: without a
                    // password type the autofill service would still offer its saved
                    // passwords here and offer to save what was typed, a wrong key included.
                    contentDataType = ContentDataType.None
                    contentDescription = label
                    // The key as typed, not the padded grid: empty reads as empty, not as blanks.
                    editableText = AnnotatedString(value)
                    errorMessage?.let { error(it) }
                },
            readOnly = readOnly,
            textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            // Password keeps the keyboard from learning or suggesting the key.
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            visualTransformation = { text ->
                val grid = recoveryKeyGrid(text.text.padEnd(recoveryKeySlotCount(text.length)), wrongGroups, wrongStyle)
                TransformedText(grid, RecoveryKeyGridOffsets(text.length, grid.length))
            },
            decorationBox = { innerTextField ->
                RecoveryKeyPlate {
                    Box {
                        // The dots under the text, in the slots it leaves blank.
                        Text(
                            text = recoveryKeyGrid(
                                String(CharArray(recoveryKeySlotCount(value.length)) { if (it < value.length) ' ' else '·' })
                            ),
                            style = style,
                            color = dotColor,
                            // Drawing only: TalkBack reads the field, not a row of dots.
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        Box(modifier = Modifier.matchParentSize()) { innerTextField() }
                    }
                }
            },
        )
    }
}

/**
 * Under the key's plate: a tap copies, and the button turns into a check for
 * as long as the Settings version row holds its next copy, keeping its width.
 */
@Composable
private fun RecoveryKeyCopyButton(recoveryKey: String) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(VERSION_COPY_THROTTLE_MS)
            copied = false
        }
    }
    val copiedLabel = stringResource(R.string.settings_backup_key_copied)
    BackupChipButton(
        text = stringResource(R.string.settings_backup_key_copy),
        iconPainter = painterResource(R.drawable.ic_content_copy),
        checked = copied,
        onClick = {
            if (!copied) {
                // The bare 16 symbols, as the password manager gets them: grouped only on screen.
                clipboard?.setPrimaryClip(recoveryKeyClip(recoveryKey))
                copied = true
            }
        },
        // Polite: TalkBack says "Recovery key copied" when the check appears.
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            if (copied) stateDescription = copiedLabel
        },
    )
}

/**
 * Beside Copy under the key card. Saved: the password manager has this key, and the button
 * rests on its tonal container with a check and the label in primary.
 */
@Composable
private fun SaveToPasswordManagerButton(isSaved: Boolean, isEnabled: Boolean, onClick: () -> Unit) {
    val colors = ButtonDefaults.filledTonalButtonColors()
    HrtFilledTonalButton(
        text = stringResource(
            if (isSaved) R.string.settings_backup_key_saved_to_password_manager else R.string.settings_backup_key_save_to_password_manager
        ),
        onClick = onClick,
        enabled = !isSaved && isEnabled,
        icon = ImageVector.vectorResource(if (isSaved) R.drawable.ic_check else R.drawable.ic_password),
        iconModifier = Modifier.size(18.dp),
        // Saved reads as done, in primary; no password manager reads as disabled.
        colors = if (isSaved) {
            colors.copy(
                disabledContainerColor = colors.containerColor,
                disabledContentColor = MaterialTheme.colorScheme.primary,
            )
        } else {
            colors
        },
    )
}

/**
 * The key's QR in [MaterialTheme]'s onSurface straight on the key card, so a
 * dark theme shows it light on dark; the scanner reads both ways. Fills the
 * card width up to a cap.
 */
@Composable
private fun RecoveryKeyQrCode(
    recoveryKey: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(recoveryKey) { recoveryKeyQrMatrix(recoveryKey) }
    val description = stringResource(R.string.settings_backup_key_qr_description)
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(
        modifier = modifier
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics { contentDescription = description },
    ) {
        drawRecoveryKeyQr(matrix, color)
    }
}

/**
 * [matrix] as dots: each dark module a filled circle 0.86 of a module wide,
 * and the three finder patterns whole, a rounded 7x7 ring around a rounded
 * 3x3 square. Version 1 has no alignment pattern. Whole pixels per module,
 * centred, with the matrix's own quiet zone.
 */
internal fun DrawScope.drawRecoveryKeyQr(matrix: BitMatrix, color: Color) {
    val module = floor(size.width / matrix.width)
    val origin = (size.width - module * matrix.width) / 2f
    val last = matrix.width - QR_QUIET_ZONE_MODULES - QR_FINDER_MODULES
    val finders = listOf(
        QR_QUIET_ZONE_MODULES to QR_QUIET_ZONE_MODULES,
        last to QR_QUIET_ZONE_MODULES,
        QR_QUIET_ZONE_MODULES to last,
    )
    fun isFinder(x: Int, y: Int) = finders.any { (fx, fy) ->
        x in fx until fx + QR_FINDER_MODULES && y in fy until fy + QR_FINDER_MODULES
    }
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            if (matrix[x, y] && !isFinder(x, y)) {
                drawCircle(
                    color = color,
                    radius = module * 0.43f,
                    center = Offset(origin + (x + 0.5f) * module, origin + (y + 0.5f) * module),
                )
            }
        }
    }
    finders.forEach { (fx, fy) ->
        val left = origin + fx * module
        val top = origin + fy * module
        val ring = Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(RoundRect(Rect(left, top, left + 7 * module, top + 7 * module), CornerRadius(2.2f * module)))
            addRoundRect(
                RoundRect(Rect(left + module, top + module, left + 6 * module, top + 6 * module), CornerRadius(1.5f * module))
            )
        }
        drawPath(ring, color)
        drawRoundRect(
            color = color,
            topLeft = Offset(left + 2 * module, top + 2 * module),
            size = Size(3 * module, 3 * module),
            cornerRadius = CornerRadius(module),
        )
    }
}

private const val QR_FINDER_MODULES = 7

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
private fun BackupErrorLine(text: String, modifier: Modifier = Modifier) {
    BackupErrorText(text = text, modifier = modifier.padding(horizontal = 16.dp))
}

/**
 * An error line held open while there is none, for a place where one appearing would
 * push what follows: a sheet's line above its buttons.
 */
@Composable
internal fun BackupErrorSlot(text: String?) {
    Box(modifier = Modifier.heightIn(min = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() })) {
        text?.let { BackupErrorLine(it) }
    }
}

/** The error icon and text: [BackupErrorLine]'s, and a text field's supporting line when it errs. */
@Composable
private fun BackupErrorText(text: String, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            // As tall as bodySmall's 16sp line, so it sits on the first line.
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.error,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** The clipboard's recovery key, as field symbols; null when it holds none (empty, or other text). */
private fun clipboardRecoveryKey(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)
        ?.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        // Its text only: coerceToText would read a whole
        // content URI's document here, on the main thread.
        ?.text
        ?.let(RecoveryKey::fieldSymbols)
        ?.takeIf { RecoveryKey.parse(it) != null }

/**
 * Paste, Scan, Copy and Keep: a labelled tonal button. [checked] fades it to a
 * check in primary laid over the label, so the chip keeps its width.
 */
@Composable
private fun BackupChipButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    checked: Boolean = false,
    modifier: Modifier = Modifier,
    // Another action is at work: the chip keeps its look and its tap does nothing.
    blocked: Boolean = false,
) {
    val checkAlpha by animateFloatAsState(if (checked) 1f else 0f, label = "chip-check")
    val colors = ButtonDefaults.filledTonalButtonColors()
    // Checked: the icon and label fade out and a check fades in over the same container.
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        HrtFilledTonalButton(
            text = text,
            onClick = { if (!blocked) onClick() },
            enabled = enabled,
            icon = icon,
            iconPainter = iconPainter,
            iconModifier = Modifier.size(18.dp),
            colors = colors.copy(contentColor = colors.contentColor.copy(alpha = 1f - checkAlpha)),
        )
        if (checkAlpha > 0f) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(20.dp)
                    .alpha(checkAlpha),
            )
        }
    }
}

/**
 * A page's or sheet's action button. While its own work runs ([isInProgress]) it looks
 * disabled and keeps its label, so a second tap can't start the work again: no spinner.
 */
@Composable
private fun BackupButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isInProgress: Boolean = false,
    tonal: Boolean = false,
    // An action that deletes something: Material's error container, as iOS's destructive role.
    destructive: Boolean = false,
    // Another action is at work: the button keeps its look and its tap does nothing.
    blocked: Boolean = false,
) {
    // Its own work: the disabled look until it ends, held a moment so that quick work
    // doesn't make it flicker.
    val isWorking = rememberShownAtLeast(isInProgress)
    val guardedClick = { if (!isWorking && !blocked) onClick() }
    val label: @Composable RowScope.() -> Unit = { Text(text = text) }
    if (tonal) {
        FilledTonalButton(onClick = guardedClick, enabled = enabled && !isWorking, modifier = modifier, content = label)
    } else {
        Button(
            onClick = guardedClick,
            enabled = enabled && !isWorking,
            modifier = modifier,
            colors = if (destructive) {
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                ButtonDefaults.buttonColors()
            },
            content = label,
        )
    }
}

/**
 * The recovery key input (Confirm, Unlock). Not masked, since typos have to be
 * visible. The text is the bare symbols ([RecoveryKey.fieldSymbols]);
 * [RecoveryKeyOutputTransformation] shows the groups. A [value] set from
 * outside (Paste, Use saved key, Scan) puts the cursor at the end. [errorMessage]
 * takes the helper's place, or adds a line where there is none ([showLabel] false).
 */
@Composable
internal fun RecoveryKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    errorMessage: String? = null,
    onDone: () -> Unit = {},
) {
    val helper = stringResource(R.string.settings_backup_key_field_helper)
    val label = stringResource(R.string.settings_backup_key_field_label)
    val monospace = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    // Not saveable: the key never goes into the saved-state bundle.
    val state = remember { TextFieldState(value, TextRange(value.length)) }
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { if (it != latestValue) latestOnValueChange(it) }
    }
    OutlinedTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentType = ContentType.Password
                if (!showLabel) contentDescription = label
            },
        label = if (showLabel) {
            { Text(text = label) }
        } else {
            null
        },
        placeholder = { Text(text = RECOVERY_KEY_PLACEHOLDER, style = monospace) },
        textStyle = monospace,
        lineLimits = TextFieldLineLimits.SingleLine,
        isError = errorMessage != null,
        // Always a line: an error takes the helper's place instead of pushing the chips down.
        supportingText = {
            if (errorMessage != null) BackupErrorText(errorMessage) else Text(text = helper)
        },
        // Password keeps the keyboard from learning or suggesting the key.
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        onKeyboardAction = { onDone() },
        inputTransformation = RecoveryKeyInputTransformation,
        outputTransformation = RecoveryKeyOutputTransformation,
    )
}

private const val RECOVERY_KEY_PLACEHOLDER = "XXXX-XXXX-XXXX-XXXX"
private const val RECOVERY_KEY_GROUP_LENGTH = 4

/**
 * Folds only what was typed or pasted to key symbols, so the cursor stays where it was, and
 * keeps [RecoveryKey.SYMBOL_COUNT]: in a full key, what is typed replaces the symbols after the cursor.
 */
internal val RecoveryKeyInputTransformation = InputTransformation {
    // From the last change, so each replacement leaves the earlier ranges where they were.
    for (index in changes.changeCount - 1 downTo 0) {
        val range = changes.getRange(index)
        val typed = toString().substring(range.min, range.max)
        val symbols = RecoveryKey.fieldSymbols(typed)
        if (symbols != typed) replace(range.min, range.max, symbols)
    }
    val cut = RecoveryKey.fieldOverflow(length, selection.end)
    if (!cut.isEmpty()) {
        replace(cut.first, cut.last + 1, "")
        selection = TextRange(cut.first)
    }
}

/** Shows `XXXX-XXXX-XXXX-XXXX` while the text stays the bare symbols. */
internal val RecoveryKeyOutputTransformation = OutputTransformation {
    // A dash after every 4th symbol that has one after it; from the end, so the indices hold.
    for (group in (length - 1) / RECOVERY_KEY_GROUP_LENGTH downTo 1) {
        insert(group * RECOVERY_KEY_GROUP_LENGTH, "-")
    }
}

internal const val RECOVERY_KEY_CLIP_LABEL = "featherline-recovery-key"

// The key card: a 112dp QR inside 12dp of padding. Confirm's plate is as tall.
private val RECOVERY_KEY_CARD_PADDING = 12.dp
private val RECOVERY_KEY_CARD_HEIGHT = 136.dp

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

@OptIn(ExperimentalMaterial3Api::class)
private val SecureSheetProperties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn)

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

/** E3 Add passkey: who else can open the backups. */
@Composable
internal fun BackupAddPasskeyNoticeSheet(
    isProviderFailed: Boolean,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_add_passkey),
        confirmLabel = stringResource(R.string.settings_backup_add_passkey_continue),
        onConfirm = onContinue,
        onDismiss = onCancel,
    ) {
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_shield),
            text = stringResource(R.string.settings_backup_add_passkey_notice),
        )
        if (isProviderFailed) {
            BackupProviderFailedNote()
            ChangePasswordManagerChip()
        }
    }
}

/**
 * The Keys page's "One more step", as Flow A's page: Use passkey runs the
 * second system sheet. Cancel, Back, a scrim tap or a drag turn the sheet
 * into "Stop adding the passkey?"; its Cancel turns it back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupPasskeyVerifySheet(
    state: PasskeyVerifyUiState,
    isInProgress: Boolean,
    onUsePasskey: () -> Unit,
    onLeave: () -> Unit,
    onStop: () -> Unit,
    onDismissLeave: () -> Unit,
) {
    // A close asks first, so the sheet never hides itself: state ends it.
    val close by rememberUpdatedState(
        when {
            isInProgress -> ({})
            state.isLeaveShown -> onDismissLeave
            else -> onLeave
        }
    )
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value -> (value != SheetValue.Hidden).also { if (!it) close() } },
    )
    BackupSheet(sheetState = sheetState, onDismiss = { close() }) {
        if (state.isLeaveShown) {
            BackupSheetHead(
                title = stringResource(R.string.settings_backup_passkey_stop_title)
            )
            BackupSheetLine(stringResource(R.string.settings_backup_passkey_stop_message))
            BackupSheetButtons {
                BackupButton(
                    text = stringResource(R.string.settings_backup_choose_go_back),
                    onClick = onDismissLeave,
                    tonal = true,
                    modifier = Modifier.weight(1f),
                )
                BackupButton(
                    text = stringResource(R.string.settings_backup_passkey_stop),
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            BackupSheetHead(
                title = stringResource(R.string.settings_backup_passkey_verify_title)
            )
            BackupSheetLine(stringResource(R.string.settings_backup_passkey_verify_sheet_message))
            BackupErrorSlot(state.messageRes?.let { stringResource(it) })
            BackupSheetButtons {
                BackupButton(
                    text = stringResource(R.string.cancel),
                    onClick = onLeave,
                    blocked = isInProgress,
                    tonal = true,
                    modifier = Modifier.weight(1f),
                )
                BackupButton(
                    text = stringResource(R.string.settings_backup_use_passkey),
                    onClick = onUsePasskey,
                    isInProgress = isInProgress,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// A passkey or security key by the name its AAGUID gives, else by its kind.
@Composable
internal fun backupSlotTitle(slot: KeyringSlot): String = AuthenticatorNames.of(slot.aaguid) ?: stringResource(
    if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) R.string.settings_backup_security_key else R.string.settings_backup_passkey
)

// Under [backupSlotTitle]: "Passkey · Added Oct 3" under a name, "Added Oct 3" under the kind.
@Composable
internal fun backupSlotDetail(slot: KeyringSlot): String {
    val date = backupKeyDateLabel(slot.createdAt)
    return when {
        AuthenticatorNames.of(slot.aaguid) == null -> stringResource(R.string.settings_backup_passkey_added, date)
        slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY -> stringResource(R.string.settings_backup_security_key_added_kind, date)
        else -> stringResource(R.string.settings_backup_passkey_added_kind, date)
    }
}

// "Google Password Manager · Added Oct 3", or "Added Oct 3" without a name.
@Composable
private fun backupSlotNameAndDate(slot: KeyringSlot): String {
    val date = backupKeyDateLabel(slot.createdAt)
    return AuthenticatorNames.of(slot.aaguid)?.let { stringResource(R.string.settings_backup_key_name_added, it, date) }
        ?: stringResource(R.string.settings_backup_passkey_added, date)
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
        subtitle = backupSlotNameAndDate(slot),
        confirmLabel = stringResource(R.string.remove),
        isDestructive = true,
        onConfirm = onRemove,
        onDismiss = onCancel,
    ) {
        // A passkey also stays in the password manager, named when known.
        val name = AuthenticatorNames.of(slot.aaguid)
        BackupSheetLine(
            stringResource(
                R.string.settings_backup_remove_slot_message_lost,
                when {
                    slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY -> stringResource(R.string.settings_backup_remove_key_message)
                    name != null -> stringResource(R.string.settings_backup_remove_passkey_message_named, name)
                    else -> stringResource(R.string.settings_backup_remove_passkey_message)
                },
            )
        )
    }
}

/** E3 Add passkey done: "Passkey added". A security key's comes in [BackupSecurityKeySheet]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupKeyAddedSheet(slot: KeyringSlot, onDone: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    BackupSheet(sheetState = sheetState, onDismiss = onDone) {
        BackupKeyAddedContent(slot = slot, onDone = { hideBottomSheet(scope, sheetState, onDone) })
    }
}

// The check in its circle, "Passkey added" or "Security key added", one line with the kind's icon, Done.
@Composable
private fun BackupKeyAddedContent(slot: KeyringSlot, onDone: () -> Unit) {
    val isSecurityKey = slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BackupStateIcon(ImageVector.vectorResource(R.drawable.ic_check))
        Text(
            text = stringResource(
                if (isSecurityKey) R.string.settings_backup_security_key_add_success else R.string.settings_backup_passkey_add_success
            ),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 6.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(if (isSecurityKey) R.drawable.ic_security_key else R.drawable.ic_passkey),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            val name = AuthenticatorNames.of(slot.aaguid)
            Text(
                text = when {
                    isSecurityKey -> backupSlotNameAndDate(slot)
                    name != null -> stringResource(R.string.settings_backup_passkey_saved_to, name)
                    else -> stringResource(R.string.settings_backup_passkey_added_detail)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    BackupButton(
        text = stringResource(R.string.settings_backup_key_done),
        onClick = onDone,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Flow C2: the v4 confirm, saying that the restore replaces this device's data.
 * Locked while restoring: closing would wipe the bytes and MK the restore is
 * still reading.
 */
@Composable
internal fun BackupRestoreConfirmSheet(
    displayName: String?,
    state: BackupRestoreKeyUiState,
    isInProgress: Boolean,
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
        // The device and time from inside the file; one from before they were written shows its name.
        val details = state.details
        val deviceName = details?.let {
            if (it.isThisDevice) stringResource(R.string.settings_backup_restore_this_device) else it.deviceName
        }
        if (details != null && deviceName != null) {
            BackupDetailsCard(details, deviceName)
        } else {
            displayName?.let { BackupFileName(it) }
        }
        BackupSheetLine(stringResource(R.string.settings_backup_restore_key_message))
    }
}

/** Export as JSON's question: the file isn't encrypted. Export in the normal fill: nothing is lost. */
@Composable
internal fun ExportJsonConfirmSheet(onExport: () -> Unit, onCancel: () -> Unit) {
    BackupConfirmSheet(
        title = stringResource(R.string.settings_backup_export_json_confirm_title),
        confirmLabel = stringResource(R.string.settings_backup_export_json_confirm),
        onConfirm = onExport,
        onDismiss = onCancel,
    ) {
        BackupSheetLine(stringResource(R.string.settings_backup_export_json_confirm_message))
    }
}

/**
 * A Featherline JSON file, checked: it replaces the data, as Restore from backup does. Its
 * file name, then what it replaces. Locked while it imports.
 */
@Composable
internal fun FeatherlineImportConfirmSheet(
    displayName: String?,
    isInProgress: Boolean,
    onImport: () -> Unit,
    onCancel: () -> Unit,
) {
    BackupConfirmSheet(
        title = stringResource(R.string.external_import_featherline_confirm_title),
        confirmLabel = stringResource(R.string.external_import_confirm),
        isInProgress = isInProgress,
        onConfirm = onImport,
        onDismiss = onCancel,
    ) {
        displayName?.let { BackupFileName(it) }
        BackupSheetLine(stringResource(R.string.settings_backup_restore_key_message))
    }
}

/**
 * After a restore on a No-key device ([BackupRestoreKeyUiState.canAdopt]):
 * keep the file's recovery key here too? Done, the X and Back all apply the
 * switch as set.
 */
@Composable
internal fun BackupRestoredPage(
    state: RestoredUiState,
    onAdoptChange: (Boolean) -> Unit,
    onDone: () -> Unit,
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
        BackupPageTitle(stringResource(R.string.settings_backup_restore_success))
        HrtSection(title = null, topPadding = false) {
            item {
                SettingsSegmentedListItem(
                    title = stringResource(R.string.settings_backup_restore_adopt_key),
                    supportingText = stringResource(
                        if (state.adopt) R.string.settings_backup_restore_adopt_key_on else R.string.settings_backup_restore_adopt_key_off
                    ),
                    onClick = { onAdoptChange(!state.adopt) },
                    trailingContent = { Switch(checked = state.adopt, onCheckedChange = null) },
                )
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
            Triple(ImageVector.vectorResource(R.drawable.ic_passkey), R.string.settings_backup_passkey, stringResource(R.string.settings_backup_choice_passkey_detail)) to onPasskey,
            Triple(ImageVector.vectorResource(R.drawable.ic_security_key), R.string.settings_backup_security_key, securityKeyDetail) to onSecurityKey,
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
 * discovery with [status]'s line. Back and Cancel cancel; the check (C1 and
 * Keep) stands alone, without Cancel. Add ends on "Security key added"
 * ([added]), whose Done, like Back, is [onCancel].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSecurityKeySheet(
    status: SecurityKeyStatus?,
    prompt: SecurityKeyPromptUiState,
    onSubmitPin: (String) -> Unit,
    onCancel: () -> Unit,
    added: KeyringSlot? = null,
) {
    // The check is a result already in hand, held for a moment: closing the sheet under it
    // would cancel the unlock or Keep it reports. The live status only, not the kept one below.
    val locked by rememberUpdatedState(status == SecurityKeyStatus.DONE && added == null)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !locked },
    )
    // The status is cleared a moment before the sheet closes (discovery stops,
    // the keyring is written): the last one stays meanwhile, so the check mark
    // doesn't fall back to "Waiting for your key…". Each PIN step starts over.
    val lastStatus = remember(prompt.needsPin) { arrayOfNulls<SecurityKeyStatus>(1) }
    if (status != null) lastStatus[0] = status
    @Suppress("NAME_SHADOWING")
    val status = status ?: lastStatus[0]
    // A secure window wherever it opens: over the setup's and Unlock's windows it is one
    // already, over the Passkeys page it would take the activity's flag, off by default.
    BackupSheet(sheetState = sheetState, onDismiss = { if (!locked) onCancel() }, properties = SecureSheetProperties) {
        // Not saveable: a PIN never goes into the saved-state bundle.
        // Cleared each time the PIN step comes back (a wrong PIN).
        var pin by remember(prompt.needsPin) { mutableStateOf("") }
        if (added != null) {
            val scope = rememberCoroutineScope()
            BackupKeyAddedContent(slot = added, onDone = { hideBottomSheet(scope, sheetState, onCancel) })
        } else if (prompt.needsPin) {
            BackupSheetHead(title = stringResource(R.string.settings_backup_security_key_prompt_title))
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text(text = stringResource(R.string.settings_backup_security_key_pin_label)) },
                singleLine = true,
                isError = prompt.isWrongPin,
                // Held open, so a wrong PIN's line doesn't grow the sheet.
                supportingText = {
                    if (prompt.isWrongPin) {
                        BackupErrorText(
                            prompt.pinRetries?.let { retries ->
                                pluralStringResource(R.plurals.settings_backup_security_key_wrong_pin, retries, retries)
                            } ?: stringResource(R.string.settings_backup_security_key_pin_failed)
                        )
                    } else {
                        Text(text = "")
                    }
                },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (pin.isNotEmpty()) onSubmitPin(pin) }),
                // As the recovery key fields: a password field is autofillable unless it says
                // otherwise, and the password manager would offer the saved recovery key here
                // and offer to save the security key's PIN.
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDataType = ContentDataType.None },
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
            SecurityKeyStatusBlock(status)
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

// The sheet's middle, from the moment it opens to the "Done" check after C1 or Keep.
@Composable
private fun SecurityKeyStatusBlock(status: SecurityKeyStatus?) {
    val (lineRes, detailRes) = when (status) {
        SecurityKeyStatus.DONE -> R.string.settings_backup_key_done to null
        SecurityKeyStatus.TOUCH -> R.string.settings_backup_security_key_touch to null
        SecurityKeyStatus.TOUCH_AGAIN -> R.string.settings_backup_security_key_touch_again to null
        SecurityKeyStatus.KEEP_HOLDING -> R.string.settings_backup_security_key_keep_holding to null
        SecurityKeyStatus.NFC_OFF -> R.string.settings_backup_security_key_nfc_off to
            R.string.settings_backup_security_key_nfc_off_message
        else -> R.string.settings_backup_security_key_waiting to R.string.settings_backup_security_key_prompt_message
    }
    BackupSheetState(
        icon = if (status == SecurityKeyStatus.DONE) ImageVector.vectorResource(R.drawable.ic_check) else ImageVector.vectorResource(R.drawable.ic_nfc),
        line = stringResource(lineRes),
        detail = detailRes?.let { stringResource(it) },
        hasSpinner = status == null || status == SecurityKeyStatus.WAITING || status == SecurityKeyStatus.KEEP_HOLDING,
    )
}

/**
 * A picked folder or file that is slow to read or write, as one on a cloud provider can
 * be: what the app is doing, and Cancel. Back, a tap outside and a drag cancel too. The
 * page shows it only once the work has run for [SLOW_IO_SHEET_DELAY_MILLIS]. [onCancel]
 * gives the work up, [onClosed] says the sheet has gone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSlowIoSheet(slowIo: BackupSlowIo, onCancel: () -> Unit, onClosed: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val (iconRes, lineRes) = when (slowIo) {
        BackupSlowIo.SAVING_BACKUP -> R.drawable.ic_file_export to R.string.settings_backup_saving
        BackupSlowIo.OPENING_BACKUP -> R.drawable.ic_settings_backup_restore to R.string.settings_backup_opening
        BackupSlowIo.READING_IMPORT -> R.drawable.ic_file_download to R.string.external_import_reading
        BackupSlowIo.EXPORTING_DATA -> R.drawable.ic_data_object to R.string.settings_backup_export_json_saving
    }
    // ponytail: Back, a tap outside and a drag still give the work up once the sheet has
    // slid away. confirmValueChange would come sooner, but a drag calls it halfway down too,
    // and one pulled back up would have cancelled.
    BackupSheet(sheetState = sheetState, onDismiss = { onCancel(); onClosed() }) {
        BackupSheetState(
            icon = ImageVector.vectorResource(iconRes),
            line = stringResource(lineRes),
            hasSpinner = true,
        )
        BackupSheetButtons {
            BackupButton(
                text = stringResource(R.string.cancel),
                // Given up at the tap, then the sheet slides away: a save or read that ends
                // during the slide must not win over the Cancel.
                onClick = {
                    onCancel()
                    hideBottomSheet(scope, sheetState, onClosed)
                },
                tonal = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// A sheet's centered state: the icon in its circle, a line, a detail under it. A state that
// waits ([hasSpinner]) shows the loading indicator in the circle; the line stays plain text.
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
        BackupStateIcon(icon, isWaiting = hasSpinner)
        Text(text = line, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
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
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupConfirmSheet(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    dismissLabel: String = stringResource(R.string.cancel),
    isInProgress: Boolean = false,
    // The confirm deletes something: it is drawn in the error container.
    isDestructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val locked by rememberUpdatedState(isInProgress)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !locked },
    )
    val scope = rememberCoroutineScope()
    val dismiss = { if (!locked) onDismiss() }
    BackupSheet(sheetState = sheetState, onDismiss = dismiss) {
        BackupSheetHead(title = title, subtitle = subtitle)
        content()
        BackupSheetButtons {
            BackupButton(
                text = dismissLabel,
                // Slides away as Back and a scrim tap do, then cancels.
                onClick = { if (!isInProgress) hideBottomSheet(scope, sheetState, onDismiss) },
                blocked = isInProgress,
                tonal = true,
                modifier = Modifier.weight(1f),
            )
            BackupButton(
                text = confirmLabel,
                onClick = onConfirm,
                isInProgress = isInProgress,
                destructive = isDestructive,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BackupSheetHead(title: String, subtitle: String? = null) {
    // No icon: every sheet opens on its question, the same way.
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
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val navigationBarBottomPadding = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }
    HazeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars),
        properties = properties,
    ) {
        EscapeAsBackEffect(onDismiss)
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
private const val PREVIEW_FILE_NAME = "featherline-backup-2026-10-12_23-31-04.flbackup"
private const val PREVIEW_DATE_LABEL = "12 Oct 2026"

internal fun previewKeyringSlot(type: String, id: String = type): KeyringSlot = KeyringSlot(
    type = type,
    id = id,
    createdAt = LocalDate.of(2026, 10, 12).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    wrapped = "",
)

@Composable
private fun BackupKeyFlowPreviewContent(
    keySetup: BackupKeySetupUiState? = null,
    isPasskeyInProgress: Boolean = false,
    setupDone: SetupDoneUiState? = null,
    newKeyActive: NewKeyActiveUiState? = null,
    passkeyVerify: PasskeyVerifyUiState? = null,
) {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyFlow(
            keySetup = keySetup,
            isPasskeyInProgress = isPasskeyInProgress,
            setupDone = setupDone,
            newKeyActive = newKeyActive,
            passkeyVerify = passkeyVerify,
            keyCreatedLabel = stringResource(R.string.settings_backup_recovery_key_created, PREVIEW_DATE_LABEL),
            onIntroContinue = {},
            onBack = {},
            onCancelSetup = {},
            onKeepKey = {},
            onSaved = {},
            onConfirmInputChange = {},
            onConfirm = {},
            onChoose = {},
            onNotNowRequest = {},
            onDismissNotNow = {},
            onNotNow = {},
            onSetupDone = {},
            onUsePasskey = {},
            onLeavePasskeyVerify = {},
            onStopPasskeyVerify = {},
            onDismissLeavePasskeyVerify = {},
            onKeep = {},
            onLeaveNewKeyActive = {},
            onConfirmLeave = {},
            onDismissLeave = {},
        )
    }
}

private val previewKeySetup = BackupKeySetupUiState(
    recoveryKey = PREVIEW_RECOVERY_KEY,
    isIntroShown = false,
    choices = SetupChoice.entries,
    hasLastStep = true,
)
private val previewChoose = previewKeySetup.copy(confirm = BackupKeyConfirmUiState(input = PREVIEW_RECOVERY_KEY), isChoosing = true)

@Preview(name = "Setup · intro", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupIntroPreview() {
    BackupKeyFlowPreviewContent(keySetup = previewKeySetup.copy(isIntroShown = true))
}

@Preview(name = "Replace key · intro", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupReplaceIntroPreview() {
    BackupKeyFlowPreviewContent(keySetup = previewKeySetup.copy(isIntroShown = true, isReplace = true))
}

@Preview(name = "Key reveal · setup", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyRevealPagePreview() {
    BackupKeyFlowPreviewContent(keySetup = previewKeySetup)
}

@Preview(name = "Confirm key", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPagePreview() {
    BackupKeyFlowPreviewContent(keySetup = previewKeySetup.copy(confirm = BackupKeyConfirmUiState()))
}

@Preview(name = "Confirm key · not the key shown", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPageWrongPreview() {
    BackupKeyFlowPreviewContent(
        keySetup = previewKeySetup.copy(
            confirm = BackupKeyConfirmUiState(
                input = PREVIEW_RECOVERY_KEY.dropLast(1) + "E",
                errorRes = R.string.settings_backup_key_confirm_wrong,
            ),
        ),
    )
}

@Preview(name = "Confirm key · installing, no way to choose", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyConfirmPageInProgressPreview() {
    BackupKeyFlowPreviewContent(
        keySetup = previewKeySetup.copy(
            choices = emptyList(),
            hasLastStep = false,
            confirm = BackupKeyConfirmUiState(input = PREVIEW_RECOVERY_KEY),
            isInstalling = true,
        ),
    )
}

@Preview(name = "Key reveal · replace, discard sheet", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupKeyRevealPageDiscardPreview() {
    BackupKeyFlowPreviewContent(keySetup = previewKeySetup.copy(isReplace = true, isDiscardShown = true))
}

@Preview(name = "Setup · choose", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupChoosePreview() {
    BackupKeyFlowPreviewContent(keySetup = previewChoose)
}

@Preview(name = "Setup · choose, Not now sheet", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupChooseNotNowPreview() {
    BackupKeyFlowPreviewContent(keySetup = previewChoose.copy(isNotNowShown = true))
}

@Preview(name = "Setup · choose, at work", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupChooseBusyPreview() {
    BackupKeyFlowPreviewContent(keySetup = previewChoose.copy(busyChoice = SetupChoice.PASSKEY))
}

@Preview(name = "Setup · choose, passkey without PRF", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupChooseNoPrfPreview() {
    BackupKeyFlowPreviewContent(
        keySetup = previewChoose.copy(
            unavailable = mapOf(
                SetupChoice.PASSKEY to R.string.settings_backup_passkey_no_prf,
                SetupChoice.SECURITY_KEY to R.string.settings_backup_security_key_unavailable,
            ),
        ),
    )
}

@Preview(name = "Setup · one more step", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupPasskeyVerifyPreview() {
    BackupKeyFlowPreviewContent(keySetup = previewChoose, passkeyVerify = PasskeyVerifyUiState(isSetup = true))
}

@Preview(name = "Setup done · password manager", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupSetupDonePreview() {
    BackupKeyFlowPreviewContent(setupDone = SetupDoneUiState(SetupChoice.PASSWORD_MANAGER, addedAt = 0L, stepCount = 4))
}

@Preview(name = "Setup done · kept by you", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupSetupDoneKeptPreview() {
    BackupKeyFlowPreviewContent(setupDone = SetupDoneUiState(choice = null, addedAt = 0L))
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

@Preview(name = "Unlock (C1) · scanner won't open", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupUnlockPageScanFailedPreview() {
    BackupUnlockPagePreviewContent(BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false, isScanFailed = true))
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

@Preview(name = "Backup restored · adopt key", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupRestoredPagePreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRestoredPage(state = RestoredUiState(), onAdoptChange = {}, onDone = {})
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
            onRestore = {},
            onCancel = {},
        )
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
    BackupKeyFlowPreviewContent(newKeyActive = NewKeyActiveUiState(slots = previewOldSlots))
}

@Preview(name = "New key active · one kept, one at work", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupNewKeyActiveKeptPreview() {
    BackupKeyFlowPreviewContent(
        newKeyActive = NewKeyActiveUiState(slots = previewOldSlots, keptIds = setOf("p1"), keepingId = "p2"),
    )
}

@Preview(name = "New key active · many keys", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupNewKeyActiveManyPreview() {
    BackupKeyFlowPreviewContent(
        newKeyActive = NewKeyActiveUiState(
            slots = (1..5).map { previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY, "p$it") } +
                    (1..2).map { previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY, "s$it") },
        ),
    )
}

@Preview(name = "New key active · no keys", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupNewKeyActivePreview() {
    BackupKeyFlowPreviewContent(newKeyActive = NewKeyActiveUiState(slots = emptyList()))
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
        BackupAddPasskeyNoticeSheet(isProviderFailed = false, onContinue = {}, onCancel = {})
    }
}

@Preview(name = "Add passkey notice · failed before", showBackground = true, widthDp = 390)
@Composable
private fun BackupAddPasskeyNoticeKnownSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupAddPasskeyNoticeSheet(isProviderFailed = true, onContinue = {}, onCancel = {})
    }
}

@Preview(name = "Add passkey · one more step", showBackground = true, widthDp = 390)
@Composable
private fun BackupPasskeyVerifySheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupPasskeyVerifySheet(
            state = PasskeyVerifyUiState(isSetup = false),
            isInProgress = false,
            onUsePasskey = {},
            onLeave = {},
            onStop = {},
            onDismissLeave = {},
        )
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

@Preview(name = "Passkey added sheet", showBackground = true, widthDp = 390)
@Composable
private fun BackupKeyAddedSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupKeyAddedSheet(slot = previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY), onDone = {})
    }
}

@Preview(name = "Security key (E4) · added", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetAddedPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupSecurityKeySheet(
            status = null,
            prompt = SecurityKeyPromptUiState(),
            onSubmitPin = {},
            onCancel = {},
            added = previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY),
        )
    }
}

@Preview(name = "Security key (E4) · done after unlocking or keeping", showBackground = true, widthDp = 390)
@Composable
private fun BackupSecurityKeySheetDonePreview() {
    BackupSecurityKeySheetPreviewContent(status = SecurityKeyStatus.DONE)
}
