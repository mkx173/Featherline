package com.mkx.hrttracker.ui.log

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class QuickLogTestosteroneFlagsTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initializeQuickLog_withCacheMiss_restoresScAndFastedFlagsAndRespectsUserEdits() = runTest {
        val groupId = UUID.fromString("00000000-0000-4000-8000-00000000f001")
        val tcPrep = MedicinePreparation.InjectionMultiUseVial(200.0, 10.0)
        val tc = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f002"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_CYPIONATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = tcPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_CYPIONATE, tcPrep),
            createdAt = clock.instant(),
            updatedAt = clock.instant(),
            archivedAt = null,
            stock = MedicineStock(),
        )
        val tuPrep = MedicinePreparation.Capsule(225.0)
        val tu = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000f003"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_UNDECYLATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = tuPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_UNDECYLATE, tuPrep),
            createdAt = clock.instant(),
            updatedAt = clock.instant(),
            archivedAt = null,
            stock = MedicineStock(),
        )
        val group = MedicationGroup(
            uuid = groupId,
            name = "Testosterone",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 12, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(
                MedicationGroupMedication(
                    uuid = UUID.fromString("00000000-0000-4000-8000-00000000f004"),
                    medicine = tc,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = DoseInstruction.VolumeMl(0.5),
                    count = 1,
                    isSubcutaneous = true,
                ),
                MedicationGroupMedication(
                    uuid = UUID.fromString("00000000-0000-4000-8000-00000000f005"),
                    medicine = tu,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.WholeUnit,
                    count = 1,
                    isOralFasted = true,
                ),
            ),
            createdAt = clock.instant(),
            updatedAt = clock.instant(),
        )

        val deferredGroup = CompletableDeferred<MedicationGroup?>()
        val groupRepo = mockk<MedicationGroupRepository> {
            every { getCachedGroup(groupId) } returns null
            coEvery { getGroup(groupId) } coAnswers { deferredGroup.await() }
        }
        val logRepo = mockk<MedicationLogRepository>(relaxed = true)
        val stockRepo = mockk<MedicineStockRepository>(relaxed = true) {
            every { observeProjections() } returns emptyFlow()
            coEvery { projectAllOnce(any()) } returns emptyList()
        }
        val vm = MedicationLogEntryViewModel(
            medicationLogRepository = logRepo,
            medicationGroupRepository = groupRepo,
            medicineStockRepository = stockRepo,
            medicationReminderScheduler = mockk(relaxed = true),
            clock = clock,
        )

        // 1. SC injection restores isSubcutaneous = true after async group load and saves it.
        val scheduledFor = clock.instant().atZone(java.time.ZoneId.systemDefault())
            .toLocalDateTime()
            .withHour(9)
            .withMinute(0)
            .withSecond(0)
            .withNano(0)
        vm.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = tc,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            medicationCount = 1,
            sourceGroupName = "Testosterone",
        )
        runCurrent()
        assertEquals(null, vm.uiState.value.doseInstructionDraft.isSubcutaneous)
        deferredGroup.complete(group)
        advanceUntilIdle()
        assertEquals(true, vm.uiState.value.doseInstructionDraft.isSubcutaneous)
        vm.saveEntryAfterFulfillmentWarning()
        advanceUntilIdle()
        coVerify {
            logRepo.saveEntry(
                uuid = null,
                medicineUuid = tc.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = any(),
                isSubcutaneous = true,
                isOralFasted = null,
            )
        }

        // 2. Fasted oral TU respects explicit user edit (false) while async group load completes.
        val deferredGroup2 = CompletableDeferred<MedicationGroup?>()
        coEvery { groupRepo.getGroup(groupId) } coAnswers { deferredGroup2.await() }
        vm.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = tu,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.WholeUnit,
            medicationCount = 1,
            sourceGroupName = "Testosterone",
        )
        runCurrent()
        vm.setOralFasted(false)
        deferredGroup2.complete(group)
        advanceUntilIdle()
        assertEquals(false, vm.uiState.value.doseInstructionDraft.isOralFasted)
    }
}
