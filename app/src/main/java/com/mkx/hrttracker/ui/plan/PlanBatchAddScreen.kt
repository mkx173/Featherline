package com.mkx.hrttracker.ui.plan

import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.DateRangePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.getSelectedEndDate
import androidx.compose.material3.getSelectedStartDate
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.reminder.rememberReminderCapabilityReconciler
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.FlipSlot
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.HazeDatePickerDialog
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.HrtSectionHeader
import com.mkx.hrttracker.ui.components.MedicationCard
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.datePickerSelectableDates
import com.mkx.hrttracker.ui.components.hrtSection
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.LocalDateFormatter
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.dateRangeLabelFormatter
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

@Composable
fun PlanBatchAddScreen(
    onNavigateBack: () -> Unit,
    onStockWarning: (PostLogStockWarning) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlanBatchAddViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    PlanBatchAddScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onGroupSelected = viewModel::selectGroup,
        onSelectionCleared = viewModel::clearSelection,
        onStartDateSelected = viewModel::updateStartDate,
        onEndDateSelected = viewModel::updateEndDate,
        onDeductStockChange = viewModel::setDeductStock,
        onSaveClick = viewModel::saveSelectedRange,
        onStockWarning = onStockWarning,
        onSavedStateConsumed = viewModel::consumeSavedState,
        onStockWarningConsumed = viewModel::consumePostLogStockWarning,
        onSaveResultConsumed = viewModel::onSaveResultConsumed,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlanBatchAddScreenContent(
    uiState: PlanBatchAddUiState,
    onNavigateBack: () -> Unit,
    onGroupSelected: (UUID) -> Unit,
    onSelectionCleared: () -> Unit,
    onStartDateSelected: (LocalDate) -> Unit,
    onEndDateSelected: (LocalDate) -> Unit,
    onDeductStockChange: (Boolean) -> Unit,
    onSaveClick: () -> Unit,
    onStockWarning: (PostLogStockWarning) -> Unit,
    onSavedStateConsumed: () -> Unit,
    onStockWarningConsumed: () -> Unit,
    onSaveResultConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appLocale = rememberAppLocale()
    val context = LocalContext.current
    val reminderCapabilityReconciler = rememberReminderCapabilityReconciler()
    val reminderCapabilityState by reminderCapabilityReconciler.state.collectAsStateWithLifecycle()
    val hasNotificationAccess = reminderCapabilityState.hasNotificationAccess
    val listState = rememberLazyListState()
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        lazyListState = listState,
        state = topAppBarState
    )
    val timeFormatter = rememberLocalizedShortTimeFormatter(appLocale)
    val dateFormatter = remember(appLocale, uiState.today) {
        dateLabelFormatter(appLocale, uiState.today)
    }
    val rangeDateFormatter = remember(
        appLocale,
        uiState.today,
        uiState.startDate,
        uiState.endDate,
    ) {
        dateRangeLabelFormatter(
            locale = appLocale,
            today = uiState.today,
            startDate = uiState.startDate,
            endDate = uiState.endDate,
        )
    }
    var isRangePickerVisible by remember {
        mutableStateOf(false)
    }
    var isConfirmationVisible by remember {
        mutableStateOf(false)
    }
    val saveFailureMessage = stringResource(R.string.plan_batch_add_failure)
    // Another writer can log the batch's doses between the preview and the save.
    val saveEmptyMessage = stringResource(R.string.group_schedule_backfill_records_empty)
    val savedEntryCount = uiState.savedEntryCount ?: 0
    val saveSuccessMessage = pluralStringResource(
        R.plurals.plan_batch_add_success,
        savedEntryCount,
        savedEntryCount,
    )
    val deductStockSupportingText = when (uiState.deductStockAvailability) {
        DeductStockAvailability.NO_GROUP ->
            stringResource(R.string.plan_batch_add_select_group_prompt)

        DeductStockAvailability.NONE_TRACKED ->
            stringResource(R.string.plan_batch_add_deduct_stock_none_tracked)

        DeductStockAvailability.NOT_STARTED ->
            stringResource(R.string.plan_batch_add_group_not_started)

        DeductStockAvailability.NO_CHANGES ->
            stringResource(R.string.plan_batch_add_select_group_no_available_medicines)

        DeductStockAvailability.AVAILABLE -> pluralStringResource(
            R.plurals.plan_batch_add_deduct_stock_change_count,
            uiState.stockPreviewItems.size,
            uiState.stockPreviewItems.size,
        )
    }
    val addStockSwitchEnabled = uiState.deductStockAvailability == DeductStockAvailability.AVAILABLE
    val shouldDeselectOnBack = uiState.selectedGroupUuid != null && !uiState.isSaving

    fun clearSelectionAndDismissDialogs() {
        isRangePickerVisible = false
        isConfirmationVisible = false
        onSelectionCleared()
    }

    BackHandler(enabled = shouldDeselectOnBack) {
        clearSelectionAndDismissDialogs()
    }

    LaunchedEffect(uiState.saveResult) {
        when (uiState.saveResult) {
            PlanBatchAddSaveResult.FAILURE -> {
                Toast.makeText(context, saveFailureMessage, Toast.LENGTH_SHORT).show()
                onSaveResultConsumed()
            }

            null -> Unit
        }
    }

    // Locks top-level navigation chrome while the batch save is being written
    // so a chrome tap can't navigate away mid-write.
    NavigationLockEffect(active = uiState.isSaving)

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            val warning = uiState.postLogStockWarning
            // When the save also raised a stock warning, dispatch the snackbar and
            // skip the toast so the two don't overlap at the bottom of the screen;
            // the snackbar alone already confirms the save landed. The warning rides
            // in retained UI state, so a config-change race can't drop it.
            if (warning != null) {
                onStockWarning(warning)
            } else {
                val message = if (savedEntryCount > 0) saveSuccessMessage else saveEmptyMessage
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
            onSavedStateConsumed()
            onStockWarningConsumed()
        }
    }

    if (isRangePickerVisible) {
        PlanBatchDateRangePickerDialog(
            startDate = uiState.startDate,
            endDate = uiState.endDate,
            today = uiState.today,
            onDateRangeSelected = { startDate, endDate ->
                onStartDateSelected(startDate)
                onEndDateSelected(endDate)
            },
            onDismiss = { isRangePickerVisible = false },
        )
    }

    if (isConfirmationVisible && uiState.selectedGroupUuid != null) {
        PlanBatchAddConfirmationDialog(
            groupName = uiState.selectedGroupName,
            startDate = uiState.startDate,
            endDate = uiState.endDate,
            entryCount = uiState.entryCount,
            manualEntryCount = uiState.manualEntryCount,
            dateFormatter = rangeDateFormatter,
            onDismiss = { isConfirmationVisible = false },
            onConfirm = {
                isConfirmationVisible = false
                onSaveClick()
            },
        )
    }

    val pageTitleText = stringResource(R.string.plan_batch_add_title)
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
                        FlipSlot(
                            flipped = shouldDeselectOnBack,
                            front = {
                                TopAppBarButton(onClick = onNavigateBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.navigate_back),
                                    )
                                }
                            },
                            back = {
                                TopAppBarButton(onClick = { clearSelectionAndDismissDialogs() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.history_cancel_selection),
                                    )
                                }
                            },
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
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
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp),
            ) {
                item(key = "page-title") {
                    PageTitle(text = pageTitleText, state = pageTitle)
                }
                hrtSection(
                    key = "group-section",
                    header = {
                        HrtSectionHeader(
                            text = stringResource(R.string.plan_batch_add_select_group),
                            topPadding = false,
                        )
                    },
                ) {
                    if (uiState.groups.isEmpty()) {
                        item("group-section-empty") {
                            SupportMessageListItem(
                                text = stringResource(R.string.plan_empty_state),
                                painter = painterResource(R.drawable.ic_info),
                            )
                        }
                    } else {
                        uiState.groups.forEach { group ->
                            item("group-${group.uuid}") {
                                RegimenGroupCard(
                                    group = group,
                                    remindersEnabled = uiState.remindersEnabled,
                                    hasNotificationAccess = hasNotificationAccess,
                                    appLocale = appLocale,
                                    dateFormatter = dateFormatter,
                                    timeFormatter = timeFormatter,
                                    upcomingOccurrences = uiState.nextOccurrencesByGroup[group.uuid].orEmpty(),
                                    onClick = { onGroupSelected(group.uuid) },
                                    selected = group.uuid == uiState.selectedGroupUuid,
                                    showNotificationIcon = false,
                                    showChevron = false,
                                    showUpcomingSection = false,
                                    firstDayOfWeek = uiState.firstDayOfWeek,
                                )
                            }
                        }
                    }
                }

                item(key = "stock-section") {
                    Spacer(modifier = Modifier.height(14.dp))
                    PlanBatchAddStockSection(
                        deductStock = uiState.deductStock,
                        supportingText = deductStockSupportingText,
                        groupColorKey = uiState.selectedGroupColorKey,
                        previewItems = uiState.stockPreviewItems,
                        onDeductStockChange = onDeductStockChange,
                        switchEnabled = addStockSwitchEnabled
                    )
                }

                item(key = "range-selector") {
                    Spacer(modifier = Modifier.height(14.dp))
                    PlanBatchAddRangeSelector(
                        startDate = uiState.startDate,
                        endDate = uiState.endDate,
                        entryCount = uiState.entryCount,
                        skippedEntryCount = uiState.skippedEntryCount,
                        canConfirm = uiState.canConfirm,
                        hasSelectedGroup = uiState.selectedGroupUuid != null,
                        selectedGroupStartsInFuture = uiState.selectedGroupStartsInFuture,
                        dateFormatter = rangeDateFormatter,
                        onDateRangeClick = { isRangePickerVisible = true },
                        onConfirmClick = { isConfirmationVisible = true },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanBatchAddRangeSelector(
    startDate: LocalDate,
    endDate: LocalDate,
    entryCount: Int,
    skippedEntryCount: Int,
    canConfirm: Boolean,
    hasSelectedGroup: Boolean,
    selectedGroupStartsInFuture: Boolean,
    dateFormatter: LocalDateFormatter,
    onDateRangeClick: () -> Unit,
    onConfirmClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rangeEnabled = hasSelectedGroup && !selectedGroupStartsInFuture
    // Drive the chevron fade from this stable scope rather than the row's
    // trailing slot: SegmentedListItem re-composes that slot as it toggles
    // `enabled`, which would defer the animation's first frame (a visible lag).
    val chevronTint by animateColorAsState(
        targetValue = if (rangeEnabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 75),
        label = "planBatchRangeChevron",
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap))
    ) {
        HrtSection(title = stringResource(R.string.plan_batch_add_range_title)) {
            item {
                PreferenceSegmentedListItem(
                    title = stringResource(R.string.plan_batch_add_date_range),
                    // The "select a group" / "not started" prompts ride on the
                    // range row's supporting line instead of a separate item.
                    supportingText = when {
                        !hasSelectedGroup ->
                            stringResource(R.string.plan_batch_add_select_group_prompt)

                        selectedGroupStartsInFuture ->
                            stringResource(R.string.plan_batch_add_group_not_started)

                        else -> stringResource(
                            R.string.plan_batch_add_date_range_value,
                            dateFormatter(startDate),
                            dateFormatter(endDate),
                        )
                    },
                    // Static (non-clickable) until a started group is selected.
                    // EditorSegmentedListItem keeps a null-onClick row the same
                    // height and full-color (no ripple), so only the chevron fades.
                    onClick = if (rangeEnabled) onDateRangeClick else null,
                    leadingContent = {
                        Icon(
                            painter = painterResource(R.drawable.ic_date_range),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingContent = {
                        // Same 75ms tween the regimen group card uses for its
                        // selection check; computed above so it isn't reset.
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = chevronTint,
                        )
                    },
                )
            }
            // One entry-summary row that animates in/out with the selection,
            // its text covering all cases (records to add, skipped-only, none).
            animatedItem(visible = rangeEnabled) {
                val liveMessage = if (entryCount > 0 || skippedEntryCount > 0) {
                    val entriesToAddLabel = if (entryCount > 0) {
                        pluralStringResource(
                            R.plurals.plan_batch_add_entries_to_add,
                            entryCount,
                            entryCount,
                        )
                    } else {
                        // entryCount == 0 but skippedEntryCount > 0 — the range
                        // already has matching records, nothing new can be added.
                        // Show a clearer "no new records" line beside the skipped chip.
                        stringResource(R.string.plan_batch_add_no_new_entries)
                    }
                    if (skippedEntryCount > 0) {
                        stringResource(
                            R.string.plan_batch_add_entries_to_add_with_skipped,
                            entriesToAddLabel,
                            pluralStringResource(
                                R.plurals.plan_batch_add_entries_skipped,
                                skippedEntryCount,
                                skippedEntryCount,
                            ),
                        )
                    } else {
                        entriesToAddLabel
                    }
                } else {
                    stringResource(R.string.plan_batch_add_no_entries)
                }
                // Latch the message while visible so the row keeps its text through
                // the exit collapse (entryCount drops to 0 on deselect) instead of
                // flashing "no records" as it shrinks.
                var latchedMessage by remember { mutableStateOf(liveMessage) }
                if (rangeEnabled) {
                    latchedMessage = liveMessage
                }
                SupportMessageListItem(
                    text = latchedMessage,
                    painter = painterResource(R.drawable.ic_data_info_alert),
                    leadingIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                    leadingIconSize = 24.dp,
                )
            }
        }

        HrtButton(
            text = stringResource(R.string.plan_batch_add_confirm_button),
            onClick = onConfirmClick,
            enabled = canConfirm,
            icon = ImageVector.vectorResource(R.drawable.ic_format_list_bulleted_add),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            iconModifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun PlanBatchAddStockSection(
    deductStock: Boolean,
    supportingText: String,
    groupColorKey: MedicationGroupColorKey?,
    previewItems: List<PlanBatchAddStockPreviewItem>,
    onDeductStockChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    switchEnabled: Boolean
) {
    // Keep the last non-empty preview set rendered so the cards can animate out
    // when the toggle turns off OR the group is deselected (which empties
    // previewItems) — visibility, not list membership, drives the animation.
    var retainedPreviewItems by remember {
        mutableStateOf(emptyList<PlanBatchAddStockPreviewItem>())
    }
    if (previewItems.isNotEmpty()) {
        retainedPreviewItems = previewItems
    }
    val previewVisible = deductStock && previewItems.isNotEmpty()

    HrtSection(
        title = stringResource(R.string.plan_batch_add_stock_title),
        modifier = modifier,
    ) {
        item {
            PreferenceSegmentedListItem(
                title = stringResource(R.string.plan_batch_add_deduct_stock),
                supportingText = supportingText,
                leadingContent = {
                    Icon(
                        painter = painterResource(R.drawable.ic_box_edit),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                onClick = if (switchEnabled) {
                    { onDeductStockChange(!deductStock) }
                } else null,
                trailingContent = {
                    Switch(
                        checked = deductStock,
                        onCheckedChange = onDeductStockChange,
                        enabled = switchEnabled
                    )
                },
            )
        }
        retainedPreviewItems.forEach { item ->
            animatedItem(visible = previewVisible) {
                key(item.key) {
                    MedicationCard(
                        medicine = item.medicine,
                        doseInstruction = item.doseInstruction,
                        applicationType = item.applicationType,
                        medicationCount = item.medicationCount,
                        groupColorKey = groupColorKey,
                        enabled = false,
                        embeddedContent = {
                            PlanBatchAddStockPreviewSubcard(
                                preparation = item.medicine.preparation,
                                category = item.medicine.category,
                                beforeStock = item.medicine.stock,
                                afterStock = item.afterStock,
                                stockState = item.stockState,
                                runway = item.runway,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanBatchDateRangePickerDialog(
    startDate: LocalDate,
    endDate: LocalDate,
    today: LocalDate,
    onDateRangeSelected: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    // Block future dates: batch-add only backfills occurrences up to now, so a
    // future end has nothing to add. Keyed on today so it stays correct if the
    // date rolls over while the screen is open.
    val selectableDates = remember(today) {
        datePickerSelectableDates(maximumDate = today)
    }
    val state = rememberDateRangePickerState(
        initialSelectedStartDate = startDate,
        initialSelectedEndDate = endDate,
        selectableDates = selectableDates,
    )

    HazeDatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.getSelectedStartDate() != null &&
                        state.getSelectedEndDate() != null,
                onClick = {
                    val selectedStartDate = state.getSelectedStartDate()
                    val selectedEndDate = state.getSelectedEndDate()
                    if (selectedStartDate != null && selectedEndDate != null) {
                        onDateRangeSelected(selectedStartDate, selectedEndDate)
                    }
                    onDismiss()
                }
            ) {
                Text(text = stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    ) {
        val dateFormatter = remember { DatePickerDefaults.dateFormatter() }
        val current = MaterialTheme.typography
        MaterialTheme(
            typography = current.copy(
                titleLarge = current.titleLarge.copy(
                    fontSize = 18.sp,
                )
            ),
        ) {
            DateRangePicker(
                state = state,
                modifier = Modifier.fillMaxWidth(),
                dateFormatter = dateFormatter,
                title = {
                    DateRangePickerDefaults.DateRangePickerTitle(
                        displayMode = state.displayMode,
                        modifier = Modifier.padding(PaddingValues(start = 16.dp, top = 16.dp)),
                        contentColor = DatePickerDefaults.colors().titleContentColor,
                    )
                },
                headline = {
                    AutoSizeDateRangeHeadline(
                        state = state,
                        dateFormatter = dateFormatter,
                        sampleYear = startDate.year,
                        contentColor = DatePickerDefaults.colors().headlineContentColor,
                    )
                }
            )
        }
    }
}

/**
 * The default DateRangePicker headline lays out the start/end dates in a Row whose inner Texts wrap
 * to a second line when the formatted range is wider than the header. To keep any range on one
 * line, we shrink the headline font (capped at the ambient style) so the widest possible range for
 * the locale's date format fits the measured header width — and since the size is derived from that
 * worst case, every range renders at the same non-wrapping size.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoSizeDateRangeHeadline(
    state: DateRangePickerState,
    dateFormatter: DatePickerFormatter,
    sampleYear: Int,
    contentColor: Color,
) {
    val baseStyle = LocalTextStyle.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales[0]

    BoxWithConstraints {
        // maxWidth is the headline slot's width; subtract our start padding plus a small margin
        // for the Row's delimiter/spacing that the single-string measurement below approximates.
        val availablePx = with(density) { (maxWidth - 16.dp - 8.dp).toPx() }
        val fontSize = remember(availablePx, baseStyle, dateFormatter, locale, sampleYear) {
            // Widest single date for this format: month names / 2-digit parts vary across months.
            val widestDate = (1..12)
                .mapNotNull { month ->
                    val millis = LocalDate.of(sampleYear, month, 28)
                        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                    dateFormatter.formatDate(millis, locale)
                }
                .maxByOrNull { measurer.measure(it, baseStyle).size.width }
                ?: ""
            val cap = baseStyle.fontSize.value
            val worstWidth = measurer.measure(
                text = "$widestDate - $widestDate",
                style = baseStyle.copy(fontSize = cap.sp),
                softWrap = false,
                maxLines = 1,
            ).size.width
            // Text width scales ~linearly with font size, so one measurement gives the fit factor.
            val fitted = if (worstWidth <= availablePx) cap else cap * availablePx / worstWidth
            fitted.coerceIn(12f, cap).sp // ponytail: 12sp floor, two dates always fit a picker width
        }

        ProvideTextStyle(baseStyle.copy(fontSize = fontSize)) {
            DateRangePickerDefaults.DateRangePickerHeadline(
                selectedStartDateMillis = state.selectedStartDateMillis,
                selectedEndDateMillis = state.selectedEndDateMillis,
                displayMode = state.displayMode,
                dateFormatter = dateFormatter,
                modifier = Modifier.padding(PaddingValues(start = 16.dp, bottom = 12.dp)),
                contentColor = contentColor,
            )
        }
    }
}

@Composable
private fun PlanBatchAddConfirmationDialog(
    groupName: String,
    startDate: LocalDate,
    endDate: LocalDate,
    entryCount: Int,
    manualEntryCount: Int,
    dateFormatter: LocalDateFormatter,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    HazeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.plan_batch_add_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = pluralStringResource(
                        R.plurals.plan_batch_add_confirm_message,
                        entryCount,
                        entryCount,
                        groupName,
                        dateFormatter(startDate),
                        dateFormatter(endDate),
                    )
                )
                if (manualEntryCount > 0) {
                    Text(
                        text = stringResource(R.string.plan_batch_add_manual_before_start_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
            ) {
                Text(text = stringResource(R.string.plan_batch_add_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
            ) {
                Text(text = stringResource(R.string.cancel))
            }
        }
    )
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun PlanBatchAddScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        PlanBatchAddScreenContent(
            uiState = PlanBatchAddUiState(
                isLoading = false,
                groups = buildPlanPreviewUiState().medicationGroups,
                today = buildPlanPreviewUiState().today,
                remindersEnabled = true,
                selectedGroupUuid = buildPlanPreviewUiState().medicationGroups.first().uuid,
                selectedGroupName = buildPlanPreviewUiState().medicationGroups.first().name,
                startDate = buildPlanPreviewUiState().medicationGroups.first().schedule.since,
                endDate = buildPlanPreviewUiState().today,
                nextOccurrencesByGroup = buildPlanPreviewUiState().nextOccurrencesByGroup,
            ),
            onNavigateBack = { },
            onGroupSelected = { },
            onSelectionCleared = { },
            onStartDateSelected = { },
            onEndDateSelected = { },
            onDeductStockChange = { },
            onSaveClick = { },
            onStockWarning = { },
            onSavedStateConsumed = { },
            onStockWarningConsumed = { },
            onSaveResultConsumed = { },
        )
    }
}

@Preview(
    name = "Batch Add Date Range Picker",
    showBackground = true,
    widthDp = 420,
    heightDp = 900
)
@Composable
private fun PlanBatchDateRangePickerDialogPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        PlanBatchDateRangePickerDialog(
            startDate = LocalDate.of(2026, 4, 20),
            endDate = LocalDate.of(2026, 4, 26),
            today = LocalDate.of(2026, 4, 26),
            onDateRangeSelected = { _, _ -> },
            onDismiss = { },
        )
    }
}
