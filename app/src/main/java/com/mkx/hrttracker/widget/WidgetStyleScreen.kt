package com.mkx.hrttracker.widget

import android.appwidget.AppWidgetManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.repository.JournalRepository
import com.mkx.hrttracker.model.journal.TrackedDate
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.UnsavedChangesState
import com.mkx.hrttracker.ui.components.unsavedChangesBack
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

// Settings › Widgets: the widget editor on the default style, as a page of the app (the launcher's
// per-widget editor is WidgetConfigActivity). Blank until the stored style is read: the editor
// seeds its controls from it once.
@Composable
fun WidgetStyleScreen(
    onNavigateBack: () -> Boolean,
    onSaved: () -> Boolean = onNavigateBack,
    modifier: Modifier = Modifier,
    viewModel: WidgetStyleViewModel = hiltViewModel(),
) {
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val navigateBackAskingFirst = unsavedChangesBack(editor = viewModel, onBack = onNavigateBack)
    val latestContext by rememberUpdatedState(LocalContext.current)

    NavigationLockEffect(active = saveState.isSaving || saveState.pendingPopAfterSave)

    LaunchedEffect(saveState.pendingPopAfterSave) {
        if (saveState.pendingPopAfterSave && onSaved()) {
            viewModel.consumeSavedPop()
        }
    }

    LaunchedEffect(saveState.saveFailed) {
        if (saveState.saveFailed) {
            Toast.makeText(
                latestContext,
                latestContext.getString(R.string.settings_update_failed),
                Toast.LENGTH_SHORT,
            ).show()
            viewModel.consumeSaveFailure()
        }
    }

    val content = loaded
    if (content == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
        return
    }
    WidgetConfigScreen(
        initialAppearance = content.appearance,
        configType = WidgetConfigType.MEDIUM,
        appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID,
        editsDefault = true,
        snapshot = content.snapshot,
        anchors = content.anchors,
        modifier = modifier,
        isSaving = saveState.isSaving,
        handleUnsavedChangesInternally = false,
        onHasChangesChange = viewModel::setHasUnsavedChanges,
        onSave = viewModel::save,
        onCancel = navigateBackAskingFirst,
    )
}

@HiltViewModel
class WidgetStyleViewModel @Inject constructor(
    private val widgetAppearanceRepository: WidgetAppearanceRepository,
    private val widgetSnapshotStore: WidgetSnapshotStore,
    private val journalRepository: JournalRepository,
    private val diagnosticsLogger: AppDiagnosticsLogger,
    unsavedChanges: UnsavedChangesState,
) : ViewModel() {
    data class Content(
        val appearance: WidgetAppearance,
        val snapshot: WidgetSnapshotRecord?,
        // For the Timeline preview, which shows the first date.
        val anchors: List<TrackedDate>,
    )

    data class SaveState(
        val isSaving: Boolean = false,
        val hasSaved: Boolean = false,
        val pendingPopAfterSave: Boolean = false,
        val saveFailed: Boolean = false,
    )

    private val draftHasChanges = MutableStateFlow(false)
    private val _saveState = MutableStateFlow(SaveState())
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    val hasUnsavedChanges: StateFlow<Boolean> = combine(draftHasChanges, _saveState) { dirty, save ->
        dirty && !save.hasSaved
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        unsavedChanges.track(this, hasUnsavedChanges)
    }

    // As WidgetConfigActivity reads them: the style after the legacy migration (Default if the read
    // fails, which is what a widget then shows), the widget data best-effort, the dates bounded
    // and then live.
    val loaded: StateFlow<Content?> = flow {
        val appearance = runCatching {
            runCatching { widgetAppearanceRepository.migrateFromLegacySettingsIfNeeded() }
                .onFailure { if (it is CancellationException) throw it }
            widgetAppearanceRepository.currentEffective(null)
        }.getOrElse {
            if (it is CancellationException) throw it
            WidgetAppearance.Default
        }
        val snapshot = runCatching { widgetSnapshotStore.readSnapshot() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        // Render immediately on the Dose summary preview; Timeline dates load after and update live.
        emit(Content(appearance, snapshot, emptyList()))
        val initialDates = journalRepository.awaitTrackedDatesOrSnapshot(ANCHOR_WIDGET_AWAIT_TIMEOUT_MS)
        if (initialDates.isNotEmpty()) {
            emit(Content(appearance, snapshot, initialDates))
        }
        journalRepository.observeLoadedTrackedDates().collect { emit(Content(appearance, snapshot, it)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setHasUnsavedChanges(dirty: Boolean) {
        draftHasChanges.value = dirty
    }

    fun save(appearance: WidgetAppearance) {
        if (_saveState.value.isSaving || _saveState.value.hasSaved) return
        _saveState.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(NonCancellable) {
                    // Ensure legacy migration lands before overwriting default so a transient
                    // migration error during load surfaces as a Save failure rather than a clobber.
                    widgetAppearanceRepository.migrateFromLegacySettingsIfNeeded()
                    widgetAppearanceRepository.setDefault(appearance)
                }
            }
            result.onSuccess {
                _saveState.update {
                    it.copy(isSaving = false, hasSaved = true, pendingPopAfterSave = true)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                diagnosticsLogger.warning(TAG, "widget_style_save_failed", error)
                _saveState.update { it.copy(isSaving = false, saveFailed = true) }
            }
        }
    }

    fun consumeSavedPop() {
        _saveState.update { it.copy(pendingPopAfterSave = false) }
    }

    fun consumeSaveFailure() {
        _saveState.update { it.copy(saveFailed = false) }
    }

    private companion object {
        const val TAG = "WidgetStyle"
    }
}
