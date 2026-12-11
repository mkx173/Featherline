// LoadingIndicator, in the state circle of a sheet that waits.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.mkx.hrttracker.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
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
import com.mkx.hrttracker.ui.components.HrtConfirmSheet
import com.mkx.hrttracker.ui.components.HrtSheetFrame
import com.mkx.hrttracker.ui.components.HrtSheetLine
import com.mkx.hrttracker.ui.components.HrtActionButton
import com.mkx.hrttracker.ui.components.EscapeAsBackEffect
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.HrtTextField
import com.mkx.hrttracker.data.importer.ImportSource
import com.mkx.hrttracker.data.backup.AuthenticatorNames
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.data.backup.SECURITY_KEY_NAME_MAX_LENGTH
import com.mkx.hrttracker.data.backup.PasskeySlots
import com.mkx.hrttracker.data.backup.RecoveryKey
import com.mkx.hrttracker.data.backup.SecurityKeyStatus
import com.mkx.hrttracker.data.backup.keyId
import com.mkx.hrttracker.ui.components.BackupPasswordValidationError
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.HrtSnackbar
import com.mkx.hrttracker.ui.components.bottomEdgePadding
import com.mkx.hrttracker.ui.components.LocalAppSnackbarHostState
import com.mkx.hrttracker.ui.components.LocalNavigationLock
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
import com.mkx.hrttracker.ui.components.segmentedRowContainerColor
import com.mkx.hrttracker.ui.components.validateBackupPasswordInput
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.navigation.sharedAxisXEnterFadeEasing
import com.mkx.hrttracker.ui.navigation.sharedAxisXEnterTransition
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitFadeEasing
import com.mkx.hrttracker.ui.navigation.sharedAxisXExitTransition
import com.mkx.hrttracker.ui.navigation.sharedAxisXTransitionDurationMillis
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Full-screen pages: an X at top left, the buttons at the bottom. Windows gated and hidden under the
// app lock, secure while the recovery key is on them.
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
    // Setup done's Done, X or Back.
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
    // Replace's intro adds "Old automatic backups are deleted" while they're on.
    isAutoBackupOn: Boolean = false,
    // The first backup's intro names what this phone can add.
    addKeyChoice: AddKeyChoice? = null,
    // Confirm's Paste found no key on the clipboard.
    onConfirmPasteEmpty: () -> Unit = {},
    // Setup done's edit button, on the security key it added.
    onRenameSetupKey: (KeyringSlot) -> Unit = {},
    overlay: @Composable () -> Unit = {},
) {
    val setupVerify = passkeyVerify?.takeIf { it.isSetup }
    val livePage: BackupFlowPage? = when {
        keySetup != null -> when {
            keySetup.isIntroShown -> BackupFlowPage.Intro(keySetup)
            setupVerify != null -> BackupFlowPage.PasskeyVerify(isPasskeyInProgress, setupVerify)
            keySetup.isChoosing -> BackupFlowPage.Choose(keySetup)
            keySetup.confirm != null -> BackupFlowPage.Confirm(keySetup, keySetup.confirm)
            else -> BackupFlowPage.Key(keySetup)
        }

        setupDone != null -> BackupFlowPage.SetupDone(setupDone)
        newKeyActive != null -> BackupFlowPage.NewKeyActive(newKeyActive)
        else -> null
    }
    // While the window closes, its last page.
    BackupWindow(livePage) { page ->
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
        // The steps acted on; a result page shows the bar full. The setup's Choose is the 4th
        // where this phone offers a way to unlock; Replace has no Choose, and New key active's rows are its 4th.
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
        // The key page and Confirm, while either is on screen: from the moment one is the page
        // until it has slid out.
        var keyPagesShown by remember { mutableIntStateOf(0) }
        // The page last shown at each step: the one a back gesture brings in.
        val pages = remember { HashMap<Int, BackupFlowPage>() }
        pages[page.step] = page
        val pageMotion = rememberSeekableBack(page.step, label = "backup-flow-page")
        pageMotion.follow(page.step)
        // Back to the step before follows the gesture; Back that closes the flow follows it in the
        // window. Where it asks first or is blocked, it is a plain Back.
        val backStep = (page.step - 1).takeIf {
            livePage != null && it in pages && !isSetupBusy &&
                (page is BackupFlowPage.Key || page is BackupFlowPage.Confirm || page is BackupFlowPage.Choose)
        }
        val closesOnBack = when (page) {
            is BackupFlowPage.Intro -> !page.setup.isKeyShown
            is BackupFlowPage.SetupDone -> true
            is BackupFlowPage.NewKeyActive -> page.state.keepingId == null && page.state.unkept.isEmpty()
            else -> false
        }
        BackupSecureWindow(
            onBack = onClose,
            closesOnBack = closesOnBack,
            isSecure = page is BackupFlowPage.Key || page is BackupFlowPage.Confirm || keyPagesShown > 0,
            overlay = {
                if (keySetup?.isDiscardShown == true) {
                    HrtConfirmSheet(
                        title = stringResource(R.string.settings_backup_key_discard_title),
                        confirmLabel = stringResource(R.string.unsaved_changes_discard),
                        isDestructive = true,
                        // "Go back", as on the flow's other sheets.
                        dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
                        onConfirm = onCancelSetup,
                        onDismiss = onKeepKey,
                    ) {
                        HrtSheetLine(stringResource(R.string.settings_backup_key_discard_message))
                    }
                }
                if (keySetup?.isNotNowShown == true) {
                    HrtConfirmSheet(
                        title = stringResource(R.string.settings_backup_choose_not_now_title),
                        confirmLabel = stringResource(R.string.settings_backup_choose_not_now_confirm),
                        dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
                        onConfirm = onNotNow,
                        onDismiss = onDismissNotNow,
                    ) {
                        HrtSheetLine(stringResource(R.string.settings_backup_choose_not_now_message))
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
            pageMotion.BackHandler(backTo = backStep, onBack = onClose)
            BackupPageFrame(
                onClose = onClose,
                closeLabel = stringResource(if (isResult) R.string.settings_backup_key_done else R.string.navigate_back),
                closeIcon = ImageVector.vectorResource(if (isResult) R.drawable.ic_close else R.drawable.ic_arrow_back),
                closeEnabled = closeEnabled,
                progress = current to total,
                modifier = modifier,
            ) {
                pageMotion.transition.AnimatedContent(
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        val forward = targetState > initialState
                        sharedAxisXEnterTransition(density, layoutDirection, forward) togetherWith
                                sharedAxisXExitTransition(density, layoutDirection, forward)
                    },
                ) { step ->
                    val shown = if (step == page.step) page else pages.getValue(step)
                    val pageModifier = Modifier.fillMaxSize()
                    if (shown is BackupFlowPage.Key || shown is BackupFlowPage.Confirm) {
                        DisposableEffect(Unit) {
                            keyPagesShown++
                            onDispose { keyPagesShown-- }
                        }
                    }
                    when (shown) {
                        is BackupFlowPage.Intro -> BackupIntroBody(
                            title = stringResource(
                                if (shown.setup.isReplace) R.string.settings_backup_replace_key else R.string.settings_backup_intro_title
                            ),
                            points = if (shown.setup.isReplace) {
                                ReplaceIntroPoints.filter { isAutoBackupOn || it !== ReplaceIntroAutoPoint }
                            } else {
                                firstBackupIntroPoints(addKeyChoice)
                            },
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
                                SetupChoice.PASSWORD_MANAGER -> stringResource(R.string.settings_backup_passkey_added_detail)
                                // The recovery key, or a security key without a model name: its title says it all.
                                else -> null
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
                            onRename = shown.state.slot?.takeIf { it.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY }
                                ?.let { slot -> { onRenameSetupKey(slot) } },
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
}

/** An intro point: icon and bold line, a grey line under it only where it warns of something. */
private class BackupIntroPoint(@DrawableRes val icon: Int, @StringRes val title: Int, @StringRes val detail: Int? = null)

// The add line names what this phone can add: a passkey, a security key or both. Where it
// can add neither, there's no add line and the warning speaks of the recovery key alone.
private fun firstBackupIntroPoints(addKeyChoice: AddKeyChoice?) = listOfNotNull(
    BackupIntroPoint(R.drawable.ic_key, R.string.settings_backup_intro_key_title),
    BackupIntroPoint(R.drawable.ic_lock_reset, R.string.settings_backup_intro_replace_title),
    when (addKeyChoice) {
        AddKeyChoice.BOTH -> R.string.settings_backup_intro_add_title
        AddKeyChoice.PASSKEY -> R.string.settings_backup_intro_add_passkey_title
        AddKeyChoice.SECURITY_KEY -> R.string.settings_backup_intro_add_security_key_title
        null -> null
    }?.let { BackupIntroPoint(R.drawable.ic_fingerprint, it) },
    BackupIntroPoint(
        R.drawable.ic_warning,
        if (addKeyChoice == null) R.string.settings_backup_intro_lost_title else R.string.settings_backup_intro_lost_all_title,
    ),
)

// Only while automatic backup is on.
private val ReplaceIntroAutoPoint = BackupIntroPoint(R.drawable.ic_delete_history, R.string.settings_backup_replace_intro_auto_title)

private val ReplaceIntroPoints = listOf(
    BackupIntroPoint(R.drawable.ic_key, R.string.settings_backup_replace_intro_key_title),
    ReplaceIntroAutoPoint,
    BackupIntroPoint(R.drawable.ic_history, R.string.settings_backup_replace_intro_old_title, R.string.settings_backup_replace_intro_old_detail),
)

/** Before the key: what it is for, then Continue. */
@Composable
private fun BackupIntroBody(
    title: String,
    points: List<BackupIntroPoint>,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            HrtActionButton(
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
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(point.icon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(point.title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        point.detail?.let {
                            Text(
                                text = stringResource(it),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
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
            HrtActionButton(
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
    // Paste found no key on the clipboard: said under Paste until the plate changes.
    onPasteEmpty: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val canConfirm = RecoveryKey.isFull(state.input) && !isInProgress
    val isPasteEmpty = state.errorRes == R.string.settings_backup_key_clipboard_empty
    // Under the plate: not the key shown. Paste's own is under Paste.
    val errorMessage = state.errorRes?.takeUnless { isPasteEmpty }?.let { stringResource(it) }
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            HrtActionButton(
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
            // No helper line: an error adds its own and pushes Paste down.
            errorMessage?.let { BackupErrorLine(it) }
        }
        BackupChipButton(
            text = stringResource(R.string.settings_backup_key_paste),
            icon = ImageVector.vectorResource(R.drawable.ic_content_paste),
            blocked = isInProgress,
            onClick = { clipboardRecoveryKey(context)?.let(onInputChange) ?: onPasteEmpty() },
        )
        if (isPasteEmpty) BackupPasteEmptyNote()
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_visibility_off),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
    }
}

/**
 * The setup's last choice: how the backups open besides the recovery key.
 * The rows are their names; one this phone can't use ([BackupKeySetupUiState.unavailable])
 * is dimmed, with why as its line. A row's tap starts it; while its system
 * sheet runs the others wait. Not now ([onNotNow] asks first)
 * installs the key with the recovery key only. Why the last one failed is the snackbar's.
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
            HrtActionButton(
                text = stringResource(R.string.settings_backup_choose_not_now),
                onClick = onNotNow,
                blocked = isBusy && !isNotNowWorking,
                isInProgress = isNotNowWorking,
                tonal = true,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_choose_title))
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
                        // Its name only; a row this phone can't use says why.
                        supportingText = unavailableRes?.let { stringResource(it) },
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
                                tint = disabledColor.takeIf { unavailableRes != null },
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
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_info_filled),
            text = stringResource(R.string.settings_backup_choose_message),
        )
        // A password manager without PRF dimmed the passkey row: switching it makes the row usable again.
        if (state.unavailable[SetupChoice.PASSKEY] == R.string.settings_backup_passkey_no_prf) {
            ChangePasswordManagerChip(blocked = isBusy, onOpened = onChangePasswordManager)
        }
    }
}

/**
 * The setup's "One more step": the password manager saved the passkey without
 * a PRF result, so Use passkey asks it once more (the second system sheet).
 */
@Composable
private fun BackupPasskeyVerifyBody(
    isInProgress: Boolean,
    onUsePasskey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            HrtActionButton(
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
        HrtSheetLine(stringResource(R.string.settings_backup_passkey_verify_message))
    }
}

/** X, Back or Cancel on "One more step": Stop adds nothing; the passkey stays in the password manager. */
@Composable
private fun BackupStopPasskeySheet(onStop: () -> Unit, onCancel: () -> Unit) {
    HrtConfirmSheet(
        title = stringResource(R.string.settings_backup_passkey_stop_title),
        confirmLabel = stringResource(R.string.settings_backup_passkey_stop),
        dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
        onConfirm = onStop,
        onDismiss = onCancel,
    ) {
        HrtSheetLine(stringResource(R.string.settings_backup_passkey_stop_message))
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
    // A security key's edit button, in place of the check: opens Rename security key.
    onRename: (() -> Unit)? = null,
) {
    BackupPageBody(
        modifier = modifier,
        bottomBar = {
            HrtActionButton(text = buttonLabel, onClick = onButton, modifier = Modifier.weight(1f))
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
                        if (onRename != null) {
                            IconButton(onClick = onRename) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_edit),
                                    contentDescription = stringResource(R.string.settings_backup_rename_security_key),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle_filled),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 2.dp),
                            )
                        }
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
            HrtActionButton(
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
                        // The chip's check says it: no line.
                        detail = null,
                        icon = R.drawable.ic_password,
                        actionLabel = stringResource(R.string.save),
                        doneLabel = stringResource(R.string.settings_backup_new_key_password_manager_saved),
                        isDone = state.isPasswordManagerSaved,
                        isWorking = state.keepingId == rowId,
                        isEnabled = !isBusy,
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
                HrtSheetLine(stringResource(R.string.settings_backup_new_key_keep_message))
            }
            HrtSection(title = null) {
                state.slots.forEach { slot ->
                    item {
                        NewKeyActiveSlotRow(
                            slot = slot,
                            isKept = slot.id in state.keptIds,
                            isKeeping = slot.id == state.keepingId,
                            isEnabled = !isBusy,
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
    // A kept key still opens the old backups: it stays under Old key and shows under New key too.
    val oldSlots = state.slots
    val newSlots = state.slots.filter { it.id in state.keptIds }
    // The rows' colour, above and below it, so it reads as one more block of the page.
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = segmentedRowContainerColor(),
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
                hasEmptyPlace = state.unkept.isNotEmpty(),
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
        colors.secondaryContainer to colors.onSecondaryContainer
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
            // A kept key fades in under New key, the empty place moving along; Old key keeps
            // every key. Lazy only for animateItem: the line never scrolls.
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
                        // The old side's circle, so the empty place reads as one of them, dashed.
                        val fill = colors.surfaceContainerHighest
                        Canvas(modifier = itemModifier().size(FigureSlotSize)) {
                            drawCircle(color = fill)
                            val stroke = 1.5.dp.toPx()
                            val radius = (size.minDimension - stroke) / 2f
                            // Whole dashes round the circle, so the seam doesn't show: about 4dp on, 3dp off,
                            // with round ends; each end's cap adds half the stroke, so the dash is drawn that
                            // much shorter.
                            val circumference = 2f * PI.toFloat() * radius
                            val period = circumference / (circumference / 7.dp.toPx()).roundToInt().coerceAtLeast(1)
                            val dash = floatArrayOf(period * 4f / 7f - stroke, period * 3f / 7f + stroke)
                            drawCircle(
                                color = outline,
                                radius = radius,
                                alpha = 0.6f,
                                style = Stroke(width = stroke, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(dash)),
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
        onAction = onKeep,
    )
}

// A New key active row: its chip ([actionLabel]), a spinner while at work, a check once done.
@Composable
private fun NewKeyActiveRow(
    title: String,
    detail: String?,
    @DrawableRes icon: Int,
    actionLabel: String,
    doneLabel: String,
    isDone: Boolean,
    isWorking: Boolean,
    isEnabled: Boolean,
    onAction: () -> Unit,
) {
    PreferenceSegmentedListItem(
        title = title,
        supportingText = detail,
        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(icon)) },
        trailingContent = {
            // Done: a check in the chip, as Copy's, the chip keeping its width.
            // At work it stays, blocked: the passkey's or the key's own sheet shows progress.
            BackupChipButton(
                text = actionLabel,
                checked = isDone,
                onClick = { if (!isDone) onAction() },
                blocked = !isEnabled || isWorking,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    if (isDone) stateDescription = doneLabel
                },
            )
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
    HrtConfirmSheet(
        title = when {
            single == null -> pluralStringResource(R.plurals.settings_backup_remove_keys_title, unkept.size, unkept.size)
            single.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY -> stringResource(R.string.settings_backup_remove_security_key_title)
            else -> stringResource(R.string.settings_backup_remove_passkey_title)
        },
        // No subtitle: the title already counts them, and one key shows as its row below.
        confirmLabel = stringResource(R.string.remove),
        isDestructive = true,
        dismissLabel = stringResource(R.string.settings_backup_choose_go_back),
        onConfirm = onRemove,
        onDismiss = onCancel,
    ) {
        if (single != null) {
            HrtSection(title = null, topPadding = false) {
                item { BackupSlotListItem(single) }
            }
        }
        // A passkey also stays in the password manager.
        HrtSheetLine(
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
    // Null: no password manager, no button.
    onSaveToPasswordManager: (() -> Unit)? = null,
    // Replace recovery key, for a key someone else saw. Null: no row.
    onReplace: (() -> Unit)? = null,
) {
    BackupFullScreenPage(
        onBack = onDone,
        closeLabel = stringResource(R.string.settings_backup_key_done),
        bottomBar = {
            HrtActionButton(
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
            painter = painterResource(R.drawable.ic_visibility_off),
            text = stringResource(R.string.settings_backup_key_screenshots_off),
        )
        // Replace lives here, beside the key it replaces: it is for a key that leaked. At the
        // bottom, just above Done: the content's min height is the page's, so this takes what's left.
        onReplace?.let { replace ->
            Spacer(Modifier.weight(1f))
            HrtSection(title = null, topPadding = false) {
                item {
                    SettingsSegmentedListItem(
                        title = stringResource(R.string.settings_backup_replace_key),
                        supportingText = stringResource(R.string.settings_backup_replace_key_detail),
                        onClick = replace,
                        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(R.drawable.ic_lock_reset)) },
                        trailingContent = { SettingsChevronTrailingIcon() },
                    )
                }
            }
        }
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
    // The button's hold, for the whole page: a wrong key shows as the button comes back, not before it.
    val isUnlocking = rememberShownAtLeast(state.isUnlocking)
    val isBusy = isUnlocking || isRestoring
    val canUnlock = RecoveryKey.isFull(state.input) && !isBusy
    val cancel = { if (!isBusy) onCancel() }
    BackupFullScreenPage(
        onBack = cancel,
        closeLabel = stringResource(R.string.cancel),
        closeEnabled = !isBusy,
        bottomBar = {
            HrtActionButton(
                text = stringResource(R.string.settings_backup_unlock),
                onClick = onUnlock,
                enabled = canUnlock || isUnlocking,
                isInProgress = isUnlocking,
                modifier = Modifier.weight(1f),
            )
        },
        overlay = overlay,
    ) {
        // Which recovery key opens it, by its ID: the entry to pick when the password manager
        // holds several. The file's name only where the keyring didn't say.
        val keyId = state.recoveryKeyId
        if (keyId != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BackupPageTitle(stringResource(R.string.settings_backup_unlock_title))
                Text(
                    text = stringResource(R.string.settings_backup_recovery_key_id, keyId),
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
                HrtActionButton(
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
            // A failed passkey or security key is the snackbar's.
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.settings_backup_unlock_or),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                HorizontalDivider(modifier = Modifier.weight(1f))
            }
        }
        RecoveryKeyField(
            value = state.input,
            onValueChange = onInputChange,
            // Under the button and "or" the field needs no visible label; TalkBack still reads one.
            showLabel = !hasKeys,
            // At most one is set, the latest.
            errorMessage = when {
                isUnlocking -> null
                state.isNotAKey -> stringResource(R.string.settings_backup_key_not_a_key)
                // Not "the key created <date>": after a same-day Replace that date names this phone's key too.
                state.isWrongKey -> stringResource(R.string.settings_backup_unlock_wrong_key)
                state.isNoSavedKey -> stringResource(
                    if (isPasswordManagerMissing) R.string.settings_backup_password_manager_unavailable else R.string.settings_backup_key_no_saved
                )
                state.isScanFailed -> stringResource(R.string.settings_backup_scan_failed)
                else -> null
            },
            readOnly = isBusy,
            onDone = { if (canUnlock) onUnlock() },
        )
        RecoveryKeyFieldChips(
            blocked = isBusy,
            onInputChange = onInputChange,
            onPasteEmpty = onPasteEmpty,
            onUseSavedKey = onUseSavedKey,
            onScan = onScan,
        )
        if (state.isPasteEmpty) BackupPasteEmptyNote()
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
 * Flow C for a v2/v3 file: its password, then Restore. Not secure: only the recovery
 * key's pages block screenshots. Nothing closes while it restores.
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
    // The button's hold, for the whole page: a wrong password shows as the button comes back.
    val isWorking = rememberShownAtLeast(isInProgress)
    // Not saveable: a password never goes into the saved-state bundle.
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showValidationError by remember { mutableStateOf(false) }
    val validationError = validateBackupPasswordInput(password, minimumPasswordLength)
    val submit = {
        if (!isWorking) {
            if (validationError == null) onRestore(password) else showValidationError = true
        }
    }
    val cancel = { if (!isWorking) onCancel() }
    BackupFullScreenPage(
        onBack = cancel,
        closeLabel = stringResource(R.string.cancel),
        closeEnabled = !isWorking,
        isSecure = false,
        bottomBar = {
            HrtActionButton(
                text = stringResource(R.string.settings_backup_restore_confirm),
                onClick = submit,
                isInProgress = isWorking,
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
            null -> if (isWrongPassword && !isWorking) stringResource(R.string.settings_backup_restore_failed) else null
        }
        HrtTextField(
            value = password,
            onValueChange = {
                password = it
                showValidationError = false
                onPasswordEdited()
            },
            // Not autofillable: the password manager would open over the page on its own,
            // offering the saved recovery key, and offer to save what was typed.
            modifier = Modifier
                .fillMaxWidth()
                .releaseFocusWhile(isWorking)
                .semantics { contentDataType = ContentDataType.None },
            label = stringResource(R.string.settings_backup_password_label),
            singleLine = true,
            // Read-only while it restores, keeping its look.
            readOnly = isWorking,
            isError = errorMessage != null,
            // No helper line: an error adds its own, last on the page.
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
    // Off where the recovery key isn't on the page: the window takes the activity's flag.
    isSecure: Boolean = true,
    overlay: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BackupSecureWindow(onBack = onBack, closesOnBack = closeEnabled, isSecure = isSecure, overlay = overlay) { modifier ->
        BackupPageFrame(onBack, closeLabel, closeIcon, closeEnabled, modifier = modifier) {
            BackupPageBody(modifier = Modifier.weight(1f), bottomBar = bottomBar, content = content)
        }
    }
}

/**
 * A transition that a back gesture seeks, as the app's subpages do (NavHost's predictive back):
 * [follow] takes it to the state shown, and [BackHandler] toward where Back goes as it is drawn.
 */
private class SeekableBack<S : Any>(val state: SeekableTransitionState<S>, val transition: Transition<S>) {
    // While a gesture is drawn: where it goes, and how far.
    var seekingTo by mutableStateOf<S?>(null)
    var progress by mutableFloatStateOf(0f)
    // Where a released gesture went: held until the transition has landed, whatever is shown meanwhile.
    var released by mutableStateOf<S?>(null)
}

@Composable
private fun <S : Any> rememberSeekableBack(initial: S, label: String): SeekableBack<S> {
    val state = remember { SeekableTransitionState(initial) }
    val transition = rememberTransition(state, label)
    return remember(transition) { SeekableBack(state, transition) }
}

/** To [target], or where a gesture says; returns where it is going. */
@Composable
private fun <S : Any> SeekableBack<S>.follow(target: S): S {
    val seekingTo = seekingTo
    val to = released ?: target
    if (seekingTo != null) {
        LaunchedEffect(seekingTo) { snapshotFlow { progress }.collect { state.seekTo(it, seekingTo) } }
    } else {
        LaunchedEffect(to) {
            if (state.currentState == to && state.targetState != to) {
                // Let go of: back the way it came, then there, as NavHost does.
                val totalMillis = transition.totalDurationNanos / 1_000_000
                animate(state.fraction, 0f, animationSpec = tween((state.fraction * totalMillis).toInt())) { value, _ ->
                    if (value > 0f) launch { state.seekTo(value) }
                }
                state.snapTo(to)
            } else {
                state.animateTo(to)
            }
            released = null
        }
    }
    return to
}

/**
 * Back toward [backTo], the transition following the gesture as it is drawn; released, [onBack]
 * runs once and the transition finishes there. Null: no handler, so Back is the window's own.
 * Below Android 14, or from a Back key, the same with no progress.
 */
@Composable
private fun <S : Any> SeekableBack<S>.BackHandler(backTo: S?, onBack: () -> Unit) {
    val isIdle = released == null && state.currentState == state.targetState
    PredictiveBackHandler(enabled = backTo != null && isIdle) { events ->
        // A second Back before this one turned off: it has gone already.
        if (backTo == null || released != null) return@PredictiveBackHandler events.collect {}
        try {
            events.collect { event ->
                progress = event.progress
                seekingTo = backTo
            }
        } finally {
            seekingTo = null
        }
        released = backTo
        onBack()
    }
}

// Set by [BackupWindow] for the [BackupSecureWindow] inside.
private class BackupWindowMotion(val back: SeekableBack<Boolean>, val isClosing: Boolean)

private val LocalBackupWindowMotion = staticCompositionLocalOf<BackupWindowMotion?> { null }

/**
 * [content] (a [BackupSecureWindow]) while [value] is set, and with the last value while the window
 * slides out after it goes null: the window opens as a subpage is pushed and closes as one pops,
 * a back gesture's included. Opened in its first composition (a recreate, a return), it is just
 * there, as a page is.
 */
@Composable
internal fun <T : Any> BackupWindow(value: T?, content: @Composable (T) -> Unit) {
    val back = rememberSeekableBack(value != null, label = "backup-window")
    val isOpen = back.follow(value != null)
    // Not state: the transition's own state recomposes this when the window has slid out.
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value else if (!back.state.currentState) last[0] = null
    @Suppress("UNCHECKED_CAST")
    val shown = (value ?: last[0]) as T? ?: return
    val motion = remember(back, isOpen) { BackupWindowMotion(back, isClosing = !isOpen) }
    if (!isOpen) {
        // Messages wait while it slides out (NavigationLockState.awaitWindowsClosed).
        val lock = LocalNavigationLock.current
        DisposableEffect(lock) {
            lock.closingStarted()
            onDispose { lock.closingEnded() }
        }
    }
    CompositionLocalProvider(LocalBackupWindowMotion provides motion) { content(shown) }
}

/**
 * A full-screen window. While [isSecure], screenshots, recording and the recents
 * thumbnail are blocked on this window only; otherwise it takes the activity's own
 * "hide screen content" setting. Hidden, not closed, under the app lock, as the
 * Haze modals are. System Back is [onBack].
 *
 * It moves as a subpage does ([BackupWindow]), not as a dialog: the page slides in and out on
 * the shared X axis, and the window's own background covers the page below as that page would
 * fade out, then uncovers it as it would fade back in. While it closes, nothing in it acts.
 * Where Back [closesOnBack] it, a back gesture slides it out as it is drawn.
 */
@Composable
private fun BackupSecureWindow(
    onBack: () -> Unit,
    closesOnBack: Boolean,
    isSecure: Boolean,
    overlay: @Composable () -> Unit,
    page: @Composable (Modifier) -> Unit,
) {
    // Previews never resume, so the window gate would hide it: draw inline.
    if (LocalInspectionMode.current) {
        page(Modifier)
        overlay()
        return
    }
    // A window outside [BackupWindow] (a test's) is open from its first frame.
    val motion = LocalBackupWindowMotion.current
    val transition = motion?.back?.transition ?: updateTransition(true, label = "backup-window")
    val isClosing = motion?.isClosing == true
    val onBackWhileOpen = if (isClosing) ({}) else onBack
    if (!rememberModalWindowAllowed(onDismissRequest = onBackWhileOpen)) {
        return
    }
    NavigationLockEffect(active = true)
    // Applied again on each change, so the flow's window turns secure as its key page comes. Kept
    // while the window slides out: it is secure until it is gone.
    Dialog(onDismissRequest = onBackWhileOpen, properties = fullScreenDialogProperties(isSecure)) {
        // The dialog window draws behind the bars with its own appearance,
        // which defaults to light icons; match the surface instead.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val lightBars = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            dialogWindow?.let { window ->
                // No zoom or fade of the system's: the page moves instead. The content first
                // composes as the window attaches, before its first layout reaches the window
                // manager, so the window is shown, and later removed, without one.
                if (window.attributes.windowAnimations != 0) window.setWindowAnimations(0)
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        EscapeAsBackEffect(onBackWhileOpen)
        motion?.back?.BackHandler(backTo = if (closesOnBack && !isClosing) false else null, onBack = onBack)
        if (isClosing) {
            // The keyboard goes as the page does, not after it.
            val focusManager = LocalFocusManager.current
            LaunchedEffect(Unit) { focusManager.clearFocus(force = true) }
        }
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val background = MaterialTheme.colorScheme.surface
        // Opaque by the time the page below would have faded out, clear from when it would fade in.
        val backgroundAlpha by transition.animateFloat(
            transitionSpec = {
                tween(
                    durationMillis = sharedAxisXTransitionDurationMillis,
                    easing = if (targetState) sharedAxisXExitFadeEasing else sharedAxisXEnterFadeEasing,
                )
            },
            label = "backup-window-background",
        ) { open -> if (open) 1f else 0f }
        // Its own haze source: a sheet opened as [overlay] blurs this page, not the one under the window.
        val hazeState = rememberChromeHazeState()
        CompositionLocalProvider(LocalChromeHazeState provides hazeState) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hiddenUnderAppLock()
                    .drawBehind { drawRect(background, alpha = backgroundAlpha) },
            ) {
                transition.AnimatedVisibility(
                    visible = { it },
                    enter = sharedAxisXEnterTransition(density, layoutDirection, forward = true),
                    exit = sharedAxisXExitTransition(density, layoutDirection, forward = false),
                ) {
                    page(Modifier.hazeSourceArea(hazeState))
                }
                if (isClosing) {
                    // Over the page: a tap lands nowhere.
                    Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
                }
            }
            // Its sheets go with what opened them; none comes back as the window closes.
            if (!isClosing) overlay()
        }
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

/**
 * A page's scrolling [content], then its buttons ([bottomBar]) at the bottom. The window hides
 * the app's snackbar, so it shows here too, just above the buttons.
 */
@Composable
private fun BackupPageBody(
    modifier: Modifier,
    bottomBar: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier) {
        Box(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = dimensionResource(R.dimen.padding_large)),
                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium)),
                content = content,
            )
            AppSnackbarHost(modifier = Modifier.align(Alignment.BottomCenter))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = dimensionResource(R.dimen.padding_large),
                    end = dimensionResource(R.dimen.padding_large),
                    top = dimensionResource(R.dimen.padding_medium),
                    // As a sheet's: on the bar, which the frame pads; off the edge or the keyboard.
                    bottom = bottomEdgePadding(
                        WindowInsets.navigationBarsIgnoringVisibility.getBottom(LocalDensity.current),
                    ),
                ),
            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
            verticalAlignment = Alignment.CenterVertically,
            content = bottomBar,
        )
    }
}

/** The app's snackbar, drawn by a window that hides the app's own: a key page, or a sheet's buttons. */
@Composable
private fun AppSnackbarHost(modifier: Modifier = Modifier) {
    LocalAppSnackbarHostState.current?.let { hostState ->
        SnackbarHost(hostState = hostState, modifier = modifier) { HrtSnackbar(it) }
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
            .background(MaterialTheme.colorScheme.secondaryContainer),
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
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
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

// The whole name, wrapping onto more lines rather than shortened: a name shortened
// in its middle can't tell two backups of one day apart.
@Composable
private fun BackupFileName(displayName: String) {
    BackupFileCard(icon = R.drawable.ic_description) {
        Text(
            text = displayName,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    // The rows' colour, as every card on these pages.
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = segmentedRowContainerColor(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // The same space before the code, between it and the key, and after the key. The
        // code's quiet zone is space too: the end gets as much again, so what shows is even.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = RECOVERY_KEY_CARD_PADDING, bottom = RECOVERY_KEY_CARD_PADDING, end = RECOVERY_KEY_QR_QUIET_ZONE),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecoveryKeyQrCode(recoveryKey = recoveryKey, modifier = Modifier.size(RECOVERY_KEY_QR_SIZE))
            // The key at Confirm's plate size, smaller only where two groups wouldn't fit a
            // line with a gap on each side (a narrow phone).
            BoxWithConstraints(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = recoveryKeyGrid(recoveryKey),
                    style = recoveryKeyGridStyle(MaterialTheme.typography.headlineLarge, maxWidth - RECOVERY_KEY_CARD_PADDING * 2),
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
        color = segmentedRowContainerColor(),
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

/** A small icon and a line under a page's controls, as "Screenshots off". [isError]: in the error colour, read out when it comes. */
@Composable
private fun BackupKeyNote(
    painter: Painter,
    text: String,
    isError: Boolean = false,
) {
    val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (isError) Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite } else Modifier,
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = color,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
        )
    }
}

/** Paste found no recovery key: said under the Paste button, which stays where it is. */
@Composable
private fun BackupPasteEmptyNote() {
    BackupKeyNote(
        painter = painterResource(R.drawable.ic_error),
        text = stringResource(R.string.settings_backup_key_clipboard_empty),
        isError = true,
    )
}

@Composable
private fun BackupErrorLine(text: String, modifier: Modifier = Modifier) {
    BackupErrorText(text = text, modifier = modifier.padding(horizontal = 16.dp))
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
 * The recovery key input (Confirm, Unlock). Not masked, since typos have to be
 * visible. The text is the bare symbols ([RecoveryKey.fieldSymbols]);
 * [RecoveryKeyOutputTransformation] shows the groups. A [value] set from
 * outside (Paste, Use saved key, Scan) puts the cursor at the end. [errorMessage]
 * adds a line under it.
 */
@Composable
internal fun RecoveryKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    errorMessage: String? = null,
    // Read-only while it unlocks, keeping its look: the result answers the key it was given.
    readOnly: Boolean = false,
    onDone: () -> Unit = {},
) {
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
    HrtTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .releaseFocusWhile(readOnly)
            .semantics {
                // Not autofillable, as the plate: the password manager would open over the
                // page on its own. Use saved key reads it through Credential Manager.
                contentDataType = ContentDataType.None
                if (!showLabel) contentDescription = label
            },
        label = label.takeIf { showLabel },
        placeholder = RECOVERY_KEY_PLACEHOLDER,
        textStyle = monospace,
        lineLimits = TextFieldLineLimits.SingleLine,
        isError = errorMessage != null,
        // No helper line: an error adds its own and pushes the chips down.
        supportingText = errorMessage?.let { message -> { BackupErrorText(message) } },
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
        readOnly = readOnly,
    )
}

/**
 * A key or password field gives up focus as its work starts, and nothing hands it back: still
 * focused, it would bring the keyboard back as it turns editable again, a wrong key's error under it.
 */
private fun Modifier.releaseFocusWhile(readOnly: Boolean): Modifier = focusProperties { canFocus = !readOnly }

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

private const val RECOVERY_KEY_CLIP_LABEL = "featherline-recovery-key"

// The key card: a 112dp QR inside 12dp of padding. Confirm's plate is as tall.
private val RECOVERY_KEY_CARD_PADDING = 12.dp
private val RECOVERY_KEY_CARD_HEIGHT = 136.dp
private val RECOVERY_KEY_QR_SIZE = RECOVERY_KEY_CARD_HEIGHT - RECOVERY_KEY_CARD_PADDING * 2

// The QR's own margin inside [RECOVERY_KEY_QR_SIZE]: 4 of version 1's 29 modules, quiet zone included.
private val RECOVERY_KEY_QR_QUIET_ZONE = RECOVERY_KEY_QR_SIZE * QR_QUIET_ZONE_MODULES / (21 + 2 * QR_QUIET_ZONE_MODULES)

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

private fun fullScreenDialogProperties(isSecure: Boolean) = DialogProperties(
    securePolicy = if (isSecure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
    usePlatformDefaultWidth = false,
    // Edge to edge like the activity; the content pads for the bars.
    decorFitsSystemWindows = false,
    // The page below shows through as the window opens and closes, undimmed.
    scrimAlpha = 0f,
)

// ---------------------------------------------------------------------------
// Sheets: a one-tap question; closing one is Cancel and loses nothing. While
// its action runs, its button looks disabled and the sheet doesn't close.
// ---------------------------------------------------------------------------

/**
 * E3 Add passkey: who else can open the backups. After a password manager failed
 * PRF, Continue waits until Change password manager has been opened
 * ([onChangePasswordManager] clears [isProviderFailed]); below Android 14, with no
 * settings to open, it doesn't wait.
 */
@Composable
internal fun BackupAddPasskeyNoticeSheet(
    isProviderFailed: Boolean,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    onChangePasswordManager: () -> Unit = {},
) {
    HrtConfirmSheet(
        title = stringResource(R.string.settings_backup_add_passkey),
        confirmLabel = stringResource(R.string.settings_backup_add_passkey_continue),
        onConfirm = onContinue,
        onDismiss = onCancel,
        confirmEnabled = !isProviderFailed || !PasskeySlots.canOpenProviderSettings,
    ) {
        BackupKeyNote(
            painter = painterResource(R.drawable.ic_shield),
            text = stringResource(R.string.settings_backup_add_passkey_notice),
        )
        if (isProviderFailed) {
            BackupProviderFailedNote()
            ChangePasswordManagerChip(onOpened = onChangePasswordManager)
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
    HrtSheetFrame(
        sheetState = sheetState,
        onDismiss = { close() },
        title = stringResource(
            if (state.isLeaveShown) R.string.settings_backup_passkey_stop_title else R.string.settings_backup_passkey_verify_title
        ),
        buttons = {
            if (state.isLeaveShown) {
                button { modifier ->
                    HrtActionButton(
                        text = stringResource(R.string.settings_backup_choose_go_back),
                        onClick = onDismissLeave,
                        tonal = true,
                        modifier = modifier,
                    )
                }
                button { modifier ->
                    HrtActionButton(
                        text = stringResource(R.string.settings_backup_passkey_stop),
                        onClick = onStop,
                        modifier = modifier,
                    )
                }
            } else {
                button { modifier ->
                    HrtActionButton(
                        text = stringResource(R.string.cancel),
                        onClick = onLeave,
                        blocked = isInProgress,
                        tonal = true,
                        modifier = modifier,
                    )
                }
                button { modifier ->
                    HrtActionButton(
                        text = stringResource(R.string.settings_backup_use_passkey),
                        onClick = onUsePasskey,
                        isInProgress = isInProgress,
                        modifier = modifier,
                    )
                }
            }
        },
    ) {
        // One block, so the empty snackbar host adds no 16dp gap above the buttons.
        Column {
            HrtSheetLine(
                stringResource(
                    if (state.isLeaveShown) R.string.settings_backup_passkey_stop_message
                    else R.string.settings_backup_passkey_verify_sheet_message
                )
            )
            // Use passkey's failure is the snackbar's, which this sheet's window would hide.
            AppSnackbarHost()
        }
    }
}

// A security key by the name it was given; a passkey or security key by the name its AAGUID
// gives, else by its kind.
@Composable
internal fun backupSlotTitle(slot: KeyringSlot): String = slot.name ?: AuthenticatorNames.of(slot.aaguid) ?: stringResource(
    if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) R.string.settings_backup_security_key else R.string.settings_backup_passkey
)

// Under [backupSlotTitle]: the kind under a name, then a passkey's ID. "Passkey · 7ad3f1"
// or "7ad3f1"; "Security key" under a model or a name, nothing under the kind.
@Composable
internal fun backupSlotDetail(slot: KeyringSlot): String? {
    val kind = stringResource(
        if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) R.string.settings_backup_security_key else R.string.settings_backup_passkey
    ).takeIf { slot.name != null || AuthenticatorNames.of(slot.aaguid) != null }
    return listOfNotNull(kind, slot.keyId).joinToString(" · ").ifEmpty { null }
}

// A key's row, as Passkeys & security keys lists it and Remove shows it: its kind's icon, its
// title and detail, then [trailingContent].
@Composable
internal fun BackupSlotListItem(slot: KeyringSlot, trailingContent: (@Composable () -> Unit)? = null) {
    val isSecurityKey = slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY
    PreferenceSegmentedListItem(
        title = backupSlotTitle(slot),
        supportingText = backupSlotDetail(slot),
        leadingContent = {
            SettingsLeadingIconSlot(
                icon = ImageVector.vectorResource(if (isSecurityKey) R.drawable.ic_security_key else R.drawable.ic_passkey)
            )
        },
        trailingContent = trailingContent,
    )
}

// A security key's Name: "Security key added" and Rename.
@Composable
private fun SecurityKeyNameField(
    value: String,
    onValueChange: (String) -> Unit,
    // The keyboard's Done; null: it only closes the keyboard.
    onDone: (() -> Unit)? = null,
) {
    HrtTextField(
        value = value,
        onValueChange = { onValueChange(it.take(SECURITY_KEY_NAME_MAX_LENGTH)) },
        label = stringResource(R.string.settings_backup_security_key_name_label),
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = onDone?.let { KeyboardActions(onDone = { it() }) } ?: KeyboardActions.Default,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Passkeys & security keys, a security key's Rename: its Name, Save. */
@Composable
internal fun BackupRenameSlotSheet(slot: KeyringSlot, onSave: (String) -> Unit, onCancel: () -> Unit) {
    val title = backupSlotTitle(slot)
    var name by rememberSaveable(slot.id) { mutableStateOf(title) }
    HrtConfirmSheet(
        title = stringResource(R.string.settings_backup_rename_security_key),
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onSave(name) },
        onDismiss = onCancel,
        // A key always has a name: Save waits for one.
        confirmEnabled = name.isNotBlank(),
    ) {
        // Done saves, as Save does: not while the name is blank.
        SecurityKeyNameField(value = name, onValueChange = { name = it }, onDone = { if (name.isNotBlank()) onSave(name) })
    }
}

/** E3 Remove passkey or security key, after the credential. */
@Composable
internal fun BackupRemoveSlotSheet(
    slot: KeyringSlot,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    HrtConfirmSheet(
        title = stringResource(
            if (slot.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY) {
                R.string.settings_backup_remove_security_key_title
            } else {
                R.string.settings_backup_remove_passkey_title
            }
        ),
        confirmLabel = stringResource(R.string.remove),
        isDestructive = true,
        onConfirm = onRemove,
        onDismiss = onCancel,
    ) {
        HrtSection(title = null, topPadding = false) {
            item { BackupSlotListItem(slot) }
        }
        // A passkey also stays in the password manager, named when known.
        val name = AuthenticatorNames.of(slot.aaguid)
        HrtSheetLine(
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
    HrtSheetFrame(sheetState = sheetState, onDismiss = onDone) {
        BackupKeyAddedContent(slot = slot, onDone = { hideBottomSheet(scope, sheetState, onDone) })
    }
}

// The check in its circle, "Passkey added" or "Security key added", one line with the kind's
// icon, Done. A security key has its Name field ([name]) in place of the line.
@Composable
private fun BackupKeyAddedContent(
    slot: KeyringSlot,
    onDone: () -> Unit,
    name: String? = null,
    onNameChange: (String) -> Unit = {},
) {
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
        val provider = AuthenticatorNames.of(slot.aaguid)
        val line = when {
            isSecurityKey -> null
            provider != null -> stringResource(R.string.settings_backup_passkey_saved_to, provider)
            else -> stringResource(R.string.settings_backup_passkey_added_detail)
        }
        if (name != null) SecurityKeyNameField(value = name, onValueChange = onNameChange)
        if (line != null) Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(if (isSecurityKey) R.drawable.ic_security_key else R.drawable.ic_passkey),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HrtActionButton(
        text = stringResource(R.string.settings_backup_key_done),
        onClick = onDone,
        // A key always has a name: Done waits for one. Back keeps the name it was added under.
        enabled = name == null || name.isNotBlank(),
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
    HrtConfirmSheet(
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
        HrtSheetLine(stringResource(R.string.settings_backup_restore_key_message))
    }
}

/** Export as JSON's question: the file isn't encrypted. Export in the normal fill: nothing is lost. */
@Composable
internal fun ExportJsonConfirmSheet(onExport: () -> Unit, onCancel: () -> Unit) {
    HrtConfirmSheet(
        title = stringResource(R.string.settings_backup_export_json_confirm_title),
        confirmLabel = stringResource(R.string.settings_backup_export_json_confirm),
        onConfirm = onExport,
        onDismiss = onCancel,
    ) {
        HrtSheetLine(stringResource(R.string.settings_backup_export_json_confirm_message))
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
    HrtConfirmSheet(
        title = stringResource(R.string.external_import_featherline_confirm_title),
        confirmLabel = stringResource(R.string.external_import_confirm),
        isInProgress = isInProgress,
        onConfirm = onImport,
        onDismiss = onCancel,
    ) {
        displayName?.let { BackupFileName(it) }
        HrtSheetLine(stringResource(R.string.settings_backup_restore_key_message))
    }
}

/** Import external data, before the file: where it comes from. A row opens the file picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportSourceSheet(onPick: (ImportSource) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    HrtSheetFrame(
        sheetState = sheetState,
        onDismiss = onDismiss,
        title = stringResource(R.string.external_import_source_title),
    ) {
        listOf(
            importSourceName(ImportSource.FEATHERLINE) to listOf(ImportSource.FEATHERLINE),
            stringResource(R.string.external_import_source_external) to ImportSource.entries - ImportSource.FEATHERLINE,
        ).forEachIndexed { index, (sectionTitle, sources) ->
            HrtSection(title = sectionTitle, topPadding = index > 0) {
                sources.forEach { source ->
                    item {
                        SettingsSegmentedListItem(
                            title = when (source) {
                                ImportSource.FEATHERLINE -> stringResource(R.string.external_import_source_featherline)
                                else -> importSourceName(source)
                            },
                            supportingText = importSourceHome(source),
                            onClick = { hideBottomSheet(scope, sheetState) { onPick(source) } },
                            leadingContent = {
                                SettingsLeadingIconSlot(
                                    painter = painterResource(
                                        when (source) {
                                            ImportSource.FEATHERLINE -> R.drawable.ic_data_object
                                            ImportSource.HRT_RECORDER -> R.drawable.ic_android
                                            else -> R.drawable.ic_language
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A source's name as its users know it, the same in every language. */
internal fun importSourceName(source: ImportSource): String = when (source) {
    ImportSource.FEATHERLINE -> "Featherline"
    ImportSource.OYAMA -> "Oyama Tracker"
    ImportSource.TRANSMTF -> "Transmtf HRT Tracker"
    ImportSource.HRT_RECORDER -> "HRT Recorder"
}

/** Where a source lives: the site, or the app's GitHub repo. */
private fun importSourceHome(source: ImportSource): String? = when (source) {
    ImportSource.FEATHERLINE -> null
    ImportSource.OYAMA -> "hrt.mahiro.uk"
    ImportSource.TRANSMTF -> "hrt.transmtf.com"
    ImportSource.HRT_RECORDER -> "NoMTF/HRT-Recorder"
}

/**
 * After a restore on a No-key device ([BackupRestoreKeyUiState.canAdopt]): use the
 * file's recovery key here too? [onFinish] with Use (true) or Skip; the X and Back are Skip.
 */
@Composable
internal fun BackupRestoredPage(onFinish: (adopt: Boolean) -> Unit) {
    val skip = stringResource(R.string.settings_backup_restore_adopt_skip)
    BackupFullScreenPage(
        onBack = { onFinish(false) },
        closeLabel = skip,
        // No key on it yet: the window takes the activity's flag.
        isSecure = false,
        bottomBar = {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
            ) {
                HrtActionButton(
                    text = stringResource(R.string.settings_backup_restore_adopt_use),
                    onClick = { onFinish(true) },
                    modifier = Modifier.fillMaxWidth(),
                )
                HrtActionButton(text = skip, onClick = { onFinish(false) }, tonal = true, modifier = Modifier.fillMaxWidth())
            }
        },
    ) {
        BackupPageTitle(stringResource(R.string.settings_backup_restore_success))
        RestoredKeyFigure()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.settings_backup_restore_adopt_key),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.settings_backup_restore_adopt_key_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// The backup's key → this device, as New key active's figure draws its two keys.
@Composable
private fun RestoredKeyFigure() {
    val description = stringResource(R.string.settings_backup_restore_adopt_figure_description)
    Surface(shape = RoundedCornerShape(24.dp), color = segmentedRowContainerColor()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .clearAndSetSemantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.Top,
        ) {
            val side: @Composable (Int, Int) -> Unit = { icon, label ->
                Column(
                    modifier = Modifier.width(120.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BackupStateIcon(ImageVector.vectorResource(icon))
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            side(R.drawable.ic_key, R.string.settings_backup_restore_adopt_backup_key)
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                // Centred on the 64dp circles.
                modifier = Modifier
                    .padding(top = 20.dp)
                    .size(24.dp),
            )
            side(R.drawable.ic_smartphone, R.string.settings_backup_restore_this_device)
        }
    }
}

/** E3 Add or C1, when both kinds can work: Passkey or Security key, by name only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupKeyChoiceSheet(
    title: String,
    onPasskey: () -> Unit,
    onSecurityKey: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    HrtSheetFrame(sheetState = sheetState, onDismiss = onDismiss, title = title) {
        val choices = listOf(
            Triple(R.drawable.ic_passkey, R.string.settings_backup_passkey, onPasskey),
            Triple(R.drawable.ic_security_key, R.string.settings_backup_security_key, onSecurityKey),
        )
        HrtSection(title = null, topPadding = false) {
            choices.forEach { (icon, label, onClick) ->
                item {
                    SettingsSegmentedListItem(
                        title = stringResource(label),
                        onClick = { hideBottomSheet(scope, sheetState, onClick) },
                        leadingContent = {
                            SettingsLeadingIconSlot(icon = ImageVector.vectorResource(icon))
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
 * ([added]) with the key's Name, whose Done, like Back, is [onAddedDone].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSecurityKeySheet(
    status: SecurityKeyStatus?,
    prompt: SecurityKeyPromptUiState,
    onSubmitPin: (String) -> Unit,
    onCancel: () -> Unit,
    added: KeyringSlot? = null,
    // "Security key added"'s Done, Back or a scrim tap, with its Name field.
    onAddedDone: (name: String) -> Unit = {},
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
    // Prefilled with the name the key was added under: its model's or "Security key", numbered.
    val addedTitle = added?.let { backupSlotTitle(it) }.orEmpty()
    var name by rememberSaveable(added?.id) { mutableStateOf(addedTitle) }
    // Not saveable: a PIN never goes into the saved-state bundle.
    // Cleared each time the PIN step comes back (a wrong PIN).
    var pin by remember(prompt.needsPin) { mutableStateOf("") }
    HrtSheetFrame(
        sheetState = sheetState,
        onDismiss = { if (added != null) onAddedDone(name) else if (!locked) onCancel() },
        title = if (added == null) stringResource(R.string.settings_backup_security_key_prompt_title) else null,
        buttons = when {
            added != null -> null
            prompt.needsPin -> {
                {
                    button { modifier ->
                        HrtActionButton(
                            text = stringResource(R.string.cancel),
                            onClick = onCancel,
                            tonal = true,
                            modifier = modifier,
                        )
                    }
                    button { modifier ->
                        HrtActionButton(
                            text = stringResource(R.string.settings_backup_add_passkey_continue),
                            onClick = { onSubmitPin(pin) },
                            enabled = pin.isNotEmpty(),
                            modifier = modifier,
                        )
                    }
                }
            }
            status != SecurityKeyStatus.DONE -> {
                {
                    button { modifier ->
                        HrtActionButton(
                            text = stringResource(R.string.cancel),
                            onClick = onCancel,
                            tonal = true,
                            modifier = modifier,
                        )
                    }
                }
            }
            else -> null
        },
    ) {
        if (added != null) {
            val scope = rememberCoroutineScope()
            BackupKeyAddedContent(
                slot = added,
                onDone = { hideBottomSheet(scope, sheetState) { onAddedDone(name) } },
                name = name,
                onNameChange = { name = it },
            )
        } else if (prompt.needsPin) {
            HrtTextField(
                value = pin,
                onValueChange = { pin = it },
                label = stringResource(R.string.settings_backup_security_key_pin_label),
                singleLine = true,
                isError = prompt.isWrongPin,
                // A wrong PIN adds its line, and the sheet grows upward.
                supportingText = if (prompt.isWrongPin) {
                    {
                        BackupErrorText(
                            prompt.pinRetries?.let { retries ->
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
                // As the recovery key fields: a password field is autofillable unless it says
                // otherwise, and the password manager would offer the saved recovery key here
                // and offer to save the security key's PIN.
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDataType = ContentDataType.None },
            )
        } else {
            SecurityKeyStatusBlock(status)
        }
    }
}

// The sheet's middle, from the moment it opens to the "Done" check after C1 or Keep.
@Composable
private fun SecurityKeyStatusBlock(status: SecurityKeyStatus?) {
    val (lineRes, detailRes) = when (status) {
        SecurityKeyStatus.DONE -> R.string.settings_backup_key_done to null
        // The hold instruction stays under each: only the line says the key was found.
        // TOUCH and TOUCH_AGAIN are a plugged-in key's.
        SecurityKeyStatus.TOUCH -> R.string.settings_backup_security_key_touch to
            R.string.settings_backup_security_key_prompt_message
        SecurityKeyStatus.TOUCH_AGAIN -> R.string.settings_backup_security_key_touch_again to
            R.string.settings_backup_security_key_prompt_message
        SecurityKeyStatus.KEEP_HOLDING -> R.string.settings_backup_security_key_keep_holding to
            R.string.settings_backup_security_key_prompt_message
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
    HrtSheetFrame(
        sheetState = sheetState,
        onDismiss = { onCancel(); onClosed() },
        buttons = {
            button { modifier ->
                HrtActionButton(
                    text = stringResource(R.string.cancel),
                    // Given up at the tap, then the sheet slides away: a save or read that ends
                    // during the slide must not win over the Cancel.
                    onClick = {
                        onCancel()
                        hideBottomSheet(scope, sheetState, onClosed)
                    },
                    tonal = true,
                    modifier = modifier,
                )
            }
        },
    ) {
        BackupSheetState(
            icon = ImageVector.vectorResource(iconRes),
            line = stringResource(lineRes),
            hasSpinner = true,
        )
    }
}

// A sheet's centered state: the icon in its circle, a line, a detail under it. A state that
// waits ([hasSpinner]) shows the loading indicator in the circle; the line stays plain text.
// Also the blood test report scan's.
@Composable
internal fun BackupSheetState(icon: ImageVector, line: String, detail: String? = null, hasSpinner: Boolean = false) {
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

/** A control that can't be used at all looks disabled: 38% alpha. */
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
    BackupKeyFlowPreviewContent(setupDone = SetupDoneUiState(SetupChoice.PASSWORD_MANAGER, stepCount = 4))
}

@Preview(name = "Setup done · kept by you", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupSetupDoneKeptPreview() {
    BackupKeyFlowPreviewContent(setupDone = SetupDoneUiState(choice = null))
}

@Preview(name = "Recovery key · show with QR", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupRecoveryKeyPagePreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRecoveryKeyPage(
            recoveryKey = PREVIEW_RECOVERY_KEY,
            createdLabel = "Maple-7ad · " + stringResource(R.string.settings_backup_recovery_key_created, PREVIEW_DATE_LABEL),
            onDone = {},
            isSavedToPasswordManager = true,
            onSaveToPasswordManager = {},
            onReplace = {},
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
            recoveryKeyId = "Maple-7ad",
            passkeySlots = listOf(previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY)),
            securityKeySlots = listOf(previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY)),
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

@Preview(name = "Backup restored · same key here?", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BackupRestoredPagePreview() {
    HrtTrackerTheme(dynamicColor = false) {
        BackupRestoredPage(onFinish = {})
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
