package com.mkx.hrttracker.ui.catalog

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicineContainerOverfullException
import com.mkx.hrttracker.data.repository.MedicineIdentityCollisionException
import com.mkx.hrttracker.data.repository.MedicineLockedException
import com.mkx.hrttracker.data.repository.MedicineReferencedByActiveGroupException
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.StockReceived
import com.mkx.hrttracker.data.repository.StockRecount
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.isArchived
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.ui.medication.PatchSpecKind
import com.mkx.hrttracker.util.systemLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.util.UUID
import javax.inject.Inject

/**
 * Backs `MedicineDetailScreen`. Owns:
 *  - the currently-observed [Medicine] (live from [MedicineRepository.observeByUuid]);
 *  - the list of active groups that still reference the medicine — the input
 *    to the archive-blocking guard;
 *  - the locked flag (true if any log row references the medicine, which the
 *    repo enforces server-side for `updatePreparation`).
 *
 * Display-name edits and preparation edits each go through their own typed
 * result so the screen can render distinct messages — locked vs identity
 * collision vs referenced-by-group are each user-actionable in different
 * ways.
 */
@HiltViewModel
class MedicineDetailViewModel @Inject constructor(
    private val medicineRepository: MedicineRepository,
    medicationGroupRepository: MedicationGroupRepository,
    private val stockRepository: MedicineStockRepository,
    private val settingsRepository: SettingsRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val medicineUuid: UUID = run {
        val raw = checkNotNull(savedStateHandle.get<String>(MEDICINE_ID_ARG)) {
            "MedicineDetailViewModel requires a medicineId nav argument."
        }
        UUID.fromString(raw)
    }

    // Tracks the lock state independently of the live medicine flow so a
    // user-initiated refresh re-asks the repo without waiting for an
    // upstream emission.
    private val isLockedFlow = MutableStateFlow(false)
    private val displayNameTextFlow = MutableStateFlow<String?>(null)
    private val archiveResultFlow = MutableStateFlow<MedicineArchiveResult?>(null)
    private val saveResultFlow = MutableStateFlow<MedicineDetailSaveResult?>(null)
    private val stockMutationResultFlow = MutableStateFlow<MedicineStockMutationResult?>(null)
    private var stockMutationJob: Job? = null

    // Seed from the eagerly-cached repo StateFlows so the first composition
    // lands on a populated screen (medicine != null, stock subcard present)
    // instead of a centered loading spinner that pops to populated content.
    private val _uiState = MutableStateFlow(initialUiStateFromCaches(medicationGroupRepository))
    val uiState: StateFlow<MedicineDetailUiState> = _uiState.asStateFlow()

    init {
        // One collector keeps the assembled UI state in lockstep with every
        // upstream flow — there is no second writer to _uiState other than
        // setPreparationDraft (UI-owned local state).
        viewModelScope.launch {
            combine(
                medicineRepository.observeByUuid(medicineUuid),
                medicationGroupRepository.observeGroups().map { it.orEmpty() },
                isLockedFlow,
                combine(
                    displayNameTextFlow,
                    combine(
                        archiveResultFlow,
                        saveResultFlow,
                        stockMutationResultFlow,
                    ) { archiveResult, saveResult, stockMutationResult ->
                        MutationResults(
                            archiveResult = archiveResult,
                            saveResult = saveResult,
                            stockMutationResult = stockMutationResult,
                        )
                    },
                    settingsRepository.settingsState,
                    stockRepository.observeProjections()
                        .map { projections ->
                            projections.firstOrNull { projection ->
                                projection.medicine.uuid == medicineUuid
                            }
                        },
                ) { displayNameDraft, mutationResults, settingsState, stockProjection ->
                    ResultsAndSettings(
                        displayNameDraft = displayNameDraft,
                        archiveResult = mutationResults.archiveResult,
                        saveResult = mutationResults.saveResult,
                        stockMutationResult = mutationResults.stockMutationResult,
                        firstDayOfWeek = settingsState.firstDayOfWeekOption
                            .resolve(systemLocale()),
                        stockProjection = stockProjection,
                    )
                },
            ) { medicine, groups, isLocked, derived ->
                buildState(
                    medicine = medicine,
                    groups = groups,
                    isLocked = isLocked,
                    displayNameDraft = derived.displayNameDraft,
                    archiveResult = derived.archiveResult,
                    saveResult = derived.saveResult,
                    stockMutationResult = derived.stockMutationResult,
                    firstDayOfWeek = derived.firstDayOfWeek,
                    stockProjection = derived.stockProjection,
                )
            }.collect { state ->
                _uiState.update { current ->
                    // Preserve preparationDraft from the UI side; nothing
                    // upstream owns it.
                    val stockProjection = if (current.archiveInProgress) {
                        current.stockProjection
                    } else {
                        state.stockProjection
                    }
                    val preservedState = state.copy(
                        preparationDraft = current.preparationDraft,
                        stockProjection = stockProjection,
                        showAdjustSheet = current.showAdjustSheet,
                        showDisableConfirmation = current.showDisableConfirmation,
                        adjustSheetActiveTab = current.adjustSheetActiveTab,
                        pendingEnableTracking = current.pendingEnableTracking,
                        archiveInProgress = current.archiveInProgress,
                        showEditSheet = current.showEditSheet,
                        editSaving = current.editSaving,
                        displayNameTaken = current.displayNameTaken,
                        stockSaving = current.stockSaving,
                    )
                    consumeOpenOptInRequestIfReady(preservedState)
                }
            }
        }

        refreshLockState()
    }

    fun refreshLockState() {
        viewModelScope.launch {
            try {
                isLockedFlow.value = medicineRepository.isLocked(medicineUuid)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The database didn't open. Opening the edit sheet asks again, and a save
                // checks the lock itself.
            }
        }
    }

    fun updateDisplayNameText(text: String) {
        displayNameTextFlow.value = text
        clearDisplayNameTaken()
    }

    // Each opening starts from the saved name and preparation: a refused or abandoned edit is not
    // kept. Both drafts live here, not in the sheet, so they stay together while it is open.
    fun openEditSheet() {
        val medicine = _uiState.value.medicine ?: return
        displayNameTextFlow.value = null
        // A record logged since this page opened locks the preparation: ask again.
        refreshLockState()
        _uiState.update {
            it.copy(
                showEditSheet = true,
                displayNameText = medicine.displayName.orEmpty(),
                displayNameTaken = false,
                preparationDraft = medicine.savedPreparationDraft(),
            )
        }
    }

    // HrtSheetScaffold holds the sheet still while it saves, so a save's result always lands in
    // the opening of the sheet that sent it.
    fun closeEditSheet() {
        _uiState.update { it.copy(showEditSheet = false, displayNameTaken = false) }
    }

    /** An edit to the sheet's preparation may resolve a collision, as a rename does. */
    fun updateEditPreparationDraft(draft: MedicinePreparationDraftUiState) {
        _uiState.update { it.copy(preparationDraft = draft, displayNameTaken = false) }
    }

    private fun clearDisplayNameTaken() {
        if (_uiState.value.displayNameTaken) _uiState.update { it.copy(displayNameTaken = false) }
    }

    /** Drops the result toast/snackbar after the UI consumes it. */
    fun clearSaveResult() {
        saveResultFlow.value = null
    }

    fun clearArchiveResult() {
        archiveResultFlow.value = null
    }

    fun clearStockMutationResult() {
        stockMutationResultFlow.value = null
    }

    fun setPreparationDraft(draft: MedicinePreparationDraftUiState?) {
        _uiState.update { it.copy(preparationDraft = draft) }
    }

    fun openAdjustSheet(initialTab: AdjustSheetTab = AdjustSheetTab.RECEIVED) {
        _uiState.update {
            it.copy(
                showAdjustSheet = true,
                adjustSheetActiveTab = initialTab,
                pendingEnableTracking = false,
            )
        }
    }

    fun closeAdjustSheet() {
        _uiState.update {
            it.copy(
                showAdjustSheet = false,
                pendingEnableTracking = false,
            )
        }
    }

    fun openOptIn() {
        _uiState.update {
            it.copy(
                showAdjustSheet = true,
                adjustSheetActiveTab = AdjustSheetTab.RECEIVED,
                pendingEnableTracking = true,
            )
        }
    }

    fun openOpenContainerDialog() {
        _uiState.update { it.copy(showOpenContainerDialog = true) }
    }

    fun closeOpenContainerDialog() {
        _uiState.update { it.copy(showOpenContainerDialog = false) }
    }

    fun submitOpenContainerAmount(amount: Double): Job = launchStockMutation {
        medicineRepository.applySetOpenContainerAmount(medicineUuid, amount)
        _uiState.update { it.copy(showOpenContainerDialog = false) }
    }

    fun openDisableConfirmation() {
        _uiState.update { it.copy(showDisableConfirmation = true) }
    }

    fun closeDisableConfirmation() {
        _uiState.update { it.copy(showDisableConfirmation = false) }
    }

    fun confirmDisableTracking(): Job {
        _uiState.update { it.copy(showDisableConfirmation = false) }
        return launchStockMutation(
            onFailure = {
                _uiState.update { it.copy(showDisableConfirmation = true) }
            },
        ) {
            medicineRepository.disableTracking(medicineUuid)
        }
    }

    fun confirmEnableTracking(
        unitsRemaining: Double?,
        openContainerAmount: Double?,
        unitsLastTotal: Double?,
    ): Job = launchStockMutation {
        medicineRepository.enableTracking(
            uuid = medicineUuid,
            initialUnitsRemaining = unitsRemaining,
            initialOpenContainerAmount = openContainerAmount,
            initialUnitsLastTotal = unitsLastTotal,
        )
    }

    fun submitWarnAt(days: Int): Job = launchStockMutation {
        medicineRepository.updateWarnAtDaysRemaining(medicineUuid, days)
    }

    fun previewRunway(hypotheticalStock: MedicineStock): RunwayProjection? {
        return stockRepository.previewRunway(medicineUuid, hypotheticalStock)
    }

    fun submitRecount(recount: StockRecount): Job {
        if (!_uiState.value.showAdjustSheet) return ignoredStockMutation()
        return launchStockMutation {
            if (closePendingEnableAdjustSheet()) return@launchStockMutation
            medicineRepository.applyRecount(medicineUuid, recount)
            _uiState.update { it.copy(showAdjustSheet = false) }
        }
    }

    fun submitReceived(received: StockReceived): Job {
        if (!_uiState.value.showAdjustSheet) return ignoredStockMutation()
        return launchStockMutation {
            if (_uiState.value.pendingEnableTracking) {
                val medicine = _uiState.value.stockProjection?.medicine
                val initialUnitsRemaining = (medicine?.stock?.unitsRemaining ?: 0.0) +
                        received.unitsReceived
                // The stock mutator owns container topology details, including
                // auto-opening the first received container when no open amount
                // exists. The sheet passes the counted total and leaves the open
                // amount unset so that behavior stays centralized.
                medicineRepository.enableTracking(
                    uuid = medicineUuid,
                    initialUnitsRemaining = initialUnitsRemaining,
                    initialOpenContainerAmount = null,
                    initialUnitsLastTotal = initialUnitsRemaining,
                )
                _uiState.update {
                    it.copy(
                        showAdjustSheet = false,
                        pendingEnableTracking = false,
                    )
                }
            } else {
                medicineRepository.applyReceived(medicineUuid, received)
                _uiState.update { it.copy(showAdjustSheet = false) }
            }
        }
    }

    private fun ignoredStockMutation(): Job = viewModelScope.launch {}

    private fun closePendingEnableAdjustSheet(): Boolean {
        if (!_uiState.value.pendingEnableTracking) return false
        _uiState.update {
            it.copy(
                showAdjustSheet = false,
                pendingEnableTracking = false,
            )
        }
        return true
    }

    private fun consumeOpenOptInRequestIfReady(
        state: MedicineDetailUiState,
    ): MedicineDetailUiState {
        if (savedStateHandle.get<Boolean>(OPEN_OPT_IN_ARG) != true) return state
        val projection = state.stockProjection ?: return state
        savedStateHandle[OPEN_OPT_IN_ARG] = false
        if (projection.medicine.stock.trackingEnabled) return state
        if (projection.medicine.preparation is MedicinePreparation.PatchOff) return state
        return state.copy(
            showAdjustSheet = true,
            adjustSheetActiveTab = AdjustSheetTab.RECEIVED,
            pendingEnableTracking = true,
        )
    }

    private fun launchStockMutation(
        onFailure: (() -> Unit)? = null,
        block: suspend () -> Unit,
    ): Job {
        stockMutationJob?.takeIf(Job::isActive)?.let { return it }

        lateinit var job: Job
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                onFailure?.invoke()
                stockMutationResultFlow.value = MedicineStockMutationResult.FAILURE
            } finally {
                if (stockMutationJob == job) {
                    stockMutationJob = null
                    _uiState.update { it.copy(stockSaving = false) }
                }
            }
        }
        stockMutationJob = job
        _uiState.update { it.copy(stockSaving = true) }
        job.start()
        return job
    }

    fun saveDisplayName(): Job = viewModelScope.launch {
        val draft = displayNameTextFlow.value ?: return@launch
        val sanitized = draft.trim().takeIf(String::isNotBlank)
        runCatching {
            medicineRepository.setDisplayName(medicineUuid, sanitized)
        }.onSuccess {
            saveResultFlow.value = MedicineDetailSaveResult.SUCCESS
            refreshReminders()
        }.onFailure { error ->
            saveResultFlow.value = saveFailure(error)
        }
    }

    // The edit sheet's save: the buffered display name and, when the medicine is unlocked, the
    // user-edited preparation, in one repository transaction. The name is part of the identity, so
    // the two are checked together; a refusal saves neither and leaves the sheet open with what was
    // typed. Another medication with that drug, strength and name is shown under the name field
    // (displayNameTaken); any other refusal is a toast. Success closes the sheet.
    fun saveAll(
        preparation: MedicinePreparation?,
        displayDoseUnit: com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit? = null,
    ): Job = viewModelScope.launch {
        if (_uiState.value.editSaving) return@launch
        val displayNameDraft = displayNameTextFlow.value
        _uiState.update { it.copy(editSaving = true) }
        val result = runCatching {
            if (displayNameDraft != null || preparation != null) {
                medicineRepository.updateDetails(
                    uuid = medicineUuid,
                    rename = displayNameDraft != null,
                    displayName = displayNameDraft?.trim()?.takeIf(String::isNotBlank),
                    preparation = preparation,
                    displayDoseUnit = displayDoseUnit,
                )
            }
        }
        val error = result.exceptionOrNull()
        if (error is CancellationException) throw error
        if (error != null) {
            val taken = error is MedicineIdentityCollisionException
            // Records arrived since the lock was read: the open sheet locks its preparation, back
            // at the saved one it now shows, so a retry saves the rename alone.
            val locked = error is MedicineLockedException
            if (locked) isLockedFlow.value = true
            _uiState.update {
                it.copy(
                    editSaving = false,
                    displayNameTaken = taken,
                    preparationDraft = if (locked) {
                        it.medicine?.savedPreparationDraft() ?: it.preparationDraft
                    } else {
                        it.preparationDraft
                    },
                )
            }
            if (!taken) saveResultFlow.value = saveFailure(error)
            return@launch
        }
        if (preparation != null) isLockedFlow.value = medicineRepository.isLocked(medicineUuid)
        // The name draft stays until the next opening, so the closing sheet does not show the old
        // name before the saved one arrives.
        _uiState.update { it.copy(editSaving = false, showEditSheet = false, displayNameTaken = false) }
        saveResultFlow.value = MedicineDetailSaveResult.SUCCESS
        if (displayNameDraft != null || preparation != null) refreshReminders()
    }

    fun savePreparation(
        preparation: MedicinePreparation,
        displayDoseUnit: com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit? = null,
    ): Job = viewModelScope.launch {
        runCatching {
            medicineRepository.updatePreparation(
                uuid = medicineUuid,
                preparation = preparation,
                displayDoseUnit = displayDoseUnit,
            )
        }.onSuccess {
            saveResultFlow.value = MedicineDetailSaveResult.SUCCESS
            // The preparation update may have unlocked nothing, but the
            // medicine's identityKey changed — re-read isLocked to be safe.
            isLockedFlow.value = medicineRepository.isLocked(medicineUuid)
            refreshReminders()
        }.onFailure { error ->
            saveResultFlow.value = saveFailure(error)
        }
    }

    private suspend fun refreshReminders() {
        withContext(NonCancellable) {
            runCatching { medicationReminderScheduler.rescheduleAll() }
        }
    }

    fun archive(): Job? {
        // Defensive client-side guard: even if the user taps archive when
        // the button was momentarily enabled (between an upstream emission
        // and the disabled state propagating), do not submit. The repo
        // still throws if a group is added concurrently — handled below.
        if (_uiState.value.linkedActiveSlots.isNotEmpty()) {
            return null
        }
        _uiState.update { it.copy(archiveInProgress = true) }
        return viewModelScope.launch {
            // The archive is irreversible; complete it and publish its result
            // even if the entry is torn down mid-write. The nav lock already
            // blocks the back/chrome teardown vectors on this pushed route, so
            // this is belt-and-suspenders matching the bulk-delete convention.
            withContext(NonCancellable) {
                runCatching { medicineRepository.archive(medicineUuid) }
                    .onSuccess { archiveResultFlow.value = MedicineArchiveResult.SUCCESS }
                    .onFailure { error ->
                        _uiState.update { it.copy(archiveInProgress = false) }
                        archiveResultFlow.value = when (error) {
                            is MedicineReferencedByActiveGroupException ->
                                MedicineArchiveResult.FAILURE_REFERENCED_BY_ACTIVE_GROUP

                            else -> MedicineArchiveResult.FAILURE_OTHER
                        }
                    }
            }
        }
    }

    private fun initialUiStateFromCaches(
        medicationGroupRepository: MedicationGroupRepository,
    ): MedicineDetailUiState {
        val medicine = medicineRepository.getCachedActiveMedicine(medicineUuid)
        if (medicine == null) {
            return MedicineDetailUiState()
        }
        return buildState(
            medicine = medicine,
            groups = medicationGroupRepository.getCachedGroups().orEmpty(),
            isLocked = false,
            displayNameDraft = null,
            archiveResult = null,
            saveResult = null,
            stockMutationResult = null,
            firstDayOfWeek = settingsRepository.settingsState.value.firstDayOfWeekOption
                .resolve(systemLocale()),
            stockProjection = stockRepository.getCachedProjection(medicineUuid),
        )
    }

    private fun buildState(
        medicine: Medicine?,
        groups: List<MedicationGroup>,
        isLocked: Boolean,
        displayNameDraft: String?,
        archiveResult: MedicineArchiveResult?,
        saveResult: MedicineDetailSaveResult?,
        stockMutationResult: MedicineStockMutationResult?,
        firstDayOfWeek: DayOfWeek,
        stockProjection: MedicineStockProjection?,
    ): MedicineDetailUiState {
        val linkedActiveSlots = if (medicine == null) {
            emptyList()
        } else {
            groups.asSequence()
                .filterNot(MedicationGroup::isArchived)
                .flatMap { group ->
                    group.medications.asSequence()
                        .filter { medication -> medication.medicineUuid == medicineUuid }
                        .map { medication ->
                            LinkedSlotRow(
                                group = group,
                                doseInstruction = medication.doseInstruction,
                                applicationType = medication.applicationType,
                                count = medication.count,
                            )
                        }
                }
                .sortedWith(
                    compareBy<LinkedSlotRow> { it.group.name.lowercase() }
                        .thenBy { it.applicationType }
                )
                .toList()
        }
        val displayName = displayNameDraft ?: medicine?.displayName.orEmpty()
        return MedicineDetailUiState(
            medicine = medicine,
            isLocked = isLocked,
            linkedActiveSlots = linkedActiveSlots,
            displayNameText = displayName,
            archiveResult = archiveResult,
            saveResult = saveResult,
            stockMutationResult = stockMutationResult,
            firstDayOfWeek = firstDayOfWeek,
            stockProjection = stockProjection,
        )
    }

    private data class MutationResults(
        val archiveResult: MedicineArchiveResult?,
        val saveResult: MedicineDetailSaveResult?,
        val stockMutationResult: MedicineStockMutationResult?,
    )

    private data class ResultsAndSettings(
        val displayNameDraft: String?,
        val archiveResult: MedicineArchiveResult?,
        val saveResult: MedicineDetailSaveResult?,
        val stockMutationResult: MedicineStockMutationResult?,
        val firstDayOfWeek: DayOfWeek,
        val stockProjection: MedicineStockProjection?,
    )

    companion object {
        const val MEDICINE_ID_ARG = "medicineId"
        const val OPEN_OPT_IN_ARG = "openOptIn"
    }
}


