package com.mkx.hrttracker.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** A patch logged for a plan's patch item takes the item's wear time unless the sheet set one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PatchWearWriteTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val gate: HomeSnapshotRepository = mockk()
    private lateinit var database: HrtTrackerDatabase
    private lateinit var groupRepository: MedicationGroupRepository
    private lateinit var logRepository: MedicationLogRepository

    private val patch = testMedicine(
        uuid = UUID.fromString("9a7c0000-0000-0000-0000-000000000001"),
        key = MedicationKey.ESTRADIOL_PATCH,
        preparation = MedicinePreparation.Patch(
            MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0),
        ),
    )
    private val scheduledAt = LocalDateTime.of(2026, 11, 8, 8, 0)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HrtTrackerDatabase::class.java,
        ).allowMainThreadQueries().build()
        every { databaseHolder.get() } returns database
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        coEvery { databaseHolder.withTransaction<Any?>(any()) } coAnswers {
            database.withTransaction { firstArg<suspend (HrtTrackerDatabase) -> Any?>().invoke(database) }
        }
        coEvery { gate.runHomeDataMutation<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        val appScope = CoroutineScope(StandardTestDispatcher())
        groupRepository = MedicationGroupRepository(databaseHolder, gate, appScope = appScope)
        logRepository = MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = gate,
            stockMutator = MedicineStockMutator(),
            appScope = appScope,
        )
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun aQuickLogTakesThePlanItemsWearTimeAndTheSheetsChoiceWins() = runTest {
        database.medicineDao().insert(patch.toEntity())
        val time = LocalTime.of(8, 0)
        val planUuid = groupRepository.saveGroup(
            uuid = null,
            name = "Patch",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = MedicationGroupScheduleType.DAILY,
                interval = 3,
                since = LocalDate.of(2026, 11, 2),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(time),
                timeSlots = listOf(MedicationGroupScheduleTimeInput(time = time)),
            ),
            medications = listOf(
                MedicationGroupMedicationInput(
                    medicineUuid = patch.uuid,
                    applicationType = MedicationApplicationType.PATCH_ON,
                    doseInstruction = DoseInstruction.WholeUnit,
                    count = 1,
                    patchWearHours = 84.0,
                ),
            ),
            now = testInstant(LocalDateTime.of(2026, 11, 1, 7, 0)),
        )
        val plan = checkNotNull(groupRepository.getGroup(planUuid))
        assertEquals(84.0, plan.medications.single().patchWearHours)

        val slot = MedicationReminderSlot(plan.uuid, scheduledAt, plan.schedule.timeSlots.single().uuid)
        val missing = buildMissingScheduledLogEntries(
            group = plan,
            slot = slot,
            entries = emptyList(),
            appliedAt = testInstant(scheduledAt),
            zoneId = ZoneId.systemDefault(),
        )
        logRepository.saveNewEntries(missing)
        assertEquals(84.0, database.medicationLogDao().getEntries().single().patchWearHours)

        // The record editor turned it off for the next one: null is kept, not replaced by the plan's.
        val entry = database.medicationLogDao().getEntries().single()
        logRepository.saveEntry(
            uuid = UUID.fromString(entry.uuid),
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = plan.uuid,
            appliedAt = testInstant(scheduledAt),
            scheduledFor = scheduledAt,
            patchWearHours = null,
        )
        assertEquals(null, database.medicationLogDao().getEntries().single().patchWearHours)
    }

    @Test
    fun aPatchLoggedFromALegacyPlanIsLegacyAndAnyOtherIsNot() = runTest {
        database.medicineDao().insert(patch.toEntity())
        val legacyPlan = savePatchPlan(uuid = null)
        val newPlan = savePatchPlan(uuid = null)
        // As MIGRATION_14_15 leaves a plan that had a patch step.
        database.openHelper.writableDatabase.execSQL(
            "UPDATE medication_groups SET patchLegacy = 1 WHERE uuid = '$legacyPlan'",
        )

        suspend fun logFrom(plan: UUID?, at: LocalDateTime) = MedicationLogEntryInput(
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = plan,
            scheduleTimeUuid = plan?.let { uuid ->
                database.medicationGroupDao().getGroup(uuid.toString())!!.scheduleTimes.single().uuid
            }?.let(UUID::fromString),
            appliedAt = testInstant(at),
            scheduledFor = at.takeIf { plan != null },
        )
        logRepository.saveNewEntries(listOf(logFrom(legacyPlan, scheduledAt), logFrom(newPlan, scheduledAt)))
        // The record sheet, from a plan and by hand.
        logRepository.saveEntry(
            uuid = null,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = legacyPlan,
            appliedAt = testInstant(scheduledAt.plusHours(1)),
        )
        logRepository.saveEntry(
            uuid = null,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = testInstant(scheduledAt.plusHours(2)),
        )
        val legacyByPlan = database.medicationLogDao().getEntries()
            .groupBy({ it.sourceGroupUuid }, { it.patchLegacy })
        assertEquals(listOf(true, true), legacyByPlan[legacyPlan.toString()])
        assertEquals(listOf(false), legacyByPlan[newPlan.toString()])
        assertEquals(listOf(false), legacyByPlan[null])

        // An edit keeps a record's flag, and a plan's.
        val legacyRecord = database.medicationLogDao().getEntries().first { it.sourceGroupUuid == legacyPlan.toString() }
        logRepository.saveEntry(
            uuid = UUID.fromString(legacyRecord.uuid),
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = legacyPlan,
            appliedAt = testInstant(scheduledAt.minusHours(1)),
            scheduledFor = scheduledAt,
        )
        assertTrue(database.medicationLogDao().getEntries().first { it.uuid == legacyRecord.uuid }.patchLegacy)
        savePatchPlan(uuid = newPlan, patchLegacy = true)
        assertFalse(checkNotNull(groupRepository.getGroup(newPlan)).patchLegacy)
        // A copy of a legacy plan is legacy.
        assertTrue(checkNotNull(groupRepository.getGroup(savePatchPlan(uuid = null, patchLegacy = true))).patchLegacy)
        assertTrue(checkNotNull(groupRepository.getGroup(legacyPlan)).patchLegacy)
    }

    private suspend fun savePatchPlan(uuid: UUID?, patchLegacy: Boolean = false): UUID {
        val time = LocalTime.of(8, 0)
        return groupRepository.saveGroup(
            uuid = uuid,
            name = "Patch",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 11, 2),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(time),
                timeSlots = listOf(
                    MedicationGroupScheduleTimeInput(
                        uuid = uuid?.let { groupUuid ->
                            database.medicationGroupDao().getGroup(groupUuid.toString())!!.scheduleTimes.single().uuid
                        }?.let(UUID::fromString),
                        time = time,
                    ),
                ),
            ),
            medications = listOf(
                MedicationGroupMedicationInput(
                    uuid = uuid?.let { groupUuid ->
                        database.medicationGroupDao().getGroup(groupUuid.toString())!!.items.single().uuid
                    }?.let(UUID::fromString),
                    medicineUuid = patch.uuid,
                    applicationType = MedicationApplicationType.PATCH_ON,
                    doseInstruction = DoseInstruction.WholeUnit,
                    count = 1,
                ),
            ),
            now = testInstant(LocalDateTime.of(2026, 11, 1, 7, 0)),
            patchLegacy = patchLegacy,
        )
    }
}
