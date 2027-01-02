package com.mkx.hrttracker.ui.log

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.PatchWriteRefusal
import com.mkx.hrttracker.data.repository.PatchWriteRefusedException
import com.mkx.hrttracker.data.repository.ScheduledDoseAlreadyLoggedException
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.removalOf
import com.mkx.hrttracker.model.medication.patchWearEndsAt
import com.mkx.hrttracker.model.medication.isArchived
import com.mkx.hrttracker.model.medication.isCompatibleWith
import com.mkx.hrttracker.model.medication.isWithinScheduleFulfillmentWindow
import com.mkx.hrttracker.model.medication.normalizeMedicationCount
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.reminder.captureStockStatesForLog
import com.mkx.hrttracker.reminder.resolvePostLogStockWarning
import com.mkx.hrttracker.ui.medication.DoseInstructionDraftUiState
import com.mkx.hrttracker.ui.medication.MedicationDoseDraft
import com.mkx.hrttracker.ui.medication.MedicationLogRecordIndicator
import com.mkx.hrttracker.ui.medication.MedicinePickerUiState
import com.mkx.hrttracker.ui.medication.defaultMedicineDraft
import com.mkx.hrttracker.ui.medication.doseAmountDeltaForActual
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.model.medication.matchingMedicationFor
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.ui.medication.doseInstructionDraftFromInstruction
import com.mkx.hrttracker.ui.medication.effectiveActualDoseAmount
import com.mkx.hrttracker.ui.medication.medicationLogRecordIndicator
import com.mkx.hrttracker.ui.medication.medicineDraftFromMedicine
import com.mkx.hrttracker.ui.medication.parseMedicationCountText
import com.mkx.hrttracker.ui.medication.resolvedApplicationTypeForDose
import com.mkx.hrttracker.ui.medication.resolvedMedicationCountForSave
import com.mkx.hrttracker.ui.medication.selectedMedicineValidationErrorRes
import com.mkx.hrttracker.ui.medication.toDoseInstruction
import com.mkx.hrttracker.ui.medication.toDoseInstructionDraft
import com.mkx.hrttracker.ui.medication.validatedWith
import com.mkx.hrttracker.util.appLanguageLocale
import com.mkx.hrttracker.util.displayZoneOf
import com.mkx.hrttracker.util.pickedAt
import com.mkx.hrttracker.util.repeatedHourOffset
import com.mkx.hrttracker.util.zoneDisplayName
import dagger.hilt.android.lifecycle.HiltViewModel
import com.mkx.hrttracker.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class MedicationLogEntryViewModel @Inject constructor(
    private val medicationLogRepository: MedicationLogRepository,
    private val medicationGroupRepository: MedicationGroupRepository,
    private val medicineStockRepository: MedicineStockRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    private val clock: Clock = Clock.systemUTC(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(MedicationLogEntryUiState())
    val uiState: StateFlow<MedicationLogEntryUiState> = _uiState.asStateFlow()
    private var loadEntryJob: Job? = null
    // Reads the edited records again, after a failed load.
    private var loadEntries: (() -> Unit)? = null

    // The sheet initializes again on every composition entry, also when it comes back
    // after an activity recreation this activity-scoped VM survives. While its session is
    // busy, the same sheet keeps it, and a save or delete reports only to its own session.
    private var session: SheetSession? = null
    private var pendingSave: PendingSaveRequest? = null
    private var pendingDelete: PendingDeleteRequest? = null
    // A patch sheet action held by the plan-window warning: run if it is confirmed.
    private var pendingPatchAction: (() -> Unit)? = null
    // A patch sheet action's write, held while the sheet stands on its snapshot, as pendingSave.
    private var pendingPatchWrite: (() -> Unit)? = null
    private var stockProjections: List<MedicineStockProjection> =
        medicineStockRepository.getCachedProjections().orEmpty()

    // The patch sheet's record, live: its status follows every write, the sheet's own included.
    private val patchUuid = MutableStateFlow<UUID?>(null)

    // The records the sheet opened with (Home, Plan), until the live records land: a patch sheet
    // opened on a cold start shows its ring and status at once. With the "Remove patch" record that
    // ended the patch, or one already removed would read as worn, and "Remove now" would move its
    // removal.
    private val patchSnapshot = MutableStateFlow<List<MedicationLogEntry>>(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val patch: StateFlow<PatchSheetFacts?> = combine(patchUuid, patchSnapshot) { uuid, snapshot -> uuid to snapshot }
        .flatMapLatest { (uuid, snapshot) ->
            if (uuid == null) {
                flowOf(null)
            } else {
                medicationLogRepository.observeEntries().map { entries ->
                    entries?.let { records -> patchSheetFacts(records, uuid) } ?: patchSheetFacts(snapshot, uuid)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The patch sheet follows [uuid]'s record; null when the sheet is not a patch sheet. */
    fun observePatch(uuid: UUID?) {
        patchUuid.value = uuid
    }

    /** "Remove now": removed now, no longer removed automatically. */
    fun removePatchNow() = writePatch(R.string.patch_removed_snackbar, R.string.patch_remove_now) { uuid, appliedAt ->
        medicationLogRepository.removePatchNow(uuid, clock.instant(), appliedAt)
    }

    /**
     * "Confirm", after it came off by its wear time: removed by hand at the instant the drafted
     * wear time ran out, from the drafted date and time of application, as the status row shows it.
     */
    fun confirmPatchRemoval() {
        val state = _uiState.value
        val wearHours = state.patchWear.hours ?: return
        val removedAt = patchWearEndsAt(state.appliedInstant(), wearHours)
        writePatch(R.string.patch_confirmed_snackbar, R.string.patch_confirm) { uuid, appliedAt ->
            medicationLogRepository.confirmPatchRemoval(uuid, removedAt, appliedAt)
        }
    }

    /**
     * "Still wearing it", the X on the status row of a patch that came off by its wear time or by
     * hand: a draft, which Save writes. Its wear time and removal time go, so it is worn until
     * removed, or still ended by a "Remove patch" record after it, as the row then shows. Its
     * Remove automatically row comes back, off, to give it a wear time again.
     */
    fun keepWearingPatch() {
        _uiState.update {
            it.copy(
                patchEndCleared = true,
                patchRemovedAtDraft = null,
                patchWear = it.patchWear.switched(false),
                patchErrorRes = null,
            )
        }
    }

    /** The status row's removal time, by hand: a draft, which Save writes. Never later than now's minute. */
    fun setPatchRemovedAt(at: Instant) {
        val removedAt = minOf(at, clock.instant().truncatedTo(ChronoUnit.MINUTES))
        _uiState.update { it.copy(patchRemovedAtDraft = removedAt, patchEndCleared = false, patchErrorRes = null) }
    }

    /** The status row's Now. */
    fun setPatchRemovedNow() = setPatchRemovedAt(clock.instant())

    /**
     * One of the patch sheet's actions on the record being edited, held like a save, with the
     * date and time of application when they were edited. It closes the sheet, and
     * [MedicationLogEntryUiState.patchMessage] says what it did. An edited time that leaves its
     * plan slot unmet asks first, as Save does, its confirm button [actionLabel]. Before the record
     * loads, the write waits for it, as Save's does.
     */
    private fun writePatch(
        @StringRes message: Int,
        @StringRes actionLabel: Int,
        skipFulfillmentWarning: Boolean = false,
        write: suspend (UUID, ZonedDateTime?) -> Unit,
    ) {
        val state = _uiState.value
        if (state.isSaving || state.isDeleting || state.isSaved) return
        val uuid = state.editingEntryIds.singleOrNull()?.let(UUID::fromString) ?: return
        // History opens by ID. Until the record loads, the displayed time is only a placeholder.
        val appliedAt = state.appliedAt().takeIf { state.loadedAppliedAt != null && it != state.loadedAppliedAt }
        if (!skipFulfillmentWarning && appliedAt != null && state.shouldWarnScheduleWillNotBeFulfilled()) {
            pendingPatchAction = { writePatch(message, actionLabel, skipFulfillmentWarning = true, write) }
            _uiState.update {
                it.copy(
                    saveEntryResult = null,
                    isScheduleFulfillmentWarningVisible = true,
                    scheduleFulfillmentWarningConfirmRes = actionLabel,
                )
            }
            return
        }
        val owner = session
        _uiState.update {
            it.copy(isSaving = true, patchErrorRes = null, saveEntryResult = null, isScheduleFulfillmentWarningVisible = false)
        }
        if (state.isLoading) {
            pendingPatchWrite = { launchPatchWrite(message, uuid, appliedAt, owner, write) }
            ensureLoading()
            return
        }
        launchPatchWrite(message, uuid, appliedAt, owner, write)
    }

    private fun launchPatchWrite(
        @StringRes message: Int,
        uuid: UUID,
        appliedAt: ZonedDateTime?,
        owner: SheetSession?,
        write: suspend (UUID, ZonedDateTime?) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runCatching { write(uuid, appliedAt) }
            if (session === owner) {
                _uiState.update { current ->
                    result.fold(
                        onSuccess = { current.copy(isSaving = false, isSaved = true, patchMessage = message) },
                        onFailure = { failure ->
                            val refused = (failure as? PatchWriteRefusedException)?.refusal ==
                                PatchWriteRefusal.REMOVED_BEFORE_APPLIED
                            current.copy(
                                isSaving = false,
                                // An edited time after now, else a patch put on after now.
                                patchErrorRes = when {
                                    !refused -> null
                                    appliedAt != null -> R.string.patch_error_applied_after_removal
                                    else -> R.string.patch_error_removal_before_applied
                                },
                                saveEntryResult = SaveEntryResult.FAILURE.takeIf { !refused },
                            )
                        },
                    )
                }
            }
            if (result.isSuccess) {
                withContext(NonCancellable) {
                    runCatching { medicationReminderScheduler.rescheduleAll() }
                }
            }
        }
    }

    fun consumePatchError() {
        _uiState.update { it.copy(patchErrorRes = null) }
    }

    fun consumePatchMessage() {
        _uiState.update { it.copy(patchMessage = null) }
    }

    init {
        viewModelScope.launch {
            medicineStockRepository.observeProjections().collect { projections ->
                stockProjections = projections
                _uiState.update { current ->
                    if (current.isSaving || current.isDeleting || current.isSaved) {
                        current
                    } else {
                        current.withSelectedStockProjection()
                    }
                }
            }
        }
        // Removed by hand while its sheet is open: the reminder's Confirm. Its wear time went with
        // it, so the sheet's goes too, with an unsaved "Still wearing it"; Save would write them back.
        viewModelScope.launch {
            patch.map { it?.facts?.record }
                .distinctUntilChangedBy { record -> record?.uuid to record?.patchRemovedAt }
                .collect { record ->
                    if (record?.patchRemovedAt == null) return@collect
                    _uiState.update { current ->
                        // Not for the sheet's own write, which closes it.
                        if (current.isSaving || current.isSaved || current.editingEntryIds.singleOrNull() != record.uuid.toString()) {
                            current
                        } else {
                            current.copy(
                                patchWear = PatchWearDraft.of(record.patchWearHours),
                                isPatchWearEdited = false,
                                patchEndCleared = false,
                            )
                        }
                    }
                }
        }
    }

    fun previewState(
        medicineUuid: UUID,
        hypotheticalStock: MedicineStock,
        pendingEntry: MedicationLogEntry? = null,
    ): MedicineStockState? =
        medicineStockRepository.previewState(medicineUuid, hypotheticalStock, pendingEntry)

    fun initialize(
        entryIds: List<String>,
        editSnapshot: MedicationLogEntryEditSnapshot? = null,
    ) {
        val normalizedEntryIds = normalizeEditingEntryIds(entryIds)
        if (!beginSession(normalizedEntryIds)) {
            return
        }
        loadEntryJob?.cancel()
        loadEntries = null
        pendingSave = null
        pendingDelete = null
        val normalizedEntryUuids = normalizedEntryIds.map(UUID::fromString)
        val matchingEditSnapshot = editSnapshot?.matchingEntries(normalizedEntryUuids)
        patchSnapshot.value = editSnapshot?.let { it.entries + listOfNotNull(it.patchRemoval) }.orEmpty()
        val initialEditingState = matchingEditSnapshot?.toEditingUiState()
        val initialState = initialEditingState
            ?.copy(isLoading = normalizedEntryIds.isNotEmpty())
            ?: clock.instant().atZone(ZoneId.systemDefault()).let { now ->
                MedicationLogEntryUiState(
                    editingEntryIds = normalizedEntryIds,
                    appliedDate = now.toLocalDate(),
                    appliedTime = now.toLocalTime().withSecond(0).withNano(0),
                    appliedZoneId = now.zone,
                    appliedOffset = now.repeatedHourOffset(),
                    isLoading = normalizedEntryIds.isNotEmpty()
                )
            }
        _uiState.value = initialState.withSelectedStockProjection()

        if (normalizedEntryIds.isNotEmpty()) {
            loadEntriesForEditing(
                entryIds = normalizedEntryIds,
                editSnapshot = matchingEditSnapshot,
            )
        }
    }

    fun initializeQuickLog(
        groupId: UUID,
        scheduleTimeUuid: UUID? = null,
        scheduledFor: LocalDateTime,
        medicine: Medicine?,
        applicationType: MedicationApplicationType,
        doseInstruction: DoseInstruction,
        medicationCount: Int,
        patchWearHours: Double? = null,
        isSubcutaneous: Boolean? = null,
        sourceGroupName: String? = null,
        sourceGroupColorKey: MedicationGroupColorKey? = null,
        sourceGroupIsArchived: Boolean = false,
        sourceGroupPreviousScheduledFor: LocalDateTime? = null,
        sourceGroupNextScheduledFor: LocalDateTime? = null,
    ) {
        val sessionKey = listOf(
            groupId,
            scheduleTimeUuid,
            scheduledFor,
            medicine?.uuid,
            applicationType,
            doseInstruction,
            medicationCount,
        )
        if (!beginSession(sessionKey)) {
            return
        }
        loadEntryJob?.cancel()
        loadEntries = null
        pendingSave = null
        pendingDelete = null
        val cachedGroup = medicationGroupRepository.getCachedGroup(groupId)
        val hasSourceGroupSnapshot = !sourceGroupName.isNullOrBlank()
        _uiState.value = buildQuickLogUiState(
            groupId = groupId,
            group = cachedGroup,
            scheduleTimeUuid = scheduleTimeUuid,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = applicationType,
            doseInstruction = doseInstruction,
            medicationCount = medicationCount,
            patchWearHours = patchWearHours,
            isSubcutaneous = isSubcutaneous,
            sourceGroupName = sourceGroupName,
            sourceGroupColorKey = sourceGroupColorKey,
            sourceGroupIsArchived = sourceGroupIsArchived,
            sourceGroupPreviousScheduledFor = sourceGroupPreviousScheduledFor,
            sourceGroupNextScheduledFor = sourceGroupNextScheduledFor,
            appliedAt = clock.instant().atZone(ZoneId.systemDefault()),
            isLoading = cachedGroup == null && !hasSourceGroupSnapshot,
        ).withSelectedStockProjection()

        loadEntryJob = viewModelScope.launch {
            val group = cachedGroup ?: runCatching {
                medicationGroupRepository.getGroup(groupId)
            }.getOrNull()
            val drained = pendingSave
            if (drained != null) {
                pendingSave = null
                val matchingMedication = group?.matchingMedicationFor(
                    medicineUuid = medicine?.uuid,
                    applicationType = applicationType,
                    doseInstruction = doseInstruction,
                    scheduledFor = scheduledFor,
                )
                val state = _uiState.value
                val resolvedDrained = if (matchingMedication != null) {
                    drained.copy(
                        patchWearHours = if (state.isPatchWearEdited) {
                            drained.patchWearHours
                        } else {
                            matchingMedication.patchWearHours
                                ?.takeIf { drained.applicationType == MedicationApplicationType.PATCH_ON }
                        },
                        isSubcutaneous = matchingMedication.isSubcutaneous
                            ?.takeIf { drained.applicationType == MedicationApplicationType.INJECTION },
                    )
                } else {
                    drained
                }
                _uiState.update { it.copy(isLoading = false) }
                performSave(resolvedDrained)
                return@launch
            }
            if (group == null) {
                _uiState.update { currentState ->
                    if (currentState.sourceGroupUuid == groupId &&
                        currentState.scheduledFor == scheduledFor
                    ) {
                        if (hasSourceGroupSnapshot) {
                            currentState.copy(isLoading = false)
                        } else {
                            currentState.copy(isLoading = false, isSaved = true)
                        }
                    } else {
                        currentState
                    }
                }
                return@launch
            }

            _uiState.update { currentState ->
                if (currentState.sourceGroupUuid == groupId &&
                    currentState.scheduledFor == scheduledFor
                ) {
                    val matchingMedication = group.matchingMedicationFor(
                        medicineUuid = medicine?.uuid,
                        applicationType = applicationType,
                        doseInstruction = doseInstruction,
                        scheduledFor = scheduledFor,
                    )
                    val planWearHours = matchingMedication?.patchWearHours
                    currentState.copy(
                        patchWear = if (currentState.isPatchWearEdited) {
                            currentState.patchWear
                        } else {
                            PatchWearDraft.of(planWearHours)
                        },
                        doseInstructionDraft = currentState.doseInstructionDraft.copy(
                            isSubcutaneous = matchingMedication?.isSubcutaneous,
                        ),
                        sourceGroupName = group.name,
                        sourceGroupColorKey = group.colorKey,
                        sourceGroupIsArchived = group.isArchived(),
                        sourceGroupPreviousScheduledFor = group.timeline.previousDoseAt(scheduledFor),
                        sourceGroupNextScheduledFor = group.timeline.nextDoseAt(scheduledFor),
                        isLoading = false,
                    )
                } else {
                    currentState
                }
            }
        }
    }

    fun updateAppliedDate(appliedDate: LocalDate) {
        _uiState.update {
            it.copy(
                appliedDate = appliedDate,
                errorMessageRes = null,
                patchErrorRes = null,
                isScheduleFulfillmentWarningVisible = false
            ).onPickedPass()
        }
    }

    fun updateAppliedTime(appliedTime: LocalTime) {
        _uiState.update {
            it.copy(
                appliedTime = appliedTime.withSecond(0).withNano(0),
                errorMessageRes = null,
                patchErrorRes = null,
                isScheduleFulfillmentWarningVisible = false
            ).onPickedPass()
        }
    }

    /** On the pass its date and time mean once one is picked: not one still ahead, when the other has been. */
    private fun MedicationLogEntryUiState.onPickedPass(): MedicationLogEntryUiState = copy(
        appliedOffset = pickedAt(appliedDate.atTime(appliedTime), appliedZoneId, openedOffset, until = clock.instant())
            .repeatedHourOffset(),
    )

    fun saveEntry() {
        saveEntry(skipFulfillmentWarning = false)
    }

    // The warning's Save: the patch sheet action it held, else Save.
    fun saveEntryAfterFulfillmentWarning() {
        val action = pendingPatchAction
        pendingPatchAction = null
        if (action != null) action() else saveEntry(skipFulfillmentWarning = true)
    }

    fun dismissScheduleFulfillmentWarning() {
        pendingPatchAction = null
        _uiState.update {
            it.copy(isScheduleFulfillmentWarningVisible = false)
        }
    }

    fun setPatchWear(patchWear: PatchWearDraft) {
        _uiState.update { it.copy(patchWear = patchWear, isPatchWearEdited = true) }
    }

    fun setDoseAmountDelta(delta: Double?) {
        _uiState.update { currentState ->
            val scheduledAmount = currentState.scheduledNativeAmount ?: return@update currentState
            if (!currentState.allowsActualDoseDelta) {
                return@update currentState
            }
            currentState.copy(
                doseAmountDelta = doseAmountDeltaForActual(
                    scheduledAmount = scheduledAmount,
                    actualAmount = scheduledAmount + (delta ?: 0.0),
                ),
            )
        }
    }

    private fun saveEntry(skipFulfillmentWarning: Boolean) {
        val currentState = _uiState.value
        if (currentState.isSaving || currentState.isDeleting || currentState.isSaved) {
            return
        }
        val appliedAtZoned = currentState.appliedAt()
        // One record keeps its own instant, to the second, until its time is edited; several
        // share the minute picked (loadedAppliedInstant is only one of theirs).
        val appliedAt = if (currentState.editingEntryIds.size <= 1) {
            currentState.appliedInstant()
        } else {
            appliedAtZoned.toInstant()
        }
        val appliedAtTimeZoneId = currentState.appliedZoneId.id
        val applicationType = resolvedApplicationType(currentState)
        val preparationType = resolvedPreparationType(currentState)
        val errorRes = MedicationDoseDraft(
            medicineDraft = currentState.medicineDraft,
            doseInstructionDraft = currentState.doseInstructionDraft,
            countText = currentState.countText,
            resolvedMedicine = currentState.resolvedMedicine,
        ).validatedWith(
            preparationType = preparationType,
            validateMedicineDraft = { it.selectedMedicineValidationErrorRes() },
        ).errorMessageRes

        if (errorRes != null) {
            _uiState.update {
                it.copy(
                    errorMessageRes = errorRes,
                    saveEntryResult = null,
                    isScheduleFulfillmentWarningVisible = false,
                )
            }
            return
        }

        // An edit that keeps its time keeps its plan status: nothing to warn about.
        if (
            !skipFulfillmentWarning &&
            appliedAtZoned != currentState.loadedAppliedAt &&
            currentState.shouldWarnScheduleWillNotBeFulfilled()
        ) {
            _uiState.update {
                it.copy(
                    errorMessageRes = null,
                    saveEntryResult = null,
                    isScheduleFulfillmentWarningVisible = true,
                    scheduleFulfillmentWarningConfirmRes = R.string.save,
                )
            }
            return
        }

        val isPatchOff = applicationType == MedicationApplicationType.PATCH_OFF
        val request = PendingSaveRequest(
            editingEntryUuids = currentState.editingEntryIds.map(UUID::fromString),
            // Identity is locked on edit; carry the locked medicine straight through.
            // On a new log, resolve the picker draft into a Medicine at save time.
            lockedMedicineUuid = if (currentState.isEditing) {
                currentState.resolvedMedicine?.uuid
            } else {
                null
            },
            selectedMedicineUuid = currentState.resolvedMedicine?.uuid
                ?: currentState.medicineDraft.selectedMedicineUuid,
            medicineDraft = currentState.medicineDraft,
            applicationType = applicationType,
            doseInstruction = if (isPatchOff) {
                DoseInstruction.Noop
            } else {
                currentState.doseInstructionDraft.toDoseInstruction()
            },
            isEditing = currentState.isEditing,
            sourceGroupUuid = currentState.sourceGroupUuid,
            scheduleTimeUuid = currentState.scheduleTimeUuid,
            appliedAt = appliedAt,
            appliedAtTimeZoneId = appliedAtTimeZoneId,
            appliedZoneId = currentState.appliedZoneId,
            scheduledFor = currentState.scheduledFor,
            count = resolvedMedicationCountForSave(
                applicationType = applicationType,
                countText = currentState.countText,
                preparationType = preparationType,
            ),
            doseAmountDelta = currentState.doseAmountDelta
                ?.takeIf { currentState.allowsActualDoseDelta },
            patchWearHours = currentState.patchWear.hours
                ?.takeIf { applicationType == MedicationApplicationType.PATCH_ON },
            patchRemovedAt = currentState.patchRemovedAtDraft,
            patchEndCleared = currentState.patchEndCleared,
            // The IM/SC label is stored, never edited. A bulk edit sends null so
            // MedicationLogDao's COALESCE keeps each record's own label.
            isSubcutaneous = currentState.doseInstructionDraft.isSubcutaneous
                ?.takeIf {
                    applicationType == MedicationApplicationType.INJECTION &&
                        currentState.editingEntryIds.size <= 1
                },
        )

        _uiState.update {
            it.copy(
                isSaving = true,
                errorMessageRes = null,
                patchErrorRes = null,
                saveEntryResult = null,
                postLogStockWarning = null,
                isScheduleFulfillmentWarningVisible = false,
            )
        }

        if (currentState.isLoading) {
            // Defer the repo write until the initial load drains it. Lets the user
            // tap save while the sheet is still backed by snapshot data.
            pendingSave = request
            ensureLoading()
            return
        }

        performSave(request)
    }

    private fun performSave(request: PendingSaveRequest) {
        val owner = session
        viewModelScope.launch {
            val medicineUuid = if (request.isEditing) {
                request.lockedMedicineUuid
            } else {
                request.selectedMedicineUuid
            }
            // Snapshot stock before the deduction so a new-insert warning only
            // fires when this log worsens the medicine's tier (edits never warn).
            val beforeStockStates =
                if (request.editingEntryUuids.isEmpty() && medicineUuid != null) {
                    captureStockStatesForLog(
                        medicineStockRepository = medicineStockRepository,
                        now = Instant.now(),
                    )
                } else {
                    emptyMap()
                }
            var appliedAfterRemoval = false
            val saveResult = runCatching {
                // On edit the repository ignores medicine identity (locked); on a
                // new log the routed picker already resolved a Medicine UUID.
                if (request.editingEntryUuids.size > 1) {
                    medicationLogRepository.saveEntries(
                        uuids = request.editingEntryUuids,
                        medicineUuid = medicineUuid,
                        applicationType = request.applicationType,
                        doseInstruction = request.doseInstruction,
                        sourceGroupUuid = request.sourceGroupUuid,
                        scheduleTimeUuid = request.scheduleTimeUuid,
                        appliedAt = request.appliedAt,
                        scheduledFor = request.scheduledFor,
                        count = request.count,
                        appliedAtTimeZoneId = request.appliedAtTimeZoneId,
                        isSubcutaneous = request.isSubcutaneous,
                    )
                } else if (request.patchEndCleared && request.editingEntryUuids.size == 1) {
                    // "Still wearing it", saved with the date and time of application, and with a
                    // wear time picked since on the Remove automatically row.
                    medicationLogRepository.keepWearingPatch(
                        request.editingEntryUuids.single(),
                        request.appliedAt.atZone(request.appliedZoneId),
                        request.patchWearHours,
                    )
                } else {
                    medicationLogRepository.saveEntry(
                        uuid = request.editingEntryUuids.firstOrNull(),
                        medicineUuid = medicineUuid,
                        applicationType = request.applicationType,
                        doseInstruction = request.doseInstruction,
                        sourceGroupUuid = request.sourceGroupUuid,
                        scheduleTimeUuid = request.scheduleTimeUuid,
                        appliedAt = request.appliedAt,
                        scheduledFor = request.scheduledFor,
                        count = request.count,
                        appliedAtTimeZoneId = request.appliedAtTimeZoneId,
                        doseAmountDelta = request.doseAmountDelta
                            ?.takeIf { !request.isEditing && request.editingEntryUuids.isEmpty() },
                        patchWearHours = request.patchWearHours,
                        patchRemovedAt = request.patchRemovedAt,
                        isSubcutaneous = request.isSubcutaneous,
                    )
                }
            }.fold(
                onSuccess = { null },
                onFailure = { failure ->
                    // Another writer logged the slot while the sheet was open.
                    appliedAfterRemoval = failure is PatchWriteRefusedException &&
                        failure.refusal == PatchWriteRefusal.REMOVED_BEFORE_APPLIED
                    if (failure is ScheduledDoseAlreadyLoggedException) {
                        SaveEntryResult.ALREADY_LOGGED
                    } else {
                        SaveEntryResult.FAILURE
                    }
                },
            )
            val isWritten = saveResult == null
            val isSaved = saveResult != SaveEntryResult.FAILURE
            val isNewInsert = request.editingEntryUuids.isEmpty()
            val postLogStockWarning = if (isWritten && isNewInsert && medicineUuid != null) {
                runCatching {
                    resolvePostLogStockWarning(
                        projections = medicineStockRepository.projectAllOnce(now = Instant.now()),
                        affectedMedicineUuids = setOf(medicineUuid),
                        beforeStatesByUuid = beforeStockStates,
                    )
                }.getOrElse { failure ->
                    if (failure is CancellationException) throw failure
                    null
                }
            } else {
                null
            }
            val crossZoneText = if (isWritten) {
                val pickerOffset = request.appliedZoneId.rules.getOffset(request.appliedAt)
                val deviceOffset = ZoneId.systemDefault().rules.getOffset(request.appliedAt)
                if (pickerOffset == deviceOffset) {
                    null
                } else {
                    zoneDisplayName(request.appliedZoneId, appLanguageLocale())
                }
            } else {
                null
            }

            if (session === owner) {
                _uiState.update {
                    val updated = it.copy(
                        isLoading = false,
                        isSaving = false,
                        isSaved = isSaved,
                        errorMessageRes = null,
                        // Said under the date and time, where it is fixed, or under the removal
                        // time the patch sheet's Save carried.
                        saveEntryResult = saveResult.takeIf { !appliedAfterRemoval },
                        patchErrorRes = when {
                            !appliedAfterRemoval -> null
                            request.patchRemovedAt != null -> R.string.patch_error_removal_before_applied
                            else -> R.string.patch_error_applied_after_removal
                        },
                        isScheduleFulfillmentWarningVisible = false,
                        savedCrossZoneZoneText = crossZoneText,
                        postLogStockWarning = postLogStockWarning,
                    )
                    if (isSaved) updated else updated.withSelectedStockProjection()
                }
            }

            if (isSaved) {
                withContext(NonCancellable) {
                    runCatching { medicationReminderScheduler.rescheduleAll() }
                }
            }
        }
    }

    fun deleteEntry() {
        val currentState = _uiState.value
        if (currentState.isSaving || currentState.isDeleting || currentState.isSaved) {
            return
        }
        val editingEntryUuids = currentState.editingEntryIds.map(UUID::fromString)
        if (editingEntryUuids.isEmpty()) {
            return
        }

        val request = PendingDeleteRequest(editingEntryUuids = editingEntryUuids)

        _uiState.update {
            it.copy(
                isDeleting = true,
                errorMessageRes = null,
                deleteEntryResult = null,
            )
        }

        if (currentState.isLoading) {
            pendingDelete = request
            ensureLoading()
            return
        }

        performDelete(request)
    }

    private fun performDelete(request: PendingDeleteRequest) {
        val owner = session
        viewModelScope.launch {
            val result = runCatching {
                medicationLogRepository.deleteEntries(request.editingEntryUuids)
            }.fold(
                onSuccess = { null },
                onFailure = { DeleteEntryResult.FAILURE },
            )
            val isDeleted = result == null

            if (session === owner) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isDeleting = false,
                        isSaved = isDeleted,
                        errorMessageRes = null,
                        deleteEntryResult = result,
                    )
                }
            }

            if (isDeleted) {
                withContext(NonCancellable) {
                    runCatching { medicationReminderScheduler.rescheduleAll() }
                }
            }
        }
    }

    fun consumeSavedState() {
        _uiState.update { it.copy(isSaved = false) }
    }

    fun consumeSaveEntryResult() {
        _uiState.update { it.copy(saveEntryResult = null) }
    }

    fun consumeDeleteEntryResult() {
        _uiState.update { it.copy(deleteEntryResult = null) }
    }

    fun consumeCrossZoneToast() {
        _uiState.update { it.copy(savedCrossZoneZoneText = null) }
    }

    fun consumePostLogStockWarning() {
        _uiState.update { it.copy(postLogStockWarning = null) }
    }

    /**
     * Starts a session for the sheet [key], unless that sheet's session is still busy. One whose
     * load failed is still loading with nothing under way: opened again, it reads again.
     */
    private fun beginSession(key: List<Any?>): Boolean {
        val loadFailed = _uiState.value.isLoading && loadEntryJob?.isActive != true
        if (session?.key == key && isMedicationLogEntryBusy(_uiState.value) && !loadFailed) {
            return false
        }
        session = SheetSession(key)
        pendingPatchAction = null
        pendingPatchWrite = null
        return true
    }

    private fun resolvedApplicationType(state: MedicationLogEntryUiState): MedicationApplicationType {
        return resolvedApplicationTypeForDose(
            preparationType = resolvedPreparationType(state),
            doseInstructionDraft = state.doseInstructionDraft,
        )
    }

    private fun resolvedPreparationType(state: MedicationLogEntryUiState): MedicinePreparationType {
        return state.resolvedMedicine?.preparation?.type
            ?: state.doseInstructionDraft.preparationType
    }

    private fun loadEntriesForEditing(
        entryIds: List<String>,
        editSnapshot: MedicationLogEntryEditSnapshot? = null,
    ) {
        loadEntries = { loadEntriesForEditing(entryIds, editSnapshot) }
        loadEntryJob = viewModelScope.launch {
            val (entries, sourceGroup) = try {
                val entries = medicationLogRepository.getEntries(entryIds.map(UUID::fromString))
                entries to entries.firstOrNull()?.sourceGroupUuid?.let { sourceGroupUuid ->
                    medicationGroupRepository.getGroup(sourceGroupUuid)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failHeldActions()
                return@launch
            }
            val drainedSave = pendingSave
            if (drainedSave != null) {
                pendingSave = null
                if (entries.isEmpty()) {
                    // Edit target is gone from Room — the user asked to edit, not create.
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isSaving = false,
                            saveEntryResult = SaveEntryResult.FAILURE,
                        )
                    }
                    return@launch
                }
                val representativeEntry = entries.first()
                val state = _uiState.value
                val isBulkEdit = drainedSave.editingEntryUuids.size > 1
                val resolvedDrainedSave = drainedSave.copy(
                    isSubcutaneous = representativeEntry.isSubcutaneous
                        ?.takeIf { !isBulkEdit && drainedSave.applicationType == MedicationApplicationType.INJECTION },
                )
                _uiState.update { it.copy(isLoading = false) }
                performSave(resolvedDrainedSave)
                return@launch
            }
            val drainedPatchWrite = pendingPatchWrite
            if (drainedPatchWrite != null) {
                // A deleted record is refused by the write.
                pendingPatchWrite = null
                _uiState.update { it.copy(isLoading = false) }
                drainedPatchWrite()
                return@launch
            }
            val drainedDelete = pendingDelete
            if (drainedDelete != null) {
                pendingDelete = null
                if (entries.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isDeleting = false,
                            deleteEntryResult = DeleteEntryResult.FAILURE,
                        )
                    }
                    return@launch
                }
                _uiState.update { it.copy(isLoading = false) }
                performDelete(drainedDelete)
                return@launch
            }
            // What was edited on the snapshot while Room was read stays, as on the quick-log path.
            val shownState = _uiState.value
            val seededState = editSnapshot?.toEditingUiState()
            var loadedState = buildEditingUiState(
                entries = entries,
                sourceGroup = sourceGroup,
                sourceGroupName = editSnapshot?.sourceGroupName,
                sourceGroupColorKey = editSnapshot?.sourceGroupColorKey,
                sourceGroupIsArchived = editSnapshot?.sourceGroupIsArchived ?: false,
                sourceGroupPreviousScheduledFor = editSnapshot?.sourceGroupPreviousScheduledFor,
                sourceGroupNextScheduledFor = editSnapshot?.sourceGroupNextScheduledFor,
            ) ?: seededState?.copy(isLoading = false)
                ?: MedicationLogEntryUiState()
            if (shownState.isPatchWearEdited) {
                loadedState = loadedState.copy(patchWear = shownState.patchWear, isPatchWearEdited = true)
            }
            if (seededState != null) {
                if (shownState.appliedDate != seededState.appliedDate) {
                    loadedState = loadedState.copy(appliedDate = shownState.appliedDate, appliedOffset = shownState.appliedOffset)
                }
                if (shownState.appliedTime != seededState.appliedTime) {
                    loadedState = loadedState.copy(appliedTime = shownState.appliedTime, appliedOffset = shownState.appliedOffset)
                }
                if (shownState.doseAmountDelta != seededState.doseAmountDelta) {
                    loadedState = loadedState.copy(doseAmountDelta = shownState.doseAmountDelta)
                }
            }
            shownState.patchRemovedAtDraft?.let { removedAt ->
                loadedState = loadedState.copy(patchRemovedAtDraft = removedAt)
            }
            if (shownState.patchEndCleared) {
                // Its wear time went with it, unless one was picked since.
                loadedState = loadedState.copy(
                    patchEndCleared = true,
                    patchWear = if (shownState.isPatchWearEdited) loadedState.patchWear else loadedState.patchWear.switched(false),
                )
            }
            _uiState.value = loadedState.withSelectedStockProjection()
        }
    }

    /**
     * The record can't be read (the database didn't open): says so for the action held for it. The
     * sheet goes on loading, as what it shows may be a placeholder, and the next action reads again.
     */
    private fun failHeldActions() {
        val heldWrite = pendingSave != null || pendingPatchWrite != null
        val heldDelete = pendingDelete != null
        pendingSave = null
        pendingPatchWrite = null
        pendingDelete = null
        _uiState.update {
            it.copy(
                isSaving = false,
                isDeleting = false,
                saveEntryResult = if (heldWrite) SaveEntryResult.FAILURE else it.saveEntryResult,
                deleteEntryResult = if (heldDelete) DeleteEntryResult.FAILURE else it.deleteEntryResult,
            )
        }
    }

    /** For an action just held: the load it waits for, started again if it failed. */
    private fun ensureLoading() {
        if (loadEntryJob?.isActive != true) loadEntries?.invoke()
    }

    private fun MedicationLogEntryUiState.withSelectedStockProjection(): MedicationLogEntryUiState {
        val selectedMedicineUuid = selectedMedicineUuidForStock()
        return copy(
            selectedStockProjection = stockProjections.firstOrNull { projection ->
                projection.medicine.uuid == selectedMedicineUuid
            },
        )
    }

    private fun MedicationLogEntryUiState.selectedMedicineUuidForStock(): UUID? {
        return when {
            isEditing -> resolvedMedicine?.uuid
            sourceGroupUuid != null -> resolvedMedicine?.uuid
            else -> medicineDraft.selectedMedicineUuid ?: resolvedMedicine?.uuid
        }
    }

}

