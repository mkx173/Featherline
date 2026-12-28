package com.mkx.hrttracker.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogEntryInput
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.deductInsertedDoseStock
import com.mkx.hrttracker.data.repository.resolveRequestedDoseForStock
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.instantAsOf
import com.mkx.hrttracker.model.medication.isActive
import com.mkx.hrttracker.model.medication.isScheduledAt
import com.mkx.hrttracker.model.medication.ownsUnloggedOccurrence
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import com.mkx.hrttracker.reminder.captureStockStatesForLog
import com.mkx.hrttracker.reminder.resolvePostLogStockWarning
import com.mkx.hrttracker.util.AppTimeSource
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.systemLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class PlanBatchAddViewModel @Inject constructor(
    private val medicationGroupRepository: MedicationGroupRepository,
    private val medicationLogRepository: MedicationLogRepository,
    private val medicineStockRepository: MedicineStockRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    settingsRepository: SettingsRepository,
    private val appTimeSource: AppTimeSource,
) : ViewModel() {
    private val selectionState = MutableStateFlow(PlanBatchAddSelectionState())

    // Drives `today`/`now` so date-derived state (the date-range picker's upper
    // bound, the future-start guard) stays fresh while the screen is open —
    // currentMinute ticks each minute and re-reads on foreground/clock changes.
    private val currentDateTime = appTimeSource.currentMinute

    private val stockProjections = medicineStockRepository.observeProjections()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = medicineStockRepository.getCachedProjections().orEmpty(),
        )

    private val selectionAndStock = combine(
        selectionState,
        stockProjections,
    ) { selection, projections ->
        selection to projections
    }

    val uiState: StateFlow<PlanBatchAddUiState> = combine(
        medicationGroupRepository.observeGroups(),
        medicationLogRepository.observeEntries(),
        settingsRepository.settingsState,
        selectionAndStock,
        currentDateTime,
    ) { groupsOrNull, entriesOrNull, settingsState, selectionWithProjections, now ->
        val (selection, projections) = selectionWithProjections
        buildUiState(groupsOrNull, entriesOrNull, settingsState, selection, projections, now)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        // Seeded from the repositories' hot caches (Eagerly-shared, loaded at app start), as
        // Plan's: a bare loading default flashed the spinner on every open.
        initialValue = buildUiState(
            groupsOrNull = medicationGroupRepository.getCachedGroups(),
            entriesOrNull = medicationLogRepository.getCachedEntries(),
            settingsState = settingsRepository.settingsState.value,
            selection = selectionState.value,
            projections = stockProjections.value,
            now = currentDateTime.value,
        ),
    )

    private fun buildUiState(
        groupsOrNull: List<MedicationGroup>?,
        entriesOrNull: List<MedicationLogEntry>?,
        settingsState: SettingsState,
        selection: PlanBatchAddSelectionState,
        projections: List<MedicineStockProjection>,
        now: LocalDateTime,
    ): PlanBatchAddUiState {
        val groups =
            sortPlanMedicationGroups(groupsOrNull.orEmpty().filter(MedicationGroup::isActive))
        val entries = entriesOrNull.orEmpty()
        val selectedGroup = selection.selectedGroupUuid?.let { groupUuid ->
            groups.firstOrNull { group -> group.uuid == groupUuid }
        }
        // The selected plan's own today; with no plan selected, the calendar's.
        val today = batchAddToday(now, selectedGroup)
        // A not-yet-started plan (future `since`) has no past occurrences to
        // backfill, and defaulting startDate to `since` would invert the range
        // (start after end). Flag it so the UI shows a prompt instead.
        val selectedGroupStartsInFuture = selectedGroup != null &&
                selectedGroup.schedule.since.isAfter(today)
        val selectedGroupHasTrackedMedicine = selectedGroup != null && run {
            val groupMedicineUuids = selectedGroup.medications
                .mapNotNullTo(mutableSetOf()) { medication -> medication.medicine?.uuid }
            projections.any { projection ->
                projection.medicine.uuid in groupMedicineUuids &&
                        projection.medicine.stock.trackingEnabled
            }
        }
        val startDate = selection.startDate ?: selectedGroup?.schedule?.since ?: today
        val endDate = selection.endDate ?: today
        val entryPlan = if (selectedGroup != null) {
            buildPlanBatchAddEntryPlan(
                group = selectedGroup,
                existingEntries = entries,
                startDate = startDate,
                endDate = endDate,
                now = now,
                clockNow = appTimeSource.now(),
            )
        } else {
            PlanBatchAddEntryPlan()
        }
        // Built regardless of the toggle so the switch's supporting text can
        // report how many medicines would change stock before it is flipped on.
        val stockPreviewItems = buildPlanBatchAddStockPreviewItems(
            entriesToAdd = entryPlan.entries,
            stockProjections = projections,
            group = selectedGroup,
        )
        val deductStockAvailability = when {
            selectedGroup == null -> DeductStockAvailability.NO_GROUP
            !selectedGroupHasTrackedMedicine -> DeductStockAvailability.NONE_TRACKED
            selectedGroupStartsInFuture -> DeductStockAvailability.NOT_STARTED
            stockPreviewItems.isEmpty() -> DeductStockAvailability.NO_CHANGES
            else -> DeductStockAvailability.AVAILABLE
        }

        return PlanBatchAddUiState(
            isLoading = groupsOrNull == null || entriesOrNull == null,
            groups = groups,
            selectedGroupUuid = selectedGroup?.uuid,
            selectedGroupName = selectedGroup?.name.orEmpty(),
            selectedGroupColorKey = selectedGroup?.colorKey,
            selectedGroupStartsInFuture = selectedGroupStartsInFuture,
            startDate = startDate,
            endDate = endDate,
            today = today,
            remindersEnabled = settingsState.remindersEnabled,
            firstDayOfWeek = settingsState.firstDayOfWeekOption.resolve(systemLocale()),
            nextOccurrencesByGroup = buildNextOccurrencesByGroup(
                groups = groups,
                entries = entries,
                start = now,
                limit = PLAN_BATCH_ADD_UPCOMING_OCCURRENCE_LIMIT,
                clockNow = appTimeSource.now(),
            ),
            entriesToAdd = entryPlan.entries,
            manualEntryCount = entryPlan.entries.count { entry -> entry.sourceGroupUuid == null },
            skippedEntryCount = entryPlan.skippedEntryCount,
            deductStock = selection.deductStock,
            selectedGroupHasTrackedMedicine = selectedGroupHasTrackedMedicine,
            deductStockAvailability = deductStockAvailability,
            stockPreviewItems = stockPreviewItems,
            isSaving = selection.isSaving,
            isSaved = selection.isSaved,
            savedEntryCount = selection.savedEntryCount,
            postLogStockWarning = selection.postLogStockWarning,
            saveResult = selection.saveResult,
        )
    }

    init {
        freezeDefaultRangeWhenSelectable()
    }

    // selectGroup() leaves the range unset (null) so the combine above derives a
    // live default. Once the selected group is actually selectable — immediately
    // for an already-started plan, or when the clock reaches a future plan's
    // `since` — capture since..today into selectionState so the range stops
    // tracking the clock and a later rollover can't make it stale or inverted.
    private fun freezeDefaultRangeWhenSelectable() {
        viewModelScope.launch {
            combine(
                medicationGroupRepository.observeGroups(),
                selectionState,
                currentDateTime,
                ::Triple,
            ).collect { (groupsOrNull, selection, now) ->
                if (selection.startDate != null || selection.endDate != null) {
                    return@collect
                }
                val selectedGroup = selection.selectedGroupUuid?.let { groupUuid ->
                    groupsOrNull?.firstOrNull { group -> group.uuid == groupUuid }
                } ?: return@collect
                val today = batchAddToday(now, selectedGroup)
                if (!selectedGroup.schedule.since.isAfter(today)) {
                    selectionState.update { state ->
                        state.copy(
                            startDate = selectedGroup.schedule.since,
                            endDate = today,
                        )
                    }
                }
            }
        }
    }

    fun selectGroup(groupUuid: UUID) {
        if (selectionState.value.isSaving) {
            return
        }

        if (selectionState.value.selectedGroupUuid == groupUuid) {
            clearSelection()
            return
        }

        if (uiState.value.groups.none { group -> group.uuid == groupUuid }) {
            return
        }
        // Leave the range unset; freezeDefaultRangeWhenSelectable() captures
        // since..today once the group is actually selectable. A future-start
        // group is not yet selectable, so its range stays unset (the UI shows
        // the prompt) — this avoids freezing a stale `today` that a later
        // rollover would turn into an inverted range.
        // Preserve deductStock across group changes — switching the selected
        // group must not silently flip the user's stock-deduction choice.
        selectionState.update { state ->
            state.copy(
                selectedGroupUuid = groupUuid,
                startDate = null,
                endDate = null,
                isSaved = false,
                savedEntryCount = null,
                saveResult = null,
            )
        }
    }

    fun clearSelection() {
        // Preserve deductStock when the user deselects the group — clearing the
        // selection must not silently flip the user's stock-deduction choice.
        selectionState.update { state ->
            state.copy(
                selectedGroupUuid = null,
                startDate = null,
                endDate = null,
                isSaved = false,
                savedEntryCount = null,
                saveResult = null,
            )
        }
    }

    fun setDeductStock(value: Boolean) {
        if (selectionState.value.isSaving) return
        selectionState.update { state -> state.copy(deductStock = value) }
    }

    fun updateStartDate(date: LocalDate) {
        selectionState.update { state ->
            state.copy(
                startDate = date,
                endDate = state.endDate?.let { endDate ->
                    if (date.isAfter(endDate)) date else endDate
                },
                isSaved = false,
                savedEntryCount = null,
                saveResult = null,
            )
        }
    }

    fun updateEndDate(date: LocalDate) {
        selectionState.update { state ->
            state.copy(
                startDate = state.startDate?.let { startDate ->
                    if (date.isBefore(startDate)) date else startDate
                },
                endDate = date,
                isSaved = false,
                savedEntryCount = null,
                saveResult = null,
            )
        }
    }

    fun saveSelectedRange() {
        val currentUiState = uiState.value
        val entriesToSave = currentUiState.entriesToAdd
        val shouldDeductStock = currentUiState.deductStock
        val affectedMedicineUuids =
            entriesToSave.mapNotNull(MedicationLogEntryInput::medicineUuid).toSet()
        if (entriesToSave.isEmpty() || selectionState.value.isSaving) {
            return
        }
        // A failed save must leave the user's batch intact to retry; the optimistic
        // update below clears the selection and the toggle, so remember them.
        val previousSelectedGroupUuid = currentUiState.selectedGroupUuid

        selectionState.update { state ->
            state.copy(
                selectedGroupUuid = null,
                isSaving = true,
                isSaved = false,
                savedEntryCount = null,
                postLogStockWarning = null,
                saveResult = null,
                deductStock = false,
            )
        }

        viewModelScope.launch {
            // "Before" baseline from a fresh projection taken just before the
            // deduction (same as the manual/reminder/widget paths), so the post-save
            // warning only fires for medicines this batch pushed into a worse tier.
            val beforeStockStates = if (shouldDeductStock && affectedMedicineUuids.isNotEmpty()) {
                captureStockStatesForLog(medicineStockRepository, now = Instant.now())
            } else {
                emptyMap()
            }
            val savedEntries = runCatching {
                // The user already confirmed the batch; entry teardown (back
                // press racing the 1-frame nav-lock gap) must not tear the
                // write in half — and reminders must track a write that just
                // landed, so the reschedule rides the same NonCancellable
                // block (the finding-4 convention in HistoryViewModel).
                withContext(NonCancellable) {
                    medicationLogRepository.saveBackfillEntries(
                        entries = entriesToSave,
                        deductStock = shouldDeductStock,
                    ).also { runCatching { medicationReminderScheduler.rescheduleAll() } }
                }
            }
            val writtenCount = savedEntries.getOrNull()?.size
            val saveResult = if (savedEntries.isSuccess) null else PlanBatchAddSaveResult.FAILURE
            val isSaved = saveResult == null
            val postLogStockWarning =
                if (isSaved && shouldDeductStock && affectedMedicineUuids.isNotEmpty()) {
                    runCatching {
                        resolvePostLogStockWarning(
                            projections = medicineStockRepository.projectAllOnce(now = Instant.now()),
                            affectedMedicineUuids = affectedMedicineUuids,
                            beforeStatesByUuid = beforeStockStates,
                        )
                    }.getOrElse { failure ->
                        if (failure is CancellationException) throw failure
                        null
                    }
                } else {
                    null
                }
            selectionState.update { state ->
                if (isSaved) {
                    state.copy(
                        selectedGroupUuid = null,
                        isSaving = false,
                        isSaved = true,
                        savedEntryCount = writtenCount,
                        postLogStockWarning = postLogStockWarning,
                        saveResult = null,
                    )
                } else {
                    state.copy(
                        selectedGroupUuid = previousSelectedGroupUuid,
                        isSaving = false,
                        isSaved = false,
                        savedEntryCount = null,
                        postLogStockWarning = null,
                        saveResult = saveResult,
                        deductStock = shouldDeductStock,
                    )
                }
            }
        }
    }

    fun consumeSavedState() {
        selectionState.update { state ->
            state.copy(isSaved = false, savedEntryCount = null)
        }
    }

    fun consumePostLogStockWarning() {
        selectionState.update { state ->
            state.copy(postLogStockWarning = null)
        }
    }

    fun onSaveResultConsumed() {
        selectionState.update { state ->
            state.copy(saveResult = null)
        }
    }
}

