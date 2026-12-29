package com.mkx.hrttracker.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.di.DefaultDispatcher
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSlotKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.PlanDaySchedule
import com.mkx.hrttracker.model.medication.buildPlanDaySchedule
import com.mkx.hrttracker.model.medication.instantAsOf
import com.mkx.hrttracker.model.medication.isActive
import com.mkx.hrttracker.model.medication.missingSlotCounts
import com.mkx.hrttracker.model.medication.occurrencesInPlanWindowFrom
import com.mkx.hrttracker.model.medication.orRepeatedHourEnd
import com.mkx.hrttracker.model.medication.visibleMedicationEntries
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.AppTimeSource
import com.mkx.hrttracker.util.systemLocale
import com.mkx.hrttracker.util.tickWhileSubscribed
import com.mkx.hrttracker.util.medicationDay
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.patchFacts
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class PlanViewModel @Inject constructor(
    medicationGroupRepository: MedicationGroupRepository,
    medicationLogRepository: MedicationLogRepository,
    private val settingsRepository: SettingsRepository,
    private val appTimeSource: AppTimeSource,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val selectedDate = MutableStateFlow<LocalDate?>(null)

    private val _uiState = MutableStateFlow(
        // Seed from the repositories' hot caches (both are Eagerly-shared
        // StateFlows loaded at app start) so the first frame after this
        // ViewModel is created renders real data. A bare loading default
        // flashed the loading indicator for the few frames until the
        // combine's first emission — previously hidden by the top-level
        // navigation transition, visible once that transition was removed.
        buildUiState(
            groupsOrNull = medicationGroupRepository.getCachedGroups(),
            entriesOrNull = medicationLogRepository.getCachedEntries(),
            settingsState = settingsRepository.settingsState.value,
            selection = null,
            now = appTimeSource.currentMinute.value,
        )
    )

    // The ui-state combine below stays collected for the ViewModel's whole
    // (activity-scoped) lifetime: a stop-timeout would let data mutated while
    // away (e.g. a backup restore) flash one stale frame on re-entry, so data
    // emissions must keep rebuilding the retained value in the background.
    // The time input, however, is gated on this state's own subscriber count:
    // a live minute tick would otherwise rebuild the ui state every minute for
    // the activity's whole lifetime, including backgrounded. While
    // unsubscribed only date changes pass through, keeping the midnight
    // re-anchor and the 04:00 one, when a night-owl plan's day ends.
    val uiState: StateFlow<PlanUiState> = _uiState.asStateFlow()

    private val currentDateTime =
        appTimeSource.currentMinute.tickWhileSubscribed(_uiState.subscriptionCount) { minute ->
            minute.toLocalDate() to medicationDay(minute, MedicationDayBoundary.FourAm)
        }

    init {
        viewModelScope.launch {
            combine(
                medicationGroupRepository.observeGroups(),
                medicationLogRepository.observeEntries(),
                settingsRepository.settingsState,
                selectedDate,
                currentDateTime
            ) { groupsOrNull, entriesOrNull, settingsState, selection, now ->
                buildUiState(
                    groupsOrNull = groupsOrNull,
                    entriesOrNull = entriesOrNull,
                    settingsState = settingsState,
                    selection = selection,
                    now = now,
                )
            }.flowOn(defaultDispatcher).collect { state ->
                _uiState.value = state
                // Today is never a stored selection (tapping it clears one). Midnight can move
                // today onto a selected next day.
                if (state.selectedDate == state.today) {
                    selectedDate.value = null
                }
            }
        }
    }

    private fun buildUiState(
        groupsOrNull: List<MedicationGroup>?,
        entriesOrNull: List<MedicationLogEntry>?,
        settingsState: SettingsState,
        selection: LocalDate?,
        now: LocalDateTime,
    ): PlanUiState {
        val isLoading = groupsOrNull == null || entriesOrNull == null
        val allGroups = sortPlanMedicationGroups(groupsOrNull.orEmpty())
        val activeGroups = allGroups.filter(MedicationGroup::isActive)
        val entries = visibleMedicationEntries(
            entries = entriesOrNull.orEmpty(),
            groups = allGroups,
            showArchivedGroupRecords = settingsState.showArchivedGroupRecords,
        )
        val scheduleGroups = if (settingsState.showArchivedGroupRecords) allGroups else activeGroups
        // Today is the calendar date; each plan's slots and records sit on the day its own ending gives them.
        val today = now.toLocalDate()
        val groupsByUuid = allGroups.associateBy(MedicationGroup::uuid)
        val calendarRange = buildPlanCalendarRange(
            today = today,
            firstDayOfWeek = settingsState.firstDayOfWeekOption.resolve(systemLocale())
        )
        val displayedDate = selection ?: today
        val clockNow = appTimeSource.now()
        // As the archive's own cutoff: on a repeated hour's second pass, the first pass is over.
        val archivedSlotCutoff = now.orRepeatedHourEnd(clockNow)
        val daySchedule = buildPlanDaySchedule(
            date = displayedDate,
            groups = scheduleGroups,
            entries = entries,
            now = now,
            includeUnloggedArchivedSlots = false,
            unloggedArchivedSlotCutoff = archivedSlotCutoff,
            groupsByUuid = groupsByUuid,
        )
        val nextOccurrencesByGroup = buildNextOccurrencesByGroup(
            groups = activeGroups,
            entries = entries,
            start = now,
            limit = UPCOMING_OCCURRENCES_LIMIT,
            clockNow = clockNow,
        )

        return PlanUiState(
            isLoading = isLoading,
            now = now,
            clockNow = clockNow,
            today = today,
            groupsByUuid = groupsByUuid,
            calendarFirstDayOfWeek = calendarRange.firstDayOfWeek,
            calendarStartDate = calendarRange.startDate,
            calendarEndDate = calendarRange.endDate,
            selectedDate = selection,
            entries = entries,
            medicationGroups = activeGroups,
            scheduleMedicationGroups = scheduleGroups,
            remindersEnabled = settingsState.remindersEnabled,
            calendarDays = buildPlanCalendarDayUiStateIncludingDisplayedDate(
                groups = scheduleGroups,
                entries = entries,
                startDate = calendarRange.startDate,
                endDate = calendarRange.endDate,
                displayedDate = displayedDate,
                now = now,
                includeUnloggedArchivedSlots = false,
                unloggedArchivedSlotCutoff = archivedSlotCutoff,
                groupsByUuid = groupsByUuid,
            ),
            daySchedule = daySchedule,
            nextOccurrencesByGroup = nextOccurrencesByGroup,
            // Ended by every record, a hidden plan's "Remove patch" too; shown for the visible ones.
            patches = entries.mapTo(HashSet(), MedicationLogEntry::uuid).let { visible ->
                patchFacts(entriesOrNull.orEmpty()).filter { patch -> patch.record.uuid in visible }
            },
        )
    }

    fun toggleSelectedDate(date: LocalDate) {
        selectedDate.value = if (date == uiState.value.today || selectedDate.value == date) {
            null
        } else {
            date
        }
    }

    fun clearSelectedDate() {
        if (selectedDate.value != null) {
            selectedDate.value = null
        }
    }

    private companion object {
        const val UPCOMING_OCCURRENCES_LIMIT = 3
    }
}