data class MedicationLogEntryUiState(
    val editingEntryIds: List<String> = emptyList(),
    val medicineDraft: MedicinePickerUiState = defaultMedicineDraft(),
    val doseInstructionDraft: DoseInstructionDraftUiState =
        defaultMedicineDraft().toDoseInstructionDraft(),
    val resolvedMedicine: Medicine? = null,
    val selectedStockProjection: MedicineStockProjection? = null,
    val doseAmountDelta: Double? = null,
    // PATCH_ON only: the wear-time row. Off = the patch stays on until a removal is recorded.
    val patchWear: PatchWearDraft = PatchWearDraft(),
    // Set once the user changes the row, so a late plan load does not overwrite it.
    val isPatchWearEdited: Boolean = false,
    val sourceGroupUuid: UUID? = null,
    val scheduleTimeUuid: UUID? = null,
    val sourceGroupName: String? = null,
    val sourceGroupColorKey: MedicationGroupColorKey? = null,
    val sourceGroupIsArchived: Boolean = false,
    // The edited patch has its own removal time: taken off by hand, so no wear time ends it.
    val patchRemovedByHand: Boolean = false,
    val scheduledFor: LocalDateTime? = null,
    val sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    val sourceGroupNextScheduledFor: LocalDateTime? = null,
    // Provenance badge for an existing entry being edited (manual vs imported).
    // Null for quick-log/new entries and scheduled group entries.
    val recordIndicator: MedicationLogRecordIndicator? = null,
    val countText: String = "1",
    val appliedDate: LocalDate = LocalDate.now(),
    val appliedTime: LocalTime = LocalTime.now().withSecond(0).withNano(0),
    val appliedZoneId: ZoneId = ZoneId.systemDefault(),
    // Which pass of a repeated fall-back hour the date and time mean: the record's, or the
    // clock's when the sheet opened. Null when that moment was in no such hour (repeatedHourOffset).
    val appliedOffset: ZoneOffset? = ZonedDateTime.now(appliedZoneId).repeatedHourOffset(),
    // [appliedOffset] as it opened: the pass a picked date and time start from (pickedAt).
    val openedOffset: ZoneOffset? = appliedOffset,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val isSaved: Boolean = false,
    val errorMessageRes: Int? = null,
    val saveEntryResult: SaveEntryResult? = null,
    val deleteEntryResult: DeleteEntryResult? = null,
    val isScheduleFulfillmentWarningVisible: Boolean = false,
    // Its confirm button: Save, or the patch sheet action that opened it.
    @StringRes val scheduleFulfillmentWarningConfirmRes: Int = R.string.save,
    val savedCrossZoneZoneText: String? = null,
    val postLogStockWarning: PostLogStockWarning? = null,
    // The patch sheet's inline error: a time that would take the patch off before it went on.
    val patchErrorRes: Int? = null,
    // The patch sheet's status row: a removal by hand, picked and not yet saved.
    val patchRemovedAtDraft: Instant? = null,
    // The patch sheet's status row: "Still wearing it" (its X), drafted and not yet saved. The
    // patch's wear time and removal time go with Save.
    val patchEndCleared: Boolean = false,
    // Set by a patch sheet action as it closes the sheet: its snackbar's message.
    @StringRes val patchMessage: Int? = null,
    // An edit's date and time as loaded, as appliedAt() read them then.
    val loadedAppliedAt: ZonedDateTime? = null,
    // The edited record's own application instant, seconds and all: the pickers drop them.
    val loadedAppliedInstant: Instant? = null,
) {
    /**
     * Whether the patch sheet holds something its Save would write: a date or time of application
     * other than the loaded one, a wear time or removal time other than [patch]'s, or "Still
     * wearing it". A removal by hand picked at the very instant a patch came off by its wear time is
     * still one to save.
     */
    fun hasUnsavedPatchEdit(patch: PatchFacts?): Boolean {
        if (patch == null || loadedAppliedAt == null) return false
        return appliedAt() != loadedAppliedAt ||
            patchWear.hours != patch.record.patchWearHours ||
            (patchRemovedAtDraft != null && patchRemovedAtDraft != patch.record.patchRemovedAt) ||
            patchEndCleared
    }

    val count: Int
        get() = parseMedicationCountText(countText)

    val isEditing: Boolean
        get() = editingEntryIds.isNotEmpty()

    val isBulkEditing: Boolean
        get() = editingEntryIds.size > 1

    val canDelete: Boolean
        get() = isEditing

    // A bulk edit changes only the time, so it leaves each record's wear time alone; a patch
    // taken off by hand has none (the record sheet opens on one for a slot of several records
    // logged apart).
    val showsPatchWear: Boolean
        get() = !isBulkEditing && !patchRemovedByHand && resolvedApplicationTypeForDose(
            preparationType = resolvedMedicine?.preparation?.type
                ?: doseInstructionDraft.preparationType,
            doseInstructionDraft = doseInstructionDraft,
        ) == MedicationApplicationType.PATCH_ON

    private val isActualDoseDeltaCapableForm: Boolean
        get() = isActualDoseDeltaForm(
            preparationType = resolvedMedicine?.preparation?.type
                ?: doseInstructionDraft.preparationType,
            applicationType = resolvedApplicationTypeForDose(
                preparationType = resolvedMedicine?.preparation?.type
                    ?: doseInstructionDraft.preparationType,
                doseInstructionDraft = doseInstructionDraft,
            ),
        )

    // New logs of measured forms get the interactive stepper.
    val allowsActualDoseDelta: Boolean
        get() = !isEditing &&
                isActualDoseDeltaCapableForm &&
                scheduledNativeAmount != null

    // Reopening a logged measured dose that was adjusted shows the planned
    // amount and its delta read-only (the delta is frozen at log time and is
    // not re-editable). Only single-entry edits carry a delta into state.
    val showActualDoseDeltaReadOnly: Boolean
        get() = isEditing &&
                (doseAmountDelta ?: 0.0) != 0.0 &&
                isActualDoseDeltaCapableForm &&
                scheduledNativeAmount != null

    val effectiveActualAmount: Double?
        get() {
            val scheduledAmount = scheduledNativeAmount ?: return null
            return effectiveActualDoseAmount(
                scheduledAmount = scheduledAmount,
                doseAmountDelta = doseAmountDelta,
            )
        }

    internal val scheduledNativeAmount: Double?
        get() {
            val instruction = runCatching { doseInstructionDraft.toDoseInstruction() }.getOrNull()
                ?: return null
            return when (val preparation = resolvedMedicine?.preparation) {
                is MedicinePreparation.InjectionSingleUseVial ->
                    if (instruction == DoseInstruction.WholeUnit) {
                        preparation.strengthMgPerVial
                    } else {
                        null
                    }

                is MedicinePreparation.InjectionMultiUseVial ->
                    (instruction as? DoseInstruction.VolumeMl)?.valueMl

                is MedicinePreparation.GelContainer ->
                    (instruction as? DoseInstruction.WeightGrams)?.valueGrams

                else -> null
            }
        }

    /** The date and time drafted, in [appliedZoneId], on [appliedOffset]'s pass of a repeated hour. */
    fun appliedAt(): ZonedDateTime =
        ZonedDateTime.ofLocal(LocalDateTime.of(appliedDate, appliedTime), appliedZoneId, appliedOffset)

    /** The drafted application instant: the record's own, to the second, until its date or time is edited. */
    fun appliedInstant(): Instant {
        val drafted = appliedAt()
        return loadedAppliedInstant?.takeIf { drafted == loadedAppliedAt } ?: drafted.toInstant()
    }

    fun shouldWarnScheduleWillNotBeFulfilled(): Boolean {
        return shouldWarnScheduleWillNotBeFulfilled(
            sourceGroupUuid = sourceGroupUuid,
            scheduledFor = scheduledFor,
            sourceGroupPreviousScheduledFor = sourceGroupPreviousScheduledFor,
            sourceGroupNextScheduledFor = sourceGroupNextScheduledFor,
            appliedAt = appliedAt()
        )
    }
}

