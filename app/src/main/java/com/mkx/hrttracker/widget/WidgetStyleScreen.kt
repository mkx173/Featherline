package com.mkx.hrttracker.widget

import android.appwidget.AppWidgetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.JournalRepository
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.model.journal.TrackedDate
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// Settings › Widgets: the widget editor on the default style, as a page of the app (the launcher's
// per-widget editor is WidgetConfigActivity). Blank until the stored style is read: the editor
// seeds its controls from it once.
@Composable
fun WidgetStyleScreen(
    onNavigateBack: () -> Unit,
    viewModel: WidgetStyleViewModel = hiltViewModel(),
) {
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val content = loaded ?: return
    WidgetConfigScreen(
        initialAppearance = content.appearance,
        configType = WidgetConfigType.MEDIUM,
        appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID,
        editsDefault = true,
        snapshot = content.snapshot,
        anchors = content.anchors,
        onSave = { appearance ->
            viewModel.save(appearance)
            onNavigateBack()
        },
        onCancel = onNavigateBack,
    )
}

@HiltViewModel
class WidgetStyleViewModel @Inject constructor(
    private val widgetAppearanceRepository: WidgetAppearanceRepository,
    private val widgetSnapshotStore: WidgetSnapshotStore,
    private val journalRepository: JournalRepository,
    @param:AppScope private val appScope: CoroutineScope,
    private val diagnosticsLogger: AppDiagnosticsLogger,
) : ViewModel() {
    class Content(
        val appearance: WidgetAppearance,
        val snapshot: WidgetSnapshotRecord?,
        // For the Timeline preview, which shows the first date.
        val anchors: List<TrackedDate>,
    )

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
        emit(
            Content(
                appearance,
                snapshot,
                journalRepository.awaitTrackedDatesOrSnapshot(ANCHOR_WIDGET_AWAIT_TIMEOUT_MS),
            ),
        )
        journalRepository.observeLoadedTrackedDates().collect { emit(Content(appearance, snapshot, it)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // On the app's scope: the page leaves as Save is tapped, and the write must not go with it.
    fun save(appearance: WidgetAppearance) {
        appScope.launch {
            runCatching { widgetAppearanceRepository.setDefault(appearance) }.onFailure {
                if (it is CancellationException) throw it
                diagnosticsLogger.warning(TAG, "widget_style_save_failed", it)
            }
        }
    }

    private companion object {
        const val TAG = "WidgetStyle"
    }
}
