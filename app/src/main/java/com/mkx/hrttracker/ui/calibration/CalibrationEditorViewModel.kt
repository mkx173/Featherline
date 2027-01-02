package com.mkx.hrttracker.ui.calibration

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import com.mkx.hrttracker.data.repository.retryDatabaseRead
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.util.UPDATING_MIN_HOLD_MILLIS
import kotlinx.coroutines.delay
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.ui.components.ScanMark
import com.mkx.hrttracker.ui.components.UnsavedChangesState
import com.mkx.hrttracker.data.reportscan.BloodReportScanStage
import com.mkx.hrttracker.data.reportscan.BloodReportScanSupport
import com.mkx.hrttracker.data.reportscan.BloodReportScanUnsupportedException
import com.mkx.hrttracker.data.repository.BloodTestRepository
import com.mkx.hrttracker.data.repository.E2EstimateRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.ObservedEstradiolEntryLookup
import com.mkx.hrttracker.data.repository.PkCalibrationStorageRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodTestPanel
import com.mkx.hrttracker.model.bloodtest.BloodTestResultAnalyte
import com.mkx.hrttracker.model.bloodtest.BloodTestResultInput
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.CustomBloodAnalyte
import com.mkx.hrttracker.model.bloodtest.scan.BloodReportScan
import com.mkx.hrttracker.model.bloodtest.scan.BloodReportScanOutcome
import com.mkx.hrttracker.model.medication.timeSinceEntryMillis
import com.mkx.hrttracker.model.pk.E2CalibrationDisposition
import com.mkx.hrttracker.model.pk.E2CalibrationMetadata
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.model.settings.calibrationDefaultUnitFor
import com.mkx.hrttracker.util.AppTimeSource
import com.mkx.hrttracker.util.appLanguageLocale
import com.mkx.hrttracker.util.displayZoneOf
import com.mkx.hrttracker.util.formatCalibrationNumericValue
import com.mkx.hrttracker.util.repeatedHourOffset
import com.mkx.hrttracker.util.zoneDisplayName
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Optional
import java.util.UUID
import javax.inject.Inject

internal val calibrationAnalytes = listOf(
    BloodAnalyteKey.E2,
    BloodAnalyteKey.T,
    BloodAnalyteKey.PROG,
    BloodAnalyteKey.PRL,
    BloodAnalyteKey.FSH,
    BloodAnalyteKey.LH,
)

/** Estradiol and testosterone, the mode's own hormone first: a new entry's rows. */
internal fun defaultCalibrationAnalytesFor(hrtMode: HrtMode): List<BloodAnalyteKey> = when (hrtMode) {
    HrtMode.FEMINIZING -> listOf(BloodAnalyteKey.E2, BloodAnalyteKey.T)
    HrtMode.MASCULINIZING -> listOf(BloodAnalyteKey.T, BloodAnalyteKey.E2)
}

/** [calibrationAnalytes] in the order the editor lists them in this mode. */
internal fun calibrationAnalytesFor(hrtMode: HrtMode): List<BloodAnalyteKey> =
    (defaultCalibrationAnalytesFor(hrtMode) + calibrationAnalytes).distinct()

