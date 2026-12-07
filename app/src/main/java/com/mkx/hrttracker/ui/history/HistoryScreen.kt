package com.mkx.hrttracker.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.animateColorAsState
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlipToBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kizitonwose.calendar.compose.CalendarLayoutInfo
import com.kizitonwose.calendar.compose.CalendarState
import com.kizitonwose.calendar.compose.HorizontalCalendar
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.CalendarDay
import com.kizitonwose.calendar.core.CalendarMonth
import com.kizitonwose.calendar.core.DayPosition
import com.kizitonwose.calendar.core.OutDateStyle
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.dayBoundary
import com.mkx.hrttracker.model.medication.isArchived
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.FlipSlot
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenu
import com.mkx.hrttracker.ui.components.HrtDropdownMenuItem
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.HrtPill
import com.mkx.hrttracker.ui.components.HrtPillSize
import com.mkx.hrttracker.ui.components.LocalAppContentBottomInset
import com.mkx.hrttracker.ui.components.MedicationCard
import com.mkx.hrttracker.ui.components.MedicationCardMissingGroupColorTreatment
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.SelectionFabScrollState
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.components.updateSelectionFabScrollState
import com.mkx.hrttracker.ui.plan.PlanCalendarDayStatus
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.calendarMonthTitleFormatter
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.historyEntryGroupDateFormatter
import com.mkx.hrttracker.util.historyMonthLabelFormatter
import com.mkx.hrttracker.util.isCrossZone
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import com.mkx.hrttracker.util.appliedAtAsLocalDateTime
import com.mkx.hrttracker.util.MedicationDayTimeLabel
import com.mkx.hrttracker.util.isPastMidnight
import com.mkx.hrttracker.util.medicationDayTimeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID

private const val HistoryCalendarNavigationSettleTimeoutMillis = 500L
private val HistorySelectionFabHideScrollThreshold = 48.dp
private val HistorySelectionFabShowScrollThreshold = 24.dp

@DrawableRes
internal fun historyEntryIndicatorIconRes(entry: MedicationLogEntry): Int? = when {
    entry.importSourceApp != null -> R.drawable.ic_download
    entry.sourceGroupUuid == null -> R.drawable.ic_edit_square
    else -> null
}

internal val HistoryEntryRowIndicatorSlotSize = 14.dp
internal val HistoryEntryCrossZoneIndicatorGlyphSize = 13.dp

internal fun historyEntryRowIndicatorGlyphSize(@DrawableRes iconDrawableRes: Int): Dp =
    when (iconDrawableRes) {
        R.drawable.ic_download -> 13.dp
        R.drawable.ic_edit_square -> 13.dp

        else -> HistoryEntryRowIndicatorSlotSize
    }

@StringRes
private fun historyEntryIndicatorContentDescriptionRes(entry: MedicationLogEntry): Int? = when {
    entry.importSourceApp != null -> R.string.external_tracker_record_indicator
    entry.sourceGroupUuid == null -> R.string.plan_entry_label_manual
    else -> null
}

@Composable
private fun HistoryEntryRowIndicatorIcon(
    @DrawableRes iconDrawableRes: Int,
    @StringRes contentDescriptionRes: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(HistoryEntryRowIndicatorSlotSize),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconDrawableRes),
            contentDescription = stringResource(contentDescriptionRes),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(historyEntryRowIndicatorGlyphSize(iconDrawableRes)),
        )
    }
}

@Composable
private fun HistoryEntryCrossZoneIndicatorIcon(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(HistoryEntryRowIndicatorSlotSize),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Public,
            contentDescription = stringResource(R.string.cross_timezone_entry_indicator),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(HistoryEntryCrossZoneIndicatorGlyphSize),
        )
    }
}