/**
 * The plan record a save of this new log would write, for the stock preview; null for an
 * edit, a log with no plan slot, or a draft that doesn't save yet.
 */
internal fun MedicationLogEntryUiState.previewPendingEntry(): MedicationLogEntry? {
    if (isEditing) return null
    val medicine = resolvedMedicine ?: return null
    val groupUuid = sourceGroupUuid ?: return null
    val slotScheduledFor = scheduledFor ?: return null
    return runCatching {
        val preparationType = medicine.preparation.type
        val applicationType = resolvedApplicationTypeForDose(
            preparationType = preparationType,
            doseInstructionDraft = doseInstructionDraft,
        )
        MedicationLogEntry(
            uuid = UUID(0L, 0L),
            medicine = medicine,
            category = medicine.category,
            applicationType = applicationType,
            doseInstruction = if (applicationType == MedicationApplicationType.PATCH_OFF) {
                DoseInstruction.Noop
            } else {
                doseInstructionDraft.toDoseInstruction()
            },
            equivalentE2Mg = null,
            sourceGroupUuid = groupUuid,
            appliedAt = appliedAt().toInstant(),
            appliedAtTimeZoneId = appliedZoneId.id,
            scheduledFor = slotScheduledFor,
            count = resolvedMedicationCountForSave(
                applicationType = applicationType,
                countText = countText,
                preparationType = preparationType,
            ),
            scheduleTimeUuid = scheduleTimeUuid,
        )
    }.getOrNull()
}

