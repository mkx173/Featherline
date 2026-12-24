package com.mkx.hrttracker.ui.catalog

import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.ui.plan.MedicationGroupEditorViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MedicineSlotResultTest {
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
    fun bundleRoundTrip_preservesNullFalseAndTrueForRouteAndFoodStateFlags() {
        val uuid = UUID.fromString("00000000-0000-4000-8000-00000000b001")
        for (sc in listOf(null, false, true)) {
            for (fasted in listOf(null, false, true)) {
                val original = MedicineSlotResult(
                    medicineUuid = uuid,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = DoseInstruction.VolumeMl(0.5),
                    count = 1,
                    isSubcutaneous = sc,
                    isOralFasted = fasted,
                )
                val decoded = requireNotNull(MedicineSlotResult.fromBundle(original.toBundle()))
                assertEquals(sc, decoded.isSubcutaneous)
                assertEquals(fasted, decoded.isOralFasted)
            }
        }
    }

    @Test
    fun addCompletedMedicationSlot_preservesSubcutaneousAndFastedFlags() = runTest {
        val tcPrep = MedicinePreparation.InjectionMultiUseVial(200.0, 10.0)
        val tc = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000b010"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_CYPIONATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = tcPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_CYPIONATE, tcPrep),
            createdAt = Instant.parse("2026-01-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
            archivedAt = null,
            stock = MedicineStock(),
        )
        val tuPrep = MedicinePreparation.Capsule(225.0)
        val tu = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000b011"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_UNDECYLATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = tuPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_UNDECYLATE, tuPrep),
            createdAt = Instant.parse("2026-01-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
            archivedAt = null,
            stock = MedicineStock(),
        )
        val medicineRepository = mockk<MedicineRepository> {
            every { observeAllActive() } returns flowOf(listOf(tc, tu))
            coEvery { getByUuid(tc.uuid) } returns tc
            coEvery { getByUuid(tu.uuid) } returns tu
        }
        val viewModel = MedicationGroupEditorViewModel(
            medicationGroupRepository = mockk(relaxed = true) {
                every { observeGroups() } returns flowOf(emptyList())
            },
            medicationLogRepository = mockk(relaxed = true),
            medicineRepository = medicineRepository,
            settingsRepository = mockk(relaxed = true) {
                every { settingsState } returns kotlinx.coroutines.flow.MutableStateFlow(
                    com.mkx.hrttracker.model.settings.SettingsState(),
                )
            },
            medicationReminderScheduler = mockk(relaxed = true),
            context = androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            savedStateHandle = androidx.lifecycle.SavedStateHandle(),
            appTimeSource = com.mkx.hrttracker.util.FakeAppTimeSource(
                java.time.LocalDateTime.of(2026, 12, 24, 12, 0),
            ),
        )
        advanceUntilIdle()

        viewModel.addCompletedMedicationSlot(
            localId = "slot-sc",
            slot = MedicineSlotResult(
                medicineUuid = tc.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                count = 1,
                isSubcutaneous = true,
                isOralFasted = true, // wrong route: must be cleared
            ),
        )
        viewModel.addCompletedMedicationSlot(
            localId = "slot-fasted",
            slot = MedicineSlotResult(
                medicineUuid = tu.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.WholeUnit,
                count = 1,
                isSubcutaneous = true, // wrong route: must be cleared
                isOralFasted = true,
            ),
        )
        advanceUntilIdle()

        val scItem = viewModel.uiState.value.medications.single { it.localId == "slot-sc" }
        assertTrue(scItem.isSubcutaneous == true)
        assertTrue(scItem.doseInstructionDraft.isSubcutaneous == true)
        assertNull(scItem.isOralFasted)

        val fastedItem = viewModel.uiState.value.medications.single { it.localId == "slot-fasted" }
        assertTrue(fastedItem.isOralFasted == true)
        assertTrue(fastedItem.doseInstructionDraft.isOralFasted == true)
        assertNull(fastedItem.isSubcutaneous)
    }

    @Test
    fun saveManualMedicineLog_forwardsSubcutaneousAndFastedFlags() = runTest {
        val logRepo = mockk<MedicationLogRepository>(relaxed = true)
        val stockRepo = mockk<MedicineStockRepository>(relaxed = true) {
            coEvery { projectAllOnce(any()) } returns emptyList()
        }
        val medUuid = UUID.fromString("00000000-0000-4000-8000-00000000b020")

        val scOutcome = saveManualMedicineLog(
            medicationLogRepository = logRepo,
            medicineStockRepository = stockRepo,
            medicationReminderScheduler = mockk(relaxed = true),
            medicineUuid = medUuid,
            resolvedApplicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            count = 1,
            isSubcutaneous = true,
            isOralFasted = true,
            appliedDate = LocalDate.of(2026, 12, 24),
            appliedTime = LocalTime.of(9, 0),
            appliedZoneId = ZoneId.of("UTC"),
            appliedOffset = null,
        )
        assertTrue(scOutcome.isSuccess)
        coVerify {
            logRepo.saveEntry(
                uuid = null,
                medicineUuid = medUuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = null,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
                appliedAtTimeZoneId = "UTC",
                doseAmountDelta = null,
                patchWearHours = null,
                isSubcutaneous = true,
                isOralFasted = null,
            )
        }

        val fastedOutcome = saveManualMedicineLog(
            medicationLogRepository = logRepo,
            medicineStockRepository = stockRepo,
            medicationReminderScheduler = mockk(relaxed = true),
            medicineUuid = medUuid,
            resolvedApplicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.WholeUnit,
            count = 1,
            isSubcutaneous = true,
            isOralFasted = false,
            appliedDate = LocalDate.of(2026, 12, 24),
            appliedTime = LocalTime.of(9, 0),
            appliedZoneId = ZoneId.of("UTC"),
            appliedOffset = null,
        )
        assertTrue(fastedOutcome.isSuccess)
        assertFalse(fastedOutcome.saveResult != null)
        coVerify {
            logRepo.saveEntry(
                uuid = null,
                medicineUuid = medUuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.WholeUnit,
                sourceGroupUuid = null,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
                appliedAtTimeZoneId = "UTC",
                doseAmountDelta = null,
                patchWearHours = null,
                isSubcutaneous = null,
                isOralFasted = false,
            )
        }
    }
}
