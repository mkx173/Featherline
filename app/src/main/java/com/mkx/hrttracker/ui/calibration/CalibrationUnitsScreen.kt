package com.mkx.hrttracker.ui.calibration

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.mkx.hrttracker.ui.components.HrtDropdownMenuPopup
import com.mkx.hrttracker.ui.components.HrtTooltipBox
import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialogDefaults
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
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.HrtTextField
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.CustomBloodAnalyte
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.HazeBasicAlertDialog
import com.mkx.hrttracker.ui.components.HazeDialogSurface
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.calibrationUnitLabel
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalibrationUnitsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CalibrationUnitsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CalibrationUnitsScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onUnitChange = viewModel::setCalibrationDefaultUnit,
        onSaveCustomAnalyte = viewModel::saveCustomAnalyte,
        onArchiveCustomAnalyte = viewModel::archiveCustomAnalyte,
        onArchiveCustomAnalyteResultConsumed = viewModel::consumeArchiveCustomAnalyteResult,
        onCheckHasResultsForCustomAnalyte = viewModel::hasResultsForCustomAnalyte,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CalibrationUnitsScreenContent(
    uiState: CalibrationUnitsUiState,
    onNavigateBack: () -> Unit,
    onUnitChange: (BloodAnalyteKey, BloodUnitKey) -> Unit,
    onSaveCustomAnalyte: suspend (UUID?, String, String, String) -> Throwable?,
    onArchiveCustomAnalyte: (UUID) -> Unit,
    onArchiveCustomAnalyteResultConsumed: () -> Unit,
    onCheckHasResultsForCustomAnalyte: suspend (UUID) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val sectionSpacing = dimensionResource(R.dimen.padding_medium)
    val archiveSuccessMessage =
        stringResource(R.string.settings_calibration_custom_analyte_archive_success)
    val archiveFailureMessage =
        stringResource(R.string.settings_calibration_custom_analyte_error_archive)
    var isCustomAnalyteDialogVisible by rememberSaveable { mutableStateOf(false) }
    var customAnalyteDialogAnalyteId by rememberSaveable { mutableStateOf<String?>(null) }
    var customAnalyteDialogSessionId by rememberSaveable { mutableIntStateOf(0) }
    val editingCustomAnalyte = remember(uiState.customAnalytes, customAnalyteDialogAnalyteId) {
        customAnalyteDialogAnalyteId?.let { analyteId ->
            uiState.customAnalytes.firstOrNull { it.uuid.toString() == analyteId }
        }
    }

    fun openCustomAnalyteDialog(customAnalyteId: String?) {
        customAnalyteDialogAnalyteId = customAnalyteId
        customAnalyteDialogSessionId += 1
        isCustomAnalyteDialogVisible = true
    }

    fun dismissCustomAnalyteDialog() {
        isCustomAnalyteDialogVisible = false
        customAnalyteDialogAnalyteId = null
    }

    LaunchedEffect(uiState.archiveCustomAnalyteResult) {
        when (uiState.archiveCustomAnalyteResult) {
            CalibrationArchiveCustomAnalyteResult.SUCCESS -> {
                Toast.makeText(
                    context,
                    archiveSuccessMessage,
                    Toast.LENGTH_SHORT,
                ).show()
                dismissCustomAnalyteDialog()
                onArchiveCustomAnalyteResultConsumed()
            }

            CalibrationArchiveCustomAnalyteResult.FAILURE -> {
                Toast.makeText(
                    context,
                    archiveFailureMessage,
                    Toast.LENGTH_SHORT,
                ).show()
                onArchiveCustomAnalyteResultConsumed()
            }

            null -> Unit
        }
    }

    val listState = rememberLazyListState()
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        lazyListState = listState,
        state = topAppBarState
    )
    val pageTitleText = stringResource(R.string.settings_calibration_settings)
    val pageTitle = rememberPageTitleState(listState)
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, listState),
                title = {
                    Text(
                        text = pageTitleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                pageTitle = pageTitle,
                barTitleShown = uiState.isLoadingCustomAnalytes,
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
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            if (uiState.isLoadingCustomAnalytes) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
                return@AppContentContainer
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp),
            ) {
                item(key = "page-title") {
                    PageTitle(text = pageTitleText, state = pageTitle)
                }
                item(key = "builtin-section") {
                    HrtSection(
                        title = stringResource(R.string.settings_calibration_builtin_analytes),
                        topPadding = false,
                    ) {
                        calibrationAnalytes.forEach { analyteKey ->
                            item {
                                CalibrationUnitPreferenceItem(
                                    analyteKey = analyteKey,
                                    selectedUnit = defaultCalibrationUnitFor(
                                        analyteKey,
                                        uiState.settingsState
                                    ),
                                    onUnitChange = { unit -> onUnitChange(analyteKey, unit) },
                                )
                            }
                        }
                    }
                }

                item(key = "custom-section") {
                    Spacer(modifier = Modifier.height(sectionSpacing))

                    HrtSection(
                        title = stringResource(R.string.settings_calibration_custom_analytes),
                    ) {
                        if (uiState.customAnalytes.isEmpty()) {
                            item {
                                SupportMessageListItem(
                                    text = stringResource(
                                        R.string.settings_calibration_custom_analytes_empty
                                    ),
                                    painter = painterResource(R.drawable.ic_info),
                                )
                            }
                        } else {
                            uiState.customAnalytes.forEach { analyte ->
                                item {
                                    CalibrationCustomAnalyteItem(
                                        customAnalyte = analyte,
                                        onClick = {
                                            openCustomAnalyteDialog(
                                                customAnalyteId = analyte.uuid.toString()
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    HrtButton(
                        text = stringResource(R.string.add),
                        onClick = { openCustomAnalyteDialog(customAnalyteId = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        icon = Icons.Rounded.Add,
                        iconModifier = Modifier.size(
                            ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)
                        ),
                        iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight),
                    )
                }
            }
        }
    }

    if (isCustomAnalyteDialogVisible) {
        key(customAnalyteDialogSessionId) {
            CalibrationCustomAnalyteDialog(
                customAnalyte = editingCustomAnalyte,
                onSave = onSaveCustomAnalyte,
                onArchive = onArchiveCustomAnalyte,
                onCheckHasResults = onCheckHasResultsForCustomAnalyte,
                isArchiving = uiState.isArchivingCustomAnalyte,
                onDismiss = ::dismissCustomAnalyteDialog,
            )
        }
    }
}

@Composable
private fun CalibrationUnitPreferenceItem(
    analyteKey: BloodAnalyteKey,
    selectedUnit: BloodUnitKey,
    index: Int? = null,
    count: Int? = null,
    onUnitChange: (BloodUnitKey) -> Unit,
) {
    val title = stringResource(calibrationAnalyteFullNameRes(analyteKey))
    PreferenceSegmentedListItem(
        title = title,
        index = index,
        count = count,
        trailingContent = {
            CalibrationUnitSplitButton(
                analyteKey = analyteKey,
                selectedUnit = selectedUnit,
                onUnitChange = onUnitChange,
            )
        },
    )
}

// As M3's SplitButtonWithDropdownMenuSample, but either side opens the units: the leading one
// shows the unit chosen.
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CalibrationUnitSplitButton(
    analyteKey: BloodAnalyteKey,
    selectedUnit: BloodUnitKey,
    onUnitChange: (BloodUnitKey) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // Applied once the menu has gone, so its check doesn't move while it fades, as Home's.
    var pendingUnit by remember { mutableStateOf<BloodUnitKey?>(null) }
    Box {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(onClick = { expanded = true }) {
                    Text(text = calibrationUnitLabel(selectedUnit))
                }
            },
            trailingButton = {
                val description = stringResource(R.string.settings_calibration_unit_label)
                val state = stringResource(
                    if (expanded) R.string.home_low_stock_expanded_state else R.string.home_low_stock_collapsed_state
                )
                HrtTooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(description) } },
                    state = rememberTooltipState(),
                ) {
                    SplitButtonDefaults.TonalTrailingButton(
                        checked = expanded,
                        onCheckedChange = { expanded = it },
                        modifier = Modifier.semantics {
                            stateDescription = state
                            contentDescription = description
                        },
                    ) {
                        val rotation by animateFloatAsState(
                            targetValue = if (expanded) 180f else 0f,
                            label = "unitMenuArrow",
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier
                                .size(SplitButtonDefaults.TrailingIconSize)
                                .graphicsLayer { rotationZ = rotation },
                        )
                    }
                }
            },
        )
        HrtDropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DisposableEffect(Unit) {
                onDispose {
                    pendingUnit?.let { unit ->
                        onUnitChange(unit)
                        pendingUnit = null
                    }
                }
            }
            CalibrationUnitMenuGroup(
                analyteKey = analyteKey,
                selectedUnit = selectedUnit,
                onUnitSelected = { unit ->
                    pendingUnit = unit
                    expanded = false
                },
            )
        }
    }
}

