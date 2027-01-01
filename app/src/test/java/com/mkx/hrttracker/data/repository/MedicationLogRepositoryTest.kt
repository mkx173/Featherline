package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationLogDao
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.local.MedicineDao
import com.mkx.hrttracker.data.local.MedicineEntity
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionKind
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSelectionKind
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationLogRepositoryTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val database: HrtTrackerDatabase = mockk()
    private val dao: MedicationLogDao = mockk(relaxed = true)
    private val medicineDao: MedicineDao = mockk(relaxed = true)
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk(relaxed = true)
    private val stockMutator: MedicineStockMutator = mockk(relaxed = true)

    private lateinit var repository: MedicationLogRepository

    @Before
    fun setUp() {
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        coEvery { databaseHolder.get() } returns database
        every { database.medicationLogDao() } returns dao
        every { database.medicineDao() } returns medicineDao
        coEvery { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) } coAnswers {
            firstArg<suspend () -> Unit>().invoke()
        }
        coEvery { databaseHolder.withTransaction<Unit>(any()) } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }

        repository = MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            stockMutator = stockMutator,
            appScope = CoroutineScope(StandardTestDispatcher()),
        )
    }

    @Test
    fun deleteAllEntries_clears_logs_in_single_transaction() = runTest {
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { dao.deleteAllEntries() } returns Unit

        repository.deleteAllEntries()

        coVerify(exactly = 1) { databaseHolder.withTransaction<Unit>(any()) }
        coVerify(exactly = 1) { dao.deleteAllEntries() }
    }

    @Test
    fun deleteEntriesForGroup_clears_group_logs_in_single_transaction() = runTest {
        val groupUuid = UUID.fromString("83b0354d-b6f1-4c04-9e35-0d2583e5a07b")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { dao.deleteEntriesForGroup(groupUuid.toString()) } returns Unit

        repository.deleteEntriesForGroup(groupUuid)

        coVerify(exactly = 1) { databaseHolder.withTransaction<Unit>(any()) }
        coVerify(exactly = 1) { dao.deleteEntriesForGroup(groupUuid.toString()) }
        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) }
    }

    @Test
    fun deleteEntries_runsInsideHomeDataMutation() = runTest {
        val entryUuid = UUID.fromString("bf5d6d17-097a-45a7-ae8e-8202aa10cf01")
        coEvery { dao.deleteEntries(listOf(entryUuid.toString())) } returns Unit

        repository.deleteEntries(listOf(entryUuid))

        coVerify(exactly = 1) { dao.deleteEntries(listOf(entryUuid.toString())) }
        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) }
    }

    @Test
    fun saveEntry_runsWriteInsideHomeDataMutation() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val events = mutableListOf<String>()
        coEvery {
            medicineDao.getByUuid(medicineUuid.toString())
        } returns testMedicineEntity(
            uuid = medicineUuid.toString(),
            medicationKey = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
        )
        coEvery { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) } coAnswers {
            events += "mutation-start"
            firstArg<suspend () -> Unit>().invoke()
            events += "mutation-end"
        }
        coEvery { dao.insertEntry(any()) } coAnswers {
            events += "write"
        }

        repository.saveEntry(
            uuid = null,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-30T08:00:00Z"),
        )

        assertEquals(listOf("mutation-start", "write", "mutation-end"), events)
    }

    @Test
    fun saveEntry_snapshotsCategoryAndPerUnitEquivalentE2AtCreation() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val capturedEntry = slot<MedicationLogEntryEntity>()
        coEvery {
            medicineDao.getByUuid(medicineUuid.toString())
        } returns testMedicineEntity(
            uuid = medicineUuid.toString(),
            medicationKey = MedicationKey.ESTRADIOL_VALERATE,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 20.0,
                vialVolumeMl = 10.0,
            ),
        )
        coEvery { dao.insertEntry(capture(capturedEntry)) } returns Unit

        repository.saveEntry(
            uuid = null,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.2),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-05-22T08:00:00Z"),
            count = 3,
        )

        assertEquals(MedicationCategory.ESTRADIOL.name, capturedEntry.captured.category)
        assertEquals(medicineUuid.toString(), capturedEntry.captured.medicineUuid)
        assertEquals(DoseInstructionKind.VOLUME_ML.name, capturedEntry.captured.doseInstructionKind)
        assertEquals(0.2, capturedEntry.captured.doseVolumeMl!!, 0.000001)
        assertEquals(
            4.0 * (272.4 / 356.5),
            capturedEntry.captured.equivalentE2Mg!!,
            0.000001,
        )
    }

    @Test
    fun saveEntry_multiUseVial_deductsDeltaAdjustedVolume() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val capturedEntry = slot<MedicationLogEntryEntity>()
        coEvery {
            medicineDao.getByUuid(medicineUuid.toString())
        } returns testMedicineEntity(
            uuid = medicineUuid.toString(),
            medicationKey = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 20.0,
                vialVolumeMl = 5.0,
            ),
        )
        coEvery { dao.insertEntry(capture(capturedEntry)) } returns Unit

        repository.saveEntry(
            uuid = null,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            sourceGroupUuid = null,
            appliedAt = Instant.EPOCH,
            count = 1,
            doseAmountDelta = 0.1,
        )

        coVerify(exactly = 1) {
            stockMutator.resolveDeductionForInsert(
                database = database,
                medicineUuid = medicineUuid,
                requestedDose = 0.6,
                now = any(),
            )
        }
        assertEquals(12.0, capturedEntry.captured.equivalentE2Mg!!, 1e-9)
        assertEquals(0.1, capturedEntry.captured.doseAmountDelta!!, 1e-9)
    }

    @Test
    fun saveEntry_singleUseVial_deductsWholeUnitAndStoresDeltaAdjustedE2() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val capturedEntry = slot<MedicationLogEntryEntity>()
        coEvery {
            medicineDao.getByUuid(medicineUuid.toString())
        } returns testMedicineEntity(
            uuid = medicineUuid.toString(),
            medicationKey = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.InjectionSingleUseVial(
                strengthMgPerVial = 10.0,
            ),
        )
        coEvery { dao.insertEntry(capture(capturedEntry)) } returns Unit

        repository.saveEntry(
            uuid = null,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = Instant.EPOCH,
            count = 1,
            doseAmountDelta = 2.0,
        )

        coVerify(exactly = 1) {
            stockMutator.resolveDeductionForInsert(
                database = database,
                medicineUuid = medicineUuid,
                requestedDose = 1.0,
                now = any(),
            )
        }
        assertEquals(12.0, capturedEntry.captured.equivalentE2Mg!!, 1e-9)
        assertEquals(2.0, capturedEntry.captured.doseAmountDelta!!, 1e-9)
    }

    @Test
    fun saveEntry_editOnlyUpdatesDateTime() = runTest {
        val entryUuid = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000000")
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val appliedAt = Instant.parse("2026-05-22T09:30:00Z")
        coEvery {
            dao.updateEditableLogFields(
                uuid = entryUuid.toString(),
                appliedAtEpochMillis = appliedAt.toEpochMilli(),
                appliedAtTimeZoneId = "Asia/Tokyo",
                scheduledForIso = null,
                patchWearHours = null,
            )
        } returns 1

        repository.saveEntry(
            uuid = entryUuid,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = appliedAt,
            count = 2,
            appliedAtTimeZoneId = "Asia/Tokyo",
        )

        coVerify(exactly = 1) {
            dao.updateEditableLogFields(
                uuid = entryUuid.toString(),
                appliedAtEpochMillis = appliedAt.toEpochMilli(),
                appliedAtTimeZoneId = "Asia/Tokyo",
                scheduledForIso = null,
                patchWearHours = null,
            )
        }
        coVerify(exactly = 0) { dao.insertEntry(any()) }
        coVerify(exactly = 0) { medicineDao.getByUuid(any()) }
    }

    @Test
    fun saveEntries_bulkEdit_preservesDoseAmountDeltaAndE2() = runTest {
        val entryUuids = listOf(
            UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001"),
            UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002"),
        )
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val appliedAt = Instant.ofEpochSecond(1000)

        coEvery {
            dao.updateEditableLogFieldsForUuids(
                uuids = entryUuids.map(UUID::toString),
                appliedAtEpochMillis = appliedAt.toEpochMilli(),
                appliedAtTimeZoneId = "Asia/Tokyo",
                scheduledForIso = null,
            )
        } returns 2

        repository.saveEntries(
            uuids = entryUuids,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            sourceGroupUuid = null,
            appliedAt = appliedAt,
            count = 1,
            appliedAtTimeZoneId = "Asia/Tokyo",
        )

        coVerify(exactly = 1) {
            dao.updateEditableLogFieldsForUuids(
                uuids = entryUuids.map(UUID::toString),
                appliedAtEpochMillis = appliedAt.toEpochMilli(),
                appliedAtTimeZoneId = "Asia/Tokyo",
                scheduledForIso = null,
            )
        }
        coVerify(exactly = 0) { dao.insertEntries(any()) }
        coVerify(exactly = 0) { medicineDao.getByUuid(any()) }
    }

    @Test
    fun saveEntry_rejectsIncompatibleApplicationTypeBeforeInsert() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        coEvery {
            medicineDao.getByUuid(medicineUuid.toString())
        } returns testMedicineEntity(
            uuid = medicineUuid.toString(),
            medicationKey = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.Capsule(strengthMgPerCapsule = 100.0),
        )

        val thrown = runCatching {
            repository.saveEntry(
                uuid = null,
                medicineUuid = medicineUuid,
                applicationType = MedicationApplicationType.SUBLINGUAL,
                doseInstruction = DoseInstruction.WholeUnit,
                sourceGroupUuid = null,
                appliedAt = Instant.parse("2026-05-22T08:00:00Z"),
            )
        }.exceptionOrNull()

        assertEquals(
            "medication log applicationType=SUBLINGUAL is not compatible with preparation=CAPSULE.",
            thrown?.message,
        )
        coVerify(exactly = 0) {
            stockMutator.resolveDeductionForInsert(any(), any(), any(), any())
        }
        coVerify(exactly = 0) { dao.insertEntry(any()) }
    }

    @Test
    fun saveEntry_rejectsPillWholeUnitBeforeInsert() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        coEvery {
            medicineDao.getByUuid(medicineUuid.toString())
        } returns testMedicineEntity(
            uuid = medicineUuid.toString(),
            medicationKey = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
        )

        val thrown = runCatching {
            repository.saveEntry(
                uuid = null,
                medicineUuid = medicineUuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.WholeUnit,
                sourceGroupUuid = null,
                appliedAt = Instant.parse("2026-05-22T08:00:00Z"),
            )
        }.exceptionOrNull()

        assertEquals(
            "medication log doseInstruction=WHOLE_UNIT is not compatible with preparation=PILL.",
            thrown?.message,
        )
        coVerify(exactly = 0) { dao.insertEntry(any()) }
    }

    @Test
    fun saveNewEntries_rejectsMissingMedicineBeforeInsert() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        coEvery { medicineDao.getByUuid(medicineUuid.toString()) } returns null

        val thrown = runCatching {
            repository.saveNewEntries(
                listOf(
                    MedicationLogEntryInput(
                        medicineUuid = medicineUuid,
                        applicationType = MedicationApplicationType.ORAL,
                        doseInstruction = DoseInstruction.TabletFraction(1, 1),
                        sourceGroupUuid = null,
                        appliedAt = Instant.parse("2026-05-22T08:00:00Z"),
                    )
                )
            )
        }.exceptionOrNull()

        assertEquals("Medicine $medicineUuid was not found.", thrown?.message)
        coVerify(exactly = 0) { dao.insertEntries(any()) }
    }

    @Test
    fun getObservedLatestEstradiolEntryOnOrBefore_returnsLatestObservedEntryAtOrBeforeTarget() =
        runTest {
            val target = Instant.parse("2026-04-30T00:00:00Z")
            val medicineUuid = "aaaaaaaa-0000-0000-0000-000000000000"
            val latestEntry = testMedicationLogEntryEntity(
                uuid = "8bbef05b-368d-4ae4-9e9d-4a83e35f8d9c",
                appliedAt = target.minus(Duration.ofDays(60)),
                medicineUuid = medicineUuid,
            )
            val olderEntry = testMedicationLogEntryEntity(
                uuid = "e93047ed-1825-4f9f-a017-3b93d4f0698e",
                appliedAt = target.minus(Duration.ofDays(90)),
                medicineUuid = medicineUuid,
            )
            val futureEntry = testMedicationLogEntryEntity(
                uuid = "151986f6-7981-4734-ad5b-5366c5dcd931",
                appliedAt = target.plus(Duration.ofHours(1)),
                medicineUuid = medicineUuid,
            )
            val antiandrogenEntry = testMedicationLogEntryEntity(
                uuid = "e22f2f1e-1cb5-4137-83ca-f5d35417cbcd",
                appliedAt = target.minus(Duration.ofDays(2)),
                category = MedicationCategory.ANTIANDROGEN,
                medicineUuid = medicineUuid,
            )

            val repository = repositoryWithObservedEntries(
                entries = listOf(
                    futureEntry,
                    latestEntry,
                    antiandrogenEntry,
                    olderEntry,
                ),
                medicineEntities = listOf(
                    testMedicineEntity(
                        uuid = medicineUuid,
                        medicationKey = MedicationKey.ESTRADIOL,
                        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
                    ),
                ),
                appScope = CoroutineScope(
                    backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)
                ),
            )
            advanceUntilIdle()

            val lookup = repository.getObservedLatestEstradiolEntryOnOrBefore(target)

            assertTrue(lookup is ObservedEstradiolEntryLookup.Loaded)
            assertEquals(
                latestEntry.uuid,
                (lookup as ObservedEstradiolEntryLookup.Loaded).entry?.uuid.toString(),
            )
        }

    @Test
    fun getObservedLatestEstradiolEntryOnOrBefore_returnsNotLoadedBeforeEntriesFlowLoads() {
        assertEquals(
            ObservedEstradiolEntryLookup.NotLoaded,
            repository.getObservedLatestEstradiolEntryOnOrBefore(
                Instant.parse("2026-04-30T00:00:00Z")
            ),
        )
    }

    // Regression for the Home-screen freeze after a backup restore. Home's stock
    // inputs subscribe to observeScheduledEntriesInWindow(), whose .map resolves
    // medicines via a SEPARATE point-in-time read. A restore that commits between
    // the log-window query and that getByUuids() read pairs a still-old entry list
    // with the already-swapped medicines table, so toMedicationLogEntryModel()'s
    // checkNotNull(medicine) throws. Because this flow is an UPSTREAM source of
    // observeHomeRoomInputs' combine, that throw bypasses the combine's per-emission
    // guard and would terminate Home's observation, freezing it until an app
    // restart. The transient failure must degrade a single emission and recover.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun observeScheduledEntriesInWindow_recoversFromTransientRestoreMedicineMismatch() = runTest {
        val oldMedicineUuid = "ffffffff-0000-0000-0000-0000000000a3"
        val newMedicineUuid = "ffffffff-0000-0000-0000-0000000000b3"
        val oldEntry = testMedicationLogEntryEntity(
            uuid = "11111111-0000-0000-0000-0000000000a1",
            appliedAt = Instant.parse("2026-05-06T08:00:00Z"),
            medicineUuid = oldMedicineUuid,
        )
        val staleExtraEntry = testMedicationLogEntryEntity(
            uuid = "11111111-0000-0000-0000-0000000000a2",
            appliedAt = Instant.parse("2026-05-06T09:00:00Z"),
            medicineUuid = oldMedicineUuid,
        )
        val newEntry = testMedicationLogEntryEntity(
            uuid = "22222222-0000-0000-0000-0000000000b1",
            appliedAt = Instant.parse("2026-05-06T08:00:00Z"),
            medicineUuid = newMedicineUuid,
        )
        val entriesSource = MutableStateFlow(listOf(oldEntry))
        var resolvableMedicineUuids = setOf(oldMedicineUuid)

        every { databaseHolder.databaseFlow } returns MutableStateFlow<HrtTrackerDatabase?>(database)
        every { database.medicationLogDao() } returns dao
        every { database.medicineDao() } returns medicineDao
        every { dao.observeScheduledEntriesInWindow(any(), any()) } returns entriesSource
        coEvery { medicineDao.getByUuids(any()) } answers {
            firstArg<List<String>>()
                .filter { uuid -> uuid in resolvableMedicineUuids }
                .map { uuid ->
                    testMedicineEntity(
                        uuid = uuid,
                        medicationKey = MedicationKey.ESTRADIOL,
                        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
                    )
                }
        }

        val repository = MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            stockMutator = stockMutator,
            appScope = CoroutineScope(StandardTestDispatcher(testScheduler)),
        )

        val emissions = mutableListOf<List<MedicationLogEntry>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeScheduledEntriesInWindow(
                scheduledStartIso = "2026-05-05T00:00",
                scheduledEndIso = "2026-08-04T23:59:59",
            ).collect { emissions += it }
        }
        advanceUntilIdle()
        assertEquals(
            listOf(oldEntry.uuid),
            emissions.last().map { it.uuid.toString() },
        )

        // Restore commits between the window query and the medicine resolve: the
        // medicines table now only resolves the NEW uuid, while a re-emitted window
        // still references the OLD one -> checkNotNull throws.
        resolvableMedicineUuids = setOf(newMedicineUuid)
        entriesSource.value = listOf(oldEntry, staleExtraEntry)
        advanceUntilIdle()

        // The inconsistent pairing must be SUPPRESSED, not degraded to a
        // fabricated empty list: this flow feeds Home's stock inputs, so an
        // empty emission renders a one-frame wrong stock state before the
        // consistent emission lands.
        assertEquals(
            "the inconsistent emission must be suppressed, not degraded to an empty list",
            listOf(oldEntry.uuid),
            emissions.last().map { it.uuid.toString() },
        )

        // The window query catches up with the restored entries.
        entriesSource.value = listOf(newEntry)
        advanceUntilIdle()

        // Without the per-emission guard, the transient throw terminates the flow and
        // it never reflects the restored entry; with it, the flow recovers.
        assertEquals(
            "observeScheduledEntriesInWindow() must recover after a transient " +
                    "unresolved-medicine failure during restore",
            listOf(newEntry.uuid),
            emissions.last().map { it.uuid.toString() },
        )
    }

    // The suppression guard exists for recoverable cross-table races; JVM
    // Errors (OOM, linkage failures) must keep failing loud instead of being
    // logged away as a suppressed emission that silently degrades data views.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun observeScheduledEntriesInWindow_propagatesErrorsInsteadOfSuppressing() = runTest {
        val entry = testMedicationLogEntryEntity(
            uuid = "11111111-0000-0000-0000-0000000000a1",
            appliedAt = Instant.parse("2026-05-06T08:00:00Z"),
            medicineUuid = "ffffffff-0000-0000-0000-0000000000a3",
        )
        // Anonymous subclass: no (String) copy constructor, so coroutine
        // stacktrace recovery can't clone it and assertSame stays meaningful.
        val vmError = object : Error("simulated vm error") {}
        every { databaseHolder.databaseFlow } returns MutableStateFlow<HrtTrackerDatabase?>(database)
        every { database.medicationLogDao() } returns dao
        every { database.medicineDao() } returns medicineDao
        every { dao.observeScheduledEntriesInWindow(any(), any()) } returns MutableStateFlow(
            listOf(entry)
        )
        coEvery { medicineDao.getByUuids(any()) } throws vmError

        val repository = MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            stockMutator = stockMutator,
            appScope = CoroutineScope(StandardTestDispatcher(testScheduler)),
        )

        var caught: Throwable? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            try {
                repository.observeScheduledEntriesInWindow(
                    scheduledStartIso = "2026-05-05T00:00",
                    scheduledEndIso = "2026-08-04T23:59:59",
                ).collect { }
            } catch (error: Throwable) {
                caught = error
            }
        }
        advanceUntilIdle()

        assertSame(
            "Errors must propagate to the collector, not be absorbed as a suppression",
            vmError,
            caught,
        )
    }

    @Test
    fun observeScheduledEntriesInWindow_afterAFailedRead_readsAgain_andNeverReadsAsEmpty() = runTest {
        // An empty list stayed for good: Home warned of stock that wasn't low.
        val medicine = testMedicineEntity(
            uuid = "ffffffff-0000-0000-0000-0000000000a3",
            medicationKey = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
        )
        val entry = testMedicationLogEntryEntity(
            uuid = "11111111-0000-0000-0000-0000000000a1",
            appliedAt = Instant.parse("2026-05-06T08:00:00Z"),
            medicineUuid = medicine.uuid,
        )
        val repository = repositoryWithObservedEntries(emptyList(), listOf(medicine), backgroundScope)
        var reads = 0
        every { dao.observeScheduledEntriesInWindow(any(), any()) } returns flow {
            if (++reads == 1) throw IOException("disk I/O error")
            emit(listOf(entry))
        }

        val first = repository.observeScheduledEntriesInWindow("2026-05-05T00:00", "2026-08-04T23:59:59").first()

        assertEquals(listOf(entry.uuid), first.map { it.uuid.toString() })
    }

    private fun repositoryWithObservedEntries(
        entries: List<MedicationLogEntryEntity>,
        medicineEntities: List<MedicineEntity>,
        appScope: CoroutineScope,
    ): MedicationLogRepository {
        every { databaseHolder.databaseFlow } returns MutableStateFlow<HrtTrackerDatabase?>(database)
        coEvery { databaseHolder.get() } returns database
        every { database.medicationLogDao() } returns dao
        every { database.medicineDao() } returns medicineDao
        every { dao.observeEntries() } returns MutableStateFlow(entries)
        every { medicineDao.observeMedicineChangeVersion() } returns MutableStateFlow(0)
        coEvery { medicineDao.getByUuids(any()) } returns medicineEntities

        return MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            stockMutator = stockMutator,
            appScope = appScope,
        )
    }

    private fun testMedicationLogEntryEntity(
        uuid: String,
        appliedAt: Instant,
        category: MedicationCategory = MedicationCategory.ESTRADIOL,
        medicineUuid: String? = "aaaaaaaa-0000-0000-0000-000000000000",
    ): MedicationLogEntryEntity {
        return MedicationLogEntryEntity(
            uuid = uuid,
            category = category.name,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.ORAL.name,
            doseInstructionKind = DoseInstructionKind.TABLET_FRACTION.name,
            tabletFractionNumerator = 1,
            tabletFractionDenominator = 1,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = null,
            appliedAtEpochMillis = appliedAt.toEpochMilli(),
        )
    }

    private fun testMedicineEntity(
        uuid: String,
        medicationKey: MedicationKey,
        preparation: MedicinePreparation,
    ): MedicineEntity {
        val fields = preparation.toStorageFields()
        return MedicineEntity(
            uuid = uuid,
            selectionKind = MedicationSelectionKind.CATALOG.name,
            medicationKey = medicationKey.name,
            customMedicationName = null,
            customMedicationNameNormalized = null,
            category = medicationKey.category.name,
            preparationType = fields.preparationType,
            strengthMgPerTablet = fields.strengthMgPerTablet,
            strengthMgPerVial = fields.strengthMgPerVial,
            concentrationMgPerMl = fields.concentrationMgPerMl,
            vialVolumeMl = fields.vialVolumeMl,
            concentrationPercent = fields.concentrationPercent,
            sachetWeightGrams = fields.sachetWeightGrams,
            containerWeightGrams = fields.containerWeightGrams,
            patchTotalMg = fields.patchTotalMg,
            patchReleaseRateMcgPerDay = fields.patchReleaseRateMcgPerDay,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(medicationKey, preparation),
            createdAtEpochMillis = 0L,
            updatedAtEpochMillis = 0L,
            archivedAtEpochMillis = null,
        )
    }
}