data class MedicationLogEntryQuickLogRequest(
    val groupId: UUID,
    val scheduleTimeUuid: UUID? = null,
    val scheduledFor: LocalDateTime,
    // A quick-logged PATCH_OFF slot has no medicine — see the PATCH_OFF rule.
    val medicine: Medicine?,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val medicationCount: Int,
    val sourceGroupName: String? = null,
    val sourceGroupColorKey: MedicationGroupColorKey? = null,
    val sourceGroupIsArchived: Boolean = false,
    val sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    val sourceGroupNextScheduledFor: LocalDateTime? = null,
    // The plan item's wear time as the caller showed it: a Save can come before the plan loads.
    val patchWearHours: Double? = null,
    // The plan item's SC/IM flag as the caller showed it: a Save can come before the plan loads.
    val isSubcutaneous: Boolean? = null,
)

data class MedicationLogEntryEditSnapshot(
    val entries: List<MedicationLogEntry>,
    /** The "Remove patch" record that ends the one patch in [entries], if any. */
    val patchRemoval: MedicationLogEntry? = null,
    val sourceGroupName: String? = null,
    val sourceGroupColorKey: MedicationGroupColorKey? = null,
    val sourceGroupIsArchived: Boolean = false,
    val sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    val sourceGroupNextScheduledFor: LocalDateTime? = null,
)