data class PlanBatchAddUiState(
    val isLoading: Boolean = true,
    val groups: List<MedicationGroup> = emptyList(),
    val selectedGroupUuid: UUID? = null,
    val selectedGroupName: String = "",
    val selectedGroupColorKey: MedicationGroupColorKey? = null,
    val selectedGroupStartsInFuture: Boolean = false,
    val startDate: LocalDate = LocalDate.now(),
    val endDate: LocalDate = LocalDate.now(),
    val today: LocalDate = LocalDate.now(),
    val remindersEnabled: Boolean = true,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val nextOccurrencesByGroup: Map<UUID, List<LocalDateTime>> = emptyMap(),
    val entriesToAdd: List<MedicationLogEntryInput> = emptyList(),
    val manualEntryCount: Int = 0,
    val skippedEntryCount: Int = 0,
    val deductStock: Boolean = false,
    val selectedGroupHasTrackedMedicine: Boolean = false,
    val deductStockAvailability: DeductStockAvailability = DeductStockAvailability.NO_GROUP,
    val stockPreviewItems: List<PlanBatchAddStockPreviewItem> = emptyList(),
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val savedEntryCount: Int? = null,
    // The stock warning raised by the save, if any. Carried in retained UI state
    // (not a one-shot event) so a config-change race can't drop the snackbar while
    // the success toast is still suppressed. The screen dispatches it to the
    // snackbar, suppresses the toast when it is non-null, then consumes it.
    val postLogStockWarning: PostLogStockWarning? = null,
    val saveResult: PlanBatchAddSaveResult? = null,
) {
    val entryCount: Int
        get() = entriesToAdd.size

    val canConfirm: Boolean
        get() = selectedGroupUuid != null && entryCount > 0 && !isSaving
}