data class MedicineDetailUiState(
    val medicine: Medicine? = null,
    val isLocked: Boolean = false,
    val linkedActiveSlots: List<LinkedSlotRow> = emptyList(),
    val displayNameText: String = "",
    val preparationDraft: MedicinePreparationDraftUiState? = null,
    val archiveResult: MedicineArchiveResult? = null,
    val saveResult: MedicineDetailSaveResult? = null,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val stockProjection: MedicineStockProjection? = null,
    val stockMutationResult: MedicineStockMutationResult? = null,
    val showAdjustSheet: Boolean = false,
    val showDisableConfirmation: Boolean = false,
    val showOpenContainerDialog: Boolean = false,
    val adjustSheetActiveTab: AdjustSheetTab = AdjustSheetTab.RECEIVED,
    val pendingEnableTracking: Boolean = false,
    val archiveInProgress: Boolean = false,
    // The edit sheet stays open until its save goes through, so a refused one keeps what was typed.
    val showEditSheet: Boolean = false,
    val editSaving: Boolean = false,
    // The last save was refused because another medication has this drug, strength and name:
    // shown under the name field until the sheet is edited.
    val displayNameTaken: Boolean = false,
    // A stock change is being saved: the stock sheet holds still.
    val stockSaving: Boolean = false,
)

