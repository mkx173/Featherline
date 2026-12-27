package com.mkx.hrttracker.ui.calibration

import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.HrtSectionHeader
import com.mkx.hrttracker.ui.components.ScanMark
import com.mkx.hrttracker.ui.components.TopAppBarButtonDefaults
import com.mkx.hrttracker.ui.components.TopAppBarActions
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import com.mkx.hrttracker.ui.components.ownImePadding
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.CustomBloodAnalyte
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.HrtDateTimeGroup
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.MedicalDisclaimerSets
import com.mkx.hrttracker.ui.components.MedicalDisclaimerText
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.components.unsavedChangesBack
import com.mkx.hrttracker.ui.dismissInputAndRun
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.LocalDateFormatter
import com.mkx.hrttracker.util.calibrationUnitLabel
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.formatEditorZoneLabel
import com.mkx.hrttracker.util.localizedShortTimeFormatter
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

@Composable
fun CalibrationEditorScreen(
    // Whether it navigated, for a discard to tell whether the editor was left.
    onNavigateBack: () -> Boolean,
    // Pops the editor after a confirmed save/delete; returns whether the pop
    // landed (the flag that triggered it is consumed only on true).
    onSaved: () -> Boolean,
    modifier: Modifier = Modifier,
    viewModel: CalibrationEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigateBackAskingFirst = unsavedChangesBack(editor = viewModel, onBack = onNavigateBack)
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val appLocale = rememberAppLocale()
    val today = remember { LocalDate.now() }
    val dateFormatter = remember(appLocale, today) {
        dateLabelFormatter(appLocale, today)
    }
    val timeFormatter = rememberLocalizedShortTimeFormatter(appLocale)
    var addAnalyteSheetOptions by remember {
        mutableStateOf<List<CalibrationAddAnalyteOption>?>(null)
    }
    var isDeleteDialogVisible by rememberSaveable { mutableStateOf(false) }
    val saveEntryFailureMessage =
        stringResource(R.string.settings_calibration_save_entry_failure)
    val pkReviewFailureMessage = stringResource(R.string.calibration_pk_review_action_rejected)
    LaunchedEffect(uiState.pkReviewFailed) {
        if (uiState.pkReviewFailed) {
            Toast.makeText(context, pkReviewFailureMessage, Toast.LENGTH_SHORT).show()
            viewModel.consumePkReviewFailure()
        }
    }
    val deleteEntryFailureMessage =
        stringResource(R.string.settings_calibration_delete_entry_failure)
    val crossZoneSavedFormat = stringResource(R.string.cross_timezone_saved_toast)

    LaunchedEffect(uiState.savedCrossZoneZoneText) {
        val zoneText = uiState.savedCrossZoneZoneText ?: return@LaunchedEffect
        Toast.makeText(
            context,
            crossZoneSavedFormat.format(zoneText),
            Toast.LENGTH_SHORT,
        ).show()
        viewModel.consumeCrossZoneToast()
    }

    // Locks top-level navigation chrome while a save/delete is being written
    // and until the exit pop fires. Loading deliberately does not lock.
    NavigationLockEffect(
        active = uiState.isUpdatingPkReview || uiState.isSaving || uiState.isDeleting ||
                uiState.isSaved || uiState.isDeleted,
    )

    // The finishing pop fires unconditionally: the nav lock above holds
    // through isSaved/isDeleted, so no competing navigation can be in flight,
    // and NavController pops safely below RESUMED (e.g. the activity paused
    // behind a system dialog) with the UI catching up on restart. The flag is
    // consumed only after a confirmed pop, so the empty-stack edge re-fires
    // on restore instead of stranding the editor with the lock held.
    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved && onSaved()) {
            viewModel.consumeSavedState()
        }
    }

    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted && onSaved()) {
            viewModel.consumeDeletedState()
        }
    }

    LaunchedEffect(uiState.saveEntryResult) {
        when (uiState.saveEntryResult) {
            CalibrationSaveEntryResult.FAILURE -> {
                Toast.makeText(
                    context,
                    saveEntryFailureMessage,
                    Toast.LENGTH_SHORT,
                ).show()
                viewModel.consumeSaveEntryResult()
            }

            null -> Unit
        }
    }

    LaunchedEffect(uiState.deleteEntryResult) {
        when (uiState.deleteEntryResult) {
            CalibrationDeleteEntryResult.FAILURE -> {
                Toast.makeText(
                    context,
                    deleteEntryFailureMessage,
                    Toast.LENGTH_SHORT,
                ).show()
                viewModel.consumeDeleteEntryResult()
            }

            null -> Unit
        }
    }

    val scanLaunchers = rememberReportScanLaunchers(
        isSheetOpen = uiState.scanSheet != null,
        onImages = viewModel::scanReport,
        pageScanIntent = viewModel::pageScanIntent,
        scannedPages = viewModel::scannedPages,
    )
    uiState.scanSheet?.let { sheet ->
        ReportScanSheet(
            sheet = sheet,
            onDownloadModel = viewModel::downloadScanModel,
            onStopDownload = viewModel::stopScanModelDownload,
            onScan = scanLaunchers.scan,
            onRetry = viewModel::retryScan,
            onCancel = viewModel::cancelScan,
            onClose = viewModel::closeScanSheet,
        )
    }

    if (isDeleteDialogVisible && uiState.isEditing) {
        HazeAlertDialog(
            onDismissRequest = { isDeleteDialogVisible = false },
            title = {
                Text(text = stringResource(R.string.delete_entry_title))
            },
            text = {
                Text(text = stringResource(R.string.delete_editing_entry_confirmation))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (uiState.isDeleting) return@TextButton
                        isDeleteDialogVisible = false
                        viewModel.delete()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.delete_entries_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { isDeleteDialogVisible = false },
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }

    CalibrationEditorScreenContent(
        uiState = uiState,
        dateFormatter = dateFormatter,
        timeFormatter = timeFormatter,
        onNavigateBack = navigateBackAskingFirst,
        onDateChange = viewModel::updateCollectedDate,
        onTimeChange = viewModel::updateCollectedTime,
        onNotesCommit = viewModel::updateNotes,
        onPkAcceptLab = viewModel::acceptPkLab,
        onPkExcludeLab = viewModel::excludePkLab,
        onPkReincludeLab = viewModel::reincludePkLab,
        onBuiltinAnalyteValueChange = viewModel::updateAnalyteValue,
        onCustomAnalyteValueChange = viewModel::updateCustomAnalyteValue,
        onBuiltinAnalyteUnitChange = viewModel::updateAnalyteUnit,
        onRemoveBuiltinAnalyteClick = viewModel::removeAnalyte,
        onRemoveCustomAnalyteClick = viewModel::removeCustomAnalyte,
        onAddAnalyteClick = {
            dismissInputAndRun(
                focusManager = focusManager,
                keyboardController = keyboardController,
            ) {
                addAnalyteSheetOptions = calibrationAddAnalyteOptions(uiState)
            }
        },
        onDeleteClick = {
            if (isCalibrationEditorBusy(uiState)) return@CalibrationEditorScreenContent
            isDeleteDialogVisible = true
        },
        onSaveClick = { notes ->
            viewModel.updateNotes(notes)
            viewModel.save()
        },
        onScanClick = viewModel::openScanSheet,
        modifier = modifier,
    )

    addAnalyteSheetOptions?.let { availableAnalytes ->
        CalibrationAddAnalyteSheet(
            availableAnalytes = availableAnalytes,
            onDismissRequest = { addAnalyteSheetOptions = null },
            onAnalyteClick = { option ->
                when (option) {
                    is CalibrationAddAnalyteOption.Builtin -> {
                        viewModel.addAnalyte(option.analyteKey)
                    }

                    is CalibrationAddAnalyteOption.Custom -> {
                        viewModel.addCustomAnalyte(option.customAnalyte)
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CalibrationEditorScreenContent(
    uiState: CalibrationEditorUiState,
    dateFormatter: LocalDateFormatter,
    timeFormatter: DateTimeFormatter,
    onNavigateBack: () -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    onNotesCommit: (String) -> Unit,
    onBuiltinAnalyteValueChange: (BloodAnalyteKey, String) -> Unit,
    onCustomAnalyteValueChange: (UUID, String) -> Unit,
    onBuiltinAnalyteUnitChange: (BloodAnalyteKey, BloodUnitKey) -> Unit,
    onRemoveBuiltinAnalyteClick: (BloodAnalyteKey) -> Unit,
    onRemoveCustomAnalyteClick: (UUID) -> Unit,
    onAddAnalyteClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onSaveClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onScanClick: () -> Unit = {},
    onPkAcceptLab: (UUID) -> Unit = {},
    onPkExcludeLab: (UUID) -> Unit = {},
    onPkReincludeLab: (UUID) -> Unit = {},
) {
    val addAnalyteOptions = remember(uiState.drafts, uiState.customAnalytes) {
        calibrationAddAnalyteOptions(uiState)
    }
    // Form-validity gate only. Busy state keeps the save button visually
    // normal; the click handler no-ops while ROOM is writing.
    val canSave = canSaveCalibrationEditorState(uiState)
    val remainingAnalyteCount = addAnalyteOptions.size
    var notesDraft by rememberSaveable { mutableStateOf(uiState.notes) }
    val analyteFocusRequesters = remember(uiState.drafts.map { it.draftKey }) {
        uiState.drafts.associate { draft ->
            draft.draftKey to FocusRequester()
        }
    }

    LaunchedEffect(uiState.panelUuid, uiState.isLoading) {
        if (!uiState.isLoading) {
            notesDraft = uiState.notes
        }
    }

    val scrollState = rememberScrollState()
    val contentFocusManager = LocalFocusManager.current
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = topAppBarState
    )
    val pageTitleText = stringResource(
        if (uiState.isEditing) {
            R.string.settings_calibration_edit_result
        } else {
            R.string.settings_calibration_add_result
        }
    )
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
                barTitleShown = uiState.isLoading,
                navigationIcon = {
                    TopAppBarNavigation {
                        TopAppBarButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                    }
                },
                actions = {
                    TopAppBarActions(
                        main = {
                            TopAppBarButton(
                                onClick = {
                                    if (isCalibrationEditorBusy(uiState)) return@TopAppBarButton
                                    onSaveClick(notesDraft)
                                },
                                enabled = canSave,
                                colors = TopAppBarButtonDefaults.filledColors(),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = stringResource(R.string.save),
                                )
                            }
                        },
                    ) {
                        if (uiState.canScanReport && !uiState.isScanned) {
                            item { ReportScanButton(onClick = onScanClick) }
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .ownImePadding()
                        .verticalScroll(scrollState)
                        .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
                ) {
                    PageTitle(text = pageTitleText, state = pageTitle)
                    val deviceZone = remember { ZoneId.systemDefault() }
                    val itemLocale = rememberAppLocale()
                    val crossZoneLabel = remember(
                        uiState.collectedDate,
                        uiState.collectedTime,
                        uiState.collectedZoneId,
                        uiState.collectedOffset,
                        deviceZone,
                        itemLocale,
                    ) {
                        val pickerInstant = uiState.toCollectedAtInstant()
                        formatEditorZoneLabel(
                            appliedZoneId = uiState.collectedZoneId,
                            appliedAtInstant = pickerInstant,
                            deviceZone = deviceZone,
                            locale = itemLocale,
                        )
                    }
                    // Same note and actions as the review queue; the value field
                    // below is the correction path, so no Correct button here. Leads
                    // the page so a flagged result is the first thing seen.
                    uiState.pkReviewFlag?.let { flag ->
                        HrtSection(
                            title = stringResource(R.string.calibration_pk_section_title),
                            topPadding = false,
                        ) {
                            item {
                                // One result per editor, so the card itself is the note's surface.
                                EditorSegmentedListItem(contentPadding = PaddingValues(4.dp)) {
                                    PkCalibrationLabRowFooter(
                                        flag = flag,
                                        onExclude = { onPkExcludeLab(flag.resultId) },
                                        onReinclude = { onPkReincludeLab(flag.resultId) },
                                        onAccept = { onPkAcceptLab(flag.resultId) },
                                        containerColor = Color.Transparent,
                                        hormone = uiState.hrtMode.primaryHormone,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                    }
                    HrtSection(
                        title = stringResource(R.string.settings_calibration_collection_time),
                        topPadding = uiState.pkReviewFlag != null,
                    ) {}
                    // As a record's date and time: the patch sheet's and the dose editor's group.
                    HrtDateTimeGroup(
                        date = uiState.collectedDate,
                        time = uiState.collectedTime,
                        dateText = dateFormatter(uiState.collectedDate),
                        timeText = uiState.collectedTime.format(timeFormatter),
                        onDateChange = onDateChange,
                        onTimeChange = onTimeChange,
                        dateMark = uiState.collectedDateMark,
                        timeMark = uiState.collectedTimeMark,
                    )
                    val collectedAtMissing = uiState.collectedDateMark == ScanMark.MISSING ||
                        uiState.collectedTimeMark == ScanMark.MISSING
                    CalibrationCollectedPills(
                        // Counted from a date and time not chosen yet, it would mislead.
                        timeSinceLastEstradiolDoseMillis = uiState.timeSinceLastEstradiolDoseMillis
                            .takeUnless { collectedAtMissing },
                        timeSinceLastTestosteroneDoseMillis = uiState.timeSinceLastTestosteroneDoseMillis
                            .takeUnless { collectedAtMissing },
                        hrtMode = uiState.hrtMode,
                        crossZoneLabel = crossZoneLabel,
                    )

                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                    val totalCount = uiState.drafts.size
                    HrtSection(title = stringResource(R.string.settings_calibration_results)) {
                        uiState.drafts.forEachIndexed { index, draft ->
                            val nextDraft = uiState.drafts.getOrNull(index + 1)
                            val nextFocusRequester = nextDraft
                                ?.let { analyteFocusRequesters.getValue(it.draftKey) }
                            // All drafts stay composed in a regular Column, so the next
                            // field's FocusRequester is always attached when IME Next
                            // fires. Direct requestFocus is sufficient.
                            val onImeNext: () -> Unit = if (nextFocusRequester != null) {
                                { nextFocusRequester.requestFocus() }
                            } else {
                                { contentFocusManager.clearFocus() }
                            }

                            item {
                                draft.analyteKey?.let { analyteKey ->
                                    CalibrationAnalyteCard(
                                        analyteKey = analyteKey,
                                        valueText = draft.valueText,
                                        isError = draft.draftKey in uiState.invalidDraftKeys,
                                        scanMark = draft.scanMark,
                                        unit = checkNotNull(draft.unit),
                                        defaultUnit = checkNotNull(draft.defaultUnit),
                                        originalUnit = draft.originalUnit,
                                        focusRequester = analyteFocusRequesters.getValue(draft.draftKey),
                                        nextFocusRequester = nextFocusRequester,
                                        imeAction = calibrationEditorAnalyteImeAction(
                                            index,
                                            totalCount
                                        ),
                                        onImeNext = onImeNext,
                                        onValueChange = { value ->
                                            onBuiltinAnalyteValueChange(analyteKey, value)
                                        },
                                        onUnitChange = { unit ->
                                            onBuiltinAnalyteUnitChange(analyteKey, unit)
                                        },
                                        onRemoveClick = { onRemoveBuiltinAnalyteClick(analyteKey) },
                                        hideReferenceRanges = uiState.hideReferenceRanges,
                                        hrtMode = uiState.hrtMode,
                                    )
                                } ?: CalibrationCustomAnalyteCard(
                                    focusRequester = analyteFocusRequesters.getValue(draft.draftKey),
                                    nextFocusRequester = nextFocusRequester,
                                    imeAction = calibrationEditorAnalyteImeAction(
                                        index,
                                        totalCount
                                    ),
                                    onImeNext = onImeNext,
                                    abbreviation = checkNotNull(draft.customAnalyteAbbreviation),
                                    name = checkNotNull(draft.customAnalyteName),
                                    unitLabel = checkNotNull(draft.customUnitLabel),
                                    valueText = draft.valueText,
                                    isError = draft.draftKey in uiState.invalidDraftKeys,
                                    onValueChange = { value ->
                                        onCustomAnalyteValueChange(
                                            checkNotNull(draft.customAnalyteUuid),
                                            value,
                                        )
                                    },
                                    onRemoveClick = {
                                        onRemoveCustomAnalyteClick(
                                            checkNotNull(draft.customAnalyteUuid)
                                        )
                                    },
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = dimensionResource(R.dimen.padding_small))
                    ) {
                        Text(
                            text = stringResource(
                                R.string.settings_calibration_remaining_analytes,
                                remainingAnalyteCount,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HrtFilledTonalButton(
                            text = stringResource(R.string.settings_calibration_add_analyte),
                            onClick = onAddAnalyteClick,
                            enabled = remainingAnalyteCount > 0,
                            icon = Icons.Rounded.Add,
                            iconModifier = Modifier.size(
                                ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)
                            ),
                            iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight),
                            compact = true,
                        )
                    }

                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                    HrtSectionHeader(text = stringResource(R.string.settings_calibration_notes_label))
                    CalibrationNotesField(
                        notes = notesDraft,
                        // Commit live (not just on focus loss) so the ViewModel's
                        // persisted draft snapshot captures in-progress notes for
                        // process-death restore, matching the analyte value fields.
                        onNotesChange = {
                            notesDraft = it
                            onNotesCommit(it)
                        },
                        onNotesCommit = { onNotesCommit(notesDraft) },
                    )

                    if (uiState.isEditing) {
                        // 8dp under the field, as a button under what it acts on reads elsewhere
                        // (Add analyte above, the plan editor's Add, a sheet's buttons).
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_small)))
                        HrtFilledTonalButton(
                            text = stringResource(R.string.delete_entries_confirm),
                            onClick = onDeleteClick,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (!uiState.hideReferenceRanges) {
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                        MedicalDisclaimerText(kinds = MedicalDisclaimerSets.calibrationEditor)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalibrationAddAnalyteSheet(
    availableAnalytes: List<CalibrationAddAnalyteOption>,
    onDismissRequest: () -> Unit,
    onAnalyteClick: (CalibrationAddAnalyteOption) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    HrtSheetScaffold(
        title = stringResource(R.string.settings_calibration_add_analyte),
        sheetState = sheetState,
        // A picker: a row chooses, so there is no confirm.
        confirmButtonText = null,
        onDismissRequest = onDismissRequest,
        onCloseClick = { hideBottomSheet(scope, sheetState, onDismissRequest) },
        fillAvailableHeight = false,
        isSaving = false,
    ) {
        CalibrationAddAnalyteList(
            availableAnalytes = availableAnalytes,
            onAnalyteClick = { option ->
                onAnalyteClick(option)
                hideBottomSheet(scope, sheetState, onDismissRequest)
            },
        )
    }
}

@Composable
private fun CalibrationAddAnalyteList(
    availableAnalytes: List<CalibrationAddAnalyteOption>,
    onAnalyteClick: (CalibrationAddAnalyteOption) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap)),
    ) {
        availableAnalytes.forEachIndexed { index, option ->
            val title = when (option) {
                is CalibrationAddAnalyteOption.Builtin -> {
                    stringResource(calibrationAnalyteFullNameRes(option.analyteKey))
                }

                is CalibrationAddAnalyteOption.Custom -> option.customAnalyte.name
            }
            val supportingText = when (option) {
                is CalibrationAddAnalyteOption.Builtin -> {
                    val unitsLabel = calibrationAllowedUnitsFor(option.analyteKey).joinToString(
                        separator = " · ",
                    ) { unit -> calibrationUnitLabel(unit) }
                    "${calibrationAnalyteLabel(option.analyteKey)} - $unitsLabel"
                }

                is CalibrationAddAnalyteOption.Custom -> buildString {
                    append(option.customAnalyte.abbreviation)
                    append(" - ")
                    append(option.customAnalyte.unitLabel)
                }
            }
            val leadingIconVector = when (option) {
                is CalibrationAddAnalyteOption.Builtin -> Icons.Rounded.WaterDrop
                is CalibrationAddAnalyteOption.Custom -> Icons.Rounded.Edit
            }

            PreferenceSegmentedListItem(
                title = title,
                supportingText = supportingText,
                index = index,
                count = availableAnalytes.size,
                onClick = { onAnalyteClick(option) },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                titleColor = MaterialTheme.colorScheme.onSurface,
                leadingContent = {
                    Icon(
                        imageVector = leadingIconVector,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }
    }
}

@Preview(
    name = "Calibration Editor",
    showBackground = true,
    widthDp = 420,
    heightDp = 920,
)
@Composable
private fun CalibrationEditorScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationEditorScreenContent(
            uiState = CalibrationEditorUiState(
                isEditing = true,
                collectedDate = LocalDate.of(2026, 4, 24),
                collectedTime = LocalTime.of(9, 30),
                timeSinceLastEstradiolDoseMillis = 34_200_000L,
                notes = "Trough draw before morning dose.",
                drafts = listOf(
                    CalibrationResultDraftUiState(
                        analyteKey = BloodAnalyteKey.E2,
                        valueText = "152.4",
                        unit = BloodUnitKey.PMOL_L,
                    ),
                    CalibrationResultDraftUiState(
                        analyteKey = BloodAnalyteKey.T,
                        resultUuid = UUID.fromString("c047ef42-a1d6-4764-8ae8-203ef1ed54d6"),
                        valueText = "31.7",
                        unit = BloodUnitKey.NMOL_L,
                    ),
                    CalibrationResultDraftUiState(
                        customAnalyteUuid = UUID.fromString("6e7d06a8-f0a9-46b3-9e75-dd5dbe4bc45c"),
                        customAnalyteAbbreviation = "DHT",
                        customAnalyteName = "DHT",
                        customUnitLabel = "ng/dL",
                        valueText = "18.4",
                    ),
                ),
                customAnalytes = previewCalibrationCustomAnalytes(),
            ),
            dateFormatter = previewCalibrationEditorDateFormatter(),
            timeFormatter = previewCalibrationEditorTimeFormatter(),
            onNavigateBack = { },
            onDateChange = { },
            onTimeChange = { },
            onNotesCommit = { _ -> },
            onBuiltinAnalyteValueChange = { _, _ -> },
            onCustomAnalyteValueChange = { _, _ -> },
            onBuiltinAnalyteUnitChange = { _, _ -> },
            onRemoveBuiltinAnalyteClick = { },
            onRemoveCustomAnalyteClick = { },
            onAddAnalyteClick = { },
            onDeleteClick = { },
            onSaveClick = { _ -> },
        )
    }
}

@Preview(
    name = "Calibration Add Analyte Sheet",
    showBackground = true,
    widthDp = 420,
    heightDp = 520,
)
@Composable
private fun CalibrationAddAnalyteSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // The sheet draws inline in a preview.
            CalibrationAddAnalyteSheet(
                availableAnalytes = listOf(
                    CalibrationAddAnalyteOption.Builtin(BloodAnalyteKey.T),
                    CalibrationAddAnalyteOption.Builtin(BloodAnalyteKey.PROG),
                    CalibrationAddAnalyteOption.Custom(
                        CustomBloodAnalyte(
                            uuid = UUID.fromString("6e7d06a8-f0a9-46b3-9e75-dd5dbe4bc45c"),
                            abbreviation = "DHT",
                            name = "DHT",
                            unitLabel = "ng/dL",
                            createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                            updatedAt = Instant.parse("2026-04-24T00:30:00Z"),
                            archivedAt = null,
                        )
                    ),
                ),
                onDismissRequest = { },
                onAnalyteClick = { },
            )
        }
    }
}

private fun previewCalibrationEditorDateFormatter(): LocalDateFormatter {
    return dateLabelFormatter(
        locale = Locale.ENGLISH,
        today = LocalDate.of(2026, 4, 24),
    )
}

private fun previewCalibrationEditorTimeFormatter(): DateTimeFormatter {
    return localizedShortTimeFormatter(Locale.ENGLISH, uses24HourFormat = false)
}

private fun previewCalibrationCustomAnalytes(): List<CustomBloodAnalyte> {
    return listOf(
        CustomBloodAnalyte(
            uuid = UUID.fromString("6e7d06a8-f0a9-46b3-9e75-dd5dbe4bc45c"),
            abbreviation = "DHT",
            name = "DHT",
            unitLabel = "ng/dL",
            createdAt = Instant.parse("2026-04-24T00:30:00Z"),
            updatedAt = Instant.parse("2026-04-24T00:30:00Z"),
            archivedAt = null,
        )
    )
}