enum class PlanBatchAddSaveResult {
    FAILURE,
}

enum class DeductStockAvailability {
    NO_GROUP,
    NONE_TRACKED,
    NOT_STARTED,
    NO_CHANGES,
    AVAILABLE,
}

private data class PlanBatchAddSelectionState(
    val selectedGroupUuid: UUID? = null,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val savedEntryCount: Int? = null,
    val postLogStockWarning: PostLogStockWarning? = null,
    val saveResult: PlanBatchAddSaveResult? = null,
    val deductStock: Boolean = false,
)

data class PlanBatchAddStockPreviewItem(
    val medicine: Medicine,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val medicationCount: Int,
    // Stock after applying every entry's deduction via the shared deduction
    // helper. medicine.stock is the "before" value; this is the "after".
    val afterStock: MedicineStock,
    // Current (pre-deduction) projection status + runway, shown as info pills.
    val stockState: MedicineStockState,
    val runway: RunwayProjection,
) {
    val key: String
        get() = medicine.uuid.toString()
}

internal fun buildPlanBatchAddStockPreviewItems(
    entriesToAdd: List<MedicationLogEntryInput>,
    stockProjections: List<MedicineStockProjection>,
    // The card shows the plan's dose: an entry for a partly logged time carries only what it misses.
    group: MedicationGroup? = null,
): List<PlanBatchAddStockPreviewItem> {
    if (entriesToAdd.isEmpty() || stockProjections.isEmpty()) return emptyList()

    val projectionsByMedicineUuid =
        stockProjections.associateBy { projection -> projection.medicine.uuid }
    val afterStockByMedicineUuid = linkedMapOf<UUID, MedicineStock>()
    // One card per affected tracked medicine. The first contributing entry is the
    // representative shown on the card; the stock subcard reflects the cumulative
    // after-stock of every entry for that medicine, so a medicine with several
    // dose signatures is not rendered as duplicate cards with identical stock.
    val representativeByMedicineUuid = linkedMapOf<UUID, MedicationLogEntryInput>()

    entriesToAdd.forEach { entry ->
        val medicineUuid = entry.medicineUuid ?: return@forEach
        val projection = projectionsByMedicineUuid[medicineUuid] ?: return@forEach
        val medicine = projection.medicine
        if (!medicine.stock.trackingEnabled) return@forEach
        val requestedDose = resolveRequestedDoseForStock(
            preparation = medicine.preparation,
            doseInstruction = entry.doseInstruction,
            count = entry.count.coerceAtLeast(1),
        ) ?: return@forEach
        val currentStock = afterStockByMedicineUuid[medicineUuid] ?: medicine.stock
        afterStockByMedicineUuid[medicineUuid] = deductInsertedDoseStock(
            preparation = medicine.preparation,
            stock = currentStock,
            requestedDose = requestedDose,
        )
        representativeByMedicineUuid.putIfAbsent(medicineUuid, entry)
    }

    return representativeByMedicineUuid.mapNotNull { (medicineUuid, entry) ->
        val projection = projectionsByMedicineUuid[medicineUuid] ?: return@mapNotNull null
        val afterStock = afterStockByMedicineUuid[medicineUuid] ?: return@mapNotNull null
        PlanBatchAddStockPreviewItem(
            medicine = projection.medicine,
            applicationType = entry.applicationType,
            doseInstruction = entry.doseInstruction,
            medicationCount = group?.medications
                ?.filter { medication ->
                    medication.medicineUuid == entry.medicineUuid &&
                            medication.applicationType == entry.applicationType &&
                            medication.doseInstruction == entry.doseInstruction
                }
                ?.sumOf(MedicationGroupMedication::count)
                ?.takeIf { count -> count > 0 }
                ?: entry.count.coerceAtLeast(1),
            afterStock = afterStock,
            stockState = projection.state,
            runway = projection.runway,
        )
    }
}