enum class AdjustSheetTab {
    RECEIVED,
    RECOUNT,
}

data class LinkedSlotRow(
    val group: MedicationGroup,
    val doseInstruction: DoseInstruction,
    val applicationType: MedicationApplicationType,
    val count: Int,
)

/**
 * Mirrors the picker's preparation draft but stripped to what the detail
 * editor owns — the medicine's identity (selection + category) is fixed
 * here, only the physical preparation can change.
 */
data class MedicinePreparationDraftUiState(
    val preparationType: com.mkx.hrttracker.model.medication.MedicinePreparationType,
    val pillStrengthMg: String = "",
    val singleUseVialStrengthMg: String = "",
    val concentrationMgPerMl: String = "",
    val vialVolumeMl: String = "",
    val gelConcentrationPercent: String = "",
    val sachetWeightGrams: String = "",
    val containerWeightGrams: String = "",
    val patchSpecKind: PatchSpecKind = PatchSpecKind.TOTAL_MG,
    val patchTotalMg: String = "",
    val patchReleaseRateMcgPerDay: String = "",
    val category: com.mkx.hrttracker.model.medication.MedicationCategory =
        com.mkx.hrttracker.model.medication.MedicationCategory.ESTRADIOL,
    // Custom-medicine raw-mass unit; ignored on catalog medicines (always MG).
    // The typed mass string is interpreted in this unit on save and rescaled
    // back from stored mg when the dialog re-opens.
    val displayDoseUnit: com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit =
        com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit.MG,
)