@HiltViewModel
class CalibrationEditorViewModel @Inject constructor(
    private val bloodTestRepository: BloodTestRepository,
    private val medicationLogRepository: MedicationLogRepository,
    private val settingsRepository: SettingsRepository,
    savedStateHandle: SavedStateHandle,
    private val pkStorageRepository: PkCalibrationStorageRepository,
    private val e2EstimateRepository: E2EstimateRepository,
    private val appTimeSource: AppTimeSource,
    unsavedChanges: UnsavedChangesState = UnsavedChangesState(),
    // Its scanner is present in the play flavor only; see BloodReportScanner.
    private val reportScanSupport: BloodReportScanSupport = BloodReportScanSupport(Optional.empty()),
) : ViewModel() {
    private val savedStateHandle: SavedStateHandle = savedStateHandle
    private val draftSnapshotAdapter =
        Moshi.Builder().build().adapter(CalibrationEditorDraftSnapshot::class.java)
    private val editingPanelUuid = savedStateHandle.get<String>(PANEL_ID_ARG)?.let { panelId ->
        runCatching { UUID.fromString(panelId) }.getOrNull()
    }
    // A new entry's uuid, saved with the form before its first save: a save replayed from a
    // state saved before that save committed then saves the same entry again, not a second one.
    private val newPanelUuid: UUID? = if (editingPanelUuid != null) null else {
        savedStateHandle.get<String>(NEW_PANEL_UUID_KEY)?.let(UUID::fromString)
            ?: UUID.randomUUID().also { savedStateHandle[NEW_PANEL_UUID_KEY] = it.toString() }
    }
    private val defaultZoneId = ZoneId.systemDefault()
    private var latestSettingsState = settingsRepository.settingsState.value
    private val cachedCustomAnalytes = bloodTestRepository.getCachedActiveCustomAnalytes()
    private val cachedEditingPanel = editingPanelUuid?.let(bloodTestRepository::getCachedPanel)

    // The calibration form is almost entirely external input, so its in-progress
    // draft is persisted across process death — the one editor exempt from the
    // "input loss is acceptable" rule.
    private val restoredDraftSnapshot: CalibrationEditorDraftSnapshot? =
        savedStateHandle.get<String>(DRAFT_SNAPSHOT_KEY)?.let { json ->
            runCatching { draftSnapshotAdapter.fromJson(json) }.getOrNull()
        }

    // Once a save/delete succeeds the editor navigates away, so persistence stops (the
    // collector job is cancelled) and the stored snapshot is cleared: otherwise a process
    // death in the post-save window would restore the committed entry as a new unsaved
    // draft and duplicate it on re-save.
    private var draftPersistenceJob: Job? = null
    private val _uiState = MutableStateFlow(
        buildInitialEditorState().copy(
            // Known before the editor opens (the list asked), so the button is there from the first frame.
            canScanReport = editingPanelUuid == null && reportScanSupport.isSupported.value,
        ),
    )
    val uiState: StateFlow<CalibrationEditorUiState> = _uiState.asStateFlow()

    // The form as it first loaded, against which leaving asks to discard. Persisted with the
    // draft, so a restored draft still compares with the entry rather than with itself.
    private var baselineSnapshot: CalibrationEditorDraftSnapshot? =
        savedStateHandle.get<String>(BASELINE_SNAPSHOT_KEY)?.let { json ->
            runCatching { draftSnapshotAdapter.fromJson(json) }.getOrNull()
        }

    /** Whether leaving would lose what the user entered: a value, a note, or the date or time. */
    val hasUnsavedChanges: StateFlow<Boolean> = _uiState
        .filterNot { state -> state.isLoading }
        .map { state ->
            val entered = state.toDraftSnapshot().enteredContent()
            val baseline = baselineSnapshot ?: entered.also { snapshot ->
                baselineSnapshot = snapshot
                savedStateHandle[BASELINE_SNAPSHOT_KEY] = draftSnapshotAdapter.toJson(snapshot)
            }
            !state.isFinished && entered != baseline
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        unsavedChanges.track(this, hasUnsavedChanges)
        observePkReview()
        observeCalibrationDefaultUnits()
        persistDraftSnapshotAcrossProcessDeath()
        if (cachedCustomAnalytes == null) {
            refreshAvailableCustomAnalytes()
        }
        if (restoredDraftSnapshot != null) {
            // The restored draft is the source of truth for the form, so don't reload
            // the panel over the user's in-progress edits. The elapsed-dose readout is
            // derived, so recompute it from the restored collected date/time.
            refreshTimeSinceLastEstradiolDose()
        } else {
            if (editingPanelUuid == null) {
                refreshTimeSinceLastEstradiolDose()
            }
            if (cachedEditingPanel == null) {
                editingPanelUuid?.let(::loadPanelForEditing)
            }
        }
        if (editingPanelUuid == null) {
            viewModelScope.launch {
                runCatching { reportScanSupport.discardAbandonedPages() }
            }
            viewModelScope.launch {
                reportScanSupport.check()
                reportScanSupport.isSupported.collect { supported ->
                    _uiState.update { state -> state.copy(canScanReport = supported) }
                }
            }
        }
    }

    private var openScanJob: Job? = null
    private var scanJob: Job? = null
    private var modelDownloadJob: Job? = null

    /**
     * Opens the scan sheet: its model row shows while the models are not on the phone, which is
     * asked at each opening, so the sheet opens with the row or without it and nothing pops in.
     */
    fun openScanSheet() {
        if (
            reportScanSupport.scanner == null ||
            !reportScanSupport.isSupported.value ||
            openScanJob?.isActive == true ||
            uiState.value.scanSheet != null ||
            isCalibrationEditorBusy(uiState.value) ||
            uiState.value.isScanned
        ) return
        openScanJob = viewModelScope.launch {
            val model = if (reportScanSupport.readModelReady()) null else ReportScanModel.NEEDED
            if (!reportScanSupport.isSupported.value) return@launch
            _uiState.update { state -> state.copy(scanSheet = state.scanSheet ?: ReportScanSheetUiState(model = model)) }
        }
    }

    fun downloadScanModel() {
        val scanner = reportScanSupport.scanner ?: return
        if (modelDownloadJob?.isActive == true) return
        updateScanSheet { sheet -> sheet.copy(model = ReportScanModel.DOWNLOADING, modelProgress = 0f) }
        modelDownloadJob = viewModelScope.launch {
            // The ring shows at least this long: a download that ends at once (the models were
            // there already) can end before the sheet draws a frame of it.
            val startedAt = SystemClock.elapsedRealtime()
            val model = try {
                scanner.downloadModel { progress -> updateScanSheet { sheet -> sheet.copy(modelProgress = progress) } }
                reportScanSupport.markModelReady()
                ReportScanModel.DOWNLOADED
            } catch (e: CancellationException) {
                throw e
            } catch (_: BloodReportScanUnsupportedException) {
                reportScanSupport.markUnsupported()
                ReportScanModel.FAILED
            } catch (e: Exception) {
                ReportScanModel.FAILED
            }
            delay(UPDATING_MIN_HOLD_MILLIS - (SystemClock.elapsedRealtime() - startedAt))
            updateScanSheet { sheet -> sheet.copy(model = model) }
        }
    }

    fun stopScanModelDownload() {
        modelDownloadJob?.cancel()
        updateScanSheet { sheet -> sheet.copy(model = ReportScanModel.NEEDED) }
    }

    /**
     * Reads photographed pages of one report, one after the other, and fills the form with what
     * it can trust from them all; the sheet then says what it filled, and the user checks and saves.
     */
    fun scanReport(images: List<Uri>) {
        val scanner = reportScanSupport.scanner ?: return
        if (images.isEmpty()) return
        if (scanJob?.isActive == true) {
            // Pages that arrive while others are read are not read, and not left in the cache.
            viewModelScope.launch { reportScanSupport.deletePages(images) }
            return
        }
        // The camera can come back to a new ViewModel after a process death: the sheet then opens here.
        _uiState.update { state ->
            state.copy(
                scanSheet = (state.scanSheet ?: ReportScanSheetUiState()).copy(
                    step = ReportScanStep.READING, image = 1, imageCount = images.size,
                    stage = BloodReportScanStage.READING, result = null,
                ),
            )
        }
        scanJob = viewModelScope.launch {
            try {
                reportScanSupport.trackPages(images)
                val result = try {
                    val outcome = BloodReportScan.merge(
                        images.mapIndexed { index, image ->
                            // The stage starts over with the image, or the bar would count this image
                            // as half read for the moment the last one's stage lingers.
                            updateScanSheet { sheet -> sheet.copy(image = index + 1, stage = BloodReportScanStage.READING) }
                            BloodReportScan.read(scanner.scan(image) { stage -> updateScanSheet { sheet -> sheet.copy(stage = stage) } })
                        },
                    )
                    if (outcome == null) {
                        CalibrationScanResult.DifferentReports
                    } else if (outcome.results.isEmpty()) {
                        CalibrationScanResult.NothingFound
                    } else {
                        val typed = uiState.value.drafts.filter { it.valueText.isNotBlank() }.mapNotNull { it.analyteKey }
                        _uiState.update { state -> state.withScannedResults(outcome, latestSettingsState) }
                        outcome.collectedAt?.let { refreshTimeSinceLastEstradiolDose() }
                        // A result for a row the user typed in is not used.
                        val filled = outcome.results.count { it.analyteKey !in typed }
                        CalibrationScanResult.Filled(filled = filled, skipped = outcome.skipped.size + outcome.results.size - filled)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CalibrationScanResult.Failed
                }
                updateScanSheet { sheet -> sheet.copy(step = ReportScanStep.DONE, result = result) }
            } finally {
                // A report shows a name and a record number: its pages go once read, or once the scan stops.
                reportScanSupport.deletePages(images)
            }
        }
    }

    /** The document scanner's screen to launch, or null when it does not open: the sheet then says the scan failed. */
    suspend fun pageScanIntent(activity: Activity): IntentSender? {
        val scanner = reportScanSupport.scanner ?: return null
        return try {
            scanner.pageScanIntent(activity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateScanSheet { sheet -> sheet.copy(step = ReportScanStep.DONE, result = CalibrationScanResult.Failed) }
            null
        }
    }

    /** The pages the document scanner returned. */
    fun scannedPages(result: Intent?): List<Uri> = reportScanSupport.scanner?.scannedPages(result).orEmpty()

    /** Back to choosing images, after a scan that failed. */
    fun retryScan() {
        updateScanSheet { sheet -> sheet.copy(step = ReportScanStep.SOURCE, result = null) }
    }

    /** Gives the scan up at the Cancel tap: one that ends while the sheet slides away must not fill the form. */
    fun cancelScan() {
        scanJob?.cancel()
    }

    /** Closes the scan sheet, stopping a scan or a download it runs; the form keeps what it was given. */
    fun closeScanSheet() {
        openScanJob?.cancel()
        scanJob?.cancel()
        modelDownloadJob?.cancel()
        _uiState.update { state -> state.copy(scanSheet = null) }
    }

    private fun updateScanSheet(change: (ReportScanSheetUiState) -> ReportScanSheetUiState) {
        _uiState.update { state -> state.scanSheet?.let { state.copy(scanSheet = change(it)) } ?: state }
    }

    /** The saved result of the calibrated hormone: its lab-adjustment state, from the same estimate as the list. */
    private fun observePkReview() {
        viewModelScope.launch {
            combine(
                uiState.map { state ->
                    state.drafts.mapNotNull { draft -> draft.resultUuid?.let { draft.analyteKey to it } }
                }.distinctUntilChanged(),
                e2EstimateRepository.observeCalibration(appTimeSource.currentMinute),
                settingsRepository.settingsState.map { it.hrtMode }.distinctUntilChanged(),
            ) { savedResults, state, hrtMode ->
                // Until the run after a mode change lands, the estimate is still the other hormone's.
                val estimate = state.value?.takeIf { it.hormone == hrtMode.primaryHormone }
                    ?: return@combine null
                val resultId = savedResults
                    .firstOrNull { (analyteKey, _) -> analyteKey == estimate.hormone.calibrationAnalyteKey }
                    ?.second
                    ?: return@combine null
                pkCalibrationLabFlag(pkCalibrationScreenState(estimate), resultId)
            }.collect { flag ->
                _uiState.update { it.copy(pkReviewFlag = flag) }
            }
        }
    }

    fun acceptPkLab(resultId: UUID) = savePkDisposition(resultId, E2CalibrationDisposition.REVIEWED)

    fun excludePkLab(resultId: UUID) = savePkDisposition(resultId, E2CalibrationDisposition.EXCLUDED)

    fun reincludePkLab(resultId: UUID) = savePkDisposition(resultId, E2CalibrationDisposition.AUTO)

    /** Saved immediately, independently of form edits; the re-solved estimate then refreshes the flag. */
    private fun savePkDisposition(resultId: UUID, disposition: E2CalibrationDisposition) {
        if (isCalibrationEditorBusy(uiState.value)) return
        _uiState.update { it.copy(isUpdatingPkReview = true, pkReviewFailed = false) }
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    pkStorageRepository.saveMetadata(
                        E2CalibrationMetadata(resultId, disposition, Instant.now())
                    )
                }
                _uiState.update { it.copy(isUpdatingPkReview = false) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { it.copy(isUpdatingPkReview = false, pkReviewFailed = true) }
            }
        }
    }

    fun consumePkReviewFailure() {
        _uiState.update { it.copy(pkReviewFailed = false) }
    }

    private fun buildInitialEditorState(): CalibrationEditorUiState {
        val baseState = cachedEditingPanel?.toEditorState()?.copy(
            customAnalytes = cachedCustomAnalytes.orEmpty(),
        ) ?: run {
            // Now on the clock, on the pass of a repeated fall-back hour it is on.
            val now = appTimeSource.now().atZone(defaultZoneId)
            val collectedDate = now.toLocalDate()
            val collectedTime = now.toLocalTime().withSecond(0).withNano(0)
            val collectedAt = ZonedDateTime
                .ofLocal(LocalDateTime.of(collectedDate, collectedTime), defaultZoneId, now.offset)
                .toInstant()
            CalibrationEditorUiState(
                panelUuid = editingPanelUuid?.toString(),
                isEditing = editingPanelUuid != null,
                isLoading = editingPanelUuid != null,
                collectedDate = collectedDate,
                collectedTime = collectedTime,
                collectedOffset = now.repeatedHourOffset(),
                timeSinceLastEstradiolDoseMillis = if (latestSettingsState.hrtMode == HrtMode.FEMINIZING) {
                    when (
                        val lookup = medicationLogRepository.getObservedLatestEstradiolEntryOnOrBefore(
                            collectedAt
                        )
                    ) {
                        is ObservedEstradiolEntryLookup.Loaded ->
                            timeSinceEntryMillis(target = collectedAt, entry = lookup.entry)

                        ObservedEstradiolEntryLookup.NotLoaded -> null
                    }
                } else {
                    null
                },
                timeSinceLastTestosteroneDoseMillis = if (latestSettingsState.hrtMode == HrtMode.MASCULINIZING) {
                    when (
                        val lookup = medicationLogRepository.getObservedLatestTestosteroneEntryOnOrBefore(
                            collectedAt
                        )
                    ) {
                        is ObservedEstradiolEntryLookup.Loaded ->
                            timeSinceEntryMillis(target = collectedAt, entry = lookup.entry)

                        ObservedEstradiolEntryLookup.NotLoaded -> null
                    }
                } else {
                    null
                },
                customAnalytes = cachedCustomAnalytes.orEmpty(),
                drafts = defaultCalibrationDrafts(latestSettingsState),
                hideReferenceRanges = latestSettingsState.hideReferenceRanges,
                hrtMode = latestSettingsState.hrtMode,
            )
        }
        return restoredDraftSnapshot?.applyTo(baseState, latestSettingsState) ?: baseState
    }

    @OptIn(FlowPreview::class) // Flow.debounce is stable in practice; opt in explicitly.
    private fun persistDraftSnapshotAcrossProcessDeath() {
        draftPersistenceJob = viewModelScope.launch {
            _uiState
                .filterNot { state -> state.isLoading }
                // Coalesce keystroke bursts: persist the settled draft shortly after the
                // user pauses instead of re-deriving the snapshot and re-serializing the
                // whole form to JSON on every character. SavedStateHandle only has to be
                // current by onSaveInstanceState, so a short debounce is loss-free in the
                // realistic process-death path (the app is backgrounded — typing stopped —
                // well before the system kills it).
                .debounce(DRAFT_PERSIST_DEBOUNCE_MS)
                .map { state -> state.toDraftSnapshot() }
                .distinctUntilChanged()
                .collect { snapshot ->
                    savedStateHandle[DRAFT_SNAPSHOT_KEY] = draftSnapshotAdapter.toJson(snapshot)
                }
        }
    }

    // Stop persisting and drop the stored snapshot once the entry is committed. Cancelling
    // the collector guarantees no later emission can re-write the cleared key.
    private fun finishDraftPersistence() {
        draftPersistenceJob?.cancel()
        savedStateHandle[DRAFT_SNAPSHOT_KEY] = null
        savedStateHandle[BASELINE_SNAPSHOT_KEY] = null
        // A form restored from here on is a different entry.
        savedStateHandle[NEW_PANEL_UUID_KEY] = null
    }

    fun updateCollectedDate(date: LocalDate) {
        _uiState.update { state ->
            state.copy(collectedDate = date, collectedDateMark = null)
        }
        refreshTimeSinceLastEstradiolDose()
    }

    fun updateCollectedTime(time: LocalTime) {
        _uiState.update { state ->
            state.copy(collectedTime = time.withSecond(0).withNano(0), collectedTimeMark = null)
        }
        refreshTimeSinceLastEstradiolDose()
    }

    fun updateNotes(value: String) {
        _uiState.update { state ->
            state.copy(notes = value)
        }
    }

    fun updateAnalyteValue(analyteKey: BloodAnalyteKey, value: String) {
        updateDraftValue(
            matchesDraft = { draft -> draft.analyteKey == analyteKey },
            value = value,
        )
    }

    fun updateCustomAnalyteValue(customAnalyteUuid: UUID, value: String) {
        updateDraftValue(
            matchesDraft = { draft -> draft.customAnalyteUuid == customAnalyteUuid },
            value = value,
        )
    }

    private fun updateDraftValue(
        matchesDraft: (CalibrationResultDraftUiState) -> Boolean,
        value: String,
    ) {
        _uiState.update { state ->
            val updatedDrafts = state.drafts.map { draft ->
                if (matchesDraft(draft)) {
                    draft.copy(valueText = value, scanMark = null)
                } else {
                    draft
                }
            }
            state.copy(
                drafts = updatedDrafts,
                invalidDraftKeys = state.invalidDraftKeys.filterNot { invalidDraftKey ->
                    updatedDrafts.any { draft ->
                        draft.draftKey == invalidDraftKey && matchesDraft(draft)
                    }
                }.toSet(),
            )
        }
    }

    fun updateAnalyteUnit(analyteKey: BloodAnalyteKey, unit: BloodUnitKey) {
        _uiState.update { state ->
            state.copy(
                drafts = state.drafts.map { draft ->
                    if (draft.analyteKey == analyteKey) {
                        draft.copy(
                            unit = unit,
                            isUnitUserSelected = true,
                            scanMark = draft.scanMark.takeIf { it == ScanMark.MISSING },
                        )
                    } else {
                        draft
                    }
                }
            )
        }
    }

    fun addAnalyte(analyteKey: BloodAnalyteKey) {
        if (analyteKey !in calibrationAnalytes) {
            return
        }
        _uiState.update { state ->
            if (state.drafts.any { draft -> draft.analyteKey == analyteKey }) {
                state
            } else {
                state.copy(
                    drafts = state.drafts + CalibrationResultDraftUiState(
                        analyteKey = analyteKey,
                        unit = defaultCalibrationUnitFor(analyteKey, latestSettingsState),
                        defaultUnit = defaultCalibrationUnitFor(analyteKey, latestSettingsState),
                    )
                )
            }
        }
    }

    fun addCustomAnalyte(customAnalyte: CustomBloodAnalyte) {
        _uiState.update { state ->
            if (state.drafts.any { draft -> draft.customAnalyteUuid == customAnalyte.uuid }) {
                state
            } else {
                state.copy(
                    drafts = state.drafts + CalibrationResultDraftUiState(
                        customAnalyteUuid = customAnalyte.uuid,
                        customAnalyteAbbreviation = customAnalyte.abbreviation,
                        customAnalyteName = customAnalyte.name,
                        customUnitLabel = customAnalyte.unitLabel,
                    )
                )
            }
        }
    }

    fun removeAnalyte(analyteKey: BloodAnalyteKey) {
        _uiState.update { state ->
            state.copy(
                drafts = state.drafts.filterNot { draft ->
                    draft.analyteKey == analyteKey
                }
            )
        }
    }

    fun removeCustomAnalyte(customAnalyteUuid: UUID) {
        _uiState.update { state ->
            state.copy(
                drafts = state.drafts.filterNot { draft ->
                    draft.customAnalyteUuid == customAnalyteUuid
                }
            )
        }
    }

    fun save() {
        val currentState = uiState.value
        if (isCalibrationEditorBusy(currentState) || !canSaveCalibrationEditorState(currentState)) {
            return
        }
        val invalidDraftKeys = invalidCalibrationDraftKeys(currentState)
        if (invalidDraftKeys.isNotEmpty()) {
            _uiState.update { state ->
                state.copy(
                    invalidDraftKeys = invalidDraftKeys,
                    saveEntryResult = null,
                )
            }
            return
        }

        _uiState.update { state ->
            state.copy(
                isSaving = true,
                invalidDraftKeys = emptySet(),
                saveEntryResult = null,
            )
        }

        viewModelScope.launch {
            val latestState = uiState.value
            val collectedAt = latestState.toCollectedAtInstant()
            val resultInputs = buildResultInputs(latestState)

            runCatching {
                // The user already confirmed the save; entry teardown (back
                // press racing the 1-frame nav-lock gap) must not tear the
                // write in half.
                withContext(NonCancellable) {
                    bloodTestRepository.savePanel(
                        uuid = editingPanelUuid ?: newPanelUuid,
                        collectedAt = collectedAt,
                        collectedAtTimeZoneId = latestState.collectedZoneId.id,
                        notes = latestState.notes,
                        results = resultInputs,
                        now = Instant.now(),
                        isNew = editingPanelUuid == null,
                    )
                }
            }.onSuccess { savedPanelUuid ->
                // Cancel before the state update below so the collector is torn down before
                // it can observe the saved emission and the cleared snapshot stays cleared.
                finishDraftPersistence()
                val pickerOffset = latestState.collectedZoneId.rules.getOffset(collectedAt)
                val deviceOffset = defaultZoneId.rules.getOffset(collectedAt)
                val crossZoneText = if (pickerOffset == deviceOffset) {
                    null
                } else {
                    zoneDisplayName(latestState.collectedZoneId, appLanguageLocale())
                }
                _uiState.update { state ->
                    state.copy(
                        panelUuid = savedPanelUuid.toString(),
                        isSaving = false,
                        isSaved = true,
                        isFinished = true,
                        savedCrossZoneZoneText = crossZoneText,
                    )
                }
            }.onFailure {
                _uiState.update { state ->
                    state.copy(
                        isSaving = false,
                        saveEntryResult = CalibrationSaveEntryResult.FAILURE,
                    )
                }
            }
        }
    }

    fun delete() {
        val panelUuid = editingPanelUuid ?: return
        val currentState = uiState.value
        if (isCalibrationEditorBusy(currentState)) {
            return
        }

        _uiState.update { state ->
            state.copy(
                isDeleting = true,
                deleteEntryResult = null,
            )
        }

        viewModelScope.launch {
            val deleteResult = runCatching {
                withContext(NonCancellable) {
                    bloodTestRepository.deletePanel(panelUuid)
                }
            }.fold(
                onSuccess = { null },
                onFailure = { CalibrationDeleteEntryResult.FAILURE },
            )
            val isDeleted = deleteResult == null
            if (isDeleted) {
                finishDraftPersistence()
            }

            _uiState.update { state ->
                state.copy(
                    isDeleting = false,
                    isDeleted = isDeleted,
                    isFinished = state.isFinished || isDeleted,
                    deleteEntryResult = deleteResult,
                )
            }
        }
    }

    fun consumeSavedState() {
        _uiState.update { state ->
            state.copy(isSaved = false)
        }
    }

    fun consumeCrossZoneToast() {
        _uiState.update { state ->
            state.copy(savedCrossZoneZoneText = null)
        }
    }

    fun consumeDeletedState() {
        _uiState.update { state ->
            state.copy(isDeleted = false)
        }
    }

    fun consumeSaveEntryResult() {
        _uiState.update { state ->
            state.copy(saveEntryResult = null)
        }
    }

    fun consumeDeleteEntryResult() {
        _uiState.update { state ->
            state.copy(deleteEntryResult = null)
        }
    }

    private fun observeCalibrationDefaultUnits() {
        viewModelScope.launch {
            settingsRepository.settingsState.collect { settingsState ->
                val modeChanged = latestSettingsState.hrtMode != settingsState.hrtMode
                latestSettingsState = settingsState
                _uiState.update { state ->
                    val draftsWithUpdatedDefaults = state.drafts.map { draft ->
                        draft.analyteKey?.let { analyteKey ->
                            draft.copy(
                                defaultUnit = defaultCalibrationUnitFor(
                                    analyteKey,
                                    settingsState,
                                )
                            )
                        } ?: draft
                    }
                    if (
                        state.isEditing ||
                        state.notes.isNotBlank() ||
                        state.drafts.any { draft ->
                            draft.resultUuid != null || draft.valueText.isNotBlank()
                        }
                    ) {
                        state.copy(
                            drafts = draftsWithUpdatedDefaults,
                            hideReferenceRanges = settingsState.hideReferenceRanges,
                            hrtMode = settingsState.hrtMode,
                        )
                    } else {
                        state.copy(
                            drafts = draftsWithUpdatedDefaults.map { draft ->
                                if (draft.analyteKey != null && !draft.isUnitUserSelected) {
                                    draft.copy(unit = draft.defaultUnit)
                                } else {
                                    draft
                                }
                            }.let { drafts ->
                                // The settings can load after the form opened.
                                if (state.hrtMode == settingsState.hrtMode) {
                                    drafts
                                } else {
                                    val order = calibrationAnalytesFor(settingsState.hrtMode)
                                    drafts.sortedBy { draft ->
                                        draft.analyteKey?.let(order::indexOf) ?: order.size
                                    }
                                }
                            },
                            hideReferenceRanges = settingsState.hideReferenceRanges,
                            hrtMode = settingsState.hrtMode,
                        )
                    }
                }
                if (modeChanged && !_uiState.value.isEditing && !_uiState.value.isLoading) {
                    refreshTimeSinceLastEstradiolDose()
                }
            }
        }
    }

    private fun loadPanelForEditing(panelUuid: UUID) {
        viewModelScope.launch {
            // While it can't be read (the database didn't open), it goes on loading and reads again:
            // an editor open on no panel would save an empty one over it.
            val panel = flow { emit(bloodTestRepository.getPanel(panelUuid)) }.retryDatabaseRead().first()
            if (panel == null) {
                _uiState.update { state ->
                    state.copy(isLoading = false)
                }
                return@launch
            }

            _uiState.update { state ->
                panel.toEditorState().copy(customAnalytes = state.customAnalytes)
            }
        }
    }

    private fun refreshAvailableCustomAnalytes() {
        viewModelScope.launch {
            val customAnalytes = runCatching {
                bloodTestRepository.getActiveCustomAnalytes()
            }.getOrDefault(emptyList())

            _uiState.update { state ->
                state.copy(customAnalytes = customAnalytes)
            }
        }
    }

    private fun refreshTimeSinceLastEstradiolDose() {
        val targetState = uiState.value
        val targetCollectedAt = targetState.toCollectedAtInstant()
        when (latestSettingsState.hrtMode) {
            HrtMode.FEMINIZING -> {
                when (
                    val lookup =
                        medicationLogRepository.getObservedLatestEstradiolEntryOnOrBefore(targetCollectedAt)
                ) {
                    is ObservedEstradiolEntryLookup.Loaded -> {
                        updateTimeSinceLastEstradiolDose(
                            targetCollectedAt = targetCollectedAt,
                            elapsedMillis = timeSinceEntryMillis(
                                target = targetCollectedAt,
                                entry = lookup.entry,
                            ),
                        )
                        return
                    }

                    ObservedEstradiolEntryLookup.NotLoaded -> Unit
                }

                viewModelScope.launch {
                    val elapsedMillis = timeSinceEntryMillis(
                        target = targetCollectedAt,
                        entry = entryOrNullOnFailure {
                            medicationLogRepository.getLatestEstradiolEntryOnOrBefore(targetCollectedAt)
                        },
                    )
                    updateTimeSinceLastEstradiolDose(
                        targetCollectedAt = targetCollectedAt,
                        elapsedMillis = elapsedMillis,
                    )
                }
            }

            HrtMode.MASCULINIZING -> {
                when (
                    val lookup =
                        medicationLogRepository.getObservedLatestTestosteroneEntryOnOrBefore(targetCollectedAt)
                ) {
                    is ObservedEstradiolEntryLookup.Loaded -> {
                        updateTimeSinceLastTestosteroneDose(
                            targetCollectedAt = targetCollectedAt,
                            elapsedMillis = timeSinceEntryMillis(
                                target = targetCollectedAt,
                                entry = lookup.entry,
                            ),
                        )
                        return
                    }

                    ObservedEstradiolEntryLookup.NotLoaded -> Unit
                }

                viewModelScope.launch {
                    val elapsedMillis = timeSinceEntryMillis(
                        target = targetCollectedAt,
                        entry = entryOrNullOnFailure {
                            medicationLogRepository.getLatestTestosteroneEntryOnOrBefore(targetCollectedAt)
                        },
                    )
                    updateTimeSinceLastTestosteroneDose(
                        targetCollectedAt = targetCollectedAt,
                        elapsedMillis = elapsedMillis,
                    )
                }
            }
        }
    }

    /** With the database not open, the field has no time since the last dose, as with no dose. */
    private suspend fun entryOrNullOnFailure(read: suspend () -> MedicationLogEntry?): MedicationLogEntry? = try {
        read()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private fun updateTimeSinceLastEstradiolDose(
        targetCollectedAt: Instant,
        elapsedMillis: Long?,
    ) {
        _uiState.update { state ->
            if (state.toCollectedAtInstant() != targetCollectedAt) {
                state
            } else {
                state.copy(timeSinceLastEstradiolDoseMillis = elapsedMillis)
            }
        }
    }

    private fun updateTimeSinceLastTestosteroneDose(
        targetCollectedAt: Instant,
        elapsedMillis: Long?,
    ) {
        _uiState.update { state ->
            if (state.toCollectedAtInstant() != targetCollectedAt) {
                state
            } else {
                state.copy(timeSinceLastTestosteroneDoseMillis = elapsedMillis)
            }
        }
    }

    // A row left blank isn't saved, as a removed one: an existing result cleared is deleted.
    private fun buildResultInputs(
        state: CalibrationEditorUiState,
    ): List<BloodTestResultInput> {
        return state.drafts.mapNotNull { draft -> draft.toResultInput() }
    }

    private fun CalibrationResultDraftUiState.toResultInput(): BloodTestResultInput? {
        val parsedValue = parseCalibrationNumericInput(valueText) ?: return null
        return analyteKey?.let { builtinAnalyteKey ->
            BloodTestResultInput.Builtin(
                uuid = resultUuid,
                analyteKey = builtinAnalyteKey,
                unit = checkNotNull(unit),
                value = parsedValue,
            )
        } ?: BloodTestResultInput.Custom(
            uuid = resultUuid,
            customAnalyteUuid = checkNotNull(customAnalyteUuid),
            value = parsedValue,
        )
    }

    private fun BloodTestPanel.toEditorState(): CalibrationEditorUiState {
        val panelZone = displayZoneOf(collectedAtTimeZoneId, defaultZoneId)
        val collectedAtZoned = collectedAt.atZone(panelZone)
        val collectedDateTime = collectedAtZoned.toLocalDateTime()
        val drafts = results.map { result ->
            when (val analyte = result.analyte) {
                is BloodTestResultAnalyte.Builtin -> {
                    val storedUnit = BloodUnitKey.fromStorageValue(result.unitSnapshot)
                    CalibrationResultDraftUiState(
                        analyteKey = analyte.key,
                        resultUuid = result.uuid,
                        valueText = formatCalibrationNumericValue(result.value),
                        unit = storedUnit ?: defaultCalibrationUnitFor(
                            analyte.key,
                            latestSettingsState
                        ),
                        defaultUnit = defaultCalibrationUnitFor(analyte.key, latestSettingsState),
                        originalUnit = storedUnit,
                    )
                }

                is BloodTestResultAnalyte.Custom -> CalibrationResultDraftUiState(
                    customAnalyteUuid = analyte.uuid,
                    customAnalyteAbbreviation = analyte.abbreviation,
                    customAnalyteName = analyte.name,
                    customUnitLabel = result.unitSnapshot,
                    resultUuid = result.uuid,
                    valueText = formatCalibrationNumericValue(result.value),
                )
            }
        }

        return CalibrationEditorUiState(
            panelUuid = uuid.toString(),
            isEditing = true,
            isLoading = false,
            collectedDate = collectedDateTime.toLocalDate(),
            collectedTime = collectedDateTime.toLocalTime().withSecond(0).withNano(0),
            collectedZoneId = panelZone,
            collectedOffset = collectedAtZoned.repeatedHourOffset(),
            timeSinceLastEstradiolDoseMillis = timeSinceLastEstradiolDoseMillis,
            timeSinceLastTestosteroneDoseMillis = timeSinceLastTestosteroneDoseMillis,
            notes = notes.orEmpty(),
            drafts = drafts,
            hideReferenceRanges = latestSettingsState.hideReferenceRanges,
            hrtMode = latestSettingsState.hrtMode,
        )
    }

    companion object {
        const val PANEL_ID_ARG = "panelId"
        private const val DRAFT_SNAPSHOT_KEY = "calibrationDraft"
        private const val BASELINE_SNAPSHOT_KEY = "calibrationDraftBaseline"
        private const val NEW_PANEL_UUID_KEY = "calibrationNewPanelUuid"
        private const val DRAFT_PERSIST_DEBOUNCE_MS = 250L
    }
}

data class CalibrationEditorUiState(
    val panelUuid: String? = null,
    val isEditing: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val isSaved: Boolean = false,
    val isDeleted: Boolean = false,
    // Saved or deleted, for good: the exit pop consumes isSaved and isDeleted, while the ViewModel
    // lives on through the exit transition, its form still apart from where it started.
    val isFinished: Boolean = false,
    val saveEntryResult: CalibrationSaveEntryResult? = null,
    val deleteEntryResult: CalibrationDeleteEntryResult? = null,
    val collectedDate: LocalDate = LocalDate.now(),
    val collectedTime: LocalTime = LocalTime.now().withSecond(0).withNano(0),
    val collectedZoneId: ZoneId = ZoneId.systemDefault(),
    // Which pass of a repeated fall-back hour the date and time mean: the panel's, or the
    // clock's when the form opened. Null when that moment was in no such hour (repeatedHourOffset).
    val collectedOffset: ZoneOffset? = null,
    /** The date's and time's marks after a scan; [ScanMark.MISSING] shows them empty and keeps Save off. */
    val collectedDateMark: ScanMark? = null,
    val collectedTimeMark: ScanMark? = null,
    val savedCrossZoneZoneText: String? = null,
    val timeSinceLastEstradiolDoseMillis: Long? = null,
    val timeSinceLastTestosteroneDoseMillis: Long? = null,
    val notes: String = "",
    val customAnalytes: List<CustomBloodAnalyte> = emptyList(),
    val invalidDraftKeys: Set<String> = emptySet(),
    val drafts: List<CalibrationResultDraftUiState> = defaultCalibrationDrafts(),
    val hideReferenceRanges: Boolean = false,
    val hrtMode: HrtMode = HrtMode.FEMINIZING,
    /** Lab-adjustment review state of the saved E2 result; null when it needs no note. */
    val pkReviewFlag: PkCalibrationLabRowFlag? = null,
    val isUpdatingPkReview: Boolean = false,
    val pkReviewFailed: Boolean = false,
    /** Whether this phone can scan a report into a new entry. */
    val canScanReport: Boolean = false,
    /** A scan has filled the form: one per new entry, so two reports never share a date. */
    val isScanned: Boolean = false,
    /** The scan sheet; null when it is closed. */
    val scanSheet: ReportScanSheetUiState? = null,
)

/** The scan sheet: choosing images (with the model row while the models are missing), reading, done. */
data class ReportScanSheetUiState(
    val step: ReportScanStep = ReportScanStep.SOURCE,
    /** The model row; null when the models were on the phone as the sheet opened. */
    val model: ReportScanModel? = null,
    val modelProgress: Float = 0f,
    /** Which of [imageCount] images the scan is on, from 1, and how far into it. */
    val image: Int = 0,
    val imageCount: Int = 0,
    val stage: BloodReportScanStage = BloodReportScanStage.READING,
    val result: CalibrationScanResult? = null,
)

enum class ReportScanStep { SOURCE, READING, DONE }

enum class ReportScanModel { NEEDED, DOWNLOADING, FAILED, DOWNLOADED }

sealed interface CalibrationScanResult {
    data class Filled(val filled: Int, val skipped: Int) : CalibrationScanResult
    data object NothingFound : CalibrationScanResult
    /** The images' collected times lie more than an hour apart: nothing filled. */
    data object DifferentReports : CalibrationScanResult
    data object Failed : CalibrationScanResult
}

/**
 * The form with a scan's results in it, each marked [ScanMark.READ]: the collected date and time
 * when the report gives them, and each result's value and unit. A test the report prints whose
 * value the form cannot take gets an empty row marked [ScanMark.MISSING], and so do the date and
 * time when the report has none. A blank row the scan did not reach goes, so the form holds what
 * the report has; a value the user typed stays, and when the scan fills no row, so do the date and
 * time.
 */
internal fun CalibrationEditorUiState.withScannedResults(
    outcome: BloodReportScanOutcome,
    settingsState: SettingsState,
): CalibrationEditorUiState {
    val typed = drafts.filter { draft -> draft.valueText.isNotBlank() }.mapNotNullTo(mutableSetOf()) { it.analyteKey }
    val scanned = outcome.results.associateBy { result -> result.analyteKey }.filterKeys { key -> key !in typed }
    val missing = outcome.unread.filterTo(mutableSetOf()) { key -> key in calibrationAnalytes && key !in typed }
    val kept = drafts.filterNot { draft ->
        draft.valueText.isBlank() && draft.analyteKey !in scanned && draft.analyteKey !in missing
    }
    val filled = kept.map { draft ->
        val result = scanned[draft.analyteKey]
        when {
            result != null -> draft.copy(
                valueText = formatCalibrationNumericValue(result.value),
                unit = result.unit,
                isUnitUserSelected = true,
                scanMark = ScanMark.READ,
            )
            draft.analyteKey in missing -> draft.copy(scanMark = ScanMark.MISSING)
            else -> draft
        }
    }
    val added = (scanned.keys + missing)
        .filter { key -> kept.none { draft -> draft.analyteKey == key } }
        .sortedBy(calibrationAnalytesFor(settingsState.hrtMode)::indexOf)
        .map { key ->
            val result = scanned[key]
            val defaultUnit = defaultCalibrationUnitFor(key, settingsState)
            CalibrationResultDraftUiState(
                analyteKey = key,
                valueText = result?.let { formatCalibrationNumericValue(it.value) }.orEmpty(),
                unit = result?.unit ?: defaultUnit,
                defaultUnit = defaultUnit,
                isUnitUserSelected = result != null,
                scanMark = if (result != null) ScanMark.READ else ScanMark.MISSING,
            )
        }
    val collectedAt = outcome.collectedAt?.takeIf { scanned.isNotEmpty() }
    val collectedAtMark = when {
        scanned.isEmpty() -> null
        collectedAt != null -> ScanMark.READ
        else -> ScanMark.MISSING
    }
    val filledKeys = scanned.keys.map(BloodAnalyteKey::storageValue).toSet()
    return copy(
        drafts = filled + added,
        invalidDraftKeys = invalidDraftKeys - filledKeys,
        collectedDate = collectedAt?.toLocalDate() ?: collectedDate,
        collectedTime = collectedAt?.toLocalTime() ?: collectedTime,
        collectedOffset = if (collectedAt != null) null else collectedOffset,
        collectedDateMark = collectedAtMark ?: collectedDateMark,
        collectedTimeMark = collectedAtMark ?: collectedTimeMark,
        isScanned = isScanned || scanned.isNotEmpty(),
    )
}

enum class CalibrationSaveEntryResult {
    FAILURE,
}

enum class CalibrationDeleteEntryResult {
    FAILURE,
}

data class CalibrationResultDraftUiState(
    val analyteKey: BloodAnalyteKey? = null,
    val customAnalyteUuid: UUID? = null,
    val customAnalyteAbbreviation: String? = null,
    val customAnalyteName: String? = null,
    val customUnitLabel: String? = null,
    val resultUuid: UUID? = null,
    val valueText: String = "",
    val unit: BloodUnitKey? = analyteKey?.let(::defaultCalibrationUnitFor),
    val defaultUnit: BloodUnitKey? = analyteKey?.let(::defaultCalibrationUnitFor),
    val originalUnit: BloodUnitKey? = null,
    val isUnitUserSelected: Boolean = false,
    // ponytail: not kept across a process death; the row and its value are, only the mark goes.
    val scanMark: ScanMark? = null,
) {
    val draftKey: String
        get() = analyteKey?.storageValue ?: "custom:${checkNotNull(customAnalyteUuid)}"
}

internal fun defaultCalibrationDrafts(
    settingsState: SettingsState = SettingsState(),
): List<CalibrationResultDraftUiState> {
    return defaultCalibrationAnalytesFor(settingsState.hrtMode).map { analyteKey ->
        val defaultUnit = defaultCalibrationUnitFor(analyteKey, settingsState)
        CalibrationResultDraftUiState(
            analyteKey = analyteKey,
            unit = defaultUnit,
            defaultUnit = defaultUnit,
        )
    }
}

// At least one result; a row left blank is left out, as if removed (buildResultInputs).
internal fun canSaveCalibrationEditorState(state: CalibrationEditorUiState): Boolean {
    if (state.collectedDateMark == ScanMark.MISSING || state.collectedTimeMark == ScanMark.MISSING) return false
    return state.drafts.any { draft -> draft.valueText.isNotBlank() }
}

internal fun isCalibrationEditorBusy(state: CalibrationEditorUiState): Boolean {
    return state.isLoading ||
            state.scanSheet != null ||
            state.isUpdatingPkReview ||
            state.isSaving ||
            state.isDeleting ||
            state.isFinished
}

// What was typed but isn't a number. A blank row is not one: it is left out.
internal fun invalidCalibrationDraftKeys(state: CalibrationEditorUiState): Set<String> {
    return state.drafts.mapNotNull { draft ->
        if (draft.valueText.isNotBlank() && parseCalibrationNumericInput(draft.valueText) == null) {
            draft.draftKey
        } else {
            null
        }
    }.toSet()
}

internal fun calibrationAnalyteOptions(
    state: CalibrationEditorUiState,
): List<BloodAnalyteKey> {
    val presentAnalytes = state.drafts.mapNotNull(CalibrationResultDraftUiState::analyteKey).toSet()
    return calibrationAnalytesFor(state.hrtMode).filterNot(presentAnalytes::contains)
}

internal sealed interface CalibrationAddAnalyteOption {
    val optionKey: String

    data class Builtin(
        val analyteKey: BloodAnalyteKey,
    ) : CalibrationAddAnalyteOption {
        override val optionKey: String = analyteKey.storageValue
    }

    data class Custom(
        val customAnalyte: CustomBloodAnalyte,
    ) : CalibrationAddAnalyteOption {
        override val optionKey: String = "custom:${customAnalyte.uuid}"
    }
}

internal fun calibrationAddAnalyteOptions(
    state: CalibrationEditorUiState,
): List<CalibrationAddAnalyteOption> {
    val presentBuiltinAnalytes =
        state.drafts.mapNotNull(CalibrationResultDraftUiState::analyteKey).toSet()
    val presentCustomAnalytes =
        state.drafts.mapNotNull(CalibrationResultDraftUiState::customAnalyteUuid).toSet()
    val builtinOptions = calibrationAnalytesFor(state.hrtMode)
        .filterNot(presentBuiltinAnalytes::contains)
        .map(CalibrationAddAnalyteOption::Builtin)
    val customOptions = state.customAnalytes
        .filterNot { customAnalyte -> customAnalyte.uuid in presentCustomAnalytes }
        .map(CalibrationAddAnalyteOption::Custom)
    return builtinOptions + customOptions
}

internal fun calibrationAllowedUnitsFor(analyteKey: BloodAnalyteKey): List<BloodUnitKey> {
    val canonicalUnit = BloodTestCatalog.canonicalUnitFor(analyteKey)
    return BloodTestCatalog.definitionFor(analyteKey).allowedUnits
        .sortedWith(compareBy<BloodUnitKey>({ it != canonicalUnit }, BloodUnitKey::ordinal))
}

internal fun defaultCalibrationUnitFor(
    analyteKey: BloodAnalyteKey,
    settingsState: SettingsState = SettingsState(),
): BloodUnitKey {
    return settingsState.calibrationDefaultUnitFor(analyteKey)
}

/** The collected date and time in [CalibrationEditorUiState.collectedZoneId], on [CalibrationEditorUiState.collectedOffset]'s pass. */
internal fun CalibrationEditorUiState.toCollectedAtInstant(): Instant {
    return ZonedDateTime
        .ofLocal(LocalDateTime.of(collectedDate, collectedTime), collectedZoneId, collectedOffset)
        .toInstant()
}

// Process-death snapshot of the calibration form's user input. Stored as JSON in
// SavedStateHandle using primitive encodings (epoch day/second, storage values, uuid
// strings) so it survives without parcelization. Derived fields (default unit,
// elapsed-dose readout, validation flags, the custom-analyte catalog) are recomputed.
@JsonClass(generateAdapter = true)
internal data class CalibrationEditorDraftSnapshot(
    val collectedDateEpochDay: Long,
    val collectedTimeSecondOfDay: Int,
    val collectedZoneId: String,
    val notes: String,
    val drafts: List<CalibrationResultDraftSnapshot>,
    val collectedOffsetSeconds: Int? = null,
    val collectedDateMissing: Boolean = false,
    val collectedTimeMissing: Boolean = false,
    val isScanned: Boolean = false,
)

@JsonClass(generateAdapter = true)
internal data class CalibrationResultDraftSnapshot(
    val analyteKey: String? = null,
    val customAnalyteUuid: String? = null,
    val customAnalyteAbbreviation: String? = null,
    val customAnalyteName: String? = null,
    val customUnitLabel: String? = null,
    val resultUuid: String? = null,
    val valueText: String = "",
    val unit: String? = null,
    val originalUnit: String? = null,
    val isUnitUserSelected: Boolean = false,
)

internal fun CalibrationEditorUiState.toDraftSnapshot(): CalibrationEditorDraftSnapshot {
    return CalibrationEditorDraftSnapshot(
        collectedDateEpochDay = collectedDate.toEpochDay(),
        collectedTimeSecondOfDay = collectedTime.toSecondOfDay(),
        collectedZoneId = collectedZoneId.id,
        collectedOffsetSeconds = collectedOffset?.totalSeconds,
        collectedDateMissing = collectedDateMark == ScanMark.MISSING,
        collectedTimeMissing = collectedTimeMark == ScanMark.MISSING,
        isScanned = isScanned,
        notes = notes,
        drafts = drafts.map { draft ->
            CalibrationResultDraftSnapshot(
                analyteKey = draft.analyteKey?.storageValue,
                customAnalyteUuid = draft.customAnalyteUuid?.toString(),
                customAnalyteAbbreviation = draft.customAnalyteAbbreviation,
                customAnalyteName = draft.customAnalyteName,
                customUnitLabel = draft.customUnitLabel,
                resultUuid = draft.resultUuid?.toString(),
                valueText = draft.valueText,
                unit = draft.unit?.storageValue,
                originalUnit = draft.originalUnit?.storageValue,
                isUnitUserSelected = draft.isUnitUserSelected,
            )
        },
    )
}

// What the user entered, the blank rows left out, so rows and default units that follow the
// settings while the form is untouched don't read as edits.
internal fun CalibrationEditorDraftSnapshot.enteredContent(): CalibrationEditorDraftSnapshot {
    return copy(
        notes = notes.trim(),
        // The pass the form opened on, not something entered (and absent from older baselines).
        collectedOffsetSeconds = null,
        drafts = drafts
            .filter { draft -> draft.valueText.isNotBlank() }
            .map { draft ->
                CalibrationResultDraftSnapshot(
                    analyteKey = draft.analyteKey,
                    customAnalyteUuid = draft.customAnalyteUuid,
                    valueText = draft.valueText.trim(),
                    unit = draft.unit,
                )
            },
    )
}

internal fun CalibrationEditorDraftSnapshot.applyTo(
    base: CalibrationEditorUiState,
    settingsState: SettingsState,
): CalibrationEditorUiState {
    return base.copy(
        isLoading = false,
        collectedDate = LocalDate.ofEpochDay(collectedDateEpochDay),
        collectedTime = LocalTime.ofSecondOfDay(collectedTimeSecondOfDay.toLong()),
        collectedZoneId = runCatching { ZoneId.of(collectedZoneId) }
            .getOrDefault(base.collectedZoneId),
        // None saved is the draft's own: its time is on a repeated hour's first pass, whatever
        // pass [base] opened on. An out-of-range offset reads as none.
        collectedOffset = collectedOffsetSeconds
            ?.let { seconds -> runCatching { ZoneOffset.ofTotalSeconds(seconds) }.getOrNull() },
        collectedDateMark = ScanMark.MISSING.takeIf { collectedDateMissing },
        collectedTimeMark = ScanMark.MISSING.takeIf { collectedTimeMissing },
        isScanned = isScanned,
        notes = notes,
        drafts = drafts.map { draft -> draft.toDraftUiState(settingsState) },
    )
}

private fun CalibrationResultDraftSnapshot.toDraftUiState(
    settingsState: SettingsState,
): CalibrationResultDraftUiState {
    val resolvedAnalyteKey = BloodAnalyteKey.fromStorageValue(analyteKey)
    return CalibrationResultDraftUiState(
        analyteKey = resolvedAnalyteKey,
        customAnalyteUuid = customAnalyteUuid?.let { runCatching { UUID.fromString(it) }.getOrNull() },
        customAnalyteAbbreviation = customAnalyteAbbreviation,
        customAnalyteName = customAnalyteName,
        customUnitLabel = customUnitLabel,
        resultUuid = resultUuid?.let { runCatching { UUID.fromString(it) }.getOrNull() },
        valueText = valueText,
        unit = BloodUnitKey.fromStorageValue(unit),
        defaultUnit = resolvedAnalyteKey?.let { defaultCalibrationUnitFor(it, settingsState) },
        originalUnit = BloodUnitKey.fromStorageValue(originalUnit),
        isUnitUserSelected = isUnitUserSelected,
    )
}