private data class PendingSaveRequest(
    val editingEntryUuids: List<UUID>,
    val lockedMedicineUuid: UUID?,
    val selectedMedicineUuid: UUID?,
    val medicineDraft: MedicinePickerUiState,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val isEditing: Boolean,
    val sourceGroupUuid: UUID?,
    val scheduleTimeUuid: UUID?,
    val appliedAt: Instant,
    val appliedAtTimeZoneId: String,
    val appliedZoneId: ZoneId,
    val scheduledFor: LocalDateTime?,
    val count: Int,
    val doseAmountDelta: Double?,
    val patchWearHours: Double?,
    val patchRemovedAt: Instant?,
    val patchEndCleared: Boolean = false,
    val isSubcutaneous: Boolean? = null,
)

private data class PendingDeleteRequest(
    val editingEntryUuids: List<UUID>,
)

// Compared by identity: reopening the same sheet later is a new session.
private class SheetSession(val key: List<Any?>)

enum class SaveEntryResult {
    FAILURE,

    /** Nothing written: the slot already had this dose, so the sheet closes. */
    ALREADY_LOGGED,
}

enum class DeleteEntryResult {
    FAILURE,
}

internal fun isMedicationLogEntryBusy(uiState: MedicationLogEntryUiState): Boolean {
    return uiState.isLoading ||
            uiState.isSaving ||
            uiState.isDeleting ||
            uiState.isSaved
}

