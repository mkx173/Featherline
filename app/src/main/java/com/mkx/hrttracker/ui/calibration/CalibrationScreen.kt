package com.mkx.hrttracker.ui.calibration

import com.mkx.hrttracker.ui.components.HrtSectionHeader
import com.mkx.hrttracker.ui.components.TopAppBarActions
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.Dimension
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodTestPanel
import com.mkx.hrttracker.model.bloodtest.BloodTestResult
import com.mkx.hrttracker.model.bloodtest.BloodTestResultAnalyte
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.HormoneCanonicalTarget
import com.mkx.hrttracker.model.bloodtest.HormoneRangeStatus
import com.mkx.hrttracker.model.bloodtest.canonicalTarget
import com.mkx.hrttracker.model.bloodtest.classify
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenu
import com.mkx.hrttracker.ui.components.HrtDropdownMenuItem
import com.mkx.hrttracker.ui.components.HrtPill
import com.mkx.hrttracker.ui.components.HrtPillSize
import com.mkx.hrttracker.ui.components.MedicalDisclaimerSets
import com.mkx.hrttracker.ui.components.MedicalDisclaimerText
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.components.TopUpdatingIndicator
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.CalibrationPanelDateTimeFormatters
import com.mkx.hrttracker.util.CalibrationPanelDateTimeLabels
import com.mkx.hrttracker.util.LocalDateFormatter
import com.mkx.hrttracker.util.calibrationMonthHeaderFormatter
import com.mkx.hrttracker.util.calibrationPanelDateTimeFormatters
import com.mkx.hrttracker.util.calibrationUnitLabel
import com.mkx.hrttracker.util.displayZoneOf
import com.mkx.hrttracker.util.formatCalibrationConvertedValueForRangeBadge
import com.mkx.hrttracker.util.formatCalibrationNumericValue
import com.mkx.hrttracker.util.formatCalibrationPanelDateTimeLabels
import com.mkx.hrttracker.util.formatCalibrationUnitLabel
import com.mkx.hrttracker.util.formatTargetConcentrationValue
import com.mkx.hrttracker.util.isCrossZone
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberUses24HourTimeFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalibrationScreen(
    onNavigateBack: () -> Unit,
    onUnitsClick: () -> Unit,
    onAddClick: () -> Unit,
    onPanelClick: (UUID) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CalibrationViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pkCalibrationState by viewModel.pkCalibrationState.collectAsStateWithLifecycle()
    val pkIntroSeen by viewModel.pkIntroSeen.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.setScreenVisible(true)
        onStopOrDispose { viewModel.setScreenVisible(false) }
    }

    // Hold the navigation lock while the delete-all runs. The confirm dialog
    // closes before the delete does, so without this a back press (this is a
    // pushed route) or chrome tap would cancel viewModelScope mid-write.
    NavigationLockEffect(active = uiState.isDeletingAllEntries)

    val appLocale = rememberAppLocale()
    val uses24HourFormat = rememberUses24HourTimeFormat()
    val today = remember { LocalDate.now() }
    val panelDateTimeFormatters = remember(appLocale, uses24HourFormat) {
        calibrationPanelDateTimeFormatters(appLocale, uses24HourFormat)
    }
    val monthFormatter = remember(appLocale, today) {
        calibrationMonthHeaderFormatter(
            locale = appLocale,
            currentYear = today.year,
        )
    }

    CalibrationScreenContent(
        uiState = uiState,
        pkCalibrationState = pkCalibrationState,
        pkIntroSeen = pkIntroSeen,
        onPkIntroSeen = viewModel::markPkIntroSeen,
        onPkRetry = viewModel::retryPkCalibration,
        panelDateTimeFormatters = panelDateTimeFormatters,
        monthFormatter = monthFormatter,
        onNavigateBack = onNavigateBack,
        onDeleteAllCalibrationEntries = viewModel::deleteAllCalibrationEntries,
        onDeleteAllCalibrationEntriesResultConsumed = viewModel::consumeDeleteAllEntriesResult,
        onUnitsClick = onUnitsClick,
        onAddClick = onAddClick,
        onPanelClick = onPanelClick,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CalibrationScreenContent(
    uiState: CalibrationUiState,
    pkCalibrationState: PkCalibrationScreenState?,
    pkIntroSeen: Boolean?,
    onPkIntroSeen: () -> Unit,
    onPkRetry: () -> Unit,
    panelDateTimeFormatters: CalibrationPanelDateTimeFormatters,
    monthFormatter: LocalDateFormatter,
    onNavigateBack: () -> Unit,
    onDeleteAllCalibrationEntries: () -> Unit,
    onDeleteAllCalibrationEntriesResultConsumed: () -> Unit,
    onUnitsClick: () -> Unit,
    onAddClick: () -> Unit,
    onPanelClick: (UUID) -> Unit,
    modifier: Modifier = Modifier,
) {
    val monthGroups = remember(uiState.panels, monthFormatter) {
        groupCalibrationPanelsByMonth(uiState.panels, monthFormatter)
    }

    val context = LocalContext.current
    var isActionMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var isDeleteAllEntriesConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    var pkSheet by rememberSaveable { mutableStateOf<String?>(null) }
    // Review queue snapshot, fixed while the user works through it: rows the
    // user has decided (or fixed in the editor) stay and show what changed.
    var pkReviewQueue by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    // Opening a row hides the sheet for the editor; it comes back on return.
    var pkReopenReview by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (pkReopenReview) {
            pkReopenReview = false
            pkSheet = PK_SHEET_REVIEW
        }
    }
    val effectivePkCalibrationState = pkCalibrationState.takeIf {
        uiState.hrtMode == HrtMode.FEMINIZING
    }
    // First open in feminizing mode: show the E2 calibration intro once. The flag is
    // persisted (and backed up) when the sheet is dismissed, so a mid-sheet exit shows
    // it again. Skipped in masculinizing mode while T calibration is not yet available.
    LaunchedEffect(pkIntroSeen, uiState.hrtMode) {
        if (uiState.hrtMode == HrtMode.FEMINIZING && pkIntroSeen == false && pkSheet == null) {
            pkSheet = PK_SHEET_EDU
        }
    }
    val pkLabFlags = remember(effectivePkCalibrationState, uiState.panels) {
        effectivePkCalibrationState?.let { state ->
            pkCalibrationLabRowFlags(state, uiState.panels)
        }.orEmpty()
    }
    // Review queue in list order; one entry per lab however many routes it touches.
    val pkReviewPanels = remember(pkLabFlags, uiState.panels) {
        uiState.panels.filter { panel -> pkLabFlags[panel.uuid]?.needsReview == true }
    }
    val deleteAllEntriesSuccessMessage =
        stringResource(R.string.settings_calibration_delete_all_entries_success)
    val deleteAllEntriesFailureMessage =
        stringResource(R.string.settings_calibration_delete_all_entries_failure)

    LaunchedEffect(uiState.deleteAllEntriesResult) {
        when (uiState.deleteAllEntriesResult) {
            CalibrationDeleteAllEntriesResult.SUCCESS -> {
                Toast.makeText(
                    context,
                    deleteAllEntriesSuccessMessage,
                    Toast.LENGTH_SHORT
                ).show()
                onDeleteAllCalibrationEntriesResultConsumed()
            }

            CalibrationDeleteAllEntriesResult.FAILURE -> {
                Toast.makeText(
                    context,
                    deleteAllEntriesFailureMessage,
                    Toast.LENGTH_SHORT
                ).show()
                onDeleteAllCalibrationEntriesResultConsumed()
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
    val pageTitleText = stringResource(R.string.settings_personalization_calibration)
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
                    TopAppBarActions(more = {
                        Box {
                            TopAppBarButton(
                                onClick = { isActionMenuExpanded = true },
                                expanded = isActionMenuExpanded,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.plan_more_options),
                                )
                            }
                            HrtDropdownMenu(
                                expanded = isActionMenuExpanded,
                                onDismissRequest = { isActionMenuExpanded = false },
                                items = listOf(
                                    HrtDropdownMenuItem(
                                        text = stringResource(R.string.settings_calibration_settings),
                                        onClick = onUnitsClick,
                                    ),
                                    HrtDropdownMenuItem(
                                        text = stringResource(R.string.settings_calibration_delete_all_entries),
                                        enabled = uiState.panels.isNotEmpty() && !uiState.isDeletingAllEntries,
                                        onClick = { isDeleteAllEntriesConfirmationVisible = true },
                                    )
                                ),
                            )
                        }
                    }) {
                        item {
                            TopAppBarButton(onClick = onAddClick) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.settings_calibration_add_result),
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
                return@AppContentContainer
            }
            val targetRange = if (uiState.settingsState.hideReferenceRanges) {
                null
            } else {
                calibrationHistoryTargetRangeSummary(uiState.settingsState)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp),
            ) {
                item(key = "page-title") {
                    PageTitle(text = pageTitleText, state = pageTitle)
                }
                // Unkeyed on purpose (together with the section below): a keyed
                // first item anchors the viewport to itself, so a section
                // inserted above it later scrolls the list down by the
                // section's height.
                if (targetRange != null) {
                    item {
                        Column {
                            CalibrationTargetRangeRow(summary = targetRange)
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }

                if (effectivePkCalibrationState != null) {
                    item {
                        Column {
                            PkCalibrationSection(
                                uiState = effectivePkCalibrationState.ui,
                                reviewCount = pkReviewPanels.size,
                                onRetry = onPkRetry,
                                onOpenRoutes = { pkSheet = PK_SHEET_ROUTES },
                                onOpenReview = {
                                    pkReviewQueue = pkReviewPanels.map { panel -> panel.uuid.toString() }
                                    pkSheet = PK_SHEET_REVIEW
                                },
                                onInfo = { pkSheet = PK_SHEET_EDU },
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }

                if (uiState.panels.isEmpty() && !uiState.isLoading) {
                    item(key = "calibration-empty") {
                        SupportMessageListItem(
                            text = stringResource(R.string.settings_calibration_empty_state),
                            painter = painterResource(R.drawable.ic_info),
                            modifier = modifier,
                        )
                    }
                } else {
                    monthGroups.forEachIndexed { index, monthGroup ->
                        item(key = "month-${monthGroup.yearMonth}") {
                            HrtSectionHeader(text = monthGroup.monthLabel)
                        }

                        itemsIndexed(
                            items = monthGroup.panels,
                            key = { _, panel -> panel.uuid },
                        ) { index, panel ->
                            val pkFlag = pkLabFlags[panel.uuid]
                            CalibrationPanelRow(
                                panel = panel,
                                settingsState = uiState.settingsState,
                                dateTimeFormatters = panelDateTimeFormatters,
                                index = index,
                                count = monthGroup.panels.size,
                                onClick = { onPanelClick(panel.uuid) },
                                pkChip = pkFlag?.let { flag -> { PkCalibrationLabChip(flag) } },
                            )
                            if (index < monthGroup.panels.size - 1) {
                                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.list_segment_gap)))
                            }
                        }

                        if (index < monthGroups.size - 1) {
                            item {
                                Spacer(modifier = Modifier.height(16.dp))
                            }
                        }
                    }
                }

                // Same footer as the result editor.
                if (targetRange != null) {
                    item(key = "calibration-disclaimer") {
                        MedicalDisclaimerText(
                            kinds = MedicalDisclaimerSets.calibrationEditor,
                            modifier = Modifier.padding(top = dimensionResource(R.dimen.padding_medium)),
                        )
                    }
                }
            }
            TopUpdatingIndicator(isUpdating = uiState.isUpdating, innerPadding = innerPadding)
        }
    }

    when (pkSheet) {
        PK_SHEET_ROUTES -> effectivePkCalibrationState?.let { state ->
            PkCalibrationRoutesSheet(
                uiState = state.ui,
                onDismissRequest = { pkSheet = null },
            )
        }

        // Rows summarize the review; details and actions live in the editor.
        PK_SHEET_REVIEW -> {
            val closeReview = {
                pkSheet = null
                pkReviewQueue = emptyList()
            }
            val reviewSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val reviewSheetScope = rememberCoroutineScope()
            // Animate the sheet off, then navigate: a sheet left open lingers
            // over the editor, and dropping it outright makes it blink off.
            val openPanelFromReview = { panelId: UUID ->
                hideBottomSheet(reviewSheetScope, reviewSheetState) {
                    pkSheet = null
                    pkReopenReview = true
                    onPanelClick(panelId)
                }
            }
            val reviewRows = remember(pkReviewQueue, uiState.panels) {
                val panelsById = uiState.panels.associateBy { panel -> panel.uuid.toString() }
                pkReviewQueue.mapNotNull(panelsById::get)
            }
            if (reviewRows.isEmpty()) {
                LaunchedEffect(Unit) { closeReview() }
            } else {
                PkCalibrationReviewSheet(
                    count = reviewRows.size,
                    onDismissRequest = closeReview,
                    sheetState = reviewSheetState,
                ) {
                    reviewRows.forEachIndexed { index, panel ->
                        CalibrationPanelRow(
                            panel = panel,
                            settingsState = uiState.settingsState,
                            dateTimeFormatters = panelDateTimeFormatters,
                            index = index,
                            count = reviewRows.size,
                            onClick = { openPanelFromReview(panel.uuid) },
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            pkFooter = {
                                PkCalibrationReviewSummary(
                                    flag = pkLabFlags[panel.uuid],
                                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                                )
                            },
                        )
                        if (index < reviewRows.size - 1) {
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.list_segment_gap)))
                        }
                    }
                }
            }
        }

        PK_SHEET_EDU -> PkCalibrationEduSheet(
            onDismissRequest = {
                pkSheet = null
                if (pkIntroSeen == false) onPkIntroSeen()
            }
        )
    }

    if (isDeleteAllEntriesConfirmationVisible) {
        HazeAlertDialog(
            onDismissRequest = {
                if (!uiState.isDeletingAllEntries) {
                    isDeleteAllEntriesConfirmationVisible = false
                }
            },
            title = {
                Text(text = stringResource(R.string.settings_calibration_delete_all_entries_title))
            },
            text = {
                Text(
                    text = pluralStringResource(
                        R.plurals.settings_calibration_delete_all_entries_message,
                        uiState.panels.size,
                        uiState.panels.size,
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (uiState.isDeletingAllEntries) return@TextButton
                        isDeleteAllEntriesConfirmationVisible = false
                        onDeleteAllCalibrationEntries()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.delete_entries_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (uiState.isDeletingAllEntries) return@TextButton
                        isDeleteAllEntriesConfirmationVisible = false
                    }
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }
}

/** Leads the page; its disclaimer sits at the foot of the page. */
@Composable
private fun CalibrationTargetRangeRow(summary: String) {
    SupportMessageListItem(
        text = stringResource(R.string.settings_calibration_target_ranges_title),
        supportingText = summary,
        painter = painterResource(R.drawable.ic_target_check),
    )
}

@Composable
private fun calibrationHistoryTargetRangeSummary(
    settingsState: SettingsState,
): String {
    return buildString {
        defaultCalibrationAnalytesFor(settingsState.hrtMode).forEach { analyteKey ->
            val target = calibrationHistoryTargetValueLabel(
                analyteKey = analyteKey,
                unit = defaultCalibrationUnitFor(analyteKey, settingsState),
                hrtMode = settingsState.hrtMode,
            ) ?: return@forEach
            if (isNotEmpty()) {
                appendLine()
            }
            append(
                stringResource(
                    R.string.settings_calibration_target_range_line,
                    stringResource(calibrationAnalyteFullNameRes(analyteKey)),
                    target,
                )
            )
        }
    }
}

private const val PK_SHEET_ROUTES = "routes"
private const val PK_SHEET_REVIEW = "review"
private const val PK_SHEET_EDU = "edu"

internal data class CalibrationPanelMonthGroup(
    val yearMonth: YearMonth,
    val monthLabel: String,
    val panels: List<BloodTestPanel>,
)

internal fun groupCalibrationPanelsByMonth(
    panels: List<BloodTestPanel>,
    monthFormatter: LocalDateFormatter,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<CalibrationPanelMonthGroup> {
    val groups = linkedMapOf<YearMonth, MutableList<BloodTestPanel>>()
    panels.forEach { panel ->
        val panelZone = displayZoneOf(panel.collectedAtTimeZoneId, zoneId)
        val yearMonth = YearMonth.from(panel.collectedAt.atZone(panelZone).toLocalDate())
        groups.getOrPut(yearMonth) { mutableListOf() }.add(panel)
    }

    return groups.map { (yearMonth, groupedPanels) ->
        CalibrationPanelMonthGroup(
            yearMonth = yearMonth,
            monthLabel = monthFormatter(yearMonth.atDay(1)),
            panels = groupedPanels,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CalibrationPanelRow(
    panel: BloodTestPanel,
    settingsState: SettingsState,
    dateTimeFormatters: CalibrationPanelDateTimeFormatters,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    // Lab-adjustment state chip beside the chevron (list rows).
    pkChip: (@Composable () -> Unit)? = null,
    // Review note under the row (review queue).
    pkFooter: (@Composable () -> Unit)? = null,
) {
    val deviceZone = remember { ZoneId.systemDefault() }
    val panelZone = remember(panel.collectedAtTimeZoneId, deviceZone) {
        displayZoneOf(panel.collectedAtTimeZoneId, deviceZone)
    }
    val dateTimeLabels = remember(panel.collectedAt, panelZone, dateTimeFormatters) {
        formatCalibrationPanelDateTimeLabels(
            collectedAt = panel.collectedAt,
            dateTimeFormatters = dateTimeFormatters,
            zoneId = panelZone,
        )
    }
    val isPanelCrossZone = remember(panel.collectedAt, panel.collectedAtTimeZoneId, deviceZone) {
        isCrossZone(panel.collectedAt, panel.collectedAtTimeZoneId, deviceZone)
    }
    val valueSummary = remember(
        panel.results,
        settingsState.calibrationDefaultUnits,
        settingsState.hrtMode,
    ) {
        formatCalibrationPanelValueSummary(panel, settingsState)
    }
    val secondaryResultSummary = valueSummary.secondaryResultSummary

    EditorSegmentedListItem(
        index = index,
        count = count,
        onClick = onClick,
        containerColor = containerColor,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
        ConstraintLayout(
            modifier = Modifier.fillMaxWidth()
        ) {
            val (
                dateTimeColumn,
                divider,
                summaryColumn,
                chevron,
                additionalSummary,
            ) = createRefs()
            val firstRowBottom = createBottomBarrier(dateTimeColumn, summaryColumn, chevron)

            CalibrationPanelDateTimeColumn(
                labels = dateTimeLabels,
                modifier = Modifier.constrainAs(dateTimeColumn) {
                    start.linkTo(parent.start)
                    top.linkTo(parent.top)
                }
            )

            VerticalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.constrainAs(divider) {
                    start.linkTo(dateTimeColumn.end, margin = 14.dp)
                    top.linkTo(parent.top, margin = 4.dp)
                    bottom.linkTo(
                        parent.bottom,
                        margin = if (secondaryResultSummary == null) 4.dp else 6.dp
                    )
                    height = Dimension.fillToConstraints
                }
            )

            CalibrationPanelResultSummaryColumn(
                modifier = Modifier.constrainAs(summaryColumn) {
                    start.linkTo(dateTimeColumn.end, margin = 28.dp)
                    end.linkTo(chevron.start, margin = 12.dp)
                    top.linkTo(dateTimeColumn.top)
                    bottom.linkTo(dateTimeColumn.bottom)
                    width = Dimension.fillToConstraints
                },
                panel = panel,
                valueSummary = valueSummary,
                hrtMode = settingsState.hrtMode,
                hideReferenceRanges = settingsState.hideReferenceRanges,
                isCrossZone = isPanelCrossZone,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.constrainAs(chevron) {
                    end.linkTo(parent.end)
                    top.linkTo(dateTimeColumn.top)
                    bottom.linkTo(dateTimeColumn.bottom)
                },
            ) {
                pkChip?.invoke()
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            secondaryResultSummary?.let { resultSummary ->
                CalibrationPanelResultAdditionalSummaryRow(
                    resultSummary = resultSummary,
                    hideReferenceRanges = settingsState.hideReferenceRanges,
                    // One tonal step above the row: page rows are Low, sheet rows Container.
                    containerColor = if (containerColor == MaterialTheme.colorScheme.surfaceContainerLow) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.constrainAs(additionalSummary) {
                        start.linkTo(summaryColumn.start)
                        end.linkTo(parent.end)
                        top.linkTo(firstRowBottom)
                        width = Dimension.fillToConstraints
                    }
                )
            }
        }
        pkFooter?.invoke()
        }
    }
}

@Composable
private fun CalibrationPanelDateTimeColumn(
    labels: CalibrationPanelDateTimeLabels,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((-2).dp),
        modifier = modifier,
    ) {
        Text(
            text = labels.monthLabel.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = labels.dayLabel,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        Text(
            text = labels.timeLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CalibrationPanelResultSummaryColumn(
    modifier: Modifier = Modifier,
    panel: BloodTestPanel,
    valueSummary: CalibrationPanelValueSummary,
    hrtMode: HrtMode,
    hideReferenceRanges: Boolean,
    isCrossZone: Boolean = false,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        valueSummary.mainResultSummary?.let { mainResultSummary ->
            CalibrationPanelResultSummaryRow(
                resultSummary = mainResultSummary,
                hideReferenceRanges = hideReferenceRanges,
            )
        }
        CalibrationPanelMetadataRow(
            elapsedDose = calibrationPanelElapsedDose(panel, hrtMode),
            remainingResultCount = valueSummary.remainingResultCount,
            hasNotes = !panel.notes.isNullOrBlank(),
            isCrossZone = isCrossZone,
        )
    }
}

internal data class CalibrationPanelElapsedDose(
    val analyteKey: BloodAnalyteKey,
    val elapsedMillis: Long,
)

internal fun calibrationPanelElapsedDose(
    panel: BloodTestPanel,
    hrtMode: HrtMode,
): CalibrationPanelElapsedDose? {
    val presentBuiltins = panel.results.mapNotNullTo(mutableSetOf()) { result ->
        (result.analyte as? BloodTestResultAnalyte.Builtin)?.key
    }
    return when (hrtMode) {
        HrtMode.FEMINIZING -> panel.timeSinceLastEstradiolDoseMillis
            ?.takeIf { BloodAnalyteKey.E2 in presentBuiltins }
            ?.let { CalibrationPanelElapsedDose(BloodAnalyteKey.E2, it) }

        HrtMode.MASCULINIZING -> panel.timeSinceLastTestosteroneDoseMillis
            ?.takeIf { BloodAnalyteKey.T in presentBuiltins }
            ?.let { CalibrationPanelElapsedDose(BloodAnalyteKey.T, it) }
    }
}

@Composable
private fun CalibrationPanelResultSummaryRow(
    resultSummary: CalibrationPanelResultSummary,
    hideReferenceRanges: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = resultSummary.value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 24.sp
            ),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.alignByBaseline(),
        )
        Text(
            text = resultSummary.unit,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline(),
        )
        CalibrationResultSummaryDisplayNameText(
            resultSummary = resultSummary,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            hideReferenceRanges = hideReferenceRanges,
        )
    }
}

@Composable
private fun CalibrationPanelResultAdditionalSummaryRow(
    resultSummary: CalibrationPanelResultSummary,
    hideReferenceRanges: Boolean,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        modifier = modifier.padding(vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.WaterDrop,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = resultSummary.value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                text = resultSummary.unit,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline(),
            )
            CalibrationResultSummaryDisplayNameText(
                resultSummary = resultSummary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                hideReferenceRanges = hideReferenceRanges,
            )
        }
    }
}

@Composable
private fun RowScope.CalibrationResultSummaryDisplayNameText(
    resultSummary: CalibrationPanelResultSummary,
    style: TextStyle,
    color: Color,
    hideReferenceRanges: Boolean,
    modifier: Modifier = Modifier,
) {
    val fullDisplayName =
        calibrationResultSummaryFullDisplayName(resultSummary, hideReferenceRanges)
    val abbreviatedDisplayName =
        calibrationResultSummaryAbbreviatedDisplayName(resultSummary, hideReferenceRanges)
    var availableWidthPx by remember(
        fullDisplayName,
        abbreviatedDisplayName
    ) { mutableIntStateOf(0) }
    var useAbbreviation by remember(
        fullDisplayName,
        abbreviatedDisplayName,
        availableWidthPx,
        style,
    ) {
        mutableStateOf(false)
    }

    Text(
        text = if (useAbbreviation && abbreviatedDisplayName != null) {
            abbreviatedDisplayName
        } else {
            fullDisplayName
        },
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .weight(1f)
            .alignByBaseline()
            .onSizeChanged { size ->
                if (availableWidthPx != size.width) {
                    availableWidthPx = size.width
                }
            },
        onTextLayout = { layoutResult ->
            if (!useAbbreviation &&
                abbreviatedDisplayName != null &&
                layoutResult.hasVisualOverflow
            ) {
                useAbbreviation = true
            }
        },
    )
}

@Composable
private fun calibrationResultSummaryFullDisplayName(
    resultSummary: CalibrationPanelResultSummary,
    hideReferenceRanges: Boolean,
): String {
    return when (resultSummary) {
        is CalibrationPanelResultSummary.Builtin -> {
            stringResource(calibrationAnalyteFullNameRes(resultSummary.analyteKey)) +
                    if (hideReferenceRanges) {
                        ""
                    } else {
                        calibrationResultSummaryRangeStatusSuffix(resultSummary.rangeStatus)
                    }
        }

        is CalibrationPanelResultSummary.Custom -> resultSummary.name
    }
}

private fun calibrationResultSummaryAbbreviatedDisplayName(
    resultSummary: CalibrationPanelResultSummary,
    hideReferenceRanges: Boolean,
): String? {
    return when (resultSummary) {
        is CalibrationPanelResultSummary.Builtin -> {
            calibrationAnalyteLabel(resultSummary.analyteKey) +
                    if (hideReferenceRanges) {
                        ""
                    } else {
                        calibrationResultSummaryRangeStatusSuffix(resultSummary.rangeStatus)
                    }
        }

        is CalibrationPanelResultSummary.Custom -> {
            resultSummary.abbreviation.takeUnless { it == resultSummary.name }
        }
    }
}

private fun calibrationResultSummaryRangeStatusSuffix(
    rangeStatus: CalibrationRangeStatus?,
): String {
    return when (rangeStatus) {
        CalibrationRangeStatus.ABOVE -> " ↑"
        CalibrationRangeStatus.BELOW -> " ↓"
        else -> ""
    }
}

@Composable
private fun CalibrationPanelMetadataRow(
    elapsedDose: CalibrationPanelElapsedDose?,
    remainingResultCount: Int,
    hasNotes: Boolean,
    isCrossZone: Boolean = false,
) {
    if (elapsedDose == null &&
        remainingResultCount <= 0 &&
        !hasNotes &&
        !isCrossZone
    ) {
        return
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        elapsedDose?.let { dose ->
            val prefix = calibrationAnalyteLabel(dose.analyteKey)
            val elapsedLabel =
                "$prefix +${calibrationElapsedDurationLabel(dose.elapsedMillis).replace(" ", "")}"

            HrtPill(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                size = HrtPillSize.Small,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 1.dp),
            ) {
                Text(
                    text = elapsedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                )
            }
        }
        if (remainingResultCount > 0) {
            val extraEntriesLabel = pluralStringResource(
                R.plurals.settings_calibration_extra_entries,
                remainingResultCount,
                remainingResultCount,
            )
            HrtPill(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                size = HrtPillSize.Small,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 1.dp),
            ) {
                Text(
                    text = extraEntriesLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (hasNotes) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                contentDescription = stringResource(R.string.settings_calibration_notes_label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        if (isCrossZone) {
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = stringResource(R.string.cross_timezone_entry_indicator),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

internal sealed interface CalibrationPanelResultSummary {
    val value: String
    val unit: String

    data class Builtin(
        val analyteKey: BloodAnalyteKey,
        override val value: String,
        override val unit: String,
        val rangeStatus: CalibrationRangeStatus? = null,
    ) : CalibrationPanelResultSummary

    data class Custom(
        val name: String,
        val abbreviation: String,
        override val value: String,
        override val unit: String,
    ) : CalibrationPanelResultSummary
}

internal data class CalibrationPanelValueSummary(
    val mainResultSummary: CalibrationPanelResultSummary?,
    val secondaryResultSummary: CalibrationPanelResultSummary?,
    val remainingResultCount: Int,
)

internal fun formatCalibrationPanelValueSummary(
    panel: BloodTestPanel,
    settingsState: SettingsState = SettingsState(),
): CalibrationPanelValueSummary {
    val orderedResults = panel.results.sortedBy(BloodTestResult::displayOrder)
    // Estradiol and testosterone, the mode's own hormone first.
    val hormoneResults = defaultCalibrationAnalytesFor(settingsState.hrtMode).mapNotNull { analyteKey ->
        orderedResults.firstOrNull { result ->
            (result.analyte as? BloodTestResultAnalyte.Builtin)?.key == analyteKey
        }
    }
    val mainResult = hormoneResults.firstOrNull() ?: orderedResults.firstOrNull()
    val additionalResult = hormoneResults.getOrNull(1)

    val displayedResultUuids = listOfNotNull(
        mainResult?.uuid,
        additionalResult?.uuid,
    ).toSet()

    return CalibrationPanelValueSummary(
        mainResultSummary = mainResult?.let { result ->
            formatCalibrationResultSummary(result, settingsState)
        },
        secondaryResultSummary = additionalResult?.let { result ->
            formatCalibrationResultSummary(result, settingsState)
        },
        remainingResultCount = orderedResults.count { result -> result.uuid !in displayedResultUuids },
    )
}

private fun formatCalibrationResultSummary(
    result: BloodTestResult,
    settingsState: SettingsState,
): CalibrationPanelResultSummary {
    return when (val analyte = result.analyte) {
        is BloodTestResultAnalyte.Builtin -> {
            formatCalibrationBuiltinResultSummary(
                result = result,
                analyteKey = analyte.key,
                preferredUnit = defaultCalibrationUnitFor(analyte.key, settingsState),
                hrtMode = settingsState.hrtMode,
                hideReferenceRanges = settingsState.hideReferenceRanges,
            )
        }

        is BloodTestResultAnalyte.Custom -> {
            CalibrationPanelResultSummary.Custom(
                name = analyte.name,
                abbreviation = analyte.abbreviation,
                value = formatCalibrationNumericValue(result.value),
                unit = formatCalibrationUnitLabel(result.unitSnapshot),
            )
        }
    }
}

internal fun calibrationAnalyteLabel(analyteKey: BloodAnalyteKey): String {
    return analyteKey.storageValue.uppercase()
}

internal fun calibrationAnalyteFullNameRes(analyteKey: BloodAnalyteKey): Int {
    return when (analyteKey) {
        BloodAnalyteKey.E2 -> R.string.medication_category_estradiol
        BloodAnalyteKey.T -> R.string.medication_category_testosterone
        BloodAnalyteKey.PROG -> R.string.settings_calibration_analyte_prog
        BloodAnalyteKey.PRL -> R.string.settings_calibration_analyte_prl
        BloodAnalyteKey.FSH -> R.string.settings_calibration_analyte_fsh
        BloodAnalyteKey.LH -> R.string.settings_calibration_analyte_lh
    }
}

internal fun formatCalibrationBuiltinResultSummary(
    result: BloodTestResult,
    analyteKey: BloodAnalyteKey,
    preferredUnit: BloodUnitKey = BloodTestCatalog.canonicalUnitFor(analyteKey),
    hrtMode: HrtMode = HrtMode.FEMINIZING,
    // With the ranges hidden there is no target or badge to agree with: plain rounding.
    hideReferenceRanges: Boolean = false,
): CalibrationPanelResultSummary.Builtin {
    val storedUnit = BloodUnitKey.fromStorageValue(result.unitSnapshot)
    val displayValue = if (storedUnit == preferredUnit) {
        result.value
    } else {
        BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = result.canonicalValue,
            unit = preferredUnit,
        )
    }
    val target = canonicalTarget(analyteKey, hrtMode)
    val rangeStatus = calibrationRangeStatusForCanonical(
        analyteKey = analyteKey,
        canonicalValue = result.canonicalValue,
        hrtMode = hrtMode,
    )
    val valueText = if (storedUnit == preferredUnit) {
        formatCalibrationNumericValue(displayValue)
    } else {
        formatCalibrationConvertedValueForTarget(
            analyteKey = analyteKey,
            displayValue = displayValue,
            preferredUnit = preferredUnit,
            target = target.takeUnless { hideReferenceRanges },
            rangeStatus = rangeStatus,
        )
    }
    return CalibrationPanelResultSummary.Builtin(
        analyteKey = analyteKey,
        value = valueText,
        unit = calibrationUnitLabel(preferredUnit),
        rangeStatus = rangeStatus,
    )
}

private fun formatCalibrationConvertedValueForTarget(
    analyteKey: BloodAnalyteKey,
    displayValue: Double,
    preferredUnit: BloodUnitKey,
    target: HormoneCanonicalTarget?,
    rangeStatus: CalibrationRangeStatus?,
): String {
    val hormone = if (analyteKey == BloodAnalyteKey.T) PkHormone.TESTOSTERONE else PkHormone.ESTRADIOL
    val targetMin = (target as? HormoneCanonicalTarget.Range)?.let {
        BloodTestCatalog.fromCanonical(analyteKey, it.low, preferredUnit)
    }
    val targetMax = when (target) {
        is HormoneCanonicalTarget.Range -> BloodTestCatalog.fromCanonical(analyteKey, target.high, preferredUnit)
        is HormoneCanonicalTarget.UpperBound -> BloodTestCatalog.fromCanonical(analyteKey, target.high, preferredUnit)
        null -> null
    }
    return formatCalibrationConvertedValueForRangeBadge(
        value = displayValue,
        preferredUnit = preferredUnit,
        hormone = hormone,
        targetMin = targetMin,
        targetMax = targetMax,
        rangeStatus = rangeStatus?.toHormoneRangeStatus(),
        isUpperBoundOnly = target is HormoneCanonicalTarget.UpperBound,
    )
}

private fun CalibrationRangeStatus.toHormoneRangeStatus(): HormoneRangeStatus = when (this) {
    CalibrationRangeStatus.BELOW -> HormoneRangeStatus.BELOW
    CalibrationRangeStatus.IN_RANGE -> HormoneRangeStatus.IN_RANGE
    CalibrationRangeStatus.ABOVE -> HormoneRangeStatus.ABOVE
}

internal fun calibrationRangeStatusForCanonical(
    analyteKey: BloodAnalyteKey,
    canonicalValue: Double,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
): CalibrationRangeStatus? {
    val target = canonicalTarget(analyteKey, hrtMode) ?: return null
    return when (target.classify(canonicalValue)) {
        HormoneRangeStatus.BELOW -> CalibrationRangeStatus.BELOW
        HormoneRangeStatus.IN_RANGE -> CalibrationRangeStatus.IN_RANGE
        HormoneRangeStatus.ABOVE -> CalibrationRangeStatus.ABOVE
    }
}

internal fun calibrationUnitLabelFor(
    analyteKey: BloodAnalyteKey,
    settingsState: SettingsState = SettingsState(),
): String {
    return formatCalibrationUnitLabel(
        defaultCalibrationUnitFor(analyteKey, settingsState).storageValue
    )
}


internal fun calibrationValueInPreferredUnitLabel(
    analyteKey: BloodAnalyteKey,
    valueText: String,
    unit: BloodUnitKey,
    preferredUnit: BloodUnitKey,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
    hideReferenceRanges: Boolean = false,
): String? {
    if (unit == preferredUnit) {
        return null
    }

    val parsedValue = parseCalibrationNumericInput(valueText) ?: return null
    val canonicalValue = BloodTestCatalog.toCanonical(
        analyteKey = analyteKey,
        value = parsedValue,
        unit = unit,
    )
    val preferredValue = BloodTestCatalog.fromCanonical(
        analyteKey = analyteKey,
        canonicalValue = canonicalValue,
        unit = preferredUnit,
    )
    val target = canonicalTarget(analyteKey, hrtMode)
    val rangeStatus = calibrationRangeStatusForCanonical(
        analyteKey = analyteKey,
        canonicalValue = canonicalValue,
        hrtMode = hrtMode,
    )
    val formatted = formatCalibrationConvertedValueForTarget(
        analyteKey = analyteKey,
        displayValue = preferredValue,
        preferredUnit = preferredUnit,
        target = target.takeUnless { hideReferenceRanges },
        rangeStatus = rangeStatus,
    )
    return "$formatted ${calibrationUnitLabel(preferredUnit)}"
}


@Composable
internal fun calibrationTargetLabel(
    analyteKey: BloodAnalyteKey,
    unit: BloodUnitKey,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
): String? {
    val target = canonicalTarget(analyteKey, hrtMode) ?: return null
    val unitLabel = formatCalibrationUnitLabel(unit.storageValue)
    return when (target) {
        is HormoneCanonicalTarget.Range -> stringResource(
            R.string.settings_calibration_target_range,
            formatCalibrationTargetValue(analyteKey, target.low, unit),
            formatCalibrationTargetValue(analyteKey, target.high, unit),
            unitLabel,
        )

        is HormoneCanonicalTarget.UpperBound -> stringResource(
            R.string.settings_calibration_target_upper,
            formatCalibrationTargetValue(analyteKey, target.high, unit),
            unitLabel,
        )
    }
}

@Composable
private fun calibrationHistoryTargetValueLabel(
    analyteKey: BloodAnalyteKey,
    unit: BloodUnitKey,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
): String? {
    val target = canonicalTarget(analyteKey, hrtMode) ?: return null
    val unitLabel = formatCalibrationUnitLabel(unit.storageValue)
    return when (target) {
        is HormoneCanonicalTarget.Range -> stringResource(
            R.string.settings_calibration_target_range_value,
            formatCalibrationTargetValue(analyteKey, target.low, unit),
            formatCalibrationTargetValue(analyteKey, target.high, unit),
            unitLabel,
        )

        is HormoneCanonicalTarget.UpperBound -> stringResource(
            R.string.settings_calibration_target_upper_value,
            formatCalibrationTargetValue(analyteKey, target.high, unit),
            unitLabel,
        )
    }
}

internal enum class CalibrationRangeStatus {
    BELOW,
    IN_RANGE,
    ABOVE,
}

internal fun calibrationRangeStatus(
    analyteKey: BloodAnalyteKey,
    valueText: String,
    unit: BloodUnitKey,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
): CalibrationRangeStatus? {
    val parsed = parseCalibrationNumericInput(valueText) ?: return null
    val canonical = BloodTestCatalog.toCanonical(
        analyteKey = analyteKey,
        value = parsed,
        unit = unit,
    )
    return calibrationRangeStatusForCanonical(
        analyteKey = analyteKey,
        canonicalValue = canonical,
        hrtMode = hrtMode,
    )
}

/** One end of a hormone's target, printed as Home prints it, preserving exact converted precision. */
internal fun formatCalibrationTargetValue(
    analyteKey: BloodAnalyteKey,
    canonicalValue: Double,
    unit: BloodUnitKey,
): String = formatTargetConcentrationValue(
    value = BloodTestCatalog.fromCanonical(analyteKey, canonicalValue, unit),
    displayUnit = unit,
    // Only estradiol and testosterone have a target.
    hormone = if (analyteKey == BloodAnalyteKey.T) PkHormone.TESTOSTERONE else PkHormone.ESTRADIOL,
)

@Composable
internal fun calibrationElapsedDurationLabel(durationMillis: Long): String {
    val clampedSeconds = Duration.ofMillis(durationMillis).seconds.coerceAtLeast(0)
    val totalMinutes = clampedSeconds / 60
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60

    return when {
        days > 0 -> stringResource(
            R.string.main_duration_days_hours,
            days,
            hours
        )

        hours > 0 -> stringResource(
            R.string.main_duration_hours_minutes,
            hours,
            minutes
        )

        else -> stringResource(
            R.string.main_duration_minutes,
            minutes.coerceAtLeast(1)
        )
    }
}

@Preview(name = "Calibration Page", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun CalibrationScreenPreview() {
    CalibrationScreenPreviewPage(uiState = previewCalibrationUiState())
}

@Preview(name = "Calibration Page · Loading", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun CalibrationScreenLoadingPreview() {
    CalibrationScreenPreviewPage(uiState = previewCalibrationUiState(isLoading = true))
}

@Preview(name = "Calibration Page · Empty", showBackground = true, widthDp = 420, heightDp = 920)
@Composable
private fun CalibrationScreenEmptyPreview() {
    CalibrationScreenPreviewPage(uiState = previewCalibrationUiState(panels = emptyList()))
}

@Preview(name = "Calibration Panel Row", showBackground = true, widthDp = 420)
@Composable
private fun CalibrationPanelRowPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationPanelRow(
            panel = previewCalibrationPanels().first(),
            settingsState = previewCalibrationSettingsState(),
            dateTimeFormatters = previewCalibrationPanelDateTimeFormatters(),
            index = 0,
            count = 1,
            onClick = { },
        )
    }
}

@Composable
private fun CalibrationScreenPreviewPage(uiState: CalibrationUiState) {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationScreenContent(
            uiState = uiState,
            pkCalibrationState = null,
            pkIntroSeen = true,
            onPkIntroSeen = { },
            onPkRetry = { },
            panelDateTimeFormatters = previewCalibrationPanelDateTimeFormatters(),
            monthFormatter = previewCalibrationMonthFormatter(),
            onNavigateBack = { },
            onDeleteAllCalibrationEntries = { },
            onDeleteAllCalibrationEntriesResultConsumed = { },
            onUnitsClick = { },
            onAddClick = { },
            onPanelClick = { },
        )
    }
}

private fun previewCalibrationUiState(
    panels: List<BloodTestPanel> = previewCalibrationPanels(),
    isLoading: Boolean = false,
): CalibrationUiState {
    return CalibrationUiState(
        panels = panels,
        settingsState = previewCalibrationSettingsState(),
        isLoading = isLoading,
    )
}

private fun previewCalibrationSettingsState(): SettingsState {
    return SettingsState(
        calibrationDefaultUnits = mapOf(
            BloodAnalyteKey.E2 to BloodUnitKey.PMOL_L,
            BloodAnalyteKey.T to BloodUnitKey.NMOL_L,
        ),
    )
}

private fun previewCalibrationPanelDateTimeFormatters(): CalibrationPanelDateTimeFormatters {
    return calibrationPanelDateTimeFormatters(Locale.ENGLISH, uses24HourFormat = false)
}

private fun previewCalibrationMonthFormatter(): LocalDateFormatter {
    return calibrationMonthHeaderFormatter(
        locale = Locale.ENGLISH,
        currentYear = 2026,
    )
}

private fun previewCalibrationPanels(): List<BloodTestPanel> {
    return listOf(
        BloodTestPanel(
            uuid = UUID.fromString("ccdb13af-4d25-48ef-b94e-bfe61f8fcb32"),
            collectedAt = Instant.parse("2026-04-24T00:30:00Z"),
            collectedAtTimeZoneId = "Asia/Tokyo",
            notes = "Trough draw before morning dose.",
            timeSinceLastEstradiolDoseMillis = Duration.ofHours(9).plusMinutes(30).toMillis(),
            timeSinceLastTestosteroneDoseMillis = null,
            results = listOf(
                BloodTestResult(
                    uuid = UUID.fromString("5bce6841-c2d5-4192-ba59-ab18e95fdb4a"),
                    createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                    displayOrder = 0,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.E2),
                    value = 559.5,
                    unitSnapshot = BloodUnitKey.PMOL_L.storageValue,
                    canonicalValue = 152.4,
                ),
                BloodTestResult(
                    uuid = UUID.fromString("d6cf4bf5-f47e-41a1-97ce-96f818e63888"),
                    createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                    displayOrder = 1,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.T),
                    value = 1.18,
                    unitSnapshot = BloodUnitKey.NMOL_L.storageValue,
                    canonicalValue = 34.0,
                ),
                BloodTestResult(
                    uuid = UUID.fromString("7848bc50-26c8-4c20-9cec-77f77b01a8a1"),
                    createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                    displayOrder = 2,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.PROG),
                    value = 0.7,
                    unitSnapshot = BloodUnitKey.NG_ML.storageValue,
                    canonicalValue = 0.7,
                ),
                BloodTestResult(
                    uuid = UUID.fromString("db408c1e-7c90-49bb-9401-5f45710c18de"),
                    createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                    displayOrder = 3,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.PRL),
                    value = 12.0,
                    unitSnapshot = BloodUnitKey.NG_ML.storageValue,
                    canonicalValue = 12.0,
                ),
                BloodTestResult(
                    uuid = UUID.fromString("69d65c65-f4ef-42c7-b173-5851d8484684"),
                    createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                    displayOrder = 4,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.FSH),
                    value = 4.2,
                    unitSnapshot = BloodUnitKey.MIU_ML.storageValue,
                    canonicalValue = 4.2,
                ),
                BloodTestResult(
                    uuid = UUID.fromString("323f8f0d-296e-47fb-b190-e32f8d5623d7"),
                    createdAt = Instant.parse("2026-04-24T00:30:00Z"),
                    displayOrder = 5,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.LH),
                    value = 3.1,
                    unitSnapshot = BloodUnitKey.MIU_ML.storageValue,
                    canonicalValue = 3.1,
                ),
            ),
            createdAt = Instant.parse("2026-04-24T00:30:00Z"),
            updatedAt = Instant.parse("2026-04-24T00:30:00Z"),
        ),
        BloodTestPanel(
            uuid = UUID.fromString("f791a95e-f0e0-495d-a1ce-0f41150eed2d"),
            collectedAt = Instant.parse("2026-04-12T22:15:00Z"),
            collectedAtTimeZoneId = "America/Los_Angeles",
            notes = null,
            timeSinceLastEstradiolDoseMillis = Duration.ofHours(26).toMillis(),
            timeSinceLastTestosteroneDoseMillis = null,
            results = listOf(
                BloodTestResult(
                    uuid = UUID.fromString("2c35207b-c771-4c11-b6f2-f35f485542cd"),
                    createdAt = Instant.parse("2026-04-12T22:15:00Z"),
                    displayOrder = 0,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.T),
                    value = 1.18,
                    unitSnapshot = BloodUnitKey.NMOL_L.storageValue,
                    canonicalValue = 34.0,
                ),
                BloodTestResult(
                    uuid = UUID.fromString("589a75db-98d9-4898-b637-45d378e2a2a8"),
                    createdAt = Instant.parse("2026-04-12T22:15:00Z"),
                    displayOrder = 1,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.PRL),
                    value = 10.4,
                    unitSnapshot = BloodUnitKey.NG_ML.storageValue,
                    canonicalValue = 10.4,
                ),
            ),
            createdAt = Instant.parse("2026-04-12T22:15:00Z"),
            updatedAt = Instant.parse("2026-04-12T22:15:00Z"),
        ),
        BloodTestPanel(
            uuid = UUID.fromString("47cdd45f-bf48-480b-a22b-6daee6ce271e"),
            collectedAt = Instant.parse("2026-03-26T01:45:00Z"),
            collectedAtTimeZoneId = "Europe/London",
            notes = null,
            timeSinceLastEstradiolDoseMillis = null,
            timeSinceLastTestosteroneDoseMillis = null,
            results = listOf(
                BloodTestResult(
                    uuid = UUID.fromString("6a251f0f-46ce-4cb1-8b0a-c04d7a392d76"),
                    createdAt = Instant.parse("2026-03-26T01:45:00Z"),
                    displayOrder = 0,
                    analyte = BloodTestResultAnalyte.Builtin(BloodAnalyteKey.E2),
                    value = 95.0,
                    unitSnapshot = BloodUnitKey.PG_ML.storageValue,
                    canonicalValue = 95.0,
                ),
            ),
            createdAt = Instant.parse("2026-03-26T01:45:00Z"),
            updatedAt = Instant.parse("2026-03-26T01:45:00Z"),
        )
    )
}
