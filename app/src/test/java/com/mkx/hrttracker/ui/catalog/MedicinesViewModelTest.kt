package com.mkx.hrttracker.ui.catalog

import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.testDoseInstruction
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.medication.testPatchOffMedicine
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class MedicinesViewModelTest {

    private val medicineRepository: MedicineRepository = mockk()
    private val medicationGroupRepository: MedicationGroupRepository = mockk()
    private val stockRepository: MedicineStockRepository = mockk()
    private val settingsRepository: SettingsRepository = mockk(relaxed = true)
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { stockRepository.observeProjections() } returns flowOf(emptyList())
        every { stockRepository.getCachedProjections() } returns null
        every { medicineRepository.getCachedActiveMedicines() } returns null
        every { medicationGroupRepository.getCachedGroups() } returns null
        every { settingsRepository.hrtModeFlow } returns flowOf(HrtMode.FEMINIZING)
        every { settingsRepository.settingsState } returns MutableStateFlow(SettingsState())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Why this matters: the medicines list partitions by category so callers
    // browse meaningfully — losing the partition (or breaking deterministic
    // ordering across category buckets) silently regresses navigation. The
    // assertion pins both the partition AND the enum-declaration order.
    @Test
    fun listGroupsActiveMedicinesByCategory() = runTest {
        val estradiol = testMedicine(
            uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000"),
            key = MedicationKey.ESTRADIOL,
        )
        val blocker = testMedicine(
            uuid = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000000"),
            key = MedicationKey.SPIRONOLACTONE,
        )
        every { medicineRepository.observeAllActive() } returns flowOf(listOf(estradiol, blocker))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(
            listOf(MedicationCategory.ESTRADIOL, MedicationCategory.ANTIANDROGEN),
            state.activeSections.map { it.category },
        )
        assertEquals(
            listOf(estradiol.uuid),
            state.activeSections
                .first { it.category == MedicationCategory.ESTRADIOL }
                .medicines.map { it.medicine.uuid },
        )
        assertEquals(
            listOf(blocker.uuid),
            state.activeSections
                .first { it.category == MedicationCategory.ANTIANDROGEN }
                .medicines.map { it.medicine.uuid },
        )
        collectJob.cancel()
    }

    // Why this matters: the active-group reference count is the input to
    // `MedicineDetailViewModel`'s archive guard; computing it from a join in
    // the list view-model lets the list show a chip BEFORE the detail screen
    // opens. Asserting the count surfaces a regression in the join keyed on
    // medicineUuid.
    @Test
    fun activeGroupReferenceCountReflectsLiveGroups() = runTest {
        val medicine = testMedicine(uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"))
        val groupReferencing = testGroupReferencingMedicine(
            groupUuid = UUID.fromString("11111111-0000-0000-0000-000000000000"),
            medicine = medicine,
        )
        // A second group references the same medicine through two slots — the
        // count is over groups, not slots.
        val groupReferencingTwice = testGroupReferencingMedicine(
            groupUuid = UUID.fromString("22222222-0000-0000-0000-000000000000"),
            medicine = medicine,
            slotMultiplicity = 2,
        )
        every { medicineRepository.observeAllActive() } returns flowOf(listOf(medicine))
        every { medicationGroupRepository.observeGroups() } returns flowOf(
            listOf(groupReferencing, groupReferencingTwice),
        )

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val items = viewModel.uiState.value.activeSections.flatMap { it.medicines }
        assertEquals(1, items.size)
        assertEquals(2, items.first().activeGroupReferenceCount)
        collectJob.cancel()
    }

    // Why this matters: the group-slot picker opens over an unsaved plan. A
    // slot removed there must stop counting before save, and a slot added to
    // a never-saved plan must start counting.
    @Test
    fun draftGroupReplacesItsSavedVersionInReferenceCount() {
        val removed = testMedicine(uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003"))
        val added = testMedicine(uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000004"))
        val editedGroupId = UUID.fromString("44444444-0000-0000-0000-000000000000")
        val otherGroupId = UUID.fromString("55555555-0000-0000-0000-000000000000")
        val saved = MedicinesUiState(
            activeSections = listOf(
                MedicineCategorySection(
                    category = removed.category,
                    medicines = listOf(
                        MedicineListItem(removed, activeGroupIds = setOf(editedGroupId, otherGroupId)),
                        MedicineListItem(added),
                    ),
                ),
            ),
        )

        fun counts(draft: DraftGroupReferences) = saved.withDraftGroup(draft)
            .activeSections.single().medicines.map { it.activeGroupReferenceCount }

        assertEquals(listOf(2, 0), counts(DraftGroupReferences(otherGroupId, setOf(removed.uuid))))
        assertEquals(listOf(1, 1), counts(DraftGroupReferences(editedGroupId, setOf(added.uuid))))
        assertEquals(listOf(3, 1), counts(DraftGroupReferences(null, setOf(removed.uuid, added.uuid))))
    }

    // Why this matters: archived groups should not contribute to the
    // reference count — they are "linked active groups" by definition for the
    // archive guard.
    @Test
    fun archivedGroupsDoNotContributeToReferenceCount() = runTest {
        val medicine = testMedicine(uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002"))
        val archivedGroup = testGroupReferencingMedicine(
            groupUuid = UUID.fromString("33333333-0000-0000-0000-000000000000"),
            medicine = medicine,
            archivedAt = Instant.parse("2026-04-01T00:00:00Z"),
        )
        every { medicineRepository.observeAllActive() } returns flowOf(listOf(medicine))
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(archivedGroup))

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val items = viewModel.uiState.value.activeSections.flatMap { it.medicines }
        assertEquals(0, items.first().activeGroupReferenceCount)
        collectJob.cancel()
    }

    // Within a category, medicines appear in the order they were added. Adding
    // a second strength shouldn't reorder the first. Asserting on UUIDs from
    // distinct createdAt ensures the comparator is keyed on createdAt, not on
    // database-driven insertion order or medicationKey.
    @Test
    fun medicinesWithinCategorySortedByCreationTime() = runTest {
        val first = testMedicine(
            uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000010"),
            key = MedicationKey.ESTRADIOL,
            createdAt = Instant.parse("2026-05-01T00:00:00Z"),
        )
        val second = testMedicine(
            uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000011"),
            key = MedicationKey.ESTRADIOL,
            preparation = com.mkx.hrttracker.model.medication.MedicinePreparation.Pill(
                strengthMgPerTablet = 4.0,
            ),
            createdAt = Instant.parse("2026-05-02T00:00:00Z"),
        )
        // Emit reversed so the sort, not the input order, controls the result.
        every { medicineRepository.observeAllActive() } returns flowOf(listOf(second, first))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val estradiolMedicines = viewModel.uiState.value.activeSections
            .single { it.category == MedicationCategory.ESTRADIOL }
            .medicines
        assertEquals(
            listOf(first.uuid, second.uuid),
            estradiolMedicines.map { it.medicine.uuid },
        )
        collectJob.cancel()
    }

    @Test
    fun displayNameUpdatePropagatesToActiveMedicineList() = runTest {
        val uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003")
        val original = testMedicine(
            uuid = uuid,
            key = MedicationKey.ESTRADIOL,
            displayName = null,
        )
        val activeMedicines = MutableStateFlow(listOf(original))
        every { medicineRepository.observeAllActive() } returns activeMedicines
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        coEvery {
            medicineRepository.setDisplayName(
                uuid = uuid,
                name = "Renamed",
                now = Instant.parse("2026-05-23T00:00:00Z"),
            )
        } coAnswers {
            activeMedicines.value = listOf(original.copy(displayName = "Renamed"))
        }

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        medicineRepository.setDisplayName(
            uuid = uuid,
            name = "Renamed",
            now = Instant.parse("2026-05-23T00:00:00Z"),
        )
        advanceUntilIdle()

        val items = viewModel.uiState.value.activeSections.flatMap { it.medicines }
        assertEquals("Renamed", items.single().medicine.displayName)
        collectJob.cancel()
    }

    // Why this matters: the PATCH_OFF singleton is a helper action for active
    // patch regimens. After the last active patch medicine is archived, keeping
    // the singleton visible leaves a medicine-manager row that no longer has a
    // useful paired patch-on medicine.
    @Test
    fun hidesPatchOffSingletonWhenThereAreNoActivePatchMedicines() = runTest {
        val estradiolTablet = testMedicine(
            uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000019"),
            key = MedicationKey.ESTRADIOL,
        )
        val patchOff = testPatchOffMedicine(
            createdAt = Instant.parse("2026-05-01T00:00:01Z"),
        )
        every { medicineRepository.observeAllActive() } returns
                flowOf(listOf(estradiolTablet, patchOff))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val estradiolSection = viewModel.uiState.value.activeSections
            .single { it.category == MedicationCategory.ESTRADIOL }
        assertEquals(
            listOf(estradiolTablet.uuid),
            estradiolSection.medicines.map { it.medicine.uuid },
        )
        collectJob.cancel()
    }

    // Why this matters: the PATCH_OFF singleton is auto-created alongside the
    // first active patch medicine; the manager should list both rows under
    // ESTRADIOL so the user can tap either one. Loss of the patch-off row breaks
    // the slot picker flow that depends on a tappable PATCH_OFF entry.
    @Test
    fun listsPatchOffSingletonAlongsidePatchMedicineInEstradiolSection() = runTest {
        val patchMedicine = testMedicine(
            uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000020"),
            key = MedicationKey.ESTRADIOL_PATCH,
            preparation = com.mkx.hrttracker.model.medication.MedicinePreparation.Patch(
                com.mkx.hrttracker.model.medication.MedicinePreparation
                    .PatchSpecification.TotalMg(valueMg = 4.0),
            ),
            createdAt = Instant.parse("2026-05-01T00:00:00Z"),
        )
        val patchOff = testPatchOffMedicine(
            createdAt = Instant.parse("2026-05-01T00:00:01Z"),
        )
        every { medicineRepository.observeAllActive() } returns
                flowOf(listOf(patchMedicine, patchOff))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val estradiolSection = viewModel.uiState.value.activeSections
            .single { it.category == MedicationCategory.ESTRADIOL }
        assertEquals(
            listOf(patchMedicine.uuid, patchOff.uuid),
            estradiolSection.medicines.map { it.medicine.uuid },
        )
        collectJob.cancel()
    }

    // Why this matters: the first patch medicine and its auto-created PATCH_OFF
    // singleton use the same timestamp when the create path passes one `now`.
    // Sorting by UUID would sometimes put "Remove patch" before the patch the
    // user just created.
    @Test
    fun patchOffSingletonSortsAfterPatchMedicineWhenCreatedAtMatches() = runTest {
        val createdAt = Instant.parse("2026-05-01T00:00:00Z")
        val patchMedicine = testMedicine(
            uuid = UUID.fromString("ffffffff-0000-0000-0000-000000000020"),
            key = MedicationKey.ESTRADIOL_PATCH,
            preparation = com.mkx.hrttracker.model.medication.MedicinePreparation.Patch(
                com.mkx.hrttracker.model.medication.MedicinePreparation
                    .PatchSpecification.TotalMg(valueMg = 4.0),
            ),
            createdAt = createdAt,
        )
        val patchOff = testPatchOffMedicine(
            uuid = UUID.fromString("00000000-0000-0000-0000-000000000020"),
            createdAt = createdAt,
        )
        every { medicineRepository.observeAllActive() } returns
                flowOf(listOf(patchOff, patchMedicine))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val estradiolSection = viewModel.uiState.value.activeSections
            .single { it.category == MedicationCategory.ESTRADIOL }
        assertEquals(
            listOf(patchMedicine.uuid, patchOff.uuid),
            estradiolSection.medicines.map { it.medicine.uuid },
        )
        collectJob.cancel()
    }

    // Why this matters: without a distinct loading state, the manager flashes
    // the "no medicines yet" empty state while repository flows are still
    // warming up. The initial state must be loading, and the first combined
    // repository emission must clear that flag even when the lists are empty.
    @Test
    fun uiStateStartsLoadingAndClearsAfterRepositoryEmission() = runTest {
        every { medicineRepository.observeAllActive() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        assertTrue(viewModel.uiState.value.isLoading)

        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        collectJob.cancel()
    }

    @Test
    fun uiStateCollectsRepositoryFlowsEagerlyWithoutExternalSubscriber() = runTest {
        every { medicineRepository.observeAllActive() } returns flowOf(emptyList())
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun medicineRowsCarryMatchingStockProjection() = runTest {
        val medicine = testMedicine(uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000021"))
        val otherMedicine = testMedicine(
            uuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000022"),
            key = MedicationKey.SPIRONOLACTONE,
        )
        val projection = MedicineStockProjection(
            medicine = medicine,
            dosesPerDayMagnitude = 1.0,
            totalStockUnits = 10.0,
            runway = RunwayProjection.Days(days = 10, lastFulfillable = LocalDate.of(2026, 1, 11)),
            intervalDays = null,
            maxPerAdministration = 1.0,
            state = MedicineStockState.HEALTHY,
        )
        val otherProjection = projection.copy(medicine = otherMedicine)
        every { medicineRepository.observeAllActive() } returns flowOf(listOf(medicine))
        every { medicationGroupRepository.observeGroups() } returns flowOf(emptyList())
        every { stockRepository.observeProjections() } returns flowOf(
            listOf(
                otherProjection,
                projection
            )
        )

        val viewModel =
            MedicinesViewModel(
                medicineRepository,
                medicationGroupRepository,
                stockRepository,
                settingsRepository,
            )
        val collectJob = startUiStateCollection(viewModel)
        advanceUntilIdle()

        val item = viewModel.uiState.value.activeSections
            .single { it.category == MedicationCategory.ESTRADIOL }
            .medicines
            .single()
        assertEquals(projection, item.stockProjection)
        collectJob.cancel()
    }

    private fun TestScope.startUiStateCollection(viewModel: MedicinesViewModel): Job {
        return backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { }
        }
    }
}

internal fun testGroupReferencingMedicine(
    groupUuid: UUID = UUID.randomUUID(),
    medicine: com.mkx.hrttracker.model.medication.Medicine = testMedicine(),
    slotMultiplicity: Int = 1,
    archivedAt: Instant? = null,
): MedicationGroup {
    val slots = (1..slotMultiplicity).map { slotIndex ->
        MedicationGroupMedication(
            uuid = UUID.fromString("00000000-0000-0000-0000-00000000000$slotIndex"),
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = testDoseInstruction(),
        )
    }
    return MedicationGroup(
        uuid = groupUuid,
        name = "Group",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 1, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(8, 0)),
        ),
        medications = slots,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        archivedAt = archivedAt,
    )
}