internal fun normalizeEditingEntryIds(entryIds: Collection<String>): List<String> {
    return entryIds.mapNotNull { entryId ->
        runCatching { UUID.fromString(entryId).toString() }.getOrNull()
    }.distinct()
}

internal fun isActualDoseDeltaForm(
    preparationType: MedicinePreparationType?,
    applicationType: MedicationApplicationType,
): Boolean = applicationType.isCompatibleWith(preparationType) &&
        (preparationType == MedicinePreparationType.INJECTION_SINGLE_USE_VIAL ||
                preparationType == MedicinePreparationType.INJECTION_MULTI_USE_VIAL ||
                preparationType == MedicinePreparationType.GEL_CONTAINER)

internal fun buildEditingUiState(
    entries: List<MedicationLogEntry>,
    sourceGroup: MedicationGroup? = null,
    sourceGroupName: String? = null,
    sourceGroupColorKey: MedicationGroupColorKey? = null,
    sourceGroupIsArchived: Boolean = false,
    sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    sourceGroupNextScheduledFor: LocalDateTime? = null,
): MedicationLogEntryUiState? {
    val representativeEntry = entries.firstOrNull() ?: return null
    val editableEntries = if (canBulkEditTogether(entries)) entries else listOf(representativeEntry)
    val appliedZoneId = displayZoneOf(representativeEntry)
    val appliedAtZoned = representativeEntry.appliedAt.atZone(appliedZoneId)
    val appliedAtLocal = appliedAtZoned.toLocalDateTime()
    val matchingSourceGroup = sourceGroup?.takeIf { group ->
        group.uuid == representativeEntry.sourceGroupUuid
    }
    val hasMatchingSourceGroupSnapshot = representativeEntry.sourceGroupUuid != null &&
            !sourceGroupName.isNullOrBlank()

    return MedicationLogEntryUiState(
        editingEntryIds = editableEntries.map { entry -> entry.uuid.toString() },
        medicineDraft = medicineDraftForEntry(representativeEntry),
        doseInstructionDraft = doseInstructionDraftForEntry(representativeEntry),
        resolvedMedicine = representativeEntry.medicine,
        sourceGroupUuid = representativeEntry.sourceGroupUuid,
        scheduleTimeUuid = representativeEntry.scheduleTimeUuid,
        sourceGroupName = matchingSourceGroup?.name
            ?: sourceGroupName?.takeIf { hasMatchingSourceGroupSnapshot },
        sourceGroupColorKey = matchingSourceGroup?.colorKey
            ?: sourceGroupColorKey?.takeIf { hasMatchingSourceGroupSnapshot },
        sourceGroupIsArchived = matchingSourceGroup?.isArchived()
            ?: (hasMatchingSourceGroupSnapshot && sourceGroupIsArchived),
        patchRemovedByHand = representativeEntry.patchRemovedAt != null,
        scheduledFor = representativeEntry.scheduledFor,
        // In the record's zone, as the status readers pick them (PlanTimeline.isOnTime).
        // A loaded plan's neighbours win even when null: the snapshot's were picked in the device zone.
        sourceGroupPreviousScheduledFor = representativeEntry.scheduledFor?.let { scheduledFor ->
            if (matchingSourceGroup != null) {
                matchingSourceGroup.timeline.previousDoseAt(scheduledFor, zoneId = appliedZoneId)
            } else {
                sourceGroupPreviousScheduledFor?.takeIf { hasMatchingSourceGroupSnapshot }
            }
        },
        sourceGroupNextScheduledFor = representativeEntry.scheduledFor?.let { scheduledFor ->
            if (matchingSourceGroup != null) {
                matchingSourceGroup.timeline.nextDoseAt(scheduledFor)
            } else {
                sourceGroupNextScheduledFor?.takeIf { hasMatchingSourceGroupSnapshot }
            }
        },
        recordIndicator = medicationLogRecordIndicator(representativeEntry),
        countText = normalizeMedicationCount(
            applicationType = representativeEntry.applicationType,
            count = representativeEntry.count,
            preparationType = representativeEntry.medicine?.preparation?.type,
        ).toString(),
        // Carry the frozen delta only for single-entry edits; bulk edits may span
        // entries with differing deltas, so the read-only line is suppressed.
        doseAmountDelta = representativeEntry.doseAmountDelta
            .takeIf { editableEntries.size == 1 },
        patchWear = PatchWearDraft.of(representativeEntry.patchWearHours),
        appliedZoneId = appliedZoneId,
        appliedOffset = appliedAtZoned.repeatedHourOffset(),
        appliedDate = appliedAtLocal.toLocalDate(),
        appliedTime = appliedAtLocal.toLocalTime().withSecond(0).withNano(0)
    ).let { state ->
        state.copy(loadedAppliedAt = state.appliedAt(), loadedAppliedInstant = representativeEntry.appliedAt)
    }
}