internal fun buildPlanBatchAddEntries(
    group: MedicationGroup,
    existingEntries: List<MedicationLogEntry> = emptyList(),
    startDate: LocalDate,
    endDate: LocalDate,
    now: LocalDateTime = LocalDateTime.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    // Which pass of a repeated fall-back hour [now] is on.
    clockNow: Instant = now.atZone(zoneId).toInstant(),
): List<MedicationLogEntryInput> {
    return buildPlanBatchAddEntryPlan(
        group = group,
        existingEntries = existingEntries,
        startDate = startDate,
        endDate = endDate,
        now = now,
        zoneId = zoneId,
        clockNow = clockNow,
    ).entries
}

internal data class PlanBatchAddEntryPlan(
    val entries: List<MedicationLogEntryInput> = emptyList(),
    val skippedEntryCount: Int = 0,
)

internal fun buildPlanBatchAddEntryPlan(
    group: MedicationGroup,
    existingEntries: List<MedicationLogEntry> = emptyList(),
    startDate: LocalDate,
    endDate: LocalDate,
    now: LocalDateTime = LocalDateTime.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    // Which pass of a repeated fall-back hour [now] is on.
    clockNow: Instant = now.atZone(zoneId).toInstant(),
): PlanBatchAddEntryPlan {
    if (group.medications.isEmpty() || startDate.isAfter(endDate)) {
        return PlanBatchAddEntryPlan()
    }

    // Pre-start occurrences are saved as manual rows, which aren't matched: a rerun over a
    // range before the plan's start adds them again (F9).

    // A slot's records share its calendar date (isEntryForPlanSlot), so each occurrence reads
    // only its own date's, not every record.
    val planRecordsByDate = existingEntries
        .filter { entry -> entry.sourceGroupUuid == group.uuid }
        .groupBy { entry -> entry.scheduledFor?.toLocalDate() }
    val signatureCount = group.medications.distinctBy(MedicationSignature::fromGroupMedication).size

    val nowInstant = now.instantAsOf(clockNow, zoneId)
    val entries = mutableListOf<MedicationLogEntryInput>()
    var skippedEntryCount = 0

    buildPlanBatchAddOccurrences(
        schedule = group.schedule,
        startDate = startDate,
        endDate = endDate,
    ).forEach { occurrence ->
        if (occurrence.atZone(zoneId).toInstant().isAfter(nowInstant)) {
            return@forEach
        }
        val scheduleTime = group.schedule.timeSlots.firstOrNull { slot ->
            slot.time == occurrence.toLocalTime()
        } ?: return@forEach
        // An occurrence before the plan's own start is saved as a record not from a plan, on its calendar day.
        val isBeforePlanStart = medicationDay(occurrence, group.schedule.dayBoundary).isBefore(group.schedule.since)
        if (!isBeforePlanStart && !group.ownsUnloggedOccurrence(scheduleTime, occurrence)) {
            return@forEach
        }

        if (!isBeforePlanStart) {
            // A partly logged time gets only what it misses, as saveBackfillEntries trims it.
            val missing = buildMissingScheduledLogEntries(
                group = group,
                slot = MedicationReminderSlot(group.uuid, occurrence, scheduleTime.uuid),
                entries = planRecordsByDate[occurrence.toLocalDate()].orEmpty(),
                appliedAt = occurrence.atZone(zoneId).toInstant(),
                zoneId = zoneId,
            )
            entries += missing
            // One entry per signature with something missing; the rest are logged.
            skippedEntryCount += signatureCount - missing.size
            return@forEach
        }

        // A time in a spring-forward gap is saved at the shifted time.
        val appliedAt = occurrence.atZone(zoneId)
        group.medications.forEach { medication ->
            entries += MedicationLogEntryInput(
                medicineUuid = medication.medicineUuid,
                applicationType = medication.applicationType,
                doseInstruction = medication.doseInstruction,
                sourceGroupUuid = null,
                scheduleTimeUuid = null,
                appliedAt = appliedAt.toInstant(),
                scheduledFor = null,
                count = medication.count,
                appliedAtTimeZoneId = zoneId.id,
                // Off the plan, a patch still comes off by the plan item's wear time.
                patchWearHours = medication.patchWearHours,
                isSubcutaneous = medication.isSubcutaneous,
            )
        }
    }

    return PlanBatchAddEntryPlan(
        entries = entries,
        skippedEntryCount = skippedEntryCount,
    )
}

