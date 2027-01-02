package com.mkx.hrttracker.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.dayBoundary
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.isActive
import com.mkx.hrttracker.model.medication.patchFacts
import com.mkx.hrttracker.model.medication.planCalendarDate
import com.mkx.hrttracker.model.medication.visibleMedicationEntries
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.util.AppTimeSource
import com.mkx.hrttracker.util.systemLocale
import com.mkx.hrttracker.util.tickWhileSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val medicationLogRepository: MedicationLogRepository,
    medicationGroupRepository: MedicationGroupRepository,
    private val settingsRepository: SettingsRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    appTimeSource: AppTimeSource
) : ViewModel() {
    private val selectedEntryIds = MutableStateFlow<Set<UUID>>(emptySet())
    private val isDeleteConfirmationVisible = MutableStateFlow(false)
    private val isDeletingSelectedEntries = MutableStateFlow(false)
    private val isDeletingAllEntries = MutableStateFlow(false)
    private val deleteSelectedEntriesResult =
        MutableStateFlow<HistoryDeleteSelectedEntriesResult?>(null)
    private val deleteAllEntriesResult = MutableStateFlow<HistoryDeleteAllEntriesResult?>(null)
    // Seeded from the repositories' hot caches (Eagerly-shared, loaded at app start), as
    // Plan's: a bare loading default flashed the spinner until the combine's first value.
    private val _uiState = MutableStateFlow(
        appTimeSource.currentMinute.value.let { now ->
            buildHistoryUiState(
                entriesOrNull = medicationLogRepository.getCachedEntries(),
                groupsOrNull = medicationGroupRepository.getCachedGroups(),
                settingsState = settingsRepository.settingsState.value,
                deletionUiState = HistoryDeletionUiState(),
                month = YearMonth.from(now),
                selectedDay = null,
                now = now,
                clockNow = appTimeSource.now(),
            )
        }
    )
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    // The minute ticks only while History is on screen; in the background only a new
    // date passes, so the state isn't rebuilt every minute for the activity's lifetime.
    private val currentDateTime =
        appTimeSource.currentMinute.tickWhileSubscribed(_uiState.subscriptionCount) { minute ->
            minute.toLocalDate()
        }
    private val displayedMonth = MutableStateFlow(
        YearMonth.from(currentDateTime.value.toLocalDate())
    )
    private val selectedDate = MutableStateFlow<LocalDate?>(null)

    init {
        viewModelScope.launch {
            combine(
                combine(
                    medicationLogRepository.observeEntries(),
                    medicationGroupRepository.observeGroups(),
                    settingsRepository.settingsState,
                    ::Triple,
                ),
                combine(
                    combine(
                        selectedEntryIds,
                        isDeleteConfirmationVisible,
                        isDeletingSelectedEntries,
                        isDeletingAllEntries,
                        ::HistoryDeleteInteractionUiState,
                    ),
                    combine(
                        deleteSelectedEntriesResult,
                        deleteAllEntriesResult,
                        ::Pair,
                    ),
                ) { interactionState, deleteResults ->
                    val (selectedResult, allResult) = deleteResults
                    HistoryDeletionUiState(
                        selectedEntryIds = interactionState.selectedEntryIds,
                        isDeleteConfirmationVisible = interactionState.isDeleteConfirmationVisible,
                        isDeletingSelectedEntries = interactionState.isDeletingSelectedEntries,
                        isDeletingAllEntries = interactionState.isDeletingAllEntries,
                        deleteSelectedEntriesResult = selectedResult,
                        deleteAllEntriesResult = allResult,
                    )
                },
                combine(
                    displayedMonth,
                    selectedDate,
                    ::Pair
                ),
                currentDateTime,
            ) { entriesAndGroups,
                deletionUiState,
                displayState,
                now ->
                val (month, selectedDay) = displayState
                buildHistoryUiState(
                    entriesOrNull = entriesAndGroups.first,
                    groupsOrNull = entriesAndGroups.second,
                    settingsState = entriesAndGroups.third,
                    deletionUiState = deletionUiState,
                    month = month,
                    selectedDay = selectedDay,
                    now = now,
                    clockNow = appTimeSource.now(),
                )
            }.collect { state ->
                _uiState.value = state
                // A zone change can move today back a day, which can leave the selection on a date
                // the calendar no longer lets you pick.
                val date = state.selectedDate ?: return@collect
                if (!state.canSelectCalendarDate(date)) {
                    selectedDate.value = null
                    selectedEntryIds.value = emptySet()
                    isDeleteConfirmationVisible.value = false
                }
            }
        }
    }

    fun setDisplayedMonth(month: YearMonth, clearSelection: Boolean = true) {
        if (displayedMonth.value == month) {
            if (clearSelection && selectedDate.value != null) {
                selectedDate.value = null
                selectedEntryIds.value = emptySet()
                isDeleteConfirmationVisible.value = false
            }
            return
        }
        displayedMonth.value = month
        selectedEntryIds.value = emptySet()
        isDeleteConfirmationVisible.value = false
        if (clearSelection) {
            selectedDate.value = null
        }
    }

    fun resetCalendarViewport() {
        setDisplayedMonth(
            YearMonth.from(currentDateTime.value.toLocalDate()),
            clearSelection = true
        )
        selectedEntryIds.value = emptySet()
        isDeleteConfirmationVisible.value = false
    }

    fun toggleSelectedDate(date: LocalDate) {
        if (!uiState.value.canSelectCalendarDate(date)) {
            return
        }
        selectedDate.value = if (selectedDate.value == date) {
            null
        } else {
            date
        }
        selectedEntryIds.value = emptySet()
        isDeleteConfirmationVisible.value = false
    }

    fun toggleEntrySelection(entryId: UUID) {
        selectedEntryIds.update { currentSelection ->
            toggleHistoryEntrySelection(
                currentSelection = currentSelection,
                entryId = entryId
            )
        }

        if (selectedEntryIds.value.isEmpty()) {
            isDeleteConfirmationVisible.value = false
        }
    }

    fun clearEntrySelection() {
        selectedEntryIds.value = emptySet()
        isDeleteConfirmationVisible.value = false
    }

    fun selectEntries(entryIds: Set<UUID>) {
        selectedEntryIds.update { currentSelection ->
            selectAllHistoryEntries(
                currentSelection = currentSelection,
                entryIds = entryIds,
            )
        }
        isDeleteConfirmationVisible.value = false
    }

    fun reverseEntrySelection(entryIds: Set<UUID>) {
        selectedEntryIds.update { currentSelection ->
            reverseHistoryEntrySelection(
                currentSelection = currentSelection,
                entryIds = entryIds,
            )
        }
        isDeleteConfirmationVisible.value = false
    }

    fun showDeleteConfirmation() {
        if (selectedEntryIds.value.isNotEmpty()) {
            isDeleteConfirmationVisible.value = true
        }
    }

    fun dismissDeleteConfirmation() {
        isDeleteConfirmationVisible.value = false
    }

    fun setShowArchivedGroupRecords(enabled: Boolean) {
        selectedEntryIds.value = emptySet()
        isDeleteConfirmationVisible.value = false
        viewModelScope.launch {
            settingsRepository.setShowArchivedGroupRecords(enabled)
        }
    }

    fun deleteSelectedEntries() {
        val entryIdsToDelete = reconcileHistoryEntrySelection(
            selectedEntryIds = selectedEntryIds.value,
            entries = uiState.value.entries,
        )
        if (entryIdsToDelete.isEmpty() || isDeletingSelectedEntries.value) {
            return
        }

        viewModelScope.launch {
            isDeletingSelectedEntries.value = true
            isDeleteConfirmationVisible.value = false
            deleteSelectedEntriesResult.value = null

            // The delete and the reminder reschedule it implies must complete
            // even if the coroutine is cancelled (e.g. the screen is torn down):
            // a half-applied bulk delete strands entries and leaves reminders
            // pointing at rows that no longer exist.
            val result = withContext(NonCancellable) {
                runCatching {
                    medicationLogRepository.deleteEntries(entryIdsToDelete)
                }.fold(
                    onSuccess = {
                        runCatching { medicationReminderScheduler.rescheduleAll() }
                        HistoryDeleteSelectedEntriesResult.Success(
                            deletedEntryCount = entryIdsToDelete.size,
                        )
                    },
                    onFailure = { HistoryDeleteSelectedEntriesResult.Failure },
                )
            }

            if (result is HistoryDeleteSelectedEntriesResult.Success) {
                selectedEntryIds.value = emptySet()
            }
            isDeletingSelectedEntries.value = false
            deleteSelectedEntriesResult.value = result
        }
    }

    fun deleteAllEntries() {
        if (isDeletingAllEntries.value || uiState.value.allEntryCount <= 0) {
            return
        }

        selectedEntryIds.value = emptySet()
        isDeleteConfirmationVisible.value = false

        viewModelScope.launch {
            isDeletingAllEntries.value = true
            val result = withContext(NonCancellable) {
                runCatching {
                    medicationLogRepository.deleteAllEntries()
                }.fold(
                    onSuccess = {
                        runCatching { medicationReminderScheduler.rescheduleAll() }
                        HistoryDeleteAllEntriesResult.SUCCESS
                    },
                    onFailure = { HistoryDeleteAllEntriesResult.FAILURE },
                )
            }
            isDeletingAllEntries.value = false
            deleteAllEntriesResult.value = result
        }
    }

    fun consumeDeleteAllEntriesResult() {
        deleteAllEntriesResult.value = null
    }

    fun consumeDeleteSelectedEntriesResult() {
        deleteSelectedEntriesResult.value = null
    }
}