internal fun sortPlanMedicationGroups(groups: List<MedicationGroup>): List<MedicationGroup> {
    return groups.sortedWith(
        compareBy<MedicationGroup> { it.createdAt }
            .thenBy { it.uuid }
    )
}

private fun buildPlanCalendarDayUiStateIncludingDisplayedDate(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    startDate: LocalDate,
    endDate: LocalDate,
    displayedDate: LocalDate,
    now: LocalDateTime,
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
    groupsByUuid: Map<UUID, MedicationGroup>,
): Map<LocalDate, PlanCalendarDayUiState> {
    val calendarDays = buildPlanCalendarDayUiState(
        groups = groups,
        entries = entries,
        startDate = startDate,
        endDate = endDate,
        now = now,
        includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
        unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
        groupsByUuid = groupsByUuid,
    )

    if (displayedDate in calendarDays) {
        return calendarDays
    }

    return calendarDays + buildPlanCalendarDayUiState(
        groups = groups,
        entries = entries,
        startDate = displayedDate,
        endDate = displayedDate,
        now = now,
        includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
        unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
        groupsByUuid = groupsByUuid,
    )
}

internal fun buildNextOccurrencesByGroup(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    start: LocalDateTime,
    limit: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
    // Which pass of a repeated fall-back hour [start] is on.
    clockNow: Instant = start.atZone(zoneId).toInstant(),
): Map<UUID, List<LocalDateTime>> {
    val startInstant = start.instantAsOf(clockNow, zoneId)
    return groups.associate { group ->
        // No horizon, as reminders: a dose months away still shows. With a medication, a
        // slot past the last record is missing, so the scan ends after `limit` plus the
        // records ahead.
        if (group.medications.isEmpty()) return@associate group.uuid to emptyList()
        group.uuid to group
            // Between instants, as reminders: from a day back, since a dose the clocks skipped comes
            // after its wall time, and one on a repeated hour's first pass has passed on its second.
            .occurrencesInPlanWindowFrom(start = start.minusDays(1))
            .filterNot { occurrence -> occurrence.scheduledFor.atZone(zoneId).toInstant().isBefore(startInstant) }
            .filter { occurrence ->
                // A record logged early or late still takes the dose off the list.
                missingSlotCounts(
                    group = group,
                    slot = MedicationGroupSlotKey(
                        scheduleTimeUuid = occurrence.scheduleTimeUuid,
                        scheduledFor = occurrence.scheduledFor,
                    ),
                    entries = entries,
                ).isNotEmpty()
            }
            // By instant, not wall time: a dose the clocks skipped comes after the first ones past the
            // gap. At most a day's times are out of place, so that many more hold the first [limit].
            .take(limit + group.schedule.timeSlots.size)
            .map { occurrence -> occurrence.scheduledFor }
            .sortedBy { scheduledFor -> scheduledFor.atZone(zoneId).toInstant() }
            .take(limit)
            .toList()
    }
}