enum class MedicineArchiveResult {
    SUCCESS,
    FAILURE_REFERENCED_BY_ACTIVE_GROUP,
    FAILURE_OTHER,
}

enum class MedicineDetailSaveResult {
    SUCCESS,
    FAILURE_LOCKED,
    FAILURE_IDENTITY_COLLISION,
    FAILURE_CONTAINER_OVERFULL,
    FAILURE_OTHER,
}

enum class MedicineStockMutationResult {
    SUCCESS,
    FAILURE,
}

// The edit sheet's preparation fields as the medicine has them saved.
private fun Medicine.savedPreparationDraft(): MedicinePreparationDraftUiState =
    preparation.toPreparationDraft(
        displayDoseUnit = if (selection is MedicineSelection.Custom) {
            displayDoseUnit
        } else {
            com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit.MG
        },
        category = category,
    )

// What a refused name or preparation save tells the user. A collision is another medication with
// the same drug, strength and name.
private fun saveFailure(error: Throwable?): MedicineDetailSaveResult = when (error) {
    is MedicineLockedException -> MedicineDetailSaveResult.FAILURE_LOCKED
    is MedicineIdentityCollisionException -> MedicineDetailSaveResult.FAILURE_IDENTITY_COLLISION
    is MedicineContainerOverfullException -> MedicineDetailSaveResult.FAILURE_CONTAINER_OVERFULL
    else -> MedicineDetailSaveResult.FAILURE_OTHER
}