/** History's state from its inputs; also its first value, from the repositories' caches. */
private fun buildHistoryUiState(
    entriesOrNull: List<MedicationLogEntry>?,
    groupsOrNull: List<MedicationGroup>?,
    settingsState: SettingsState,
    deletionUiState: HistoryDeletionUiState,
    month: YearMonth,
    selectedDay: LocalDate?,
    now: LocalDateTime,
    clockNow: Instant = now.atZone(ZoneId.systemDefault()).toInstant(),
): HistoryUiState {
    val isLoading = entriesOrNull == null || groupsOrNull == null
    val allGroups = groupsOrNull.orEmpty()
    val allEntries = entriesOrNull.orEmpty()
    val entries = visibleMedicationEntries(
        entries = allEntries,
        groups = allGroups,
        showArchivedGroupRecords = settingsState.showArchivedGroupRecords,
    )
    val hiddenArchivedGroupRecordCount = allEntries.size - entries.size
    val activeGroups = allGroups.filter(MedicationGroup::isActive)
    val calendarGroups = if (settingsState.showArchivedGroupRecords) {
        allGroups
    } else {
        activeGroups
    }
    // Today is the calendar date; each record sits on the day its own plan's ending gives it.
    val today = now.toLocalDate()
    val currentMonth = YearMonth.from(today)
    val groupsByUuid = allGroups.associateBy(MedicationGroup::uuid)
    val entryMonths = entries.map { entry ->
        YearMonth.from(entry.planCalendarDate(entry.dayBoundary(groupsByUuid)))
    }
    val earliestEntryMonth = entryMonths.minOrNull()
    // `since` is already a medication day in the plan's own ending.
    val earliestGroupMonth = calendarGroups.minOfOrNull { group -> YearMonth.from(group.timeline.firstDay) }
    val selectedMonth = selectedDay?.let(YearMonth::from)
    val navigationStartMonth = listOfNotNull(earliestEntryMonth, earliestGroupMonth)
        .minOrNull()
        ?.coerceAtMost(currentMonth)
        ?: currentMonth
    // A record logged in a zone ahead of the device can land in next month.
    val navigationEndMonth = maxOf(currentMonth, entryMonths.maxOrNull() ?: currentMonth)
    // The pager also keeps the displayed and selected months, so deleting the last record
    // there doesn't pull the page away. The navigation buttons stop at months with data.
    val calendarStartMonth = listOfNotNull(navigationStartMonth, month, selectedMonth).min()
    val calendarEndMonth = listOfNotNull(navigationEndMonth, month, selectedMonth).max()
    val visibleMonth = month.coerceIn(calendarStartMonth, calendarEndMonth)
    val visibleSelection = reconcileHistoryEntrySelection(
        selectedEntryIds = deletionUiState.selectedEntryIds,
        entries = entries,
    )
    return HistoryUiState(
        isLoading = isLoading,
        now = now,
        clockNow = clockNow,
        today = today,
        entries = entries,
        // Ended by every record, a hidden plan's "Remove patch" too.
        patchesByUuid = patchFacts(allEntries).associateBy { patch -> patch.record.uuid },
        allEntryCount = allEntries.size,
        hiddenArchivedGroupRecordCount = hiddenArchivedGroupRecordCount,
        showArchivedGroupRecords = settingsState.showArchivedGroupRecords,
        medicationGroups = allGroups,
        groupsByUuid = groupsByUuid,
        activeMedicationGroups = activeGroups,
        calendarMedicationGroups = calendarGroups,
        calendarFirstDayOfWeek = settingsState.firstDayOfWeekOption.resolve(systemLocale()),
        calendarStartMonth = calendarStartMonth,
        calendarEndMonth = calendarEndMonth,
        calendarNavigationStartMonth = navigationStartMonth,
        calendarNavigationEndMonth = navigationEndMonth,
        displayedMonth = visibleMonth,
        selectedDate = selectedDay,
        selectedEntryIds = visibleSelection,
        isDeleteConfirmationVisible = deletionUiState.isDeleteConfirmationVisible &&
                visibleSelection.isNotEmpty(),
        isDeletingSelectedEntries = deletionUiState.isDeletingSelectedEntries,
        isDeletingAllEntries = deletionUiState.isDeletingAllEntries,
        deleteSelectedEntriesResult = deletionUiState.deleteSelectedEntriesResult,
        deleteAllEntriesResult = deletionUiState.deleteAllEntriesResult,
    )
}