data class PlanUiState(
    val isLoading: Boolean = true,
    val now: LocalDateTime = LocalDate.now().atStartOfDay(),
    /** The instant [now] was read at, to the second: which patches are on (the Wearing rows). */
    val clockNow: Instant? = null,
    val today: LocalDate = LocalDate.now(),
    /** Every plan, archived ones too: the record → plan lookup. */
    val groupsByUuid: Map<UUID, MedicationGroup>,
    val calendarFirstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val calendarStartDate: LocalDate = buildPlanCalendarRange(
        today = today,
        firstDayOfWeek = calendarFirstDayOfWeek
    ).startDate,
    val calendarEndDate: LocalDate = buildPlanCalendarRange(
        today = today,
        firstDayOfWeek = calendarFirstDayOfWeek
    ).endDate,
    val selectedDate: LocalDate? = null,
    val entries: List<MedicationLogEntry> = emptyList(),
    val medicationGroups: List<MedicationGroup> = emptyList(),
    val scheduleMedicationGroups: List<MedicationGroup> = medicationGroups,
    val remindersEnabled: Boolean = true,
    val calendarDays: Map<LocalDate, PlanCalendarDayUiState> = emptyMap(),
    val daySchedule: PlanDaySchedule = PlanDaySchedule(
        date = selectedDate ?: today,
        scheduledEntries = emptyList(),
        unplannedEntries = emptyList()
    ),
    val nextOccurrencesByGroup: Map<UUID, List<LocalDateTime>> = emptyMap(),
    /** Every patch shown: its put-on record's row reads Wearing or Removed and opens the patch sheet. */
    val patches: List<PatchFacts> = emptyList(),
)