// Builds a picker draft from a logged entry. A PATCH_OFF log has no medicine;
// its draft keeps the PATCH_OFF route and resolves no medicine.
internal fun medicineDraftForEntry(entry: MedicationLogEntry): MedicinePickerUiState {
    val medicine = entry.medicine
    return if (medicine != null) {
        medicineDraftFromMedicine(medicine, entry.applicationType)
    } else {
        defaultMedicineDraft(
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_OFF,
        )
    }
}

internal fun doseInstructionDraftForEntry(entry: MedicationLogEntry): DoseInstructionDraftUiState {
    return doseInstructionDraftFromInstruction(
        applicationType = entry.applicationType,
        preparationType = preparationTypeForNullableMedicine(
            medicine = entry.medicine,
            applicationType = entry.applicationType,
        ),
        doseInstruction = entry.doseInstruction,
        isSubcutaneous = entry.isSubcutaneous,
    )
}

private fun medicineDraftForQuickLog(
    medicine: Medicine?,
    applicationType: MedicationApplicationType,
): MedicinePickerUiState {
    return if (medicine != null) {
        medicineDraftFromMedicine(medicine, applicationType)
    } else {
        defaultMedicineDraft(
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_OFF,
        )
    }
}

private fun MedicationLogEntryEditSnapshot.matchingEntries(entryUuids: List<UUID>): MedicationLogEntryEditSnapshot? {
    if (entryUuids.isEmpty()) {
        return null
    }

    val entriesByUuid = entries.associateBy(MedicationLogEntry::uuid)
    val matchingEntries = entryUuids.mapNotNull(entriesByUuid::get)
    return takeIf { matchingEntries.isNotEmpty() }?.copy(entries = matchingEntries)
}