private fun HistoryUiState.canSelectCalendarDate(date: LocalDate): Boolean {
    return canSelectHistoryCalendarDate(
        date = date,
        today = today,
        hasRecord = entries.any { entry -> entry.planCalendarDate(entry.dayBoundary(groupsByUuid)) == date },
    )
}

data class HistoryUiState(
    val isLoading: Boolean = true,
    /** Ticks each minute, so a day turns missed once its dose is past due. */
    val now: LocalDateTime = LocalDateTime.now(),
    /** The instant [now] was read at, to the second: a repeated hour's [now] names two. */
    val clockNow: Instant = now.atZone(ZoneId.systemDefault()).toInstant(),
    val today: LocalDate = now.toLocalDate(),
    val entries: List<MedicationLogEntry> = emptyList(),
    /** Each patch record's patch, with the "Remove patch" record that can end it. */
    val patchesByUuid: Map<UUID, PatchFacts> = emptyMap(),
    val allEntryCount: Int = entries.size,
    val hiddenArchivedGroupRecordCount: Int = 0,
    val showArchivedGroupRecords: Boolean = true,
    val medicationGroups: List<MedicationGroup> = emptyList(),
    /** Every plan, archived ones too: the record → plan lookup. */
    val groupsByUuid: Map<UUID, MedicationGroup> = medicationGroups.associateBy(MedicationGroup::uuid),
    val activeMedicationGroups: List<MedicationGroup> = emptyList(),
    val calendarMedicationGroups: List<MedicationGroup> = activeMedicationGroups,
    val calendarFirstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val calendarStartMonth: YearMonth = YearMonth.now(),
    val calendarEndMonth: YearMonth = YearMonth.now(),
    val calendarNavigationStartMonth: YearMonth = calendarStartMonth,
    val calendarNavigationEndMonth: YearMonth = calendarEndMonth,
    val displayedMonth: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate? = null,
    val selectedEntryIds: Set<UUID> = emptySet(),
    val isDeleteConfirmationVisible: Boolean = false,
    val isDeletingSelectedEntries: Boolean = false,
    val isDeletingAllEntries: Boolean = false,
    val deleteSelectedEntriesResult: HistoryDeleteSelectedEntriesResult? = null,
    val deleteAllEntriesResult: HistoryDeleteAllEntriesResult? = null,
) {
    val isSelectionMode: Boolean
        get() = selectedEntryIds.isNotEmpty()
}

enum class HistoryDeleteAllEntriesResult {
    SUCCESS,
    FAILURE,
}

sealed interface HistoryDeleteSelectedEntriesResult {
    data class Success(val deletedEntryCount: Int) : HistoryDeleteSelectedEntriesResult

    data object Failure : HistoryDeleteSelectedEntriesResult
}

private data class HistoryDeletionUiState(
    val selectedEntryIds: Set<UUID> = emptySet(),
    val isDeleteConfirmationVisible: Boolean = false,
    val isDeletingSelectedEntries: Boolean = false,
    val isDeletingAllEntries: Boolean = false,
    val deleteSelectedEntriesResult: HistoryDeleteSelectedEntriesResult? = null,
    val deleteAllEntriesResult: HistoryDeleteAllEntriesResult? = null,
)

private data class HistoryDeleteInteractionUiState(
    val selectedEntryIds: Set<UUID>,
    val isDeleteConfirmationVisible: Boolean,
    val isDeletingSelectedEntries: Boolean,
    val isDeletingAllEntries: Boolean,
)
