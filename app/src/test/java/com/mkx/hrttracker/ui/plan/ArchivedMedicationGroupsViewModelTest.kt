package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.FakeAppTimeSource
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ArchivedMedicationGroupsViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun withTheGroupsAlreadyRead_thePageOpensLoaded() = runTest {
        val active = group("8f0f3f5e-1b2c-4d3e-8f4a-5b6c7d8e9f01", archivedAt = null)
        val archived = group("8f0f3f5e-1b2c-4d3e-8f4a-5b6c7d8e9f02", archivedAt = Instant.parse("2026-04-20T00:00:00Z"))
        val repository = mockk<MedicationGroupRepository> {
            every { getCachedGroups() } returns listOf(active, archived)
            every { observeGroups() } returns flowOf(listOf(active, archived))
        }

        val viewModel = ArchivedMedicationGroupsViewModel(
            medicationGroupRepository = repository,
            settingsRepository = mockk<SettingsRepository> { every { settingsState } returns MutableStateFlow(SettingsState()) },
            appTimeSource = FakeAppTimeSource(LocalDateTime.of(2026, 4, 26, 10, 0)),
        )

        // Its first value, before anything has run.
        val first = viewModel.uiState.value
        assertFalse(first.isLoading)
        assertEquals(listOf(archived.uuid), first.groups.map { it.uuid })
    }

    private fun group(uuid: String, archivedAt: Instant?) = MedicationGroup(
        uuid = UUID.fromString(uuid),
        name = "Group",
        colorKey = MedicationGroupColorKey.ROSE,
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(9, 0)),
        ),
        medications = emptyList(),
        notificationsEnabled = true,
        createdAt = Instant.parse("2026-04-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
        archivedAt = archivedAt,
    )
}