private fun MedicationLogEntryEditSnapshot.toEditingUiState(): MedicationLogEntryUiState? {
    return buildEditingUiState(
        entries = entries,
        sourceGroupName = sourceGroupName,
        sourceGroupColorKey = sourceGroupColorKey,
        sourceGroupIsArchived = sourceGroupIsArchived,
        sourceGroupPreviousScheduledFor = sourceGroupPreviousScheduledFor,
        sourceGroupNextScheduledFor = sourceGroupNextScheduledFor,
    )
}

internal fun buildQuickLogUiState(
    groupId: UUID,
    group: MedicationGroup?,
    scheduleTimeUuid: UUID? = null,
    scheduledFor: LocalDateTime,
    medicine: Medicine?,
    applicationType: MedicationApplicationType,
    doseInstruction: DoseInstruction,
    medicationCount: Int,
    patchWearHours: Double? = null,
    isSubcutaneous: Boolean? = null,
    sourceGroupName: String? = null,
    sourceGroupColorKey: MedicationGroupColorKey? = null,
    sourceGroupIsArchived: Boolean = false,
    sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    sourceGroupNextScheduledFor: LocalDateTime? = null,
    appliedAt: ZonedDateTime,
    isLoading: Boolean = false,
): MedicationLogEntryUiState {
    val matchingMedication = group?.matchingMedicationFor(
        medicineUuid = medicine?.uuid,
        applicationType = applicationType,
        doseInstruction = doseInstruction,
        scheduledFor = scheduledFor,
    )
    // The caller's copy stands in until the plan is here.
    val planWearHours = if (group != null) {
        matchingMedication?.patchWearHours
    } else {
        patchWearHours
    }
    val planIsSubcutaneous = if (group != null) {
        matchingMedication?.isSubcutaneous
    } else {
        isSubcutaneous
    }
    return MedicationLogEntryUiState(
        patchWear = PatchWearDraft.of(planWearHours),
        medicineDraft = medicineDraftForQuickLog(medicine, applicationType),
        doseInstructionDraft = doseInstructionDraftFromInstruction(
            applicationType = applicationType,
            preparationType = preparationTypeForNullableMedicine(
                medicine = medicine,
                applicationType = applicationType,
            ),
            doseInstruction = doseInstruction,
            isSubcutaneous = planIsSubcutaneous,
        ),
        resolvedMedicine = medicine,
        sourceGroupUuid = groupId,
        scheduleTimeUuid = scheduleTimeUuid,
        sourceGroupName = group?.name ?: sourceGroupName,
        sourceGroupColorKey = group?.colorKey ?: sourceGroupColorKey,
        sourceGroupIsArchived = group?.isArchived() ?: sourceGroupIsArchived,
        scheduledFor = scheduledFor,
        sourceGroupPreviousScheduledFor = group?.timeline?.previousDoseAt(scheduledFor) ?: sourceGroupPreviousScheduledFor,
        sourceGroupNextScheduledFor = group?.timeline?.nextDoseAt(scheduledFor) ?: sourceGroupNextScheduledFor,
        countText = normalizeMedicationCount(
            applicationType = applicationType,
            count = medicationCount,
            preparationType = medicine?.preparation?.type,
        ).toString(),
        appliedDate = appliedAt.toLocalDate(),
        appliedTime = appliedAt.toLocalTime().withSecond(0).withNano(0),
        appliedZoneId = appliedAt.zone,
        appliedOffset = appliedAt.repeatedHourOffset(),
        isLoading = isLoading,
    )
}

private fun preparationTypeForNullableMedicine(
    medicine: Medicine?,
    applicationType: MedicationApplicationType,
): MedicinePreparationType {
    return medicine?.preparation?.type ?: when (applicationType) {
        MedicationApplicationType.PATCH_OFF -> MedicinePreparationType.PATCH_OFF
        MedicationApplicationType.ORAL,
        MedicationApplicationType.SUBLINGUAL,
        MedicationApplicationType.INJECTION,
        MedicationApplicationType.GEL,
        MedicationApplicationType.PATCH_ON -> MedicinePreparationType.PILL
    }
}

internal fun canBulkEditTogether(entries: List<MedicationLogEntry>): Boolean {
    if (entries.size <= 1) {
        return true
    }

    val firstEntry = entries.first()
    return entries.all { entry ->
        entry.medicineUuid == firstEntry.medicineUuid &&
                entry.applicationType == firstEntry.applicationType &&
                entry.doseInstruction == firstEntry.doseInstruction &&
                entry.sourceGroupUuid == firstEntry.sourceGroupUuid &&
                entry.scheduleTimeUuid == firstEntry.scheduleTimeUuid &&
                entry.appliedAt == firstEntry.appliedAt &&
                entry.scheduledFor == firstEntry.scheduledFor &&
                entry.count == firstEntry.count
    }
}

internal fun shouldWarnScheduleWillNotBeFulfilled(
    sourceGroupUuid: UUID?,
    scheduledFor: LocalDateTime?,
    sourceGroupPreviousScheduledFor: LocalDateTime?,
    sourceGroupNextScheduledFor: LocalDateTime?,
    appliedAt: ZonedDateTime,
): Boolean {
    if (sourceGroupUuid == null || scheduledFor == null) {
        return false
    }

    return !isWithinScheduleFulfillmentWindow(
        scheduledFor = scheduledFor,
        appliedAt = appliedAt,
        previousScheduledFor = sourceGroupPreviousScheduledFor,
        nextScheduledFor = sourceGroupNextScheduledFor
    )
}

/**
 * The patch sheet's record as saved ([facts]), and the "Remove patch" records: the one that can
 * end it moves with a drafted application time.
 */
data class PatchSheetFacts(
    val facts: PatchFacts,
    val removals: List<MedicationLogEntry> = emptyList(),
) {
    /** [record], the patch as drafted, with the record that could end it ([removalOf]). */
    fun drafted(record: MedicationLogEntry): PatchFacts = PatchFacts(record, removalOf(record, removals))
}

// The one patch first, then only its removal: pairing every patch is quadratic.
internal fun patchSheetFacts(records: List<MedicationLogEntry>, uuid: UUID): PatchSheetFacts? {
    val patch = records.firstOrNull { record ->
        record.uuid == uuid && record.applicationType == MedicationApplicationType.PATCH_ON
    } ?: return null
    val removals = records.filter { record -> record.applicationType == MedicationApplicationType.PATCH_OFF }
    return PatchSheetFacts(facts = PatchFacts(patch, removalOf(patch, removals)), removals = removals)
}
