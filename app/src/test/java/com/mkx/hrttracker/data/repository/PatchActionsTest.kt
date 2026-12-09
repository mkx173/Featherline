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
import java.time.ZoneId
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

    /** The patch sheet's Save: [removedAt] with the application time and wear time, as drafted. */
    private suspend fun save(
        uuid: UUID,
        removedAt: Instant? = null,
        appliedAt: Instant? = null,
        zone: String = "UTC",
        wearHours: Double? = null,
    ) {
        val record = facts(uuid).record
        repository.saveEntry(
            uuid = uuid,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = appliedAt ?: record.appliedAt,
            appliedAtTimeZoneId = zone,
            patchWearHours = wearHours ?: record.patchWearHours,
            patchRemovedAt = removedAt,
        )
    }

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
        // Removed by hand: no longer removed automatically.
        assertNull(facts(uuid).record.patchWearHours)
        assertEquals(PatchStatus.RemovedManually(h(10), null), facts(uuid).statusAt(h(11)))
        assertEquals(emptyList<Any>(), removals())

        // Save an edited removal time: worn past what was its wear time.
        save(uuid, removedAt = h(90))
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
        assertNull(facts(old).record.patchWearHours)
        assertEquals(PatchStatus.RemovedManually(h(10), null), facts(old).statusAt(h(11)))
        // The next one stays on.
        assertEquals(PatchStatus.Wearing(h(92)), facts(next).statusAt(h(11)))
        assertEquals(true, facts(next).record.patchLegacy)
    }

    @Test
    fun saveNeverMovesALegacyPatchsRemovePatchRecord() = runTest {
        val uuid = logPatch(legacy = true)
        val removal = logRemoval(h(10))
        assertEquals(PatchStatus.RemovedManually(h(10), removal), facts(uuid).statusAt(h(11)))

        // The sheet edits only when it went on; the "Remove patch" record keeps its time.
        save(uuid, appliedAt = h(1))
        assertEquals(listOf(removal to h(10)), removals().map { it.uuid to it.appliedAt })
        assertEquals(h(1), facts(uuid).record.appliedAt)
        assertEquals(PatchStatus.RemovedManually(h(10), removal), facts(uuid).statusAt(h(11)))
        assertEquals(true, facts(uuid).record.patchLegacy)
    }

    @Test
    fun saveWritesTheApplicationTimeAndTheRemovalTimeTogether() = runTest {
        val uuid = logPatch()
        repository.removePatchNow(uuid, now = h(10))
        // Put on later than it was removed, and removed later still: one at a time, either write
        // would be refused against the other's old value.
        save(uuid, appliedAt = h(12), wearHours = 24.0, removedAt = h(20))
        val record = facts(uuid).record
        assertEquals(h(12), record.appliedAt)
        assertEquals(24.0, record.patchWearHours)
        assertEquals(h(20), record.patchRemovedAt)
        assertEquals(PatchStatus.RemovedManually(h(20), null), facts(uuid).statusAt(h(30)))

        // A removal before the application time is refused, and nothing changes.
        assertEquals(
            PatchWriteRefusal.REMOVED_BEFORE_APPLIED,
            refusal { save(uuid, appliedAt = h(30), removedAt = h(25)) },
        )
        assertEquals(record, facts(uuid).record)
    }

    @Test
    fun removeNowStoresTheStartOfItsMinute_neverBeforeThePatchWentOn() = runTest {
        // Removed at 18:00:40: off at 18:00, so a screen on the minute's clock sees it off at once.
        val uuid = logPatch(at = h(0))
        repository.removePatchNow(uuid, now = h(10).plusSeconds(40))
        assertEquals(h(10), facts(uuid).record.patchRemovedAt)
        assertEquals(PatchStatus.RemovedManually(h(10), null), facts(uuid).statusAt(h(10)))

        // Put on at 08:00:20 and removed at 08:00:40: off when it went on, not at 08:00.
        val quick = logPatch(at = h(20).plusSeconds(20))
        repository.removePatchNow(quick, now = h(20).plusSeconds(40))
        assertEquals(h(20).plusSeconds(20), facts(quick).record.patchRemovedAt)

        // An edited time later in the minute than now is still refused, not removed when it went on.
        val later = logPatch(at = h(30))
        assertEquals(
            PatchWriteRefusal.REMOVED_BEFORE_APPLIED,
            refusal {
                repository.removePatchNow(
                    later,
                    now = h(31).plusSeconds(10),
                    appliedAt = h(31).plusSeconds(30).atZone(ZoneId.of("UTC")),
                )
            },
        )
        assertNull(facts(later).record.patchRemovedAt)
    }

    @Test
    fun theActionsSaveAnEditedApplicationTime() = runTest {
        val removed = logPatch(at = h(0))
        repository.removePatchNow(removed, now = h(10), appliedAt = h(2).atZone(ZoneId.of("Asia/Tokyo")))
        facts(removed).record.let { record ->
            assertEquals(h(2), record.appliedAt)
            assertEquals("Asia/Tokyo", record.appliedAtTimeZoneId)
            assertNull(record.patchWearHours)
            assertEquals(h(10), record.patchRemovedAt)
        }

        // Still wearing it, on a legacy patch: no wear time, no removal time, still legacy.
        val kept = logPatch(at = h(1), legacy = true)
        repository.keepWearingPatch(kept, appliedAt = h(3).atZone(ZoneId.of("Europe/Paris")))
        facts(kept).record.let { record ->
            assertEquals(h(3), record.appliedAt)
            assertEquals("Europe/Paris", record.appliedAtTimeZoneId)
            assertNull(record.patchWearHours)
            assertNull(record.patchRemovedAt)
            assertEquals(true, record.patchLegacy)
        }

        // An edited time after the removal now is refused, and nothing changes.
        val later = logPatch(at = h(4))
        assertEquals(
            PatchWriteRefusal.REMOVED_BEFORE_APPLIED,
            refusal { repository.removePatchNow(later, now = h(10), appliedAt = h(11).atZone(ZoneId.of("UTC"))) },
        )
        assertEquals(h(4), facts(later).record.appliedAt)
        assertEquals(84.0, facts(later).record.patchWearHours)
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
    fun undoPutsEachPatchBackExactlyAsItWas() = runTest {
        val fresh = logPatch(at = h(0))
        val freshBefore = facts(fresh).record
        repository.removePatchNow(fresh, h(10), appliedAt = h(1).atZone(ZoneId.of("Asia/Tokyo")))
        repository.restorePatch(freshBefore, facts(fresh).record)
        assertEquals(freshBefore, facts(fresh).record)
        assertEquals(PatchStatus.Wearing(h(84)), facts(fresh).statusAt(h(11)))

        val legacy = logPatch(at = h(1), legacy = true)
        val legacyBefore = facts(legacy).record
        repository.removePatchNow(legacy, h(10))
        repository.restorePatch(legacyBefore, facts(legacy).record)
        assertEquals(legacyBefore, facts(legacy).record)
        assertEquals(true, facts(legacy).record.patchLegacy)
        assertEquals(PatchStatus.Wearing(h(85)), facts(legacy).statusAt(h(11)))

        // Still wearing it, on a patch taken off by hand, edited time and all.
        val removed = logPatch(at = h(2))
        repository.removePatchNow(removed, h(5))
        val removedBefore = facts(removed).record
        repository.keepWearingPatch(removed, appliedAt = h(3).atZone(ZoneId.of("UTC")))
        repository.restorePatch(removedBefore, facts(removed).record)
        assertEquals(removedBefore, facts(removed).record)
    }

    @Test
    fun undoLeavesAPatchEditedSinceItsAction() = runTest {
        val uuid = logPatch(at = h(0))
        val before = facts(uuid).record
        repository.removePatchNow(uuid, h(10))
        val after = facts(uuid).record
        // Opened again and saved before Undo was pressed: that save stays.
        save(uuid, removedAt = h(9))
        val saved = facts(uuid).record

        assertEquals(PatchWriteRefusal.EDITED_SINCE, refusal { repository.restorePatch(before, after) })
        assertEquals(saved, facts(uuid).record)
    }

    @Test
    fun noWriterTakesAPatchOffBeforeItWentOn() = runTest {
        val fresh = logPatch(at = h(0))
        val legacy = logPatch(at = h(1), legacy = true)
        assertEquals(PatchWriteRefusal.REMOVED_BEFORE_APPLIED, refusal { save(fresh, removedAt = h(-1)) })
        assertEquals(PatchWriteRefusal.REMOVED_BEFORE_APPLIED, refusal { repository.removePatchNow(fresh, h(-1)) })
        assertEquals(PatchWriteRefusal.REMOVED_BEFORE_APPLIED, refusal { repository.removePatchNow(legacy, h(0)) })
        assertEquals(emptyList<Any>(), removals())
        assertNull(facts(fresh).record.patchRemovedAt)

        save(fresh, removedAt = h(10))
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
        assertEquals(
            0,
            database.medicationLogDao().updatePatch(fresh.toString(), h(10).toEpochMilli(), "UTC", null, h(9).toEpochMilli(), false),
        )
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