@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    onEntryClick: (Set<UUID>) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    viewModel: HistoryViewModel = hiltViewModel(
        viewModelStoreOwner = LocalActivity.current as ComponentActivity
    )
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Hold the navigation lock while a bulk delete runs. The confirm dialog
    // closes before the delete + reminder reschedule do, so without this a back
    // press or chrome tap would cancel viewModelScope mid-write, leaving entries
    // half-deleted and reminders inconsistent.
    NavigationLockEffect(
        active = uiState.isDeletingSelectedEntries || uiState.isDeletingAllEntries,
    )

    // Reset the calendar only when this back-stack entry is popped. A bottom-tab
    // switch saves the entry (saveState/restoreState), which disposes the
    // composable but keeps the entry's ViewModelStore, so a dispose-time reset
    // would also wipe the selection the user comes back to. An entry-scoped
    // ViewModel is cleared on pop and kept on save, which is exactly the split.
    viewModel<HistoryEntryScope> {
        HistoryEntryScope(onPopped = viewModel::resetCalendarViewport)
    }

    HistoryScreenContent(
        uiState = uiState,
        onEntryClick = { entry ->
            when (historyEntryTapAction(uiState.selectedEntryIds)) {
                HistoryEntryTapAction.OPEN_EDITOR -> onEntryClick(setOf(entry.uuid))
                HistoryEntryTapAction.TOGGLE_SELECTION -> {
                    viewModel.toggleEntrySelection(entry.uuid)
                }
            }
        },
        onEntryLongClick = { entry ->
            viewModel.toggleEntrySelection(entry.uuid)
        },
        onDayClick = viewModel::toggleSelectedDate,
        onDeleteSelectedClick = viewModel::showDeleteConfirmation,
        onCancelEntrySelectionClick = viewModel::clearEntrySelection,
        onSelectAllEntriesClick = viewModel::selectEntries,
        onReverseEntrySelectionClick = viewModel::reverseEntrySelection,
        onDeleteDismiss = viewModel::dismissDeleteConfirmation,
        onDeleteConfirm = viewModel::deleteSelectedEntries,
        onDeleteAllClick = viewModel::deleteAllEntries,
        onDeleteSelectedResultConsumed = viewModel::consumeDeleteSelectedEntriesResult,
        onDeleteAllResultConsumed = viewModel::consumeDeleteAllEntriesResult,
        onDisplayedMonthChange = { month, clearSelection ->
            viewModel.setDisplayedMonth(month, clearSelection)
        },
        onNavigateBack = onNavigateBack,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryScreenContent(
    modifier: Modifier = Modifier,
    uiState: HistoryUiState,
    onEntryClick: (MedicationLogEntry) -> Unit,
    onEntryLongClick: (MedicationLogEntry) -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onDeleteSelectedClick: () -> Unit,
    onCancelEntrySelectionClick: () -> Unit,
    onSelectAllEntriesClick: (Set<UUID>) -> Unit,
    onReverseEntrySelectionClick: (Set<UUID>) -> Unit,
    onDeleteDismiss: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteAllClick: () -> Unit,
    onDeleteSelectedResultConsumed: () -> Unit,
    onDeleteAllResultConsumed: () -> Unit,
    onDisplayedMonthChange: (YearMonth, Boolean) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
) {
    val appLocale = rememberAppLocale()
    val context = LocalContext.current
    val density = LocalDensity.current
    val today = uiState.today
    val dateFormatter = remember(appLocale, today) {
        dateLabelFormatter(appLocale, today)
    }
    val timeFormatter = rememberLocalizedShortTimeFormatter(appLocale)
    val monthLabelFormatter = remember(appLocale) {
        historyMonthLabelFormatter(appLocale)
    }
    val listState = rememberLazyListState()
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        lazyListState = listState,
        state = topAppBarState
    )
    // Only the visibility flag lives in compose state: the scroll accumulators change on
    // every scrolled frame and would recompose the FAB slot per frame if published.
    var isSelectionFabVisible by remember { mutableStateOf(true) }
    val selectionFabHideScrollThresholdPx = with(density) {
        HistorySelectionFabHideScrollThreshold.roundToPx()
    }
    val selectionFabShowScrollThresholdPx = with(density) {
        HistorySelectionFabShowScrollThreshold.roundToPx()
    }
    val calendarState = key(
        uiState.calendarStartMonth,
        uiState.calendarEndMonth,
        uiState.calendarFirstDayOfWeek
    ) {
        // rememberCalendarState keeps its initial bounds, so recreate it when the available
        // month range expands or contracts after the underlying history data changes. Keep the
        // first visible month stable inside that range; rememberCalendarState uses it as an input
        // and would otherwise recreate the calendar on every displayed-month update.
        val initialVisibleMonth = remember { uiState.displayedMonth }
        rememberCalendarState(
            startMonth = uiState.calendarStartMonth,
            endMonth = uiState.calendarEndMonth,
            firstVisibleMonth = initialVisibleMonth,
            firstDayOfWeek = uiState.calendarFirstDayOfWeek,
            outDateStyle = OutDateStyle.EndOfGrid
        )
    }
    val displayedMonth = rememberMostVisibleHistoryCalendarMonth(calendarState)
    val settledDisplayedMonth = rememberSettledHistoryCalendarMonth(calendarState)
    val visibleCalendarMonths = rememberVisibleHistoryCalendarMonths(calendarState)
    var calendarNavigationMonth by remember(calendarState) {
        mutableStateOf(displayedMonth.yearMonth)
    }
    val pendingSelectedDate = remember { mutableStateOf<LocalDate?>(null) }
    val pendingSelectionResetTargetMonth = remember { mutableStateOf<YearMonth?>(null) }
    val effectiveSelectedDate = remember(
        displayedMonth.yearMonth,
        pendingSelectedDate.value,
        pendingSelectionResetTargetMonth.value,
        uiState.selectedDate
    ) {
        resolveHistoryEffectiveSelectedDate(
            displayedMonth = displayedMonth.yearMonth,
            pendingSelectedDate = pendingSelectedDate.value,
            selectedDate = uiState.selectedDate,
            pendingSelectionResetTargetMonth = pendingSelectionResetTargetMonth.value
        )
    }
    var isActionMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var isDeleteAllConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    val calendarSelectedDate = remember(
        displayedMonth.yearMonth,
        pendingSelectedDate.value,
        pendingSelectionResetTargetMonth.value,
        uiState.selectedDate
    ) {
        resolveHistoryCalendarSelectedDate(
            displayedMonth = displayedMonth.yearMonth,
            pendingSelectedDate = pendingSelectedDate.value,
            selectedDate = uiState.selectedDate,
            pendingSelectionResetTargetMonth = pendingSelectionResetTargetMonth.value
        )
    }

    LaunchedEffect(settledDisplayedMonth.yearMonth, pendingSelectionResetTargetMonth.value) {
        onDisplayedMonthChange(
            settledDisplayedMonth.yearMonth,
            shouldClearHistorySelectionOnMonthChange(
                displayedMonth = settledDisplayedMonth.yearMonth,
                pendingSelectedDate = pendingSelectedDate.value,
                selectedDate = uiState.selectedDate,
                pendingSelectionResetTargetMonth = pendingSelectionResetTargetMonth.value
            )
        )
    }

    LaunchedEffect(
        settledDisplayedMonth.yearMonth,
        pendingSelectedDate.value,
        uiState.selectedDate
    ) {
        val pendingDate = pendingSelectedDate.value
        val shouldCommitPendingSelection = shouldCommitPendingHistorySelection(
            settledDisplayedMonth = settledDisplayedMonth.yearMonth,
            pendingSelectedDate = pendingDate,
            selectedDate = uiState.selectedDate,
        )
        if (shouldCommitPendingSelection) {
            onDayClick(pendingDate ?: return@LaunchedEffect)
        }
    }

    LaunchedEffect(
        settledDisplayedMonth.yearMonth,
        calendarNavigationMonth,
        pendingSelectedDate.value
    ) {
        val shouldClearPendingSelection = shouldClearPendingHistorySelection(
            settledDisplayedMonth = settledDisplayedMonth.yearMonth,
            navigationMonth = calendarNavigationMonth,
            pendingSelectedDate = pendingSelectedDate.value,
        )
        if (shouldClearPendingSelection) {
            pendingSelectedDate.value = null
        }
    }

    LaunchedEffect(uiState.selectedDate, pendingSelectedDate.value) {
        val pendingDate = pendingSelectedDate.value ?: return@LaunchedEffect
        if (uiState.selectedDate == pendingDate) {
            pendingSelectedDate.value = null
        }
    }

    LaunchedEffect(uiState.selectedDate, pendingSelectionResetTargetMonth.value) {
        if (uiState.selectedDate == null) {
            pendingSelectionResetTargetMonth.value = null
        }
    }

    LaunchedEffect(
        listState,
        uiState.isSelectionMode,
        selectionFabHideScrollThresholdPx,
        selectionFabShowScrollThresholdPx,
    ) {
        if (!uiState.isSelectionMode) {
            isSelectionFabVisible = true
            return@LaunchedEffect
        }

        var currentFabScrollState = SelectionFabScrollState(visible = true)
        isSelectionFabVisible = true
        var previousIndex = listState.firstVisibleItemIndex
        var previousOffset = listState.firstVisibleItemScrollOffset

        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                val visibleItems = listState.layoutInfo.visibleItemsInfo
                currentFabScrollState = updateSelectionFabScrollState(
                    state = currentFabScrollState,
                    previousIndex = previousIndex,
                    previousOffset = previousOffset,
                    index = index,
                    offset = offset,
                    estimatedItemSizePx = if (visibleItems.isEmpty()) {
                        0
                    } else {
                        visibleItems.sumOf { it.size } / visibleItems.size
                    },
                    hideThresholdPx = selectionFabHideScrollThresholdPx,
                    showThresholdPx = selectionFabShowScrollThresholdPx,
                )
                isSelectionFabVisible = currentFabScrollState.visible

                previousIndex = index
                previousOffset = offset
            }
    }

    val dayStateMonthRanges = remember(
        displayedMonth.yearMonth,
        visibleCalendarMonths,
        calendarNavigationMonth,
        uiState.calendarStartMonth,
        uiState.calendarEndMonth
    ) {
        historyCalendarDayStateMonthRanges(
            displayedMonth = displayedMonth.yearMonth,
            visibleMonths = visibleCalendarMonths + calendarNavigationMonth,
            calendarStartMonth = uiState.calendarStartMonth,
            calendarEndMonth = uiState.calendarEndMonth
        )
    }
    // Built off the main thread: with a few months of records this takes tens of milliseconds
    // per month, which held History's first frame for the whole push transition. The displayed
    // month comes first so it lands while the transition still hides the page, then the
    // preloaded neighbors; the previous states stay up until then.
    // Keyed on today, not now: only yesterday and today change minute to minute.
    val settledMonthDayStates by produceState(
        initialValue = emptyMap<LocalDate, HistoryCalendarDayUiState>(),
        uiState.calendarMedicationGroups,
        uiState.entries,
        dayStateMonthRanges,
        uiState.groupsByUuid,
        today,
    ) {
        val groups = uiState.calendarMedicationGroups
        val entries = uiState.entries
        val now = uiState.now
        val groupsByUuid = uiState.groupsByUuid
        val month = displayedMonth.yearMonth
        val ranges = dayStateMonthRanges
        val displayedMonthStates = withContext(Dispatchers.Default) {
            buildHistoryMonthDayStates(
                ranges = listOf(HistoryCalendarDayStateMonthRange(startMonth = month, endMonth = month)),
                groups = groups,
                entries = entries,
                now = now,
                groupsByUuid = groupsByUuid,
            )
        }
        value = value + displayedMonthStates
        // The neighbors around it, not the displayed month again.
        value = withContext(Dispatchers.Default) {
            buildHistoryMonthDayStates(
                ranges = ranges.flatMap { range -> range.without(month) },
                groups = groups,
                entries = entries,
                now = now,
                groupsByUuid = groupsByUuid,
            )
        } + displayedMonthStates
    }
    val monthDayStates = remember(
        settledMonthDayStates,
        uiState.calendarMedicationGroups,
        uiState.entries,
        uiState.groupsByUuid,
        uiState.now,
    ) {
        withHistoryLiveDayStates(
            dayStates = settledMonthDayStates,
            groups = uiState.calendarMedicationGroups,
            entries = uiState.entries,
            now = uiState.now,
            groupsByUuid = uiState.groupsByUuid,
        )
    }
    val recordDates = remember(uiState.entries, uiState.groupsByUuid) {
        historyRecordDates(uiState.entries, groupsByUuid = uiState.groupsByUuid)
    }
    val monthSummary = remember(uiState.entries, displayedMonth.yearMonth, monthDayStates, today, uiState.groupsByUuid) {
        buildHistoryMonthSummary(
            entries = uiState.entries,
            displayedMonth = displayedMonth.yearMonth,
            dayStates = monthDayStates,
            today = today,
            groupsByUuid = uiState.groupsByUuid,
        )
    }
    val visibleEntries =
        remember(uiState.entries, displayedMonth.yearMonth, effectiveSelectedDate, uiState.groupsByUuid) {
            buildHistoryVisibleEntries(
                entries = uiState.entries,
                displayedMonth = displayedMonth.yearMonth,
                selectedDate = effectiveSelectedDate,
                groupsByUuid = uiState.groupsByUuid,
            )
        }
    val contentStage by rememberHistoryContentStage()
    val groupedEntries = remember(visibleEntries, uiState.groupsByUuid) {
        groupHistoryEntriesByDate(visibleEntries, groupsByUuid = uiState.groupsByUuid)
    }
    val visibleEntryIds = remember(visibleEntries) {
        visibleEntries.mapTo(linkedSetOf()) { entry -> entry.uuid }
    }
    val selectedEntryCount = uiState.selectedEntryIds.size
    val canSelectAllVisibleEntries = remember(visibleEntryIds, uiState.selectedEntryIds) {
        visibleEntryIds.isNotEmpty() && visibleEntryIds.any { entryId ->
            entryId !in uiState.selectedEntryIds
        }
    }
    // The SELECTION face keeps rendering for ~110ms while the top app bar flips out.
    // Latch the in-selection values so the cleared selection can't change them mid-animation and blink.
    val selectAllEnabled = remember { mutableStateOf(canSelectAllVisibleEntries) }
    val displayedSelectedEntryCount = remember { mutableStateOf(selectedEntryCount) }
    if (uiState.isSelectionMode) {
        selectAllEnabled.value = canSelectAllVisibleEntries
        displayedSelectedEntryCount.value = selectedEntryCount
    }
    val groupColorsById = remember(uiState.medicationGroups) {
        uiState.medicationGroups.associate { group -> group.uuid to group.colorKey }
    }
    val archivedGroupUuids = remember(uiState.medicationGroups) {
        uiState.medicationGroups
            .filter(MedicationGroup::isArchived)
            .mapTo(mutableSetOf()) { group -> group.uuid }
    }
    val entryListTitle = if (effectiveSelectedDate != null) {
        stringResource(
            R.string.history_selected_day_records_title,
            dateFormatter(effectiveSelectedDate)
        )
    } else {
        stringResource(
            R.string.history_month_entries_title,
            displayedMonth.yearMonth.atDay(1).format(monthLabelFormatter)
        )
    }
    val deleteAllEntriesSuccessMessage =
        stringResource(R.string.history_delete_all_entries_success)
    val deleteAllEntriesFailureMessage =
        stringResource(R.string.history_delete_all_entries_failure)
    val deleteSelectedEntriesFailureMessage =
        stringResource(R.string.history_delete_selected_entries_failure)

    BackHandler(enabled = uiState.isSelectionMode) {
        onCancelEntrySelectionClick()
    }

    LaunchedEffect(uiState.deleteSelectedEntriesResult) {
        when (val result = uiState.deleteSelectedEntriesResult) {
            is HistoryDeleteSelectedEntriesResult.Success -> {
                Toast.makeText(
                    context,
                    context.resources.getQuantityString(
                        R.plurals.history_delete_selected_entries_success,
                        result.deletedEntryCount,
                        result.deletedEntryCount,
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                onDeleteSelectedResultConsumed()
            }

            HistoryDeleteSelectedEntriesResult.Failure -> {
                Toast.makeText(
                    context,
                    deleteSelectedEntriesFailureMessage,
                    Toast.LENGTH_SHORT
                ).show()
                onDeleteSelectedResultConsumed()
            }

            null -> Unit
        }
    }

    LaunchedEffect(uiState.deleteAllEntriesResult) {
        when (uiState.deleteAllEntriesResult) {
            HistoryDeleteAllEntriesResult.SUCCESS -> {
                Toast.makeText(
                    context,
                    deleteAllEntriesSuccessMessage,
                    Toast.LENGTH_SHORT
                ).show()
                onDeleteAllResultConsumed()
            }

            HistoryDeleteAllEntriesResult.FAILURE -> {
                Toast.makeText(
                    context,
                    deleteAllEntriesFailureMessage,
                    Toast.LENGTH_SHORT
                ).show()
                onDeleteAllResultConsumed()
            }

            null -> Unit
        }
    }

    if (uiState.isDeleteConfirmationVisible) {
        HazeAlertDialog(
            onDismissRequest = {
                if (!uiState.isDeletingSelectedEntries) {
                    onDeleteDismiss()
                }
            },
            title = { Text(text = stringResource(R.string.delete_entry_title)) },
            text = {
                Text(
                    text = pluralStringResource(
                        R.plurals.delete_entries_confirmation,
                        selectedEntryCount,
                        selectedEntryCount
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!uiState.isDeletingSelectedEntries) onDeleteConfirm()
                    },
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
                        if (!uiState.isDeletingSelectedEntries) onDeleteDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }

    if (isDeleteAllConfirmationVisible) {
        HazeAlertDialog(
            onDismissRequest = {
                if (!uiState.isDeletingAllEntries) {
                    isDeleteAllConfirmationVisible = false
                }
            },
            title = {
                Text(text = stringResource(R.string.history_delete_all_entries_title))
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.history_delete_all_entries_confirmation,
                            uiState.allEntryCount,
                            uiState.allEntryCount,
                        )
                    )
                    if (uiState.hiddenArchivedGroupRecordCount > 0) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.history_delete_all_entries_hidden_archived_warning,
                                uiState.hiddenArchivedGroupRecordCount,
                                uiState.hiddenArchivedGroupRecordCount,
                            ),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (uiState.isDeletingAllEntries) return@TextButton
                        isDeleteAllConfirmationVisible = false
                        onDeleteAllClick()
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
                        isDeleteAllConfirmationVisible = false
                    }
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        floatingActionButton = {
            FloatingActionButton(
                onClick = onDeleteSelectedClick,
                modifier = Modifier
                    // The page paints edge-to-edge behind the system navigation bar, so the
                    // Scaffold-positioned FAB must clear it by the same inset the body content
                    // uses. The padding must sit outside animateFloatingActionButton or it
                    // inflates the bounds the BottomEnd scale pivot is computed on.
                    .padding(bottom = LocalAppContentBottomInset.current)
                    .animateFloatingActionButton(
                        visible = uiState.isSelectionMode && isSelectionFabVisible,
                        alignment = Alignment.BottomEnd,
                    ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.delete_entries_fab)
                )
            }
        },
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, listState),
                title = {
                    FlipSlot(
                        flipped = uiState.isSelectionMode,
                        contentAlignment = Alignment.CenterStart,
                        front = {
                            val title = stringResource(R.string.tab_history)
                            Text(
                                text = title,
                            )
                        },
                        back = {
                            val title = pluralStringResource(
                                R.plurals.history_selected_entries_title,
                                displayedSelectedEntryCount.value,
                                displayedSelectedEntryCount.value,
                            )
                            Text(
                                text = title,
                            )
                        },
                    )
                },
                navigationIcon = {
                    FlipSlot(
                        flipped = uiState.isSelectionMode,
                        front = {
                            if (onNavigateBack != null) {
                                IconButton(onClick = onNavigateBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.navigate_back),
                                    )
                                }
                            }
                        },
                        back = {
                            IconButton(onClick = onCancelEntrySelectionClick) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.history_cancel_selection),
                                )
                            }
                        },
                    )
                },
                actions = {
                    FlipSlot(
                        flipped = uiState.isSelectionMode,
                        contentAlignment = Alignment.CenterEnd,
                        front = {
                            Box {
                                IconButton(onClick = { isActionMenuExpanded = true }) {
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
                                            text = stringResource(R.string.history_delete_all_entries),
                                            enabled = uiState.allEntryCount > 0 &&
                                                    !uiState.isDeletingAllEntries,
                                            onClick = {
                                                isDeleteAllConfirmationVisible = true
                                            },
                                        )
                                    ),
                                )
                            }
                        },
                        back = {
                            Row {
                                IconButton(
                                    enabled = selectAllEnabled.value,
                                    onClick = { onSelectAllEntriesClick(visibleEntryIds) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SelectAll,
                                        contentDescription = stringResource(R.string.history_select_all),
                                    )
                                }
                                IconButton(
                                    enabled = visibleEntryIds.isNotEmpty(),
                                    onClick = { onReverseEntrySelectionClick(visibleEntryIds) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FlipToBack,
                                        contentDescription = stringResource(R.string.history_reverse_selection),
                                    )
                                }
                            }
                        },
                    )
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingIndicator()
                }
                return@AppContentContainer
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = appContentPaddingValuesBehindTopAppBar(innerPadding),
            ) {
                item(
                    key = "history-summary",
                    contentType = "history-summary"
                ) {
                    HistoryMonthSummaryStrip(summary = monthSummary)
                }

                item(
                    key = "history-calendar",
                    contentType = "history-calendar"
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                        HistoryMonthCalendar(
                            calendarState = calendarState,
                            displayedMonth = displayedMonth.yearMonth,
                            settledDisplayedMonth = settledDisplayedMonth.yearMonth,
                            navigationStartMonth = uiState.calendarNavigationStartMonth,
                            navigationEndMonth = uiState.calendarNavigationEndMonth,
                            today = today,
                            firstDayOfWeek = uiState.calendarFirstDayOfWeek,
                            dayStates = monthDayStates,
                            recordDates = recordDates,
                            appLocale = appLocale,
                            selectedDate = calendarSelectedDate,
                            hasResettableSelection = uiState.selectedDate != null &&
                                    pendingSelectionResetTargetMonth.value == null,
                            onDayClick = { date ->
                                pendingSelectionResetTargetMonth.value = null
                                val selectedMonth = YearMonth.from(date)
                                if (selectedMonth == settledDisplayedMonth.yearMonth) {
                                    pendingSelectedDate.value = null
                                    onDayClick(date)
                                } else {
                                    calendarNavigationMonth = selectedMonth
                                    pendingSelectedDate.value = date
                                }
                            },
                            onSelectionReset = { targetMonth ->
                                pendingSelectedDate.value = null
                                if (uiState.selectedDate != null) {
                                    pendingSelectionResetTargetMonth.value = targetMonth
                                }
                            },
                            onDeferredDaySelectionRequested = {
                                pendingSelectionResetTargetMonth.value = null
                                pendingSelectedDate.value = it
                            },
                            onNavigationMonthChange = { calendarNavigationMonth = it },
                            composedWeekRows = contentStage,
                        )
                    }
                }

                item(
                    key = "history-entry-title",
                    contentType = "history-entry-title"
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                        Text(
                            text = entryListTitle.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                // The records list composes after the calendar grid: see rememberHistoryContentStage.
                if (contentStage <= HistoryCalendarWeekRowCount) return@LazyColumn

                if (visibleEntries.isEmpty()) {
                    item(
                        key = "empty-state",
                        contentType = "history-empty-state"
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                            HistoryEmptyStateCard(
                                text = stringResource(
                                    if (effectiveSelectedDate != null) {
                                        R.string.history_selected_day_empty_state
                                    } else if (uiState.entries.isEmpty()) {
                                        R.string.history_empty_state
                                    } else {
                                        R.string.history_month_empty_state
                                    }
                                ),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                } else {
                    groupedEntries.entries.forEachIndexed { groupIndex, (date, dateEntries) ->
                        item(
                            key = "header-$date",
                            contentType = "history-entry-header"
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                                HistoryEntryGroupHeader(
                                    date = date,
                                    today = today,
                                    dayStatus = historyCalendarIndicatorStatus(
                                        dayStatus = monthDayStates[date]?.status
                                            ?: PlanCalendarDayStatus.NONE,
                                        hasMissedDose = monthDayStates[date]?.hasMissedDose == true,
                                        hasRecord = dateEntries.isNotEmpty()
                                    ),
                                    hasMissedDose = monthDayStates[date]?.hasMissedDose == true,
                                    hasOffPlanRecord = monthDayStates[date]?.hasOffPlanRecord == true,
                                    countLabel = dateEntries.size.toString(),
                                    appLocale = appLocale
                                )
                            }
                        }

                        dateEntries.forEachIndexed { index, entry ->
                            item(
                                key = "entry-${entry.uuid}",
                                contentType = "history-entry"
                            ) {
                                Column {
                                    Spacer(
                                        modifier = Modifier.height(
                                            dimensionResource(
                                                if (index == 0) {
                                                    R.dimen.padding_xsmall
                                                } else {
                                                    R.dimen.list_segment_gap
                                                }
                                            )
                                        )
                                    )
                                    HistoryEntryCardItem(
                                        entry = entry,
                                        dayDate = date,
                                        dayBoundary = entry.dayBoundary(uiState.groupsByUuid),
                                        timeFormatter = timeFormatter,
                                        groupColorKey = entry.sourceGroupUuid?.let(groupColorsById::get),
                                        isFromArchivedGroup = entry.sourceGroupUuid != null &&
                                                entry.sourceGroupUuid in archivedGroupUuids,
                                        isSelected = entry.uuid in uiState.selectedEntryIds,
                                        isSelectionMode = uiState.isSelectionMode,
                                        index = index,
                                        count = dateEntries.size,
                                        onClick = { onEntryClick(entry) },
                                        onLongClick = { onEntryLongClick(entry) },
                                        onSelectionClick = { onEntryLongClick(entry) }
                                    )
                                    if (
                                        index == dateEntries.lastIndex &&
                                        groupIndex < groupedEntries.size - 1
                                    ) {
                                        Spacer(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (effectiveSelectedDate != null) {
                    item(
                        key = "clear-selection",
                        contentType = "history-clear-selection"
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                HrtFilledTonalButton(
                                    text = stringResource(R.string.history_clear_selection),
                                    onClick = {
                                        val selectedDate = uiState.selectedDate
                                        pendingSelectedDate.value = null
                                        pendingSelectionResetTargetMonth.value = null
                                        if (selectedDate != null) {
                                            onDayClick(selectedDate)
                                        }
                                    },
                                    icon = Icons.Rounded.Close,
                                    iconModifier = Modifier.size(
                                        ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)
                                    ),
                                    iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMonthSummaryStrip(
    summary: HistoryMonthSummary,
    modifier: Modifier = Modifier
) {
    val indicatorColors = historyIndicatorColors(
        scheduledMode = HistoryIndicatorColorMode.Emphasized,
        partialMode = HistoryIndicatorColorMode.Emphasized
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val countText = summary.logged.toString()
            val labelText = pluralStringResource(
                R.plurals.history_summary_logged_entries,
                summary.logged
            )
            Text(
                text = stringResource(
                    R.string.history_summary_logged_strip,
                    countText,
                    labelText
                ).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HistorySummaryInlineStat(
                value = summary.onTrack,
                color = indicatorColors.fulfilled,
                kind = HistorySummaryInlineStatKind.CHECK
            )
            if (summary.partial > 0) {
                HistorySummaryInlineStat(
                    value = summary.partial,
                    color = indicatorColors.partial,
                    kind = HistorySummaryInlineStatKind.PARTIAL
                )
            }
            if (summary.missed > 0) {
                HistorySummaryInlineStat(
                    value = summary.missed,
                    color = indicatorColors.scheduled,
                    kind = HistorySummaryInlineStatKind.MISSED
                )
            }
            if (summary.offPlan > 0) {
                HistorySummaryInlineStat(
                    value = summary.offPlan,
                    color = indicatorColors.unplanned,
                    kind = HistorySummaryInlineStatKind.OFFPLAN
                )
            }
        }
    }
}

@Composable
private fun HistorySummaryInlineStat(
    value: Int,
    color: Color,
    kind: HistorySummaryInlineStatKind,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HistorySummaryIndicatorGlyph(
            kind = kind,
            color = color,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private enum class HistorySummaryInlineStatKind {
    CHECK,
    PARTIAL,
    MISSED,
    OFFPLAN,
    NO_RECORD
}

@Composable
private fun HistorySummaryIndicatorGlyph(
    kind: HistorySummaryInlineStatKind,
    color: Color,
    modifier: Modifier = Modifier
) {
    val painter = when (kind) {
        HistorySummaryInlineStatKind.CHECK -> R.drawable.ic_check_circle
        HistorySummaryInlineStatKind.PARTIAL -> R.drawable.ic_contrast
        HistorySummaryInlineStatKind.MISSED -> R.drawable.ic_radio_button_unchecked
        HistorySummaryInlineStatKind.OFFPLAN -> R.drawable.ic_circle
        HistorySummaryInlineStatKind.NO_RECORD -> R.drawable.ic_remove
    }
    Icon(
        painter = painterResource(painter),
        contentDescription = null,
        tint = color,
        modifier = modifier
    )
}

@Composable
private fun HistoryMonthCalendar(
    calendarState: CalendarState,
    displayedMonth: YearMonth,
    settledDisplayedMonth: YearMonth,
    navigationStartMonth: YearMonth,
    navigationEndMonth: YearMonth,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    dayStates: Map<LocalDate, HistoryCalendarDayUiState>,
    recordDates: Set<LocalDate>,
    appLocale: Locale,
    selectedDate: LocalDate?,
    hasResettableSelection: Boolean,
    onDayClick: (LocalDate) -> Unit,
    onSelectionReset: (YearMonth) -> Unit,
    onDeferredDaySelectionRequested: (LocalDate) -> Unit,
    onNavigationMonthChange: (YearMonth) -> Unit,
    /** Week rows composed so far; later rows hold their space with placeholders. */
    composedWeekRows: Int,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var navigationTargetMonth by remember(calendarState) { mutableStateOf<YearMonth?>(null) }
    var navigationRequestId by remember(calendarState) { mutableIntStateOf(0) }
    var navigationJob by remember(calendarState) { mutableStateOf<Job?>(null) }
    val navigationMonth = navigationTargetMonth ?: displayedMonth
    var selectionFrom by remember(calendarState) { mutableStateOf<YearMonth?>(null) }
    var selectionTo by remember(calendarState) { mutableStateOf<YearMonth?>(null) }
    val selectionFade = remember(calendarState) { Animatable(1f) }
    val selectionFadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // How selected the strip shows a month (by ordinal): faded between two months while a
    // button moves the calendar, else from the calendar's position, so a swipe blends the two
    // months it is between.
    val selectionWeight: (Int) -> Float = { ordinal ->
        val to = selectionTo
        if (to != null && (selectionFade.isRunning || navigationTargetMonth != null)) {
            val t = selectionFade.value
            (if (ordinal == to.monthOrdinal()) t else 0f) +
                (if (ordinal == selectionFrom?.monthOrdinal()) 1f - t else 0f)
        } else {
            val position = calendarState.layoutInfo.fractionalMonthOrdinal()
                ?: displayedMonth.monthOrdinal().toFloat()
            (1f - abs(position - ordinal)).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(displayedMonth, navigationTargetMonth) {
        if (navigationTargetMonth == null) {
            onNavigationMonthChange(displayedMonth)
        }
    }

    suspend fun awaitNavigationSettled(targetMonth: YearMonth) {
        val visibleMonth = calendarState.layoutInfo.mostVisibleMonth()?.yearMonth
        if (visibleMonth == targetMonth) {
            return
        }

        withTimeoutOrNull(HistoryCalendarNavigationSettleTimeoutMillis) {
            snapshotFlow { calendarState.layoutInfo.mostVisibleMonth()?.yearMonth }
                .first { month -> month == targetMonth }
        }
    }

    suspend fun scrollToNavigationTarget(
        targetMonth: YearMonth,
        animate: Boolean,
    ) {
        if (animate) {
            calendarState.animateScrollToMonth(targetMonth)
        } else {
            calendarState.scrollToMonth(targetMonth)
        }

        if (calendarState.layoutInfo.mostVisibleMonth()?.yearMonth != targetMonth) {
            calendarState.scrollToMonth(targetMonth)
        }

        awaitNavigationSettled(targetMonth)
    }

    fun navigateToMonth(month: YearMonth, animate: Boolean) {
        val targetMonth = month.coerceIn(calendarState.startMonth, calendarState.endMonth)
        if (navigationTargetMonth == targetMonth && navigationJob?.isActive == true) {
            return
        }

        // The strip's selection fades from the month it shows to the target, past none between.
        selectionFrom = if (selectionFade.isRunning) selectionTo else navigationTargetMonth ?: displayedMonth
        selectionTo = targetMonth
        coroutineScope.launch {
            selectionFade.snapTo(0f)
            selectionFade.animateTo(1f, selectionFadeSpec)
        }

        navigationTargetMonth = targetMonth
        navigationRequestId += 1
        val requestId = navigationRequestId
        onNavigationMonthChange(targetMonth)

        if (navigationJob?.isActive == true) {
            navigationJob?.cancel()
        }

        navigationJob = coroutineScope.launch {
            try {
                scrollToNavigationTarget(
                    targetMonth = targetMonth,
                    animate = animate,
                )
            } finally {
                val superseded = navigationRequestId != requestId
                val shouldClearTarget = !superseded && navigationTargetMonth == targetMonth
                if (shouldClearTarget) {
                    navigationTargetMonth = null
                }
            }
        }
    }

    fun latestNavigationMonth(): YearMonth {
        return navigationTargetMonth
            ?: calendarState.layoutInfo.mostVisibleMonth()?.yearMonth
            ?: displayedMonth
    }

    fun animateToMonth(month: YearMonth) {
        navigateToMonth(month = month, animate = true)
    }

    fun jumpToMonth(month: YearMonth) {
        navigateToMonth(month = month, animate = false)
    }

    val dayHeight = historyCalendarDayHeight()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HistoryCalendarTitle(
                // Where the calendar is going, so a button that moves it shows its destination
                // at once rather than each month it passes.
                titleMonth = navigationMonth,
                selectionWeight = selectionWeight,
                currentMonth = YearMonth.from(today),
                calendarStartMonth = calendarState.startMonth,
                calendarEndMonth = calendarState.endMonth,
                appLocale = appLocale,
                canGoToPrevious = navigationMonth > navigationStartMonth,
                canGoToCurrent = canResetHistoryCalendar(
                    navigationMonth = navigationMonth,
                    currentMonth = YearMonth.from(today),
                    hasResettableSelection = hasResettableSelection,
                ),
                canGoToNext = navigationMonth < navigationEndMonth,
                onGoToPrevious = {
                    val baseMonth = latestNavigationMonth()
                    animateToMonth(baseMonth.minusMonths(1))
                },
                onGoToCurrent = {
                    val currentMonth = YearMonth.from(today)
                    val baseMonth = latestNavigationMonth()
                    onSelectionReset(currentMonth)
                    if (shouldAnimateHistoryCalendarReset(
                            navigationMonth = baseMonth,
                            currentMonth = currentMonth,
                        )
                    ) {
                        animateToMonth(currentMonth)
                    } else {
                        jumpToMonth(currentMonth)
                    }
                },
                onGoToMonth = { month ->
                    jumpToMonth(month)
                },
                onGoToNext = {
                    val baseMonth = latestNavigationMonth()
                    animateToMonth(baseMonth.plusMonths(1))
                }
            )
            HistoryMonthHeader(
                firstDayOfWeek = firstDayOfWeek,
                appLocale = appLocale
            )
            HorizontalCalendar(
                modifier = Modifier.fillMaxWidth(),
                state = calendarState,
                monthHeader = { _ -> },
                dayContent = { day ->
                    if (historyCalendarWeekRow(day, firstDayOfWeek) >= composedWeekRows) {
                        Spacer(Modifier.fillMaxWidth().height(dayHeight))
                        return@HorizontalCalendar
                    }
                    val dayState = dayStates[day.date] ?: HistoryCalendarDayUiState()
                    val hasRecord = day.date in recordDates
                    val targetMonth = historyCalendarDayClickTargetMonth(
                        position = day.position,
                        date = day.date
                    )
                    val isSettledMonthDate = day.position != DayPosition.MonthDate ||
                            YearMonth.from(day.date) == settledDisplayedMonth
                    HistoryCalendarDay(
                        day = day,
                        today = today,
                        dayStatus = dayState.status,
                        hasMissedDose = dayState.hasMissedDose,
                        hasOffPlanRecord = dayState.hasOffPlanRecord,
                        hasRecord = hasRecord,
                        isSelected = day.date == selectedDate &&
                                day.position == DayPosition.MonthDate,
                        isSelectable = canSelectHistoryCalendarDate(
                            date = day.date,
                            today = today,
                            hasRecord = hasRecord,
                            targetMonth = targetMonth,
                            calendarStartMonth = calendarState.startMonth,
                            calendarEndMonth = calendarState.endMonth
                        ) && isSettledMonthDate,
                        onClick = { date ->
                            if (targetMonth == null) {
                                onDayClick(date)
                            } else {
                                onDeferredDaySelectionRequested(date)
                                animateToMonth(targetMonth)
                            }
                        }
                    )
                }
            )
        }
        HistoryCalendarLegend()
    }
}

@Composable
private fun HistoryCalendarLegend(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            12.dp,
            Alignment.CenterHorizontally
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HistoryCalendarLegendItem(
            status = PlanCalendarDayStatus.FULFILLED,
            label = stringResource(R.string.history_summary_on_track),
        )
        HistoryCalendarLegendItem(
            status = PlanCalendarDayStatus.PARTIAL,
            label = stringResource(R.string.history_summary_partial),
        )
        HistoryCalendarLegendItem(
            status = PlanCalendarDayStatus.MISSED,
            label = stringResource(R.string.history_summary_missed),
        )
        HistoryCalendarLegendItem(
            status = PlanCalendarDayStatus.OFFPLAN,
            label = stringResource(R.string.history_legend_unplanned),
        )
    }
}

@Composable
private fun HistoryCalendarLegendItem(
    status: PlanCalendarDayStatus,
    label: String,
    modifier: Modifier = Modifier,
) {
    val indicatorColors = historyIndicatorColors(
        scheduledMode = HistoryIndicatorColorMode.Emphasized,
        partialMode = HistoryIndicatorColorMode.Emphasized
    )
    Row(
        modifier = modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HistoryStatusIndicator(
            status = status,
            colors = indicatorColors,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = dimensionResource(R.dimen.padding_xsmall))
        )
    }
}

@Composable
private fun HistoryMonthHeader(
    firstDayOfWeek: DayOfWeek,
    appLocale: Locale
) {
    val weekdayLabels = remember(firstDayOfWeek, appLocale) {
        historyDayOfWeekLabels(
            firstDayOfWeek = firstDayOfWeek,
            locale = appLocale
        )
    }

    Row(modifier = Modifier.fillMaxWidth()) {
        weekdayLabels.forEach { label ->
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HistoryCalendarTitle(
    titleMonth: YearMonth,
    /** How selected the strip shows a month, by ordinal; see [HistoryMonthStrip]. */
    selectionWeight: (Int) -> Float,
    currentMonth: YearMonth,
    calendarStartMonth: YearMonth,
    calendarEndMonth: YearMonth,
    appLocale: Locale,
    canGoToPrevious: Boolean,
    canGoToCurrent: Boolean,
    canGoToNext: Boolean,
    onGoToPrevious: () -> Unit,
    onGoToCurrent: () -> Unit,
    onGoToMonth: (YearMonth) -> Unit,
    onGoToNext: () -> Unit
) {
    var isMonthPickerVisible by remember { mutableStateOf(false) }
    // Counts the reset button's taps, so the open strip scrolls back to the current month.
    var resetRequests by remember { mutableIntStateOf(0) }
    val monthFormatter = remember(appLocale, currentMonth) {
        calendarMonthTitleFormatter(
            locale = appLocale,
            currentYear = currentMonth.year
        )
    }

    // The title opens a strip of months under this row, and the calendar follows its buttons.
    Column(modifier = Modifier.fillMaxWidth()) {
    Box(modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HistoryCalendarNavigationButton(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    enabled = canGoToPrevious,
                    contentDescription = stringResource(R.string.history_previous_month),
                    onClick = onGoToPrevious,
                    modifier = Modifier.offset(x = (-8).dp),
                    iconSize = 30.dp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HistoryCalendarNavigationButton(
                    painter = painterResource(R.drawable.ic_restart_alt),
                    enabled = canGoToCurrent,
                    contentDescription = stringResource(R.string.history_current_month),
                    onClick = {
                        onGoToCurrent()
                        resetRequests++
                    },
                    modifier = Modifier.offset(x = 8.dp),
                    iconSize = 22.dp
                )
                HistoryCalendarNavigationButton(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    enabled = canGoToNext,
                    contentDescription = stringResource(R.string.history_next_month),
                    onClick = onGoToNext,
                    modifier = Modifier.offset(x = 8.dp),
                    iconSize = 30.dp
                )
            }
        }

        val dateLabel = monthFormatter(titleMonth.atDay(1))
        val chevronRotation by animateFloatAsState(
            targetValue = if (isMonthPickerVisible) 180f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "historyMonthChevron",
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.Center)
                .clip(MaterialTheme.shapes.small)
                .combinedClickable(
                    onClickLabel = stringResource(R.string.history_select_month),
                    onClick = { isMonthPickerVisible = !isMonthPickerVisible }
                )
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp),
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(22.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
    AnimatedVisibility(
        visible = isMonthPickerVisible,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        HistoryMonthStrip(
            selectedMonth = titleMonth,
            selectionWeight = selectionWeight,
            currentMonth = currentMonth,
            calendarStartMonth = calendarStartMonth,
            calendarEndMonth = calendarEndMonth,
            appLocale = appLocale,
            resetRequests = resetRequests,
            onGoToMonth = onGoToMonth,
        )
    }
    }
}

private sealed interface HistoryMonthStripItem {
    data class Year(val year: Int, val isFirst: Boolean) : HistoryMonthStripItem
    data class Month(val month: YearMonth, val indexInYear: Int, val countInYear: Int) : HistoryMonthStripItem
}

/**
 * Every month the calendar reaches, in one row that scrolls sideways: each year's label, then its
 * months as one connected button group. A month's button goes to it; the row stays open and where
 * it is, so months can be tried one after another. It opens with the selected month near its
 * start, one item before it in view, and the reset button ([resetRequests]) scrolls it back to the
 * current month, centred if later months allow, else at the end. Each month shows itself as
 * selected as far as [selectionWeight] says, so a swipe of the calendar carries the selection.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryMonthStrip(
    selectedMonth: YearMonth,
    selectionWeight: (Int) -> Float,
    currentMonth: YearMonth,
    calendarStartMonth: YearMonth,
    calendarEndMonth: YearMonth,
    appLocale: Locale,
    resetRequests: Int,
    onGoToMonth: (YearMonth) -> Unit,
) {
    val items = remember(calendarStartMonth, calendarEndMonth) {
        val years = historyMonthPickerYearOptions(calendarStartMonth, calendarEndMonth)
        buildList {
            years.forEachIndexed { yearIndex, year ->
                val months = historyMonthPickerMonthOptions(year, calendarStartMonth, calendarEndMonth)
                if (months.isEmpty()) return@forEachIndexed
                add(HistoryMonthStripItem.Year(year, isFirst = yearIndex == 0))
                months.forEachIndexed { i, month ->
                    add(HistoryMonthStripItem.Month(YearMonth.of(year, month), i, months.size))
                }
            }
        }
    }
    val selectedIndex = items.indexOfFirst { it is HistoryMonthStripItem.Month && it.month == selectedMonth }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 1).coerceAtLeast(0))
    val currentIndex = items.indexOfFirst { it is HistoryMonthStripItem.Month && it.month == currentMonth }
    // The reset taps when the strip opens are already behind it.
    val resetsAtOpen = remember { resetRequests }
    LaunchedEffect(resetRequests) {
        if (resetRequests == resetsAtOpen || currentIndex < 0) return@LaunchedEffect
        val info = listState.layoutInfo
        // A month's width, from the button itself if on screen, else from one that is.
        val size = info.visibleItemsInfo.firstOrNull { it.index == currentIndex }?.size
            ?: info.visibleItemsInfo.filter { items[it.index] is HistoryMonthStripItem.Month }.maxOfOrNull { it.size }
            ?: 0
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        // One scroll, to where the month sits centred; the row stops at its end if it can't.
        listState.animateScrollToItem(currentIndex, scrollOffset = size / 2 - center)
    }
    // Read out with its year, as the title reads a month of another year.
    val fullLabel = remember(appLocale) { calendarMonthTitleFormatter(appLocale, currentYear = Int.MIN_VALUE) }
    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .selectableGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = items,
            key = { item ->
                when (item) {
                    is HistoryMonthStripItem.Year -> "year-${item.year}"
                    is HistoryMonthStripItem.Month -> item.month.toString()
                }
            },
        ) { item ->
            when (item) {
                is HistoryMonthStripItem.Year -> Text(
                    text = item.year.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = if (item.isFirst) 0.dp else 16.dp, end = 10.dp),
                )
                is HistoryMonthStripItem.Month -> HistoryMonthButton(
                    label = historyMonthPickerMonthLabel(item.month.monthValue, appLocale),
                    description = fullLabel(item.month.atDay(1)),
                    selected = item.month == selectedMonth,
                    selection = { selectionWeight(item.month.monthOrdinal()) },
                    roundStart = item.indexInYear == 0,
                    roundEnd = item.indexInYear == item.countInYear - 1,
                    onClick = { onGoToMonth(item.month) },
                    modifier = Modifier.padding(
                        start = if (item.indexInYear == 0) 0.dp else ButtonGroupDefaults.ConnectedSpaceBetween
                    ),
                )
            }
        }
    }
}

/**
 * A month in the strip: surfaceContainer, secondaryContainer when selected, and a connected
 * group's shape (round outer ends, 8 dp inner corners, 4 dp while pressed), blended toward the
 * selected look, round all over, by [selection], 0 to 1. Read only while drawing, so a swipe or a
 * fade redraws the buttons without recomposing them.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryMonthButton(
    label: String,
    description: String,
    selected: Boolean,
    selection: () -> Float,
    roundStart: Boolean,
    roundEnd: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    val selectedContainer = MaterialTheme.colorScheme.secondaryContainer
    val content = MaterialTheme.colorScheme.onSurface
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val press = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "historyMonthPress",
    )
    val density = LocalDensity.current
    val height = ButtonDefaults.MinHeight
    val full = with(density) { height.toPx() / 2 }
    val inner = with(density) { 8.dp.toPx() }
    val innerPressed = with(density) { 4.dp.toPx() }
    fun corner(round: Boolean, selection: Float, press: Float) =
        if (round) full else lerp(lerp(inner, innerPressed, press), full, selection)

    Box(
        modifier = modifier
            .height(height)
            .widthIn(min = 48.dp)
            .graphicsLayer {
                val weight = selection()
                val start = corner(roundStart, weight, press.value)
                val end = corner(roundEnd, weight, press.value)
                shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
                clip = true
            }
            .drawBehind { drawRect(lerp(container, selectedContainer, selection())) }
            .selectable(
                selected = selected,
                interactionSource = interactions,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics { contentDescription = description }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = { lerp(content, selectedContent, selection()) },
        )
    }
}

/** Months counted from year 0, so adjacent months are 1 apart across a year's end. */
private fun YearMonth.monthOrdinal(): Int = year * 12 + monthValue - 1

/**
 * The calendar's month as a fraction while a swipe is between two: the first visible month, plus
 * how far it has moved out of view.
 */
private fun CalendarLayoutInfo.fractionalMonthOrdinal(): Float? {
    val first = visibleMonthsInfo.firstOrNull() ?: return null
    if (first.size <= 0) return null
    return first.month.yearMonth.monthOrdinal() + (viewportStartOffset - first.offset).toFloat() / first.size
}

private fun historyMonthPickerMonthLabel(
    monthValue: Int,
    locale: Locale,
): String {
    return Month.of(monthValue).getDisplayName(TextStyle.SHORT_STANDALONE, locale)
}

@Composable
private fun HistoryCalendarNavigationButton(
    modifier: Modifier = Modifier,
    imageVector: ImageVector? = null,
    painter: Painter? = null,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    iconSize: Dp
) {
    val colors = IconButtonDefaults.iconButtonColors()
    val contentColor by animateColorAsState(
        targetValue = if (enabled) colors.contentColor else colors.disabledContentColor,
        label = "historyCalendarNavigationColor",
    )
    CompositionLocalProvider(
        LocalMinimumInteractiveComponentSize provides Dp.Unspecified
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            colors = colors.copy(
                contentColor = contentColor,
                disabledContentColor = contentColor,
            ),
        ) {
            if (painter != null) {
                Icon(
                    painter = painter,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(iconSize)
                )
            } else {
                Icon(
                    imageVector = checkNotNull(imageVector),
                    contentDescription = contentDescription,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }

}

@Composable
private fun HistoryCalendarDay(
    day: CalendarDay,
    today: LocalDate,
    dayStatus: PlanCalendarDayStatus,
    hasMissedDose: Boolean,
    hasOffPlanRecord: Boolean,
    hasRecord: Boolean,
    isSelected: Boolean,
    isSelectable: Boolean,
    onClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val dayAlpha = historyCalendarDayAlpha(
        position = day.position,
        isFuture = day.date.isAfter(today),
        isSelected = isSelected,
        isToday = day.date == today
    )
    val isToday = day.date == today
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isToday -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val indicatorStatus = historyCalendarIndicatorStatus(
        dayStatus = dayStatus,
        hasMissedDose = hasMissedDose,
        hasRecord = hasRecord
    )
    val showOffPlanBadge = historyShouldShowOffPlanBadge(
        status = indicatorStatus,
        hasOffPlanRecord = (!day.date.isAfter(today) || hasRecord) && hasOffPlanRecord
    )

    Box(
        modifier = modifier
            .testTag("history_calendar_day_${day.date}")
            .fillMaxWidth()
            .padding(2.dp)
            .alpha(dayAlpha)
            .clip(MaterialTheme.shapes.medium)
            .background(
                color = containerColor,
                shape = MaterialTheme.shapes.medium
            )
            .combinedClickable(
                enabled = isSelectable,
                onClick = { onClick(day.date) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        ) {
            Text(
                text = day.date.dayOfMonth.toString(),
                color = textColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )

            HistoryCalendarDayIndicator(
                hasMissedDose = hasMissedDose,
                isSelected = isSelected,
                dayStatus = indicatorStatus,
                showOffPlanBadge = showOffPlanBadge,
            )
        }
    }
}

internal fun historyCalendarDayAlpha(
    position: DayPosition,
    isFuture: Boolean,
    isSelected: Boolean,
    isToday: Boolean
): Float {
    return when {
        isSelected -> 1f
        position != DayPosition.MonthDate -> 0.56f
        isToday -> 1f
        isFuture -> 0.56f
        else -> 1f
    }
}

internal fun historyCalendarIndicatorStatus(
    dayStatus: PlanCalendarDayStatus,
    hasMissedDose: Boolean,
    hasRecord: Boolean
): PlanCalendarDayStatus {
    // A day with no dose past due yet, today included, is drawn the way a future day is.
    return when {
        hasMissedDose -> dayStatus
        !hasRecord -> PlanCalendarDayStatus.NONE
        // A planned dose is not missed before it is due, so the unplanned record is all
        // there is to show for that day.
        dayStatus == PlanCalendarDayStatus.MISSED -> PlanCalendarDayStatus.OFFPLAN
        else -> dayStatus
    }
}

// The height of a HistoryCalendarDay, for the placeholder of a day not composed yet: its label,
// measured the way the cell sets it so it holds at any font scale, plus 32 dp for the paddings
// (2 + 2 outside, 6 + 8 inside), the 2 dp gap and the 12 dp indicator.
@Composable
private fun historyCalendarDayHeight(): Dp {
    val textMeasurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    return remember(textMeasurer, style, density) {
        with(density) { textMeasurer.measure("30", style).size.height.toDp() } + 32.dp
    }
}

/** The row [day] sits in on its month's grid, counting from 0. */
internal fun historyCalendarWeekRow(day: CalendarDay, firstDayOfWeek: DayOfWeek): Int {
    val month = when (day.position) {
        DayPosition.InDate -> YearMonth.from(day.date).plusMonths(1)
        DayPosition.MonthDate -> YearMonth.from(day.date)
        DayPosition.OutDate -> YearMonth.from(day.date).minusMonths(1)
    }
    val gridStart = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    return (ChronoUnit.DAYS.between(gridStart, day.date) / 7).toInt()
}

// The month grid and the records list made History's first frame its slowest, so they compose
// over the frames after it, while a push transition still hides most of the page: one week row
// a frame, behind placeholders of the same height, then the list. Counts frames from 0 to one
// past the last row; previews, which run no effects, start with everything composed.
@Composable
private fun rememberHistoryContentStage(): State<Int> {
    val inspectionMode = LocalInspectionMode.current
    val stage = remember {
        mutableIntStateOf(if (inspectionMode) HistoryCalendarWeekRowCount + 1 else 0)
    }
    LaunchedEffect(Unit) {
        while (stage.intValue <= HistoryCalendarWeekRowCount) {
            withFrameNanos { }
            stage.intValue++
        }
    }
    return stage
}

// OutDateStyle.EndOfGrid always lays a month out in six rows.
private const val HistoryCalendarWeekRowCount = 6

internal fun historyCalendarDayClickTargetMonth(
    position: DayPosition,
    date: LocalDate
): YearMonth? {
    return if (position == DayPosition.MonthDate) {
        null
    } else {
        YearMonth.from(date)
    }
}

@Composable
private fun HistoryCalendarDayIndicator(
    hasMissedDose: Boolean,
    isSelected: Boolean,
    dayStatus: PlanCalendarDayStatus,
    showOffPlanBadge: Boolean,
) {
    val indicatorMode = historyIndicatorColorMode(hasMissedDose)
    val selectedColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        null
    }

    HistoryStatusIndicator(
        status = dayStatus,
        colors = historyIndicatorColors(
            scheduledMode = indicatorMode,
            partialMode = indicatorMode,
            selectedColor = selectedColor
        ),
        modifier = Modifier.size(12.dp),
        showOffPlanBadge = showOffPlanBadge
    )
}

@Composable
private fun HistoryStatusIndicator(
    status: PlanCalendarDayStatus,
    colors: HistoryIndicatorColors,
    modifier: Modifier = Modifier,
    showOffPlanBadge: Boolean = false,
) {
    Box(modifier = modifier) {
        HistoryPrimaryStatusIndicator(
            status = status,
            colors = colors,
            modifier = modifier
        )

        if (showOffPlanBadge) {
            Badge(
                containerColor = colors.unplanned,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(4.dp)
            )
        }
    }
}

@Composable
private fun HistoryPrimaryStatusIndicator(
    status: PlanCalendarDayStatus,
    colors: HistoryIndicatorColors,
    modifier: Modifier = Modifier,
) {
    when (status) {
        PlanCalendarDayStatus.NONE -> {
            HistorySummaryIndicatorGlyph(
                kind = HistorySummaryInlineStatKind.NO_RECORD,
                color = colors.neutral,
                modifier = modifier
            )
        }

        PlanCalendarDayStatus.OFFPLAN -> {
            HistorySummaryIndicatorGlyph(
                kind = HistorySummaryInlineStatKind.OFFPLAN,
                color = colors.unplanned,
                modifier = modifier
            )
        }

        PlanCalendarDayStatus.MISSED -> {
            HistorySummaryIndicatorGlyph(
                kind = HistorySummaryInlineStatKind.MISSED,
                color = colors.scheduled,
                modifier = modifier
            )
        }

        PlanCalendarDayStatus.PARTIAL -> {
            HistorySummaryIndicatorGlyph(
                kind = HistorySummaryInlineStatKind.PARTIAL,
                color = colors.partial,
                modifier = modifier
            )
        }

        PlanCalendarDayStatus.FULFILLED -> {
            HistorySummaryIndicatorGlyph(
                kind = HistorySummaryInlineStatKind.CHECK,
                color = colors.fulfilled,
                modifier = modifier
            )
        }
    }
}

@Composable
internal fun HistoryEntryGroupHeader(
    date: LocalDate,
    today: LocalDate,
    dayStatus: PlanCalendarDayStatus,
    hasMissedDose: Boolean,
    hasOffPlanRecord: Boolean,
    countLabel: String?,
    appLocale: Locale,
    modifier: Modifier = Modifier
) {
    val dateFormatter = remember(appLocale, today) {
        historyEntryGroupDateFormatter(appLocale, today)
    }
    val isToday = date == today
    val label = dateFormatter(date)
    val weekdayLabelShort = remember(date, appLocale) {
        date.dayOfWeek.getDisplayName(TextStyle.SHORT, appLocale)
    }
    val weekdayLabel = if (isToday) {
        "$weekdayLabelShort · ${stringResource(R.string.quick_add_group_planned_slot_today)}"
    } else {
        weekdayLabelShort
    }
    val weekdayDisplayLabel = weekdayLabel.uppercase()
    val showOffPlanBadge = historyShouldShowOffPlanBadge(
        status = dayStatus,
        hasOffPlanRecord = hasOffPlanRecord
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HrtPill(
            containerColor = if (isToday) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            size = HrtPillSize.Medium,
        ) {
            HistoryStatusIndicator(
                status = dayStatus,
                colors = historyIndicatorColors(
                    scheduledMode = historyIndicatorColorMode(hasMissedDose),
                    partialMode = historyIndicatorColorMode(hasMissedDose),
                    selectedColor = if (isToday) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        null
                    }
                ),
                modifier = Modifier.size(14.dp),
                showOffPlanBadge = showOffPlanBadge
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isToday) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                    .alignByBaseline()
            )
            Text(
                text = weekdayDisplayLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (isToday) {
                    MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .alignByBaseline()
                    .padding(end = 1 .dp),
            )
        }
        if (!countLabel.isNullOrBlank()) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
            Text(
                text = countLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// A day with no dose past due yet, today included, is drawn neutral, the way a future day is.
internal fun historyIndicatorColorMode(hasMissedDose: Boolean): HistoryIndicatorColorMode =
    if (hasMissedDose) HistoryIndicatorColorMode.Emphasized else HistoryIndicatorColorMode.Neutral

internal enum class HistoryIndicatorColorMode {
    Neutral,
    Emphasized
}

private data class HistoryIndicatorColors(
    val scheduled: Color,
    val partial: Color,
    val fulfilled: Color,
    val neutral: Color,
    val unplanned: Color
)

@Composable
private fun historyIndicatorColors(
    scheduledMode: HistoryIndicatorColorMode = HistoryIndicatorColorMode.Neutral,
    partialMode: HistoryIndicatorColorMode = HistoryIndicatorColorMode.Neutral,
    selectedColor: Color? = null
): HistoryIndicatorColors {
    if (selectedColor != null) {
        return HistoryIndicatorColors(
            scheduled = selectedColor,
            partial = selectedColor,
            fulfilled = selectedColor,
            neutral = selectedColor,
            unplanned = selectedColor
        )
    }
    return HistoryIndicatorColors(
        scheduled = historyIndicatorColor(
            mode = scheduledMode,
            emphasizedColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        partial = historyIndicatorColor(
            mode = partialMode,
            emphasizedColor = MaterialTheme.colorScheme.primary
        ),
        fulfilled = MaterialTheme.colorScheme.primary,
        neutral = MaterialTheme.colorScheme.onSurfaceVariant,
        unplanned = MaterialTheme.colorScheme.tertiary
    )
}

@Composable
private fun historyIndicatorColor(
    mode: HistoryIndicatorColorMode,
    emphasizedColor: Color
): Color {
    return when (mode) {
        HistoryIndicatorColorMode.Neutral -> MaterialTheme.colorScheme.outline
        HistoryIndicatorColorMode.Emphasized -> emphasizedColor
    }
}

@Composable
internal fun HistoryEntryCardItem(
    entry: MedicationLogEntry,
    timeFormatter: DateTimeFormatter,
    dayDate: LocalDate,
    /** The record's own plan's day ending (midnight for one not from a plan): its moon and day label follow it. */
    dayBoundary: MedicationDayBoundary,
    groupColorKey: MedicationGroupColorKey?,
    isFromArchivedGroup: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    index: Int = 0,
    count: Int = 1,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionClick: () -> Unit
) {
    key(entry.uuid) {
        HistoryEntryCard(
            entry = entry,
            dayDate = dayDate,
            dayBoundary = dayBoundary,
            timeFormatter = timeFormatter,
            groupColorKey = groupColorKey,
            isFromArchivedGroup = isFromArchivedGroup,
            isSelected = isSelected,
            isSelectionMode = isSelectionMode,
            index = index,
            count = count,
            onClick = onClick,
            onLongClick = onLongClick,
            onSelectionClick = onSelectionClick
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryEntryCard(
    entry: MedicationLogEntry,
    timeFormatter: DateTimeFormatter,
    dayDate: LocalDate,
    /** The record's own plan's day ending (midnight for one not from a plan): its moon and day label follow it. */
    dayBoundary: MedicationDayBoundary,
    groupColorKey: MedicationGroupColorKey?,
    isFromArchivedGroup: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    index: Int = 0,
    count: Int = 1,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionClick: () -> Unit
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    MedicationCard(
        medicine = entry.medicine,
        doseInstruction = entry.doseInstruction,
        applicationType = entry.applicationType,
        medicationCount = entry.count,
        groupColorKey = groupColorKey,
        doseAmountDelta = entry.doseAmountDelta,
        showsPatchWear = true,
        patchWearHours = entry.patchWearHours,
        // Manual entries have no source group; render the leading icon in
        // the neutral group palette to match other manual-log surfaces
        // instead of falling through to secondaryContainer.
        missingGroupColorTreatment =
            MedicationCardMissingGroupColorTreatment.NEUTRAL_GROUP_PALETTE,
        onClick = onClick,
        onLongClick = onLongClick,
        index = index,
        itemCount = count,
        modifier = Modifier.fillMaxWidth(),
        containerColor = containerColor,
        isSelected = isSelected,
        onLeadingIconClick = if (isSelectionMode) null else onSelectionClick,
        leadingIconContentDescription = stringResource(
            if (isSelected) {
                R.string.history_entry_selected
            } else {
                R.string.history_select_entry
            }
        ),
        trailingContent = {
            val deviceZone = remember { ZoneId.systemDefault() }
            val crossZone = remember(entry) { isCrossZone(entry, deviceZone) }
            val indicatorIconRes = historyEntryIndicatorIconRes(entry)
            val indicatorContentDescriptionRes = historyEntryIndicatorContentDescriptionRes(entry)
            Column(horizontalAlignment = Alignment.End) {
                val appliedAt = appliedAtAsLocalDateTime(entry, deviceZone)
                MedicationDayTimeLabel(
                    text = medicationDayTimeText(LocalContext.current, appliedAt, dayDate, dayBoundary, timeFormatter),
                    isPastMidnight = dayBoundary.isPastMidnight(appliedAt.toLocalTime()),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End
                )
                if (isFromArchivedGroup || indicatorIconRes != null || crossZone) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isFromArchivedGroup) {
                            HistoryEntryRowIndicatorIcon(
                                iconDrawableRes = R.drawable.ic_archive,
                                contentDescriptionRes = R.string.archived_group_record_indicator,
                            )
                        }
                        if (indicatorIconRes != null && indicatorContentDescriptionRes != null) {
                            HistoryEntryRowIndicatorIcon(
                                iconDrawableRes = indicatorIconRes,
                                contentDescriptionRes = indicatorContentDescriptionRes,
                            )
                        }
                        if (crossZone) {
                            HistoryEntryCrossZoneIndicatorIcon()
                        }
                    }
                }
            }
        }
    )
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun HistoryEmptyStateCard(
    text: String,
    modifier: Modifier = Modifier
) {
    SupportMessageListItem(
        text = text,
        painter = painterResource(R.drawable.ic_info),
        modifier = modifier,
    )
}

@Preview(
    name = "History Month",
    showBackground = true,
    widthDp = 420,
    heightDp = 900
)
@Composable
private fun HistoryScreenMonthPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        HistoryScreenContent(
            uiState = buildHistoryPreviewUiState(),
            onEntryClick = { },
            onEntryLongClick = { },
            onDayClick = { },
            onDeleteSelectedClick = { },
            onCancelEntrySelectionClick = { },
            onSelectAllEntriesClick = { },
            onReverseEntrySelectionClick = { },
            onDeleteDismiss = { },
            onDeleteConfirm = { },
            onDeleteAllClick = { },
            onDeleteSelectedResultConsumed = { },
            onDeleteAllResultConsumed = { },
            onDisplayedMonthChange = { _, _ -> }
        )
    }
}

private fun historyShouldShowOffPlanBadge(
    status: PlanCalendarDayStatus,
    hasOffPlanRecord: Boolean
): Boolean {
    return hasOffPlanRecord && status != PlanCalendarDayStatus.OFFPLAN
}

@Preview(
    name = "History Selected Day",
    showBackground = true,
    widthDp = 420,
    heightDp = 900
)
@Composable
private fun HistoryScreenSelectedDayPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        HistoryScreenContent(
            uiState = buildHistoryPreviewUiState(
                selectedDate = LocalDate.now(),
                selectedEntryIds = setOf(UUID.fromString("611d7af2-6108-45ab-a320-4064e0dd1233"))
            ),
            onEntryClick = { },
            onEntryLongClick = { },
            onDayClick = { },
            onDeleteSelectedClick = { },
            onCancelEntrySelectionClick = { },
            onSelectAllEntriesClick = { },
            onReverseEntrySelectionClick = { },
            onDeleteDismiss = { },
            onDeleteConfirm = { },
            onDeleteAllClick = { },
            onDeleteSelectedResultConsumed = { },
            onDeleteAllResultConsumed = { },
            onDisplayedMonthChange = { _, _ -> }
        )
    }
}

@Preview(
    name = "History Selected Day Empty",
    showBackground = true,
    widthDp = 420,
    heightDp = 900
)
@Composable
private fun HistoryScreenSelectedDayEmptyPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        HistoryScreenContent(
            uiState = buildHistoryPreviewUiState(
                selectedDate = LocalDate.now().minusDays(2)
            ),
            onEntryClick = { },
            onEntryLongClick = { },
            onDayClick = { },
            onDeleteSelectedClick = { },
            onCancelEntrySelectionClick = { },
            onSelectAllEntriesClick = { },
            onReverseEntrySelectionClick = { },
            onDeleteDismiss = { },
            onDeleteConfirm = { },
            onDeleteAllClick = { },
            onDeleteSelectedResultConsumed = { },
            onDeleteAllResultConsumed = { },
            onDisplayedMonthChange = { _, _ -> }
        )
    }
}

private fun historyDayOfWeekLabels(
    firstDayOfWeek: DayOfWeek,
    locale: Locale
): List<String> {
    return List(7) { offset ->
        firstDayOfWeek
            .plus(offset.toLong())
            .getDisplayName(TextStyle.NARROW, locale)
    }
}

private fun buildHistoryPreviewUiState(
    selectedDate: LocalDate? = null,
    selectedEntryIds: Set<UUID> = emptySet()
): HistoryUiState {
    val zoneId = ZoneId.systemDefault()
    val today = LocalDate.now()
    val month = YearMonth.from(today)
    val oralGroupId = UUID.fromString("3e11ae72-a197-4315-8f89-b5db6f21c2f9")
    val nightlyGroupId = UUID.fromString("a563870c-7f67-4c29-83d3-7592f40e5845")

    val entries = listOf(
        previewLogEntry(
            uuid = "f16ec8a7-5115-410a-b12d-f376fdb6f76b",
            key = MedicationKey.ESTRADIOL_VALERATE,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 3.82,
            sourceGroupUuid = null,
            appliedAt = previewInstant(today, LocalTime.of(8, 30), zoneId)
        ),
        previewLogEntry(
            uuid = "9b9a1efe-6df3-43da-871d-9584370fbca8",
            key = MedicationKey.ESTRADIOL,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = oralGroupId,
            appliedAt = previewInstant(today.minusDays(1), LocalTime.of(22, 0), zoneId)
        ),
        previewLogEntry(
            uuid = "611d7af2-6108-45ab-a320-4064e0dd1233",
            key = MedicationKey.ESTRADIOL,
            applicationType = MedicationApplicationType.SUBLINGUAL,
            equivalentE2Mg = 1.0,
            sourceGroupUuid = nightlyGroupId,
            appliedAt = previewInstant(today, LocalTime.of(19, 0), zoneId),
            scheduledFor = LocalDateTime.of(today, LocalTime.of(19, 0))
        ),
        previewLogEntry(
            uuid = "0a9d4c97-0b4c-49db-ae37-dbc1b18b8fdd",
            key = MedicationKey.ESTRADIOL,
            applicationType = MedicationApplicationType.SUBLINGUAL,
            equivalentE2Mg = 1.0,
            sourceGroupUuid = nightlyGroupId,
            appliedAt = previewInstant(today, LocalTime.of(19, 0), zoneId),
            scheduledFor = LocalDateTime.of(today, LocalTime.of(19, 0))
        ),
        previewLogEntry(
            uuid = "0db2cb5b-bf7b-45aa-9f42-d1bddcb00c88",
            key = MedicationKey.ESTRADIOL,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 1.5,
            sourceGroupUuid = oralGroupId,
            appliedAt = previewInstant(today.minusDays(3), LocalTime.of(7, 45), zoneId),
            scheduledFor = LocalDateTime.of(today.minusDays(3), LocalTime.of(7, 30))
        )
    )

    val groups = listOf(
        MedicationGroup(
            uuid = oralGroupId,
            name = "Morning estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = today.minusMonths(2),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0))
            ),
            medications = listOf(
                MedicationGroupMedication(
                    uuid = UUID.fromString("c6ebfec7-5412-49a6-9040-a845cd5dd9f3"),
                    medicine = previewMedicine(MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                )
            ),
            notificationsEnabled = true,
            createdAt = previewInstant(today.minusMonths(2), LocalTime.NOON, zoneId),
            updatedAt = previewInstant(today.minusDays(1), LocalTime.NOON, zoneId)
        ),
        MedicationGroup(
            uuid = nightlyGroupId,
            name = "Nightly estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = today.minusMonths(1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(19, 0))
            ),
            medications = listOf(
                MedicationGroupMedication(
                    uuid = UUID.fromString("b08dbe5d-f225-491f-b2b0-07beb7fe47f3"),
                    medicine = previewMedicine(MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.SUBLINGUAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                )
            ),
            notificationsEnabled = false,
            createdAt = previewInstant(today.minusMonths(1), LocalTime.NOON, zoneId),
            updatedAt = previewInstant(today, LocalTime.NOON, zoneId)
        )
    )

    return HistoryUiState(
        isLoading = false,
        entries = entries,
        medicationGroups = groups,
        calendarStartMonth = month.minusMonths(1),
        calendarEndMonth = month,
        displayedMonth = month,
        selectedDate = selectedDate,
        selectedEntryIds = selectedEntryIds
    )
}

private fun previewMedicine(
    key: MedicationKey,
): com.mkx.hrttracker.model.medication.Medicine {
    val selection = com.mkx.hrttracker.model.medication.MedicineSelection.Catalog(key)
    val preparation = com.mkx.hrttracker.model.medication.MedicinePreparation.Pill(
        strengthMgPerTablet = 2.0,
    )
    return com.mkx.hrttracker.model.medication.Medicine(
        uuid = UUID.nameUUIDFromBytes("history-preview-${key.name}".toByteArray()),
        selection = selection,
        category = key.category,
        preparation = preparation,
        displayName = null,
        identityKey = com.mkx.hrttracker.model.medication.MedicineIdentityKey.catalog(
            key, preparation,
        ),
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        archivedAt = null,
        stock = com.mkx.hrttracker.model.medication.MedicineStock(),
    )
}

private fun previewLogEntry(
    uuid: String,
    key: MedicationKey,
    applicationType: MedicationApplicationType,
    equivalentE2Mg: Double?,
    sourceGroupUuid: UUID?,
    appliedAt: Instant,
    scheduledFor: LocalDateTime? = null,
): MedicationLogEntry {
    return MedicationLogEntry(
        uuid = UUID.fromString(uuid),
        medicine = previewMedicine(key),
        category = key.category,
        applicationType = applicationType,
        doseInstruction = DoseInstruction.TabletFraction(1, 1),
        equivalentE2Mg = equivalentE2Mg,
        sourceGroupUuid = sourceGroupUuid,
        appliedAt = appliedAt,
        scheduledFor = scheduledFor,
    )
}

private fun previewInstant(
    date: LocalDate,
    time: LocalTime,
    zoneId: ZoneId
): Instant {
    return LocalDateTime.of(date, time).atZone(zoneId).toInstant()
}

@Composable
private fun rememberMostVisibleHistoryCalendarMonth(state: CalendarState): CalendarMonth {
    val visibleMonth = remember(state) { mutableStateOf(state.firstVisibleMonth) }
    LaunchedEffect(state) {
        snapshotFlow { state.layoutInfo.mostVisibleMonth() }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { month -> visibleMonth.value = month }
    }
    return visibleMonth.value
}

@Composable
private fun rememberSettledHistoryCalendarMonth(state: CalendarState): CalendarMonth {
    val visibleMonth = remember(state) { mutableStateOf(state.firstVisibleMonth) }
    LaunchedEffect(state) {
        snapshotFlow { state.layoutInfo.completelyVisibleMonths.firstOrNull() }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { month -> visibleMonth.value = month }
    }
    return visibleMonth.value
}

@Composable
private fun rememberVisibleHistoryCalendarMonths(state: CalendarState): Set<YearMonth> {
    val visibleMonths = remember(state) {
        mutableStateOf(setOf(state.firstVisibleMonth.yearMonth))
    }
    LaunchedEffect(state) {
        snapshotFlow {
            state.layoutInfo.visibleMonthsInfo
                .mapTo(linkedSetOf()) { monthInfo -> monthInfo.month.yearMonth }
        }
            .distinctUntilChanged()
            .collect { months ->
                if (months.isNotEmpty()) {
                    visibleMonths.value = months
                }
            }
    }
    return visibleMonths.value
}

internal data class HistoryCalendarDayStateMonthRange(
    val startMonth: YearMonth,
    val endMonth: YearMonth,
) {
    // This range less [month]: itself, the part on either side, or nothing.
    fun without(month: YearMonth): List<HistoryCalendarDayStateMonthRange> =
        if (month < startMonth || month > endMonth) {
            listOf(this)
        } else {
            listOfNotNull(
                copy(endMonth = month.minusMonths(1)).takeIf { month > startMonth },
                copy(startMonth = month.plusMonths(1)).takeIf { month < endMonth },
            )
        }
}

internal fun historyCalendarDayStateMonthRanges(
    displayedMonth: YearMonth,
    visibleMonths: Collection<YearMonth>,
    calendarStartMonth: YearMonth,
    calendarEndMonth: YearMonth,
    preloadMonths: Long = historyCalendarDayStatePreloadMonths,
): List<HistoryCalendarDayStateMonthRange> {
    val anchorMonths = (visibleMonths + displayedMonth)
        .map { month -> month.coerceIn(calendarStartMonth, calendarEndMonth) }
        .distinct()
    val ranges = anchorMonths
        .map { month ->
            HistoryCalendarDayStateMonthRange(
                startMonth = month.minusMonths(preloadMonths).coerceAtLeast(calendarStartMonth),
                endMonth = month.plusMonths(preloadMonths).coerceAtMost(calendarEndMonth),
            )
        }
        .sortedBy(HistoryCalendarDayStateMonthRange::startMonth)

    return ranges.fold(emptyList()) { mergedRanges, range ->
        val lastRange = mergedRanges.lastOrNull()
        if (lastRange == null || range.startMonth.isAfter(lastRange.endMonth.plusMonths(1))) {
            mergedRanges + range
        } else {
            mergedRanges.dropLast(1) + lastRange.copy(
                endMonth = if (range.endMonth.isAfter(lastRange.endMonth)) {
                    range.endMonth
                } else {
                    lastRange.endMonth
                }
            )
        }
    }
}

private const val historyCalendarDayStatePreloadMonths = 2L

internal fun buildHistoryMonthDayStates(
    ranges: List<HistoryCalendarDayStateMonthRange>,
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    groupsByUuid: Map<UUID, MedicationGroup>,
): Map<LocalDate, HistoryCalendarDayUiState> =
    ranges.fold(linkedMapOf()) { dayStates, range ->
        dayStates.apply {
            putAll(
                buildHistoryCalendarDayUiState(
                    groups = groups,
                    entries = entries,
                    startDate = range.startMonth.atDay(1),
                    endDate = range.endMonth.atEndOfMonth(),
                    now = now,
                    groupsByUuid = groupsByUuid,
                )
            )
        }
    }

/**
 * Rebuilds yesterday and today in [dayStates] at [now]. Those are the only days a ticking clock
 * can change: a medication day's slots all fall before 04:00 the next day, so they are past due
 * by 04:59 then, and every day before yesterday is settled; a later day is all still to come.
 * A day's state doesn't depend on the range it was built in.
 */
internal fun withHistoryLiveDayStates(
    dayStates: Map<LocalDate, HistoryCalendarDayUiState>,
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    groupsByUuid: Map<UUID, MedicationGroup>,
): Map<LocalDate, HistoryCalendarDayUiState> {
    val today = now.toLocalDate()
    val yesterday = today.minusDays(1)
    if (yesterday !in dayStates && today !in dayStates) return dayStates
    val liveDayStates = buildHistoryCalendarDayUiState(
        groups = groups,
        entries = entries,
        startDate = yesterday,
        endDate = today,
        now = now,
        groupsByUuid = groupsByUuid,
    ).filterKeys { date -> date in dayStates }
    return dayStates + liveDayStates
}

private fun CalendarLayoutInfo.mostVisibleMonth(): CalendarMonth? {
    return visibleMonthsInfo
        .maxByOrNull { itemInfo ->
            val visibleStart = maxOf(itemInfo.offset, viewportStartOffset)
            val visibleEnd = minOf(itemInfo.offset + itemInfo.size, viewportEndOffset)
            (visibleEnd - visibleStart).coerceAtLeast(0)
        }
        ?.month
}

private val CalendarLayoutInfo.completelyVisibleMonths: List<CalendarMonth>
    get() {
        val visibleItemsInfo = this.visibleMonthsInfo.toMutableList()
        return if (visibleItemsInfo.isEmpty()) {
            emptyList()
        } else {
            val lastItem = visibleItemsInfo.last()
            val viewportSize = this.viewportEndOffset + this.viewportStartOffset
            if (lastItem.offset + lastItem.size > viewportSize) {
                visibleItemsInfo.removeAt(visibleItemsInfo.lastIndex)
            }
            val firstItem = visibleItemsInfo.firstOrNull()
            if (firstItem != null && firstItem.offset < this.viewportStartOffset) {
                visibleItemsInfo.removeAt(0)
            }
            visibleItemsInfo.map { it.month }
        }
    }

private class HistoryEntryScope(private val onPopped: () -> Unit) : ViewModel() {
    override fun onCleared() = onPopped()
}