internal fun buildPlanBatchAddOccurrences(
    schedule: MedicationGroupSchedule,
    startDate: LocalDate,
    endDate: LocalDate,
): List<LocalDateTime> {
    if (startDate.isAfter(endDate) || schedule.times.isEmpty()) {
        return emptyList()
    }

    val sortedTimes = schedule.times.sorted()
    val result = mutableListOf<LocalDateTime>()
    // A medication day can reach into the next civil day's early hours.
    val lastCalendarDate = endDate.plusDays(1)
    var currentDate = startDate
    while (!currentDate.isAfter(lastCalendarDate)) {
        sortedTimes.forEach { time ->
            val occurrence = LocalDateTime.of(currentDate, time)
            if (!schedule.isScheduledAt(occurrence, allowBeforeSince = true)) {
                return@forEach
            }
            val day = medicationDay(occurrence, schedule.dayBoundary)
            if (!day.isBefore(startDate) && !day.isAfter(endDate)) {
                result += occurrence
            }
        }
        currentDate = currentDate.plusDays(1)
    }
    return result
}

/** Batch add's today, range defaults and picker maximum follow the selected plan's own day ending. */
private fun batchAddToday(now: LocalDateTime, selectedGroup: MedicationGroup?): LocalDate =
    medicationDay(now, selectedGroup?.schedule?.dayBoundary ?: MedicationDayBoundary.Midnight)

private const val PLAN_BATCH_ADD_UPCOMING_OCCURRENCE_LIMIT = 3
