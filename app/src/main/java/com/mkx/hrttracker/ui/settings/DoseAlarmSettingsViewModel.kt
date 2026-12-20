package com.mkx.hrttracker.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.isActive
import com.mkx.hrttracker.model.settings.DoseAlarmSettings
import com.mkx.hrttracker.model.settings.SettingsState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** The Full-screen alarm page. It changes how the next alert shows, so nothing is rescheduled. */
@HiltViewModel
class DoseAlarmSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    medicationGroupRepository: MedicationGroupRepository,
) : ViewModel() {
    val settingsState: StateFlow<SettingsState> = settingsRepository.settingsState

    /** The plans that can ring; null until they have been read. */
    val plans: StateFlow<List<MedicationGroup>?> = medicationGroupRepository.observeGroups()
        .map { groups -> groups?.filter { group -> group.isActive() && group.notificationsEnabled } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    private val _updateFailures = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val updateFailures: SharedFlow<Unit> = _updateFailures.asSharedFlow()

    fun update(transform: (DoseAlarmSettings) -> DoseAlarmSettings) {
        viewModelScope.launch {
            try {
                settingsRepository.updateDoseAlarm(transform)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _updateFailures.tryEmit(Unit)
            }
        }
    }

    fun setPlanIncluded(groupUuid: UUID, included: Boolean) = update { alarm ->
        alarm.copy(
            excludedGroupUuids = if (included) {
                alarm.excludedGroupUuids - groupUuid
            } else {
                alarm.excludedGroupUuids + groupUuid
            }
        )
    }
}