/** The units [analyteKey] can be shown in, [selectedUnit] checked: Home's unit menu and this page's. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CalibrationUnitMenuGroup(
    analyteKey: BloodAnalyteKey,
    selectedUnit: BloodUnitKey,
    onUnitSelected: (BloodUnitKey) -> Unit,
    interactionSource: MutableInteractionSource? = null,
) {
    val units = calibrationAllowedUnitsFor(analyteKey)
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(0, 1),
        interactionSource = interactionSource,
    ) {
        units.forEachIndexed { index, unit ->
            SelectableDropdownMenuItem(
                selected = selectedUnit == unit,
                onClick = { onUnitSelected(unit) },
                text = { Text(text = calibrationUnitLabel(unit)) },
                shapes = MenuDefaults.itemShape(index, units.size),
                trailingContent = {
                    if (selectedUnit == unit) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(MenuDefaults.TrailingIconSize),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun CalibrationCustomAnalyteItem(
    customAnalyte: CustomBloodAnalyte,
    index: Int? = null,
    count: Int? = null,
    onClick: () -> Unit,
) {
    val supportingText = buildString {
        append(customAnalyte.abbreviation)
        append(" - ")
        append(customAnalyte.unitLabel)
    }
    PreferenceSegmentedListItem(
        title = customAnalyte.name,
        supportingText = supportingText,
        index = index,
        count = count,
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalibrationCustomAnalyteDialog(
    customAnalyte: CustomBloodAnalyte?,
    onSave: suspend (UUID?, String, String, String) -> Throwable?,
    onArchive: (UUID) -> Unit,
    onCheckHasResults: suspend (UUID) -> Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isArchiving: Boolean = false,
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val duplicateErrorMessage =
        stringResource(R.string.settings_calibration_custom_analyte_error_duplicate)
    val genericSaveErrorMessage =
        stringResource(R.string.settings_calibration_custom_analyte_error_save)
    val unitLockedToastMessage =
        stringResource(R.string.settings_calibration_custom_analyte_unit_locked_toast)
    var abbreviationText by rememberSaveable { mutableStateOf(customAnalyte?.abbreviation.orEmpty()) }
    var nameText by rememberSaveable { mutableStateOf(customAnalyte?.name.orEmpty()) }
    var unitText by rememberSaveable { mutableStateOf(customAnalyte?.unitLabel.orEmpty()) }
    var isAbbreviationErrorVisible by rememberSaveable { mutableStateOf(false) }
    var isNameErrorVisible by rememberSaveable { mutableStateOf(false) }
    var isUnitErrorVisible by rememberSaveable { mutableStateOf(false) }
    var isWorking by rememberSaveable { mutableStateOf(false) }
    var isArchiveConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    var isUnitLocked by rememberSaveable { mutableStateOf(customAnalyte != null) }
    val abbreviationFocusRequester = remember { FocusRequester() }
    val unitFocusRequester = remember { FocusRequester() }
    val isBusy = isWorking || isArchiving

    LaunchedEffect(customAnalyte?.uuid) {
        isUnitLocked = customAnalyte?.uuid?.let { onCheckHasResults(it) } ?: false
    }

    val submit = submit@{
        val trimmedAbbreviation = abbreviationText.trim()
        val trimmedName = nameText.trim()
        val trimmedUnit = unitText.trim()
        val isAbbreviationBlank = trimmedAbbreviation.isEmpty()
        val isNameBlank = trimmedName.isEmpty()
        val isUnitBlank = trimmedUnit.isEmpty()
        isAbbreviationErrorVisible = isAbbreviationBlank
        isNameErrorVisible = isNameBlank
        isUnitErrorVisible = isUnitBlank
        if (isAbbreviationBlank || isNameBlank || isUnitBlank) {
            return@submit
        }

        coroutineScope.launch {
            isWorking = true
            val error = onSave(
                customAnalyte?.uuid,
                trimmedAbbreviation,
                trimmedName,
                trimmedUnit,
            )
            isWorking = false
            if (error == null) {
                onDismiss()
            } else {
                Toast.makeText(
                    context,
                    resolveCustomAnalyteSaveErrorMessage(
                        error = error,
                        duplicateErrorMessage = duplicateErrorMessage,
                        genericErrorMessage = genericSaveErrorMessage,
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    HazeBasicAlertDialog(
        modifier = modifier,
        onDismissRequest = {
            if (!isBusy) {
                onDismiss()
            }
        },
    ) {
        HazeDialogSurface(
            modifier = Modifier
                .wrapContentWidth()
                .wrapContentHeight(),
            shape = AlertDialogDefaults.shape,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                modifier = Modifier.padding(dimensionResource(R.dimen.padding_large)),
                verticalArrangement = Arrangement.spacedBy(
                    dimensionResource(R.dimen.padding_medium)
                ),
            ) {
                Text(
                    text = stringResource(
                        if (customAnalyte == null) {
                            R.string.settings_calibration_custom_analyte_add_title
                        } else {
                            R.string.settings_calibration_custom_analyte_edit_title
                        }
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(
                        dimensionResource(R.dimen.padding_small)
                    )
                ) {
                    HrtTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = nameText,
                        onValueChange = { value ->
                            nameText = value
                            isNameErrorVisible = false
                        },
                        label = stringResource(R.string.settings_calibration_custom_analyte_name_label),
                        singleLine = true,
                        isError = isNameErrorVisible,
                        supportingText = if (isNameErrorVisible) {
                            {
                                Text(
                                    text = stringResource(
                                        R.string.settings_calibration_custom_analyte_error_required_name
                                    )
                                )
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { abbreviationFocusRequester.requestFocus() },
                        ),
                    )
                    HrtTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(abbreviationFocusRequester),
                        value = abbreviationText,
                        onValueChange = { value ->
                            abbreviationText = value
                            isAbbreviationErrorVisible = false
                        },
                        label = stringResource(R.string.settings_calibration_custom_analyte_abbreviation_label),
                        singleLine = true,
                        isError = isAbbreviationErrorVisible,
                        supportingText = if (isAbbreviationErrorVisible) {
                            {
                                Text(
                                    text = stringResource(
                                        R.string.settings_calibration_custom_analyte_error_required_abbreviation
                                    )
                                )
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (isUnitLocked) ImeAction.Done else ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { unitFocusRequester.requestFocus() },
                            onDone = {
                                if (!isBusy) {
                                    submit()
                                }
                            },
                        ),
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        HrtTextField(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(unitFocusRequester),
                            value = unitText,
                            onValueChange = { value ->
                                unitText = value
                                isUnitErrorVisible = false
                            },
                            enabled = !isUnitLocked,
                            label = stringResource(R.string.settings_calibration_unit_label),
                            singleLine = true,
                            isError = isUnitErrorVisible,
                            supportingText = if (isUnitErrorVisible) {
                                {
                                    Text(
                                        text = stringResource(
                                            R.string.settings_calibration_custom_analyte_error_required_unit
                                        )
                                    )
                                }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (!isBusy) {
                                        submit()
                                    }
                                },
                            ),
                        )
                        if (isUnitLocked) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        Toast.makeText(
                                            context,
                                            unitLockedToastMessage,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    customAnalyte?.let { existingAnalyte ->
                        TextButton(
                            onClick = { if (!isBusy) isArchiveConfirmationVisible = true },
                        ) {
                            Text(text = stringResource(R.string.archive))
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (!isBusy) onDismiss() }) {
                        Text(text = stringResource(R.string.cancel))
                    }
                    TextButton(onClick = { if (!isBusy) submit() }) {
                        Text(text = stringResource(R.string.save))
                    }
                }
            }
        }
    }

    if (isArchiveConfirmationVisible && customAnalyte != null) {
        HazeAlertDialog(
            onDismissRequest = {
                if (!isBusy) {
                    isArchiveConfirmationVisible = false
                }
            },
            title = {
                Text(
                    text = stringResource(
                        R.string.settings_calibration_custom_analyte_archive_title
                    )
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.settings_calibration_custom_analyte_archive_message,
                        customAnalyte.name,
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isBusy) return@TextButton
                        isArchiveConfirmationVisible = false
                        onArchive(customAnalyte.uuid)
                    },
                ) {
                    Text(text = stringResource(R.string.archive))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (isBusy) return@TextButton
                        isArchiveConfirmationVisible = false
                    },
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }
}

private fun resolveCustomAnalyteSaveErrorMessage(
    error: Throwable,
    duplicateErrorMessage: String,
    genericErrorMessage: String,
): String {
    return if (error.message?.contains("same name and unit", ignoreCase = true) == true) {
        duplicateErrorMessage
    } else {
        genericErrorMessage
    }
}

@Preview(
    name = "Calibration Settings",
    showBackground = true,
    widthDp = 420,
    heightDp = 920,
)
@Composable
private fun CalibrationUnitsScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationUnitsScreenContent(
            uiState = CalibrationUnitsUiState(
                settingsState = SettingsState(
                    calibrationDefaultUnits = mapOf(
                        BloodAnalyteKey.E2 to BloodUnitKey.PMOL_L,
                        BloodAnalyteKey.T to BloodUnitKey.NMOL_L,
                        BloodAnalyteKey.PRL to BloodUnitKey.MIU_L,
                    )
                ),
                customAnalytes = previewCustomAnalytes(),
            ),
            onNavigateBack = {},
            onUnitChange = { _, _ -> },
            onSaveCustomAnalyte = { _, _, _, _ -> null },
            onArchiveCustomAnalyte = { },
            onArchiveCustomAnalyteResultConsumed = { },
            onCheckHasResultsForCustomAnalyte = { false },
        )
    }
}

@Preview(
    name = "Custom Analyte Dialog",
    showBackground = true,
    widthDp = 420,
    heightDp = 420,
)
@Composable
private fun CalibrationCustomAnalyteDialogPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationCustomAnalyteDialog(
            customAnalyte = previewCustomAnalytes().first(),
            onSave = { _, _, _, _ -> null },
            onArchive = { },
            onCheckHasResults = { false },
            onDismiss = {},
        )
    }
}

private fun previewCustomAnalytes(): List<CustomBloodAnalyte> {
    return listOf(
        CustomBloodAnalyte(
            uuid = UUID.fromString("c74b52f5-f1e8-4d9a-a971-c140fa91da78"),
            abbreviation = "DHT",
            name = "DHT",
            unitLabel = "ng/dL",
            createdAt = Instant.parse("2026-04-24T00:30:00Z"),
            updatedAt = Instant.parse("2026-04-24T00:30:00Z"),
            archivedAt = null,
        ),
        CustomBloodAnalyte(
            uuid = UUID.fromString("deeb1c02-bc7e-49af-9d6f-209aa151ca14"),
            abbreviation = "SHBG",
            name = "Sex hormone-binding globulin",
            unitLabel = "nmol/L",
            createdAt = Instant.parse("2026-04-12T22:15:00Z"),
            updatedAt = Instant.parse("2026-04-12T22:15:00Z"),
            archivedAt = null,
        ),
    )
}
