package com.mkx.hrttracker.ui.catalog

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.SettingsState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class MedicinesViewModelModeFilterTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun medicinesViewModel_filtersCategoriesSymmetricallyAndKeepsPatchOffForTestosteronePatch() = runTest {
        val now = Instant.parse("2026-12-24T12:00:00Z")
        val e2Pill = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f101"),
            selection = MedicineSelection.Catalog(MedicationKey.ESTRADIOL),
            category = MedicationCategory.ESTRADIOL,
            preparation = MedicinePreparation.Pill(2.0),
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.ESTRADIOL, MedicinePreparation.Pill(2.0)),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        val aaPill = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f102"),
            selection = MedicineSelection.Catalog(MedicationKey.SPIRONOLACTONE),
            category = MedicationCategory.ANTIANDROGEN,
            preparation = MedicinePreparation.Pill(100.0),
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.SPIRONOLACTONE, MedicinePreparation.Pill(100.0)),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        val sermPill = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f103"),
            selection = MedicineSelection.Catalog(MedicationKey.RALOXIFENE),
            category = MedicationCategory.SERM,
            preparation = MedicinePreparation.Pill(60.0),
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.RALOXIFENE, MedicinePreparation.Pill(60.0)),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        val tPatchPrep = MedicinePreparation.Patch(
            MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(4000.0),
        )
        val tPatch = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f104"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_PATCH),
            category = MedicationCategory.TESTOSTERONE,
            preparation = tPatchPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_PATCH, tPatchPrep),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        val patchOff = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f105"),
            selection = MedicineSelection.PatchOff,
            category = MedicationCategory.ESTRADIOL,
            preparation = MedicinePreparation.PatchOff,
            displayName = null,
            identityKey = MedicineIdentityKey.patchOff(),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        val allMedicines = listOf(e2Pill, aaPill, sermPill, tPatch, patchOff)
        val hrtModeFlow = MutableStateFlow(HrtMode.MASCULINIZING)
        val settingsRepo = mockk<SettingsRepository> {
            every { this@mockk.hrtModeFlow } returns hrtModeFlow
            every { settingsState } returns MutableStateFlow(SettingsState(hrtMode = HrtMode.MASCULINIZING))
        }
        val vm = MedicinesViewModel(
            medicineRepository = mockk<MedicineRepository> {
                every { observeAllActive() } returns MutableStateFlow(allMedicines)
                every { getCachedActiveMedicines() } returns allMedicines
            },
            medicationGroupRepository = mockk<MedicationGroupRepository> {
                every { observeGroups() } returns MutableStateFlow(emptyList())
                every { getCachedGroups() } returns emptyList()
            },
            stockRepository = mockk<MedicineStockRepository> {
                every { observeProjections() } returns MutableStateFlow(emptyList())
                every { getCachedProjections() } returns emptyList()
            },
            settingsRepository = settingsRepo,
        )

        advanceUntilIdle()
        val mascSections = vm.uiState.value.activeSections
        assertEquals(listOf(MedicationCategory.TESTOSTERONE), mascSections.map { it.category })
        val mascTMedicines = mascSections.single().medicines.map { it.medicine.uuid }
        assertTrue(tPatch.uuid in mascTMedicines)
        assertTrue(patchOff.uuid in mascTMedicines)

        // Switching to FEMINIZING hides TESTOSTERONE and hides PatchOff when no E2 patch exists.
        hrtModeFlow.value = HrtMode.FEMINIZING
        advanceUntilIdle()
        val femSections = vm.uiState.value.activeSections
        val femCategories = femSections.map { it.category }.toSet()
        assertFalse(MedicationCategory.TESTOSTERONE in femCategories)
        assertEquals(
            setOf(
                MedicationCategory.ESTRADIOL,
                MedicationCategory.ANTIANDROGEN,
                MedicationCategory.SERM,
            ),
            femCategories,
        )
        val femAllUuids = femSections.flatMap { it.medicines }.map { it.medicine.uuid }
        assertFalse(tPatch.uuid in femAllUuids)
        assertFalse(patchOff.uuid in femAllUuids)
    }
}
