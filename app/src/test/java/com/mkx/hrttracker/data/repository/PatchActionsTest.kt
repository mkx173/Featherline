package com.mkx.hrttracker.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.patchFacts
import com.mkx.hrttracker.model.medication.testMedicine
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** The Patch sheet's writes, for new and legacy patches, and that none leaves a removal before the patch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PatchActionsTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val gate: HomeSnapshotRepository = mockk()
    private lateinit var database: HrtTrackerDatabase
    private lateinit var repository: MedicationLogRepository

    private val patch = testMedicine(
        uuid = UUID.fromString("9a7c0000-0000-0000-0000-000000000001"),
        key = MedicationKey.ESTRADIOL_PATCH,
        preparation = MedicinePreparation.Patch(
            MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0),
        ),
    )
    private val t0 = Instant.parse("2026-12-01T08:00:00Z")
    private fun h(hours: Long): Instant = t0.plus(Duration.ofHours(hours))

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
        repository = MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = gate,
            stockMutator = MedicineStockMutator(),
            appScope = CoroutineScope(StandardTestDispatcher()),
        )
        runTest { database.medicineDao().insert(patch.toEntity()) }
    }

    @After
    fun tearDown() = database.close()

    private suspend fun logPatch(at: Instant = t0, wearHours: Double? = 84.0, legacy: Boolean = false): UUID {
        repository.saveEntry(
            uuid = null,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = at,
            patchWearHours = wearHours,
        )
        val uuid = database.medicationLogDao().getEntries().first { it.appliedAtEpochMillis == at.toEpochMilli() }.uuid
        // As MIGRATION_14_15 leaves a patch from before patch v2.
        if (legacy) {
            database.openHelper.writableDatabase.execSQL(
                "UPDATE medication_log_entries SET patchLegacy = 1 WHERE uuid = '$uuid'",
            )
        }
        return UUID.fromString(uuid)
    }

    private suspend fun facts(uuid: UUID): PatchFacts =
        patchFacts(repository.getEntries()).single { it.record.uuid == uuid }

    private suspend fun removals() = repository.getEntries()
        .filter { it.applicationType == MedicationApplicationType.PATCH_OFF }

    private suspend fun refusal(write: suspend () -> Unit): PatchWriteRefusal? = try {
        write()
        null
    } catch (refused: PatchWriteRefusedException) {
        refused.refusal
    }

    @Test
    fun aNewPatchIsRemovedByItsOwnTimeAndNeverByARecord() = runTest {
        val uuid = logPatch()
        repository.removePatchNow(uuid, now = h(10))
        assertEquals(h(10), facts(uuid).record.patchRemovedAt)
        assertEquals(PatchStatus.RemovedManually(h(10), null), facts(uuid).statusAt(h(11)))
        assertEquals(emptyList<Any>(), removals())

        // Edit the removal time: worn past its wear time.
        repository.setPatchRemovedAt(uuid, h(90))
        assertEquals(PatchStatus.Wearing(h(90)), facts(uuid).statusAt(h(85)))

        // Still wearing it: no wear time, no removal time.
        repository.keepWearingPatch(uuid)
        val record = facts(uuid).record
        assertNull(record.patchWearHours)
        assertNull(record.patchRemovedAt)
        assertEquals(PatchStatus.Wearing(null), facts(uuid).statusAt(h(500)))
    }

    private suspend fun logRemoval(at: Instant): UUID {
        repository.saveEntry(
            uuid = null,
            medicineUuid = null,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            sourceGroupUuid = null,
            appliedAt = at,
        )
        return removals().single { it.appliedAt == at }.uuid
    }

    @Test
    fun removeNowOnALegacyPatchEndsItAlone() = runTest {
        val old = logPatch(at = h(0), legacy = true)
        // The next one, put on before the old one comes off (as a legacy plan logs it).
        val next = logPatch(at = h(8), legacy = true)
        repository.removePatchNow(old, now = h(10))
        // Its own removal time, under the new rule; no "Remove patch" record.
        assertEquals(emptyList<Any>(), removals())
        assertEquals(false, facts(old).record.patchLegacy)
        assertEquals(84.0, facts(old).record.patchWearHours)
        assertEquals(PatchStatus.RemovedManually(h(10), null), facts(old).statusAt(h(11)))
        // The next one stays on.
        assertEquals(PatchStatus.Wearing(h(92)), facts(next).statusAt(h(11)))
        assertEquals(true, facts(next).record.patchLegacy)
    }

    @Test
    fun aLegacyPatchEndedByARemovePatchRecordMovesThatRecord() = runTest {
        val uuid = logPatch(legacy = true)
        val removal = logRemoval(h(10))
        assertEquals(PatchStatus.RemovedManually(h(10), removal), facts(uuid).statusAt(h(11)))

        // Editing the removal time moves that record, so it still ends every legacy patch on then.
        repository.setPatchRemovedAt(uuid, h(20))
        assertEquals(listOf(removal to h(20)), removals().map { it.uuid to it.appliedAt })
        assertEquals(PatchStatus.RemovedManually(h(20), removal), facts(uuid).statusAt(h(30)))
        assertEquals(true, facts(uuid).record.patchLegacy)
    }

    @Test
    fun tookItOffNowAfterALegacyPatchCameOffAutomatically() = runTest {
        val uuid = logPatch(legacy = true)
        assertEquals(PatchStatus.RemovedAutomatically(h(84)), facts(uuid).statusAt(h(90)))
        repository.removePatchNow(uuid, now = h(90))
        // Worn past its wear time, to its own removal time.
        assertEquals(emptyList<Any>(), removals())
        assertEquals(PatchStatus.RemovedManually(h(90), null), facts(uuid).statusAt(h(90)))

        // Still wearing it, on another legacy patch: worn until the next "Remove patch".
        val other = logPatch(at = h(200), legacy = true)
        repository.keepWearingPatch(other)
        assertEquals(PatchStatus.Wearing(null), facts(other).statusAt(h(300)))
    }

    @Test
    fun undoingRemoveNowPutsEachPatchBackAsItWas() = runTest {
        val fresh = logPatch(at = h(0))
        repository.removePatchNow(fresh, h(10))
        repository.undoPatchRemoval(fresh, patchWearHours = 84.0, patchRemovedAt = null, patchLegacy = false)
        assertEquals(PatchStatus.Wearing(h(84)), facts(fresh).statusAt(h(11)))

        val legacy = logPatch(at = h(1), legacy = true)
        repository.removePatchNow(legacy, h(10))
        repository.undoPatchRemoval(legacy, patchWearHours = 84.0, patchRemovedAt = null, patchLegacy = true)
        assertEquals(true, facts(legacy).record.patchLegacy)
        assertNull(facts(legacy).record.patchRemovedAt)
        assertEquals(PatchStatus.Wearing(h(85)), facts(legacy).statusAt(h(11)))
    }

    @Test
    fun noWriterTakesAPatchOffBeforeItWentOn() = runTest {
        val fresh = logPatch(at = h(0))
        val legacy = logPatch(at = h(1), legacy = true)
        assertEquals(PatchWriteRefusal.REMOVED_BEFORE_APPLIED, refusal { repository.setPatchRemovedAt(fresh, h(-1)) })
        assertEquals(PatchWriteRefusal.REMOVED_BEFORE_APPLIED, refusal { repository.removePatchNow(fresh, h(-1)) })
        assertEquals(PatchWriteRefusal.REMOVED_BEFORE_APPLIED, refusal { repository.removePatchNow(legacy, h(0)) })
        assertEquals(emptyList<Any>(), removals())
        assertNull(facts(fresh).record.patchRemovedAt)

        repository.setPatchRemovedAt(fresh, h(10))
        // The record sheet's Save, alone and for several records, may not move it past its removal.
        assertEquals(
            PatchWriteRefusal.REMOVED_BEFORE_APPLIED,
            refusal {
                repository.saveEntry(
                    uuid = fresh,
                    medicineUuid = patch.uuid,
                    applicationType = MedicationApplicationType.PATCH_ON,
                    doseInstruction = DoseInstruction.WholeUnit,
                    sourceGroupUuid = null,
                    appliedAt = h(11),
                    patchWearHours = 84.0,
                )
            },
        )
        assertEquals(
            PatchWriteRefusal.REMOVED_BEFORE_APPLIED,
            refusal {
                repository.saveEntries(
                    uuids = listOf(legacy, fresh),
                    medicineUuid = patch.uuid,
                    applicationType = MedicationApplicationType.PATCH_ON,
                    doseInstruction = DoseInstruction.WholeUnit,
                    sourceGroupUuid = null,
                    appliedAt = h(11),
                )
            },
        )
        // All or none: the legacy patch did not move either.
        assertEquals(listOf(h(0), h(1)), listOf(fresh, legacy).map { facts(it).record.appliedAt })
        // Up to its removal time is fine.
        repository.saveEntry(
            uuid = fresh,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = h(10),
            patchWearHours = 84.0,
        )
        assertEquals(h(10), facts(fresh).record.appliedAt)
        // And the DAO itself refuses.
        assertEquals(0, database.medicationLogDao().updatePatchEnd(fresh.toString(), null, h(9).toEpochMilli()))
        assertEquals(
            0,
            database.medicationLogDao().updateEditableLogFields(fresh.toString(), h(12).toEpochMilli(), "UTC", null, null),
        )
    }

    @Test
    fun aDeletedPatchIsRefused() = runTest {
        val uuid = logPatch()
        repository.deleteEntries(listOf(uuid))
        assertEquals(PatchWriteRefusal.RECORD_DELETED, refusal { repository.removePatchNow(uuid, h(1)) })
        assertEquals(PatchWriteRefusal.RECORD_DELETED, refusal { repository.setPatchRemovedAt(uuid, h(1)) })
        assertEquals(PatchWriteRefusal.RECORD_DELETED, refusal { repository.keepWearingPatch(uuid) })
    }

    @Test
    fun aRowWithARemovalBeforeItStillLoadsWithoutIt() = runTest {
        val uuid = logPatch(at = h(10))
        // Only a hand-made row can be like this; it must not break every record's load.
        database.openHelper.writableDatabase.execSQL(
            "UPDATE medication_log_entries SET patchRemovedAtEpochMillis = ${h(5).toEpochMilli()} WHERE uuid = '$uuid'",
        )
        assertNull(facts(uuid).record.patchRemovedAt)
    }
}
