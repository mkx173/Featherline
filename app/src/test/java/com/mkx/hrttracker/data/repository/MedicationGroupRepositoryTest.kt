package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationGroupDao
import com.mkx.hrttracker.data.local.MedicationGroupEntity
import com.mkx.hrttracker.data.local.MedicationGroupItemEntity
import com.mkx.hrttracker.data.local.MedicationGroupScheduleTimeEntity
import com.mkx.hrttracker.data.local.MedicationGroupWeeklyDayEntity
import com.mkx.hrttracker.data.local.MedicationGroupWithItemsEntity
import com.mkx.hrttracker.data.local.MedicationLogDao
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.local.MedicineDao
import com.mkx.hrttracker.data.local.MedicineEntity
import com.mkx.hrttracker.data.local.ScheduledEntryEntity
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionKind
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.ownsUnloggedOccurrence
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationSelectionKind
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

class MedicationGroupRepositoryTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val database: HrtTrackerDatabase = mockk()
    private val medicationGroupDao: MedicationGroupDao = mockk(relaxed = true)
    private val medicationLogDao: MedicationLogDao = mockk(relaxed = true)
    private val medicineDao: MedicineDao = mockk(relaxed = true)
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk(relaxed = true)

    private lateinit var repository: MedicationGroupRepository

    @Before
    fun setUp() {
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        every { databaseHolder.get() } returns database
        every { database.medicationGroupDao() } returns medicationGroupDao
        every { database.medicationLogDao() } returns medicationLogDao
        every { database.medicineDao() } returns medicineDao
        // A group nobody stubbed doesn't exist (the relaxed default is a blank row).
        coEvery { medicationGroupDao.getGroup(any()) } returns null
        coEvery { medicineDao.getByUuids(any()) } answers {
            firstArg<List<String>>().map { uuid ->
                testMedicineEntity(
                    uuid = uuid,
                    medicationKey = MedicationKey.ESTRADIOL,
                    preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
                )
            }
        }
        coEvery { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) } coAnswers {
            firstArg<suspend () -> Unit>().invoke()
        }

        repository = MedicationGroupRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            appScope = CoroutineScope(StandardTestDispatcher()),
        )
    }

    @Test
    fun deleteGroup_reclassifiesEntriesAndDeletesGroupInSingleTransaction() = runTest {
        val groupUuid = UUID.fromString("14f6c652-a26d-4b68-ac54-c70cbec929d9")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationLogDao.reclassifyEntriesForDeletedGroup(groupUuid.toString()) } returns Unit
        coEvery { medicationGroupDao.deleteGroup(groupUuid.toString()) } returns Unit

        repository.deleteGroup(groupUuid)

        coVerify(exactly = 1) { databaseHolder.withTransaction<Unit>(any()) }
        coVerifyOrder {
            medicationLogDao.reclassifyEntriesForDeletedGroup(groupUuid.toString())
            medicationGroupDao.deleteGroup(groupUuid.toString())
        }
        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) }
    }

    @Test
    fun deleteGroup_runsWritesInsideHomeDataMutation() = runTest {
        val groupUuid = UUID.fromString("14f6c652-a26d-4b68-ac54-c70cbec929d9")
        val events = mutableListOf<String>()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) } coAnswers {
            events += "mutation-start"
            firstArg<suspend () -> Unit>().invoke()
            events += "mutation-end"
        }
        coEvery { medicationLogDao.reclassifyEntriesForDeletedGroup(groupUuid.toString()) } coAnswers {
            events += "write-log"
        }
        coEvery { medicationGroupDao.deleteGroup(groupUuid.toString()) } coAnswers {
            events += "write-group"
        }

        repository.deleteGroup(groupUuid)

        assertEquals(listOf("mutation-start", "write-log", "write-group", "mutation-end"), events)
    }

    @Test
    fun deleteGroupAndRelatedEntries_deletesEntriesAndGroupInSingleTransaction() = runTest {
        val groupUuid = UUID.fromString("f2f8890f-09ab-4775-85cb-cf4aa896f0b7")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationLogDao.deleteEntriesForGroup(groupUuid.toString()) } returns Unit
        coEvery { medicationGroupDao.deleteGroup(groupUuid.toString()) } returns Unit

        repository.deleteGroupAndRelatedEntries(groupUuid)

        coVerify(exactly = 1) { databaseHolder.withTransaction<Unit>(any()) }
        coVerifyOrder {
            medicationLogDao.deleteEntriesForGroup(groupUuid.toString())
            medicationGroupDao.deleteGroup(groupUuid.toString())
        }
        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) }
    }

    @Test
    fun archiveGroup_setsEndOfDayCutoffWithoutTouchingNotificationsInSingleTransaction() = runTest {
        val groupUuid = UUID.fromString("38789ce3-9978-402c-8fd5-e660d436b8c4")
        val now = Instant.parse("2026-04-30T08:00:45Z")
        // Yesterday, the latest day a plan can be archived through.
        val archivedThroughDate = now.atZone(ZoneId.systemDefault()).toLocalDate().minusDays(1)
        val expectedCutoffLocalIso = archivedThroughDate.plusDays(1).atStartOfDay().toString()
        val expectedCutoffEpochMillis = archivedThroughDate.plusDays(1).atStartOfDay()
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns emptyList()
        coEvery {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = expectedCutoffEpochMillis,
                archivedAtLocalIso = expectedCutoffLocalIso,
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        } returns Unit

        repository.archiveGroup(
            uuid = groupUuid,
            archivedThroughDate = archivedThroughDate,
            now = now,
        )

        coVerify(exactly = 1) { databaseHolder.withTransaction<Unit>(any()) }
        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = expectedCutoffEpochMillis,
                archivedAtLocalIso = expectedCutoffLocalIso,
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
    }

    @Test
    fun archiveGroup_blocksCurrentOrFuturePlannedSlots() = runTest {
        val groupUuid = UUID.fromString("81811bc8-ee30-439f-817b-2297bbeac486")
        val now = Instant.parse("2026-04-30T08:00:45Z")
        val expectedArchiveAttemptLocal = now.atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .truncatedTo(ChronoUnit.MINUTES)
            .toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
        )
        coEvery {
            medicationLogDao.getCurrentOrFuturePlannedSlotCountForGroup(
                groupUuid = groupUuid.toString(),
                onOrAfterScheduledForIso = expectedArchiveAttemptLocal,
            )
        } returns 1

        try {
            repository.archiveGroup(
                uuid = groupUuid,
                archivedThroughDate = now.atZone(ZoneId.systemDefault()).toLocalDate().minusDays(1),
                now = now,
            )
            fail("Expected current or future planned slots to block archiving")
        } catch (_: CurrentOrFuturePlannedSlotsBlockArchiveException) {
        }

        coVerify(exactly = 0) {
            medicationGroupDao.updateGroupArchiveState(any(), any(), any(), any())
        }
    }

    @Test
    fun archiveGroup_withBackdatedDateWritesEndOfDayCutoffAndMutationNow() = runTest {
        val groupUuid = UUID.fromString("38789ce3-9978-402c-8fd5-e660d436b8c4")
        val now = Instant.parse("2026-04-30T08:00:45Z")
        val archivedThroughDate = LocalDate.of(2026, 4, 25)
        val systemZone = ZoneId.systemDefault()
        val archiveCutoffLocal = LocalDateTime.of(2026, 4, 26, 0, 0)
        val archiveCutoffEpochMillis =
            archiveCutoffLocal.atZone(systemZone).toInstant().toEpochMilli()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns emptyList()
        coEvery {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = archiveCutoffEpochMillis,
                archivedAtLocalIso = archiveCutoffLocal.toString(),
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        } returns Unit

        repository.archiveGroup(
            uuid = groupUuid,
            archivedThroughDate = archivedThroughDate,
            now = now,
        )

        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = archiveCutoffEpochMillis,
                archivedAtLocalIso = archiveCutoffLocal.toString(),
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
    }

    @Test
    fun archiveGroup_fourAmCutoffOwnsTheNextDawnAndAllowsItsLog() = runTest {
        val groupUuid = UUID.fromString("c0ffee00-0000-4000-8000-000000000004")
        // The day after the selected date: a plan is archived through yesterday at the latest.
        val now = Instant.parse("2026-11-01T08:00:45Z")
        val selectedDate = LocalDate.of(2026, 10, 31)
        val systemZone = ZoneId.systemDefault()
        val expectedCutoffLocal = LocalDateTime.of(2026, 11, 1, 4, 0)
        val expectedCutoffEpochMillis = expectedCutoffLocal.atZone(systemZone).toInstant().toEpochMilli()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0)),
            dayEndsAtFourAm = true,
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testMedicationLogEntryEntity(
                groupUuid = groupUuid,
                appliedAt = Instant.parse("2026-10-31T16:05:00Z"),
                appliedAtTimeZoneId = systemZone.id,
                scheduledForIso = "2026-11-01T01:00",
            )
        )
        coEvery {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = expectedCutoffEpochMillis,
                archivedAtLocalIso = expectedCutoffLocal.toString(),
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        } returns Unit

        repository.archiveGroup(
            uuid = groupUuid,
            archivedThroughDate = selectedDate,
            now = now,
        )

        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = expectedCutoffEpochMillis,
                archivedAtLocalIso = expectedCutoffLocal.toString(),
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
    }

    @Test
    fun archiveGroup_withNullDateArchivesAsOfNowMinute() = runTest {
        // The default (no explicit date) archives as of `now` at minute
        // granularity — the original archive behavior — not end of day. This
        // is the "Now" option in the dialog; the cutoff is bound to the
        // confirm-time instant, independent of any calendar day.
        val groupUuid = UUID.fromString("d1ffabcd-0000-4000-8000-000000000002")
        val now = Instant.parse("2026-06-03T08:00:45Z")
        val expectedNowLocalIso = now.atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .truncatedTo(ChronoUnit.MINUTES)
            .toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns emptyList()

        repository.archiveGroup(uuid = groupUuid, archivedThroughDate = null, now = now,
            )

        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = now.toEpochMilli(),
                archivedAtLocalIso = expectedNowLocalIso,
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
    }

    @Test
    fun archiveGroup_withNullDateArchivesNotYetStartedPlanAsOfNow() = runTest {
        // A plan whose schedule starts in the future (and has no logged doses)
        // was freely cancelable before backdating shipped. The "Now" default
        // (null) must still archive it as of the confirm instant — the min-date
        // floor only constrains an explicitly picked backdate, never the "Now"
        // path. Regression: the floor wrongly rejected the future-start group's
        // "Now" archive because today < schedule start.
        val groupUuid = UUID.fromString("f0000000-0000-4000-8000-00000000f00d")
        val now = Instant.parse("2026-06-03T08:00:45Z")
        val expectedNowLocalIso = now.atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .truncatedTo(ChronoUnit.MINUTES)
            .toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
            scheduleSinceEpochDay = LocalDate.of(2026, 6, 10).toEpochDay(),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns emptyList()

        repository.archiveGroup(uuid = groupUuid, archivedThroughDate = null, now = now,
            )

        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = now.toEpochMilli(),
                archivedAtLocalIso = expectedNowLocalIso,
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
    }

    @Test
    fun archiveGroup_rejectsDateBeforeScheduleStartWhenNoEntriesExist() = runTest {
        val groupUuid = UUID.fromString("8ec6339d-3b83-464c-ac61-e36f7dc9ee3f")
        val now = Instant.parse("2026-04-30T08:00:45Z")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
            scheduleSinceEpochDay = LocalDate.of(2026, 4, 20).toEpochDay(),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns emptyList()

        try {
            repository.archiveGroup(
                uuid = groupUuid,
                archivedThroughDate = LocalDate.of(2026, 4, 19),
                now = now,
            )
            fail("Expected archive date before schedule start to be rejected")
        } catch (expected: ArchiveDateBeforeRecordedDoseException) {
            assertTrue(expected.message.orEmpty().contains("before minimum archive date"))
        }

        coVerify(exactly = 0) {
            medicationGroupDao.updateGroupArchiveState(any(), any(), any(), any())
        }
    }

    @Test
    fun archiveGroup_rejectsExplicitDateOfToday() = runTest {
        // The repository is the authoritative invariant enforcer (the UI clamp is
        // not trusted): an explicitly picked date of today or later must be
        // rejected. Archiving through today stores tomorrow's day start as the
        // cutoff while archivedAt hides the group from active lists/reminders
        // now, so today's later slots would get no reminder from any plan. The
        // "Now" default (null) is exempt — it is never future.
        val groupUuid = UUID.fromString("a17e0000-0000-4000-8000-00000000fade")
        val now = Instant.parse("2026-06-03T08:00:45Z")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
            scheduleSinceEpochDay = LocalDate.of(2026, 4, 1).toEpochDay(),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns emptyList()

        try {
            repository.archiveGroup(
                uuid = groupUuid,
                archivedThroughDate = LocalDate.of(2026, 6, 3),
                now = now,
            )
            fail("Expected an archive through today to be rejected")
        } catch (expected: ArchiveDateAfterTodayException) {
            assertTrue(expected.message.orEmpty().contains("after maximum archive date"))
        }

        coVerify(exactly = 0) {
            medicationGroupDao.updateGroupArchiveState(any(), any(), any(), any())
        }
    }

    @Test
    fun archiveGroup_rejectsBackdateBeforeAdHocEntryStoredZoneDate() = runTest {
        val groupUuid = UUID.fromString("944e6041-c249-401f-abaf-5e6795c88967")
        val now = Instant.parse("2026-05-10T08:00:45Z")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testMedicationLogEntryEntity(
                groupUuid = groupUuid,
                appliedAt = Instant.parse("2026-05-08T15:30:00Z"),
                appliedAtTimeZoneId = "Asia/Tokyo",
                scheduledForIso = null,
            )
        )

        try {
            repository.archiveGroup(
                uuid = groupUuid,
                archivedThroughDate = LocalDate.of(2026, 5, 8),
                now = now,
            )
            fail("Expected backdate before ad-hoc entry date to be rejected")
        } catch (_: ArchiveDateBeforeRecordedDoseException) {
        }

        coVerify(exactly = 0) {
            medicationGroupDao.updateGroupArchiveState(any(), any(), any(), any())
        }
    }

    @Test
    fun archiveGroup_rejectsBackdateBeforePastPlannedDoseScheduledAfterSelectedDate() = runTest {
        val groupUuid = UUID.fromString("b3c1e0f2-6a4d-4f1c-9b2e-1d3a5c7e9f01")
        val now = Instant.parse("2026-05-10T08:00:45Z")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testMedicationLogEntryEntity(
                groupUuid = groupUuid,
                appliedAt = Instant.parse("2026-05-09T00:00:00Z"),
                appliedAtTimeZoneId = ZoneId.systemDefault().id,
                scheduledForIso = "2026-05-09T09:00",
            )
        )

        try {
            repository.archiveGroup(
                uuid = groupUuid,
                archivedThroughDate = LocalDate.of(2026, 5, 8),
                now = now,
            )
            fail("Expected backdate before a logged scheduled dose date to be rejected")
        } catch (_: ArchiveDateBeforeRecordedDoseException) {
        }

        coVerify(exactly = 0) {
            medicationGroupDao.updateGroupArchiveState(any(), any(), any(), any())
        }
    }

    @Test
    fun archiveGroup_allows2359SlotOnSelectedDateBeforeEndOfDayCutoff() = runTest {
        val groupUuid = UUID.fromString("cb22a623-f098-47e0-b1b5-a6ef7358e6bc")
        val now = Instant.parse("2026-05-10T08:00:45Z")
        val selectedDate = LocalDate.of(2026, 5, 8)
        val persistedCutoff = selectedDate.plusDays(1).atStartOfDay().toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(23, 59)),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testMedicationLogEntryEntity(
                groupUuid = groupUuid,
                appliedAt = Instant.parse("2026-05-08T14:59:00Z"),
                appliedAtTimeZoneId = ZoneId.systemDefault().id,
                scheduledForIso = "2026-05-08T23:59",
            )
        )

        val cutoffSlot = slot<String>()

        repository.archiveGroup(
            uuid = groupUuid,
            archivedThroughDate = selectedDate,
            now = now,
        )

        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = any(),
                archivedAtLocalIso = capture(cutoffSlot),
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
        // The repository must persist an exact end-of-day cutoff so the 23:59
        // slot on the selected day stays owned — generation keeps occurrences
        // strictly before the cutoff. Assert against the value the repository
        // actually wrote (not a test-local constant): a regression to a
        // minute-truncated cutoff (23:59:00) would both break this equality and
        // push the 23:59 slot to/after the cutoff, dropping it.
        assertEquals(persistedCutoff, cutoffSlot.captured)
        assertTrue(
            LocalDateTime.parse("2026-05-08T23:59")
                .isBefore(LocalDateTime.parse(cutoffSlot.captured))
        )
    }

    @Test
    fun archiveGroup_refusesAnArchivedPlanAndKeepsItsCutoff() = runTest {
        val groupUuid = UUID.fromString("2b1c0d9e-0000-4000-8000-000000000001")
        val now = Instant.parse("2026-04-30T08:00:45Z")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
            archivedAtEpochMillis = Instant.parse("2026-04-20T12:00:00Z").toEpochMilli(),
            archivedAtLocalIso = "2026-04-20T12:00",
        )

        val thrown = runCatching {
            repository.archiveGroup(uuid = groupUuid, now = now)
        }.exceptionOrNull()

        assertTrue("Expected archiving an archived plan to be refused", thrown != null)
        coVerify(exactly = 0) {
            medicationGroupDao.updateGroupArchiveState(any(), any(), any(), any())
        }
    }

    @Test
    fun archiveGroup_allowsBackdateToScheduleStartWhenGroupCreatedAfterStart() = runTest {
        // Backfilled plan: the schedule starts Jun 1 but the group row was
        // created today (Jun 3, e.g. backdated start at creation). Archiving
        // through the plan's start day must be allowed — the floor is the
        // schedule start, not the wall-clock creation timestamp. Regression for
        // "cannot select days other than today" on a backdated-start group.
        val groupUuid = UUID.fromString("c0ffee00-0000-4000-8000-000000000001")
        val now = Instant.parse("2026-06-03T08:00:45Z")
        val scheduleSince = LocalDate.of(2026, 6, 1)
        val createdToday = LocalDate.of(2026, 6, 3)
        val selectedDate = LocalDate.of(2026, 6, 1)
        val expectedCutoffLocalIso = selectedDate.plusDays(1).atStartOfDay().toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(9, 0)),
            scheduleSinceEpochDay = scheduleSince.toEpochDay(),
            createdAtEpochMillis = createdToday.atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli(),
        )
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testMedicationLogEntryEntity(
                groupUuid = groupUuid,
                appliedAt = Instant.parse("2026-06-01T00:30:00Z"),
                appliedAtTimeZoneId = ZoneId.systemDefault().id,
                scheduledForIso = "2026-06-01T09:00",
            )
        )

        repository.archiveGroup(
            uuid = groupUuid,
            archivedThroughDate = selectedDate,
            now = now,
        )

        coVerify(exactly = 1) {
            medicationGroupDao.updateGroupArchiveState(
                uuid = groupUuid.toString(),
                archivedAtEpochMillis = any(),
                archivedAtLocalIso = expectedCutoffLocalIso,
                updatedAtEpochMillis = now.toEpochMilli(),
            )
        }
    }

    @Test
    fun saveGroup_editOfAMissingPlanDoesNotRecreateIt() = runTest {
        val groupUuid = UUID.fromString("2b1c0d9e-0000-4000-8000-000000000002")

        val thrown = runCatching {
            saveWithDayBoundary(uuid = groupUuid, dayBoundary = MedicationDayBoundary.Midnight)
        }.exceptionOrNull()

        assertTrue(
            "Expected the save refused as GROUP_DELETED but got $thrown",
            (thrown as? MedicationGroupSaveRefusedException)?.refusal == SaveRefusal.GROUP_DELETED,
        )
        coVerify(exactly = 0) { medicationGroupDao.upsertGroupWithItems(any(), any(), any(), any()) }
    }

    @Test
    fun saveGroup_rejectsIncompatibleApplicationTypeBeforeUpsert() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        coEvery { medicineDao.getByUuids(listOf(medicineUuid.toString())) } returns listOf(
            testMedicineEntity(
                uuid = medicineUuid.toString(),
                medicationKey = MedicationKey.ESTRADIOL,
                preparation = MedicinePreparation.Capsule(strengthMgPerCapsule = 100.0),
            )
        )
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }

        val thrown = runCatching {
            repository.saveGroup(
                uuid = null,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0)),
                ),
                medications = listOf(
                    MedicationGroupMedicationInput(
                        medicineUuid = medicineUuid,
                        applicationType = MedicationApplicationType.SUBLINGUAL,
                        doseInstruction = DoseInstruction.WholeUnit,
                    )
                ),
            )
        }.exceptionOrNull()

        assertEquals(
            "medication group item $medicineUuid applicationType=SUBLINGUAL is not compatible with preparation=CAPSULE.",
            thrown?.message,
        )
        coVerify(exactly = 0) {
            medicationGroupDao.upsertGroupWithItems(
                any(),
                any(),
                any(),
                any()
            )
        }
    }

    @Test
    fun saveGroup_rejectsPillWholeUnitBeforeUpsert() = runTest {
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        coEvery { medicineDao.getByUuids(listOf(medicineUuid.toString())) } returns listOf(
            testMedicineEntity(
                uuid = medicineUuid.toString(),
                medicationKey = MedicationKey.ESTRADIOL,
                preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
            )
        )
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }

        val thrown = runCatching {
            repository.saveGroup(
                uuid = null,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0)),
                ),
                medications = listOf(
                    MedicationGroupMedicationInput(
                        medicineUuid = medicineUuid,
                        applicationType = MedicationApplicationType.ORAL,
                        doseInstruction = DoseInstruction.WholeUnit,
                    )
                ),
            )
        }.exceptionOrNull()

        assertEquals(
            "medication group item $medicineUuid doseInstruction=WHOLE_UNIT is not compatible with preparation=PILL.",
            thrown?.message,
        )
        coVerify(exactly = 0) {
            medicationGroupDao.upsertGroupWithItems(
                any(),
                any(),
                any(),
                any()
            )
        }
    }

    @Test
    fun saveGroup_forFreshGroupWithBackfillOn_setsInitialScheduleTimesEffectiveFromSince() =
        runTest {
            val savedGroup = slot<MedicationGroupEntity>()
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            val now = Instant.parse("2026-04-30T08:15:00Z")
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }

            repository.saveGroup(
                uuid = null,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = now,
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = capture(savedGroup),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(true, savedGroup.captured.includePastScheduledSlots)
            assertNull(savedGroup.captured.recreatedFromGroupUuid)
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forFreshGroupWithBackfillOff_setsInitialScheduleTimesEffectiveFromCurrentMinute() =
        runTest {
            val savedGroup = slot<MedicationGroupEntity>()
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            val now = Instant.parse("2026-04-30T08:15:45.123Z")
            val expectedEffectiveFrom = now.atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.MINUTES)
                .toString()
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }

            repository.saveGroup(
                uuid = null,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                ),
                medications = emptyList(),
                includePastScheduledSlots = false,
                now = now,
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = capture(savedGroup),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(false, savedGroup.captured.includePastScheduledSlots)
            assertNull(savedGroup.captured.recreatedFromGroupUuid)
            assertEquals(now.toEpochMilli(), savedGroup.captured.createdAtEpochMillis)
            assertEquals(now.toEpochMilli(), savedGroup.captured.updatedAtEpochMillis)
            assertEquals(
                listOf(expectedEffectiveFrom, expectedEffectiveFrom),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_newNoBackfillGroupWithFutureSinceIsEffectiveFromNow() = runTest {
        // effectiveFrom marks when the schedule-time row was added (now), NOT the
        // start date. Pinning it to a future `since` would orphan slots if the
        // start is later edited earlier: the preserve-on-edit rule would keep the
        // future effectiveFrom, so isScheduledOn(newStart) is true but
        // ownsUnloggedOccurrence filters the slot. `since` alone gates generation.
        val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
        val now = Instant.parse("2026-04-25T10:00:00Z")
        val expectedEffectiveFrom = now.atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .truncatedTo(ChronoUnit.MINUTES)
            .toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }

        repository.saveGroup(
            uuid = null,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 5, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0)),
            ),
            medications = emptyList(),
            includePastScheduledSlots = false,
            now = now,
        )

        coVerify {
            medicationGroupDao.upsertGroupWithItems(
                group = any(),
                items = any(),
                scheduleTimes = capture(savedTimes),
                weeklyDays = any(),
            )
        }
        assertEquals(expectedEffectiveFrom, savedTimes.captured.single().effectiveFromLocalIso)
    }

    @Test
    fun saveGroup_newGroupStartsItsSlotsAtStartAt() = runTest {
        val savedTimes = mutableListOf<List<MedicationGroupScheduleTimeEntity>>()
        val now = Instant.parse("2026-04-25T10:00:00Z")
        val startAt = LocalDate.of(2026, 5, 1).atTime(13, 30)
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }

        listOf(true, false).forEach { includePast ->
            repository.saveGroup(
                uuid = null,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = startAt.toLocalDate(),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0)),
                    startAt = startAt,
                ),
                medications = emptyList(),
                includePastScheduledSlots = includePast,
                now = now,
            )
        }

        coVerify(exactly = 2) {
            medicationGroupDao.upsertGroupWithItems(
                group = any(),
                items = any(),
                scheduleTimes = capture(savedTimes),
                weeklyDays = any(),
            )
        }
        assertEquals(
            listOf(startAt.toString(), startAt.toString()),
            savedTimes.map { it.single().effectiveFromLocalIso },
        )
    }

    @Test
    fun saveGroup_forExistingFreshGroupWhenBackfillEnabled_movesCurrentRowsToSinceStart() =
        runTest {
            val groupUuid = UUID.fromString("30c4a905-64d5-4ef0-8096-60b7d1edc4c4")
            val savedGroup = slot<MedicationGroupEntity>()
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                includePastScheduledSlots = false,
                effectiveFromLocalIso = listOf("2026-04-18T10:00", "2026-04-18T10:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(20, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = Instant.parse("2026-04-30T08:15:00Z"),
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = capture(savedGroup),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(true, savedGroup.captured.includePastScheduledSlots)
            assertNull(savedGroup.captured.recreatedFromGroupUuid)
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forExistingFreshBackfilledGroupWhenStartDateChanges_movesCurrentRowsToNewSinceStart() =
        runTest {
            val groupUuid = UUID.fromString("3c4e6213-dadf-409f-afee-c3d862a01ea0")
            val savedGroup = slot<MedicationGroupEntity>()
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                includePastScheduledSlots = true,
                scheduleSinceEpochDay = LocalDate.of(2026, 4, 10).toEpochDay(),
                effectiveFromLocalIso = listOf("2026-04-10T00:00", "2026-04-10T00:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(20, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = Instant.parse("2026-04-30T08:15:00Z"),
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = capture(savedGroup),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                LocalDate.of(2026, 4, 1).toEpochDay(),
                savedGroup.captured.scheduleSinceEpochDay
            )
            assertEquals(true, savedGroup.captured.includePastScheduledSlots)
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forExistingFreshBackfilledGroupWithRecords_movesCurrentRowsToNewSinceStart() =
        runTest {
            val groupUuid = UUID.fromString("94d89db6-c7b7-41b5-95a2-8be9dc3e375d")
            val savedGroup = slot<MedicationGroupEntity>()
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                includePastScheduledSlots = true,
                scheduleSinceEpochDay = LocalDate.of(2026, 4, 10).toEpochDay(),
                effectiveFromLocalIso = listOf("2026-04-10T00:00", "2026-04-10T00:00"),
            )
            coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(20, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = Instant.parse("2026-04-30T08:15:00Z"),
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = capture(savedGroup),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                LocalDate.of(2026, 4, 1).toEpochDay(),
                savedGroup.captured.scheduleSinceEpochDay
            )
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forExistingFreshGroupWhenBackfillDisabled_movesCurrentRowsToSaveTime() = runTest {
        val groupUuid = UUID.fromString("d20ad4f2-e8bb-43f7-aab8-72dfb270f66a")
        val savedGroup = slot<MedicationGroupEntity>()
        val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
        val now = Instant.parse("2026-04-30T08:15:00Z")
        val expectedEffectiveFrom = now.atZone(ZoneId.systemDefault()).toLocalDateTime().toString()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            includePastScheduledSlots = true,
            effectiveFromLocalIso = listOf("2026-04-01T00:00", "2026-04-01T00:00"),
        )

        repository.saveGroup(
            uuid = groupUuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                timeSlots = listOf(
                    MedicationGroupScheduleTimeInput(
                        uuid = testScheduleTimeUuid(0),
                        time = LocalTime.of(8, 0),
                    ),
                    MedicationGroupScheduleTimeInput(
                        uuid = testScheduleTimeUuid(1),
                        time = LocalTime.of(20, 0),
                    ),
                ),
            ),
            medications = emptyList(),
            includePastScheduledSlots = false,
            now = now,
        )

        coVerify {
            medicationGroupDao.upsertGroupWithItems(
                group = capture(savedGroup),
                items = any(),
                scheduleTimes = capture(savedTimes),
                weeklyDays = any(),
            )
        }
        assertEquals(false, savedGroup.captured.includePastScheduledSlots)
        assertNull(savedGroup.captured.recreatedFromGroupUuid)
        assertEquals(
            listOf(expectedEffectiveFrom, expectedEffectiveFrom),
            savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
        )
    }

    @Test
    fun saveGroup_forExistingGroupWithRecords_refusesTheBackfillToggle() = runTest {
        val groupUuid = UUID.fromString("08fa3c50-f431-4d29-a0b5-d4dbf22e7095")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            includePastScheduledSlots = false,
            effectiveFromLocalIso = listOf("2026-04-18T10:00", "2026-04-18T10:00"),
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1

        val thrown = runCatching {
            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(20, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = Instant.parse("2026-04-30T08:15:00Z"),
            )
        }.exceptionOrNull()

        assertTrue(
            "Expected the save refused as LOCKED_BY_RECORDS but got $thrown",
            (thrown as? MedicationGroupSaveRefusedException)?.refusal == SaveRefusal.LOCKED_BY_RECORDS,
        )
        coVerify(exactly = 0) { medicationGroupDao.upsertGroupWithItems(any(), any(), any(), any()) }
    }

    @Test
    fun saveGroup_forFreshGroup_writesItsDayEnding() = runTest {
        val saved = saveWithDayBoundary(uuid = null, dayBoundary = MedicationDayBoundary.FourAm)

        assertEquals(true, saved.dayEndsAtFourAm)
    }

    @Test
    fun saveGroup_forRecordlessRecreatedGroup_writesItsDayEnding() = runTest {
        val groupUuid = UUID.fromString("7a1c2e3f-4b5d-4e6f-8a9b-0c1d2e3f4a5b")
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0)),
            recreatedFromGroupUuid = "1d2e3f4a-5b6c-4d7e-8f90-a1b2c3d4e5f6",
            dayEndsAtFourAm = false,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 0

        val saved = saveWithDayBoundary(uuid = groupUuid, dayBoundary = MedicationDayBoundary.FourAm)

        assertEquals(true, saved.dayEndsAtFourAm)
    }

    @Test
    fun saveGroup_forExistingGroupWithRecords_keepsItsDayEnding() = runTest {
        val groupUuid = UUID.fromString("5f0e8a4e-2f53-4d0c-9b8e-6a1f3c2d7e91")
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0)),
            dayEndsAtFourAm = true,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1

        val saved = saveWithDayBoundary(uuid = groupUuid, dayBoundary = MedicationDayBoundary.FourAm)

        assertEquals(true, saved.dayEndsAtFourAm)
    }

    @Test
    fun saveGroup_forExistingGroupWithRecords_rejectsAnotherDayEnding() = runTest {
        // A record logged while the editor had the toggle flipped: the draft's start
        // date moved with it, so the save is refused rather than half applied.
        val groupUuid = UUID.fromString("0c7b1e52-8d3f-4a6e-b2c9-5e4f3a2d1c0b")
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0)),
            dayEndsAtFourAm = false,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1

        val thrown = runCatching {
            saveWithDayBoundary(uuid = groupUuid, dayBoundary = MedicationDayBoundary.FourAm)
        }.exceptionOrNull()

        assertTrue(
            "Expected the save refused as LOCKED_BY_RECORDS but got $thrown",
            (thrown as? MedicationGroupSaveRefusedException)?.refusal == SaveRefusal.LOCKED_BY_RECORDS,
        )
        coVerify(exactly = 0) { medicationGroupDao.upsertGroupWithItems(any(), any(), any(), any()) }
    }

    @Test
    fun saveGroup_forArchivedGroupWithoutRecords_keepsItsDayEnding() = runTest {
        val groupUuid = UUID.fromString("9e8d7c6b-5a49-4382-a1b0-c9d8e7f6a5b4")
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0)),
            archivedAtEpochMillis = Instant.parse("2026-04-20T12:00:00Z").toEpochMilli(),
            dayEndsAtFourAm = true,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 0

        val saved = saveWithDayBoundary(uuid = groupUuid, dayBoundary = MedicationDayBoundary.Midnight)

        assertEquals(true, saved.dayEndsAtFourAm)
    }

    /** Saves a single-time daily plan at 01:00 and returns the group row written. */
    private suspend fun saveWithDayBoundary(
        uuid: UUID?,
        dayBoundary: MedicationDayBoundary,
    ): MedicationGroupEntity {
        val savedGroup = slot<MedicationGroupEntity>()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }

        repository.saveGroup(
            uuid = uuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(1, 0)),
                timeSlots = listOf(
                    MedicationGroupScheduleTimeInput(
                        uuid = uuid?.let { testScheduleTimeUuid(0) },
                        time = LocalTime.of(1, 0),
                    ),
                ),
                dayBoundary = dayBoundary,
            ),
            medications = emptyList(),
            now = Instant.parse("2026-04-30T08:15:00Z"),
        )

        coVerify {
            medicationGroupDao.upsertGroupWithItems(
                group = capture(savedGroup),
                items = any(),
                scheduleTimes = any(),
                weeklyDays = any(),
            )
        }
        return savedGroup.captured
    }

    @Test
    fun saveGroup_forExistingRecreatedGroupWithRecords_keepsItsSlotsAndOrigin() = runTest {
        val originalGroupUuid = UUID.fromString("aefc640e-c100-4498-b2d0-39d25da81182")
        val groupUuid = UUID.fromString("c26d46fc-5000-4c58-8522-2fc765f4c7db")
        val savedGroup = slot<MedicationGroupEntity>()
        val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0)),
            includePastScheduledSlots = false,
            recreatedFromGroupUuid = originalGroupUuid.toString(),
            effectiveFromLocalIso = listOf("2026-04-18T10:00"),
        )
        // Records lock the choice, as they do any plan's.
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1

        repository.saveGroup(
            uuid = groupUuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0)),
                timeSlots = listOf(
                    MedicationGroupScheduleTimeInput(
                        uuid = testScheduleTimeUuid(0),
                        time = LocalTime.of(8, 0),
                    ),
                ),
            ),
            medications = emptyList(),
            includePastScheduledSlots = false,
            now = Instant.parse("2026-04-30T08:15:00Z"),
        )

        coVerify {
            medicationGroupDao.upsertGroupWithItems(
                group = capture(savedGroup),
                items = any(),
                scheduleTimes = capture(savedTimes),
                weeklyDays = any(),
            )
        }
        assertEquals(false, savedGroup.captured.includePastScheduledSlots)
        assertEquals(originalGroupUuid.toString(), savedGroup.captured.recreatedFromGroupUuid)
        assertEquals(
            listOf("2026-04-18T10:00"),
            savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
        )
    }

    @Test
    fun saveGroup_forRecordlessExistingRecreatedGroupWhenStartDateChangesToToday_showsTodayFromItsStart() =
        runTest {
            val originalGroupUuid = UUID.fromString("bb802fd3-2b84-4be0-98a1-526e2fafb286")
            val groupUuid = UUID.fromString("51fb3ef2-68ec-4ad9-a78b-df25681a48c9")
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            val now = Instant.parse("2026-04-30T08:15:45Z")
            val nowLocal = now.atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.MINUTES)
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 0
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0)),
                includePastScheduledSlots = false,
                scheduleSinceEpochDay = LocalDate.of(2026, 4, 18).toEpochDay(),
                recreatedFromGroupUuid = originalGroupUuid.toString(),
                effectiveFromLocalIso = listOf("2026-04-18T10:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = nowLocal.toLocalDate(),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = now,
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = any(),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                listOf(nowLocal.toLocalDate().atStartOfDay().toString()),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forRecordlessExistingRecreatedGroupWhenStartDateChangesToFuture_movesRowsToFutureStart() =
        runTest {
            val originalGroupUuid = UUID.fromString("f5603821-326a-4af8-a95f-4e63def955a2")
            val groupUuid = UUID.fromString("736ae5a8-d328-4730-aa3c-fe06b5e6a4bc")
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            val now = Instant.parse("2026-04-30T08:15:45Z")
            val futureDate = now.atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1)
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 0
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0)),
                includePastScheduledSlots = false,
                scheduleSinceEpochDay = LocalDate.of(2026, 4, 18).toEpochDay(),
                recreatedFromGroupUuid = originalGroupUuid.toString(),
                effectiveFromLocalIso = listOf("2026-04-18T10:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = futureDate,
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                includePastScheduledSlots = true,
                now = now,
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = any(),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                listOf(futureDate.atStartOfDay().toString()),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forExistingFreshBackfilledGroup_resetsAllScheduleTimesEffectiveFromToSinceStart() =
        runTest {
            val groupUuid = UUID.fromString("d301984f-47c4-4617-8d4d-0f18c66f306d")
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            val now = Instant.parse("2026-04-30T08:15:00Z")
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                effectiveFromLocalIso = listOf("2026-04-01T00:00", "2026-04-02T00:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(8, 0), LocalTime.of(21, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(21, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                now = now,
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = any(),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forExistingFreshBackfilledGroup_resetsEffectiveFromAndPreservesUuidOrderWhenRowsAreReordered() =
        runTest {
            val groupUuid = UUID.fromString("04d776b5-294a-4135-bf59-9cad0b0cb893")
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                effectiveFromLocalIso = listOf("2026-04-01T00:00", "2026-04-02T00:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(20, 0), LocalTime.of(8, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(20, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(8, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                now = Instant.parse("2026-04-30T08:15:00Z"),
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = any(),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                listOf(testScheduleTimeUuid(1).toString(), testScheduleTimeUuid(0).toString()),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::uuid),
            )
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_forExistingFreshBackfilledGroup_resetsAllScheduleTimesEffectiveFromWhenReplacingSlotTime() =
        runTest {
            val groupUuid = UUID.fromString("c34fc9ce-2870-4198-9d54-ae1d91e96f41")
            val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
            val now = Instant.parse("2026-04-30T08:15:00Z")
            coEvery {
                databaseHolder.withTransaction<Unit>(any())
            } coAnswers {
                firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
            }
            coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
                groupUuid = groupUuid,
                times = listOf(LocalTime.of(8, 0), LocalTime.of(9, 0)),
                effectiveFromLocalIso = listOf("2026-04-01T00:00", "2026-04-02T00:00"),
            )

            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.DAILY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = emptySet(),
                    times = listOf(LocalTime.of(9, 0), LocalTime.of(9, 0)),
                    timeSlots = listOf(
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(0),
                            time = LocalTime.of(9, 0),
                        ),
                        MedicationGroupScheduleTimeInput(
                            uuid = testScheduleTimeUuid(1),
                            time = LocalTime.of(9, 0),
                        ),
                    ),
                ),
                medications = emptyList(),
                now = now,
            )

            coVerify {
                medicationGroupDao.upsertGroupWithItems(
                    group = any(),
                    items = any(),
                    scheduleTimes = capture(savedTimes),
                    weeklyDays = any(),
                )
            }
            assertEquals(
                listOf(testScheduleTimeUuid(0).toString(), testScheduleTimeUuid(1).toString()),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::uuid),
            )
            assertEquals(
                listOf("2026-04-01T00:00", "2026-04-01T00:00"),
                savedTimes.captured.map(MedicationGroupScheduleTimeEntity::effectiveFromLocalIso),
            )
        }

    @Test
    fun saveGroup_lockedTimeChangeMovesEachRecordWithItsSlotInTheSameSave() = runTest {
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d210")
        val now = Instant.parse("2026-04-30T09:00:00Z")
        val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0), LocalTime.of(9, 0)),
            includePastScheduledSlots = false,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 2
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testPlannedEntryEntity(groupUuid, "entry-8", testScheduleTimeUuid(0), "2026-04-29T08:00"),
            testPlannedEntryEntity(groupUuid, "entry-9", testScheduleTimeUuid(1), "2026-04-29T09:00"),
        )
        coEvery {
            medicationLogDao.getPlannedEntriesForGroupSlotTime(
                groupUuid.toString(),
                testScheduleTimeUuid(0).toString(),
                "08:00",
            )
        } returns listOf(ScheduledEntryEntity("entry-8", "2026-04-29T08:00"))
        coEvery {
            medicationLogDao.getPlannedEntriesForGroupSlotTime(
                groupUuid.toString(),
                testScheduleTimeUuid(1).toString(),
                "09:00",
            )
        } returns listOf(ScheduledEntryEntity("entry-9", "2026-04-29T09:00"))

        // Slot 0 moves to 09:30 and slot 1 to 08:30: paired by uuid, not by position.
        repository.saveGroup(
            uuid = groupUuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = dailyScheduleInput(
                testScheduleTimeUuid(1) to LocalTime.of(8, 30),
                testScheduleTimeUuid(0) to LocalTime.of(9, 30),
            ),
            medications = emptyList(),
            includePastScheduledSlots = false,
            now = now,
        )

        coVerifyOrder {
            medicationLogDao.getPlannedEntriesForGroupSlotTime(
                groupUuid.toString(),
                testScheduleTimeUuid(0).toString(),
                "08:00",
            )
            medicationLogDao.getPlannedEntriesForGroupSlotTime(
                groupUuid.toString(),
                testScheduleTimeUuid(1).toString(),
                "09:00",
            )
            medicationLogDao.moveScheduledForEntries(listOf("entry-8"), "0 days", "09:30")
            medicationLogDao.moveScheduledForEntries(listOf("entry-9"), "0 days", "08:30")
            medicationGroupDao.upsertGroupWithItems(
                group = any(),
                items = any(),
                scheduleTimes = capture(savedTimes),
                weeklyDays = any(),
            )
        }
        // Each slot keeps its uuid and its start; only its time moves.
        assertEquals(
            listOf(
                Triple(testScheduleTimeUuid(1).toString(), "08:30", "1970-01-01T00:00"),
                Triple(testScheduleTimeUuid(0).toString(), "09:30", "1970-01-01T00:00"),
            ),
            savedTimes.captured.map { time ->
                Triple(
                    time.uuid,
                    LocalTime.of(time.hourOfDay, time.minuteOfHour).toString(),
                    time.effectiveFromLocalIso,
                )
            },
        )
    }

    @Test
    fun saveGroup_lockedTimeChangeKeepsEachRecordOnItsMedicationDayAcrossFourAm() = runTest {
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d210")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0), LocalTime.of(23, 0)),
            dayEndsAtFourAm = true,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 2
        // Both doses of medication day Oct 28: its 01:00 falls on the 29th.
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testPlannedEntryEntity(groupUuid, "night", testScheduleTimeUuid(0), "2026-10-29T01:00"),
            testPlannedEntryEntity(groupUuid, "evening", testScheduleTimeUuid(1), "2026-10-28T23:00"),
        )
        coEvery {
            medicationLogDao.getPlannedEntriesForGroupSlotTime(any(), testScheduleTimeUuid(0).toString(), any())
        } returns listOf(ScheduledEntryEntity("night", "2026-10-29T01:00"))
        coEvery {
            medicationLogDao.getPlannedEntriesForGroupSlotTime(any(), testScheduleTimeUuid(1).toString(), any())
        } returns listOf(ScheduledEntryEntity("evening", "2026-10-28T23:00"))

        repository.saveGroup(
            uuid = groupUuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = dailyScheduleInput(
                testScheduleTimeUuid(1) to LocalTime.of(0, 30),
                testScheduleTimeUuid(0) to LocalTime.of(23, 30),
                dayBoundary = MedicationDayBoundary.FourAm,
            ),
            medications = emptyList(),
        )

        coVerify {
            medicationLogDao.moveScheduledForEntries(listOf("night"), "-1 days", "23:30")
            medicationLogDao.moveScheduledForEntries(listOf("evening"), "1 days", "00:30")
        }
    }

    @Test
    fun saveGroup_refusesAScheduleThatTakesARecordOffItsSlot() = runTest {
        // A record logged after the editor read the plan: the DAILY slot it is on would go.
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d211")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0)),
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testPlannedEntryEntity(groupUuid, "record", testScheduleTimeUuid(0), "2026-04-29T08:00"),
        )

        val thrown = runCatching {
            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.WEEKLY,
                    interval = 1,
                    since = LocalDate.of(2026, 4, 1),
                    weeklyDaysOfWeek = setOf(java.time.DayOfWeek.WEDNESDAY),
                    times = listOf(LocalTime.of(8, 0)),
                ),
                medications = emptyList(),
            )
        }.exceptionOrNull()

        assertTrue(
            "Expected the save refused as LOCKED_BY_RECORDS but got $thrown",
            (thrown as? MedicationGroupSaveRefusedException)?.refusal == SaveRefusal.LOCKED_BY_RECORDS,
        )
        coVerify(exactly = 0) { medicationGroupDao.upsertGroupWithItems(any(), any(), any(), any()) }
    }

    @Test
    fun saveGroup_refusesARetimeThatMovesARecordBeforeItsSlotStarted() = runTest {
        // The 20:00 slot was added at noon on Apr 29, and that evening's dose is logged.
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d213")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            includePastScheduledSlots = false,
            effectiveFromLocalIso = listOf("2026-04-01T00:00", "2026-04-29T12:00"),
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testPlannedEntryEntity(groupUuid, "evening", testScheduleTimeUuid(1), "2026-04-29T20:00"),
        )

        // At 10:00 the dose would come before the slot existed, the refusal the editor explains.
        val thrown = runCatching {
            repository.saveGroup(
                uuid = groupUuid,
                name = "Group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = dailyScheduleInput(
                    testScheduleTimeUuid(0) to LocalTime.of(8, 0),
                    testScheduleTimeUuid(1) to LocalTime.of(10, 0),
                ),
                medications = emptyList(),
                includePastScheduledSlots = false,
                now = Instant.parse("2026-04-30T09:00:00Z"),
            )
        }.exceptionOrNull()

        assertTrue(
            "Expected the save refused as LOGGED_DOSE_BEFORE_START but got $thrown",
            (thrown as? MedicationGroupSaveRefusedException)?.refusal == SaveRefusal.LOGGED_DOSE_BEFORE_START,
        )
        coVerify(exactly = 0) { medicationGroupDao.upsertGroupWithItems(any(), any(), any(), any()) }
    }

    @Test
    fun saveGroup_refusesChangingTheMedicationsOfAPlanWithRecords() = runTest {
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d214")
        val itemUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d215")
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        lockedPlanWithOneItem(groupUuid, itemUuid, medicineUuid)
        val saved = MedicationGroupMedicationInput(
            uuid = itemUuid,
            medicineUuid = medicineUuid,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            count = 1,
        )
        val changes = listOf(
            "removed" to emptyList(),
            "added" to listOf(saved, saved.copy(uuid = null)),
            "readded" to listOf(saved.copy(uuid = null)),
            "application type" to listOf(saved.copy(applicationType = MedicationApplicationType.SUBLINGUAL)),
            "dose" to listOf(saved.copy(doseInstruction = DoseInstruction.TabletFraction(1, 2))),
            "count" to listOf(saved.copy(count = 2)),
            "medicine" to listOf(saved.copy(medicineUuid = UUID.fromString("eeeeeeee-0000-0000-0000-000000000000"))),
        )

        changes.forEach { (change, medications) ->
            val thrown = runCatching { saveLockedPlan(groupUuid, medications) }.exceptionOrNull()
            assertTrue("Expected the $change medication to be refused", thrown != null)
        }
        coVerify(exactly = 0) { medicationGroupDao.upsertGroupWithItems(any(), any(), any(), any()) }
    }

    @Test
    fun saveGroup_keepsTheItemCountsOfAPlanWithRecords() = runTest {
        // The editor shows a legacy count it can't edit as 1 (a patch removal here), and a plan
        // with records keeps its counts, so the stored count stands rather than the save failing.
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d216")
        val itemUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d217")
        val medicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        lockedPlanWithOneItem(groupUuid, itemUuid, medicineUuid)
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0)),
            items = listOf(
                testGroupItemEntity(uuid = itemUuid.toString(), groupUuid = groupUuid.toString(), medicineUuid = null)
                    .copy(
                        count = 2,
                        applicationType = MedicationApplicationType.PATCH_OFF.name,
                        doseInstructionKind = DoseInstructionKind.NOOP.name,
                        tabletFractionNumerator = null,
                        tabletFractionDenominator = null,
                    ),
            ),
        )
        val savedItems = slot<List<MedicationGroupItemEntity>>()

        saveLockedPlan(
            groupUuid,
            listOf(
                MedicationGroupMedicationInput(
                    uuid = itemUuid,
                    medicineUuid = null,
                    applicationType = MedicationApplicationType.PATCH_OFF,
                    doseInstruction = DoseInstruction.Noop,
                    count = 1,
                )
            ),
        )

        coVerify {
            medicationGroupDao.upsertGroupWithItems(
                group = any(),
                items = capture(savedItems),
                scheduleTimes = any(),
                weeklyDays = any(),
            )
        }
        assertEquals(listOf(2), savedItems.captured.map(MedicationGroupItemEntity::count))
    }

    private fun lockedPlanWithOneItem(
        groupUuid: UUID,
        itemUuid: UUID,
        medicineUuid: UUID,
        count: Int = 1,
    ) {
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0)),
            items = listOf(
                testGroupItemEntity(
                    uuid = itemUuid.toString(),
                    groupUuid = groupUuid.toString(),
                    medicineUuid = medicineUuid.toString(),
                ).copy(count = count),
            ),
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testPlannedEntryEntity(groupUuid, "record", testScheduleTimeUuid(0), "2026-04-29T08:00"),
        )
    }

    private suspend fun saveLockedPlan(
        groupUuid: UUID,
        medications: List<MedicationGroupMedicationInput>,
    ) {
        repository.saveGroup(
            uuid = groupUuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = dailyScheduleInput(testScheduleTimeUuid(0) to LocalTime.of(8, 0)),
            medications = medications,
            now = Instant.parse("2026-04-30T09:00:00Z"),
        )
    }

    @Test
    fun saveGroup_keepsAStartEditThatKeepsEveryRecordOnItsSlot() = runTest {
        // The start moves to 02:00 on the plan's first day; the Apr 29 record is still a dose.
        val groupUuid = UUID.fromString("d5037093-0f98-4f24-a0d4-f4fb93a8d212")
        val savedTimes = slot<List<MedicationGroupScheduleTimeEntity>>()
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(1, 0)),
            includePastScheduledSlots = false,
            effectiveFromLocalIso = listOf("2026-04-01T00:00"),
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1
        coEvery { medicationLogDao.getEntriesForGroup(groupUuid.toString()) } returns listOf(
            testPlannedEntryEntity(groupUuid, "record", testScheduleTimeUuid(0), "2026-04-29T01:00"),
        )

        repository.saveGroup(
            uuid = groupUuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = dailyScheduleInput(
                testScheduleTimeUuid(0) to LocalTime.of(1, 0),
                startAt = LocalDateTime.of(2026, 4, 1, 2, 0),
            ),
            medications = emptyList(),
            includePastScheduledSlots = false,
            now = Instant.parse("2026-04-30T09:00:00Z"),
        )

        coVerify {
            medicationGroupDao.upsertGroupWithItems(
                group = any(),
                items = any(),
                scheduleTimes = capture(savedTimes),
                weeklyDays = any(),
            )
        }
        assertEquals("2026-04-01T02:00", savedTimes.captured.single().effectiveFromLocalIso)
    }

    private fun dailyScheduleInput(
        vararg slots: Pair<UUID, LocalTime>,
        startAt: LocalDateTime? = null,
        dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
    ) = MedicationGroupScheduleInput(
        type = MedicationGroupScheduleType.DAILY,
        interval = 1,
        since = LocalDate.of(2026, 4, 1),
        weeklyDaysOfWeek = emptySet(),
        times = slots.map { (_, time) -> time },
        timeSlots = slots.map { (uuid, time) -> MedicationGroupScheduleTimeInput(uuid, time) },
        startAt = startAt,
        dayBoundary = dayBoundary,
    )

    private fun testPlannedEntryEntity(
        groupUuid: UUID,
        uuid: String,
        scheduleTimeUuid: UUID,
        scheduledForIso: String,
    ) = testMedicationLogEntryEntity(
        groupUuid = groupUuid,
        appliedAt = LocalDateTime.parse(scheduledForIso).atZone(ZoneId.systemDefault()).toInstant(),
        appliedAtTimeZoneId = ZoneId.systemDefault().id,
        scheduledForIso = scheduledForIso,
    ).copy(uuid = uuid, scheduleTimeUuid = scheduleTimeUuid.toString())

    @Test
    fun validateScheduleTimeMigration_rejectsCountChange() {
        assertThrows(ScheduleTimeCountMismatchException::class.java) {
            validateScheduleTimeMigration(
                oldTimes = listOf(LocalTime.of(8, 0)),
                newTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            )
        }
    }

    @Test
    fun validateScheduleTimeMigration_allowsReorder() {
        validateScheduleTimeMigration(
            oldTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            newTimes = listOf(LocalTime.of(21, 0), LocalTime.of(20, 0)),
        )
    }

    @Test
    fun validateScheduleTimeMigration_rejectsDuplicateTimes() {
        assertThrows(ScheduleTimeDuplicateException::class.java) {
            validateScheduleTimeMigration(
                oldTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                newTimes = listOf(LocalTime.of(8, 0), LocalTime.of(8, 0)),
            )
        }
    }

    @Test
    fun saveGroup_rejectsMedicineUuidChangeWhenGroupHasLogs() = runTest {
        val groupUuid = UUID.fromString("cccccccc-0000-0000-0000-000000000000")
        val itemUuid = UUID.fromString("dddddddd-0000-0000-0000-000000000000")
        val originalMedicineUuid = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000")
        val replacementMedicineUuid = UUID.fromString("eeeeeeee-0000-0000-0000-000000000000")
        coEvery {
            databaseHolder.withTransaction<Unit>(any())
        } coAnswers {
            firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database)
        }
        coEvery { medicationGroupDao.getGroup(groupUuid.toString()) } returns testGroupWithItem(
            groupUuid = groupUuid,
            itemUuid = itemUuid,
            medicineUuid = originalMedicineUuid,
        )
        coEvery { medicationLogDao.getEntryCountForGroup(groupUuid.toString()) } returns 1

        // The outer `runTest` already drives this coroutine; using
        // `assertThrows { runTest { ... } }` here would start a *nested*
        // TestScope and immediately fail with the "Only a single call to
        // runTest" guard before the repository code can throw its
        // a refusal as locked by records.
        val thrown = runCatching {
            repository.saveGroup(
                uuid = groupUuid,
                name = "Locked group",
                colorKey = MedicationGroupColorKey.ROSE,
                schedule = MedicationGroupScheduleInput(
                    type = MedicationGroupScheduleType.WEEKLY,
                    interval = 1,
                    since = LocalDate.of(2026, 5, 22),
                    weeklyDaysOfWeek = setOf(java.time.DayOfWeek.FRIDAY),
                    times = listOf(LocalTime.of(8, 0)),
                ),
                medications = listOf(
                    MedicationGroupMedicationInput(
                        uuid = itemUuid,
                        medicineUuid = replacementMedicineUuid,
                        applicationType = MedicationApplicationType.ORAL,
                        doseInstruction = DoseInstruction.TabletFraction(1, 1),
                        count = 1,
                    )
                ),
            )
        }.exceptionOrNull()
        assertTrue(
            "Expected the save refused as LOCKED_BY_RECORDS but got $thrown",
            (thrown as? MedicationGroupSaveRefusedException)?.refusal == SaveRefusal.LOCKED_BY_RECORDS,
        )
    }

    @Test
    fun saveRefusal_keepsARecordedPlansWearTime() {
        val patch = com.mkx.hrttracker.model.medication.testMedicine(
            key = MedicationKey.ESTRADIOL_PATCH,
            preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.TotalMg(valueMg = 4.0)),
        )
        val schedule = com.mkx.hrttracker.model.medication.MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(8, 0)),
        )
        val item = com.mkx.hrttracker.model.medication.MedicationGroupMedication(
            uuid = UUID.fromString("dddddddd-0000-0000-0000-000000000000"),
            medicine = patch,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            patchWearHours = 84.0,
        )
        val saved = MedicationGroup(
            uuid = UUID.fromString("cccccccc-0000-0000-0000-000000000000"),
            name = "Group",
            schedule = schedule,
            medications = listOf(item),
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )
        fun refusal(wearHours: Double?) = saveRefusal(
            isEditing = true,
            saved = saved,
            schedule = MedicationGroupScheduleInput(
                type = schedule.type,
                interval = schedule.interval,
                since = schedule.since,
                weeklyDaysOfWeek = emptySet(),
                times = schedule.times,
                timeSlots = schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeInput(slot.uuid, slot.time) },
            ),
            medications = listOf(
                MedicationGroupMedicationInput(
                    uuid = item.uuid,
                    medicineUuid = patch.uuid,
                    applicationType = item.applicationType,
                    doseInstruction = item.doseInstruction,
                    patchWearHours = wearHours,
                ),
            ),
            includePastScheduledSlots = saved.includePastScheduledSlots,
            hasRecords = true,
            records = listOf(
                com.mkx.hrttracker.model.medication.MedicationGroupSlotKey(
                    scheduleTimeUuid = schedule.timeSlots.first().uuid,
                    scheduledFor = LocalDateTime.of(2026, 4, 2, 8, 0),
                ),
            ),
        )

        assertNull(refusal(84.0))
        assertEquals(SaveRefusal.LOCKED_BY_RECORDS, refusal(168.0))
        assertEquals(SaveRefusal.LOCKED_BY_RECORDS, refusal(null))
    }

    private fun testGroupEntity(
        groupUuid: UUID,
        times: List<LocalTime>,
        items: List<MedicationGroupItemEntity> = emptyList(),
        weeklyDays: List<MedicationGroupWeeklyDayEntity> = emptyList(),
        archivedAtEpochMillis: Long? = null,
        archivedAtLocalIso: String? = null,
        includePastScheduledSlots: Boolean = true,
        scheduleSinceEpochDay: Long = LocalDate.of(2026, 4, 1).toEpochDay(),
        createdAtEpochMillis: Long = 0,
        replacedByGroupUuid: String? = null,
        recreatedFromGroupUuid: String? = null,
        dayEndsAtFourAm: Boolean = false,
        effectiveFromLocalIso: List<String> = List(times.size) {
            LocalDate.EPOCH.atStartOfDay().toString()
        },
    ): MedicationGroupWithItemsEntity {
        return MedicationGroupWithItemsEntity(
            group = MedicationGroupEntity(
                uuid = groupUuid.toString(),
                name = "Group",
                colorKey = "ROSE",
                notificationsEnabled = true,
                scheduleType = "DAILY",
                scheduleInterval = 1,
                scheduleSinceEpochDay = scheduleSinceEpochDay,
                createdAtEpochMillis = createdAtEpochMillis,
                updatedAtEpochMillis = 0,
                archivedAtEpochMillis = archivedAtEpochMillis,
                archivedAtLocalIso = archivedAtLocalIso,
                includePastScheduledSlots = includePastScheduledSlots,
                replacedByGroupUuid = replacedByGroupUuid,
                recreatedFromGroupUuid = recreatedFromGroupUuid,
                dayEndsAtFourAm = dayEndsAtFourAm,
            ),
            items = items,
            scheduleTimes = times.mapIndexed { index, time ->
                MedicationGroupScheduleTimeEntity(
                    groupUuid = groupUuid.toString(),
                    sortOrder = index,
                    hourOfDay = time.hour,
                    minuteOfHour = time.minute,
                    uuid = testScheduleTimeUuid(index).toString(),
                    effectiveFromLocalIso = effectiveFromLocalIso[index],
                )
            },
            weeklyDays = weeklyDays,
        )
    }

    private fun testMedicationLogEntryEntity(
        groupUuid: UUID,
        appliedAt: Instant,
        appliedAtTimeZoneId: String,
        scheduledForIso: String?,
    ): MedicationLogEntryEntity {
        return MedicationLogEntryEntity(
            uuid = UUID.randomUUID().toString(),
            category = "ESTRADIOL",
            medicineUuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000001").toString(),
            applicationType = "ORAL",
            doseInstructionKind = "TABLET_FRACTION",
            tabletFractionNumerator = 1,
            tabletFractionDenominator = 1,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = groupUuid.toString(),
            scheduleTimeUuid = null,
            appliedAtEpochMillis = appliedAt.toEpochMilli(),
            appliedAtTimeZoneId = appliedAtTimeZoneId,
            scheduledForIso = scheduledForIso,
            count = 1,
        )
    }

    private fun testScheduleTimeUuid(index: Int): UUID {
        return UUID.nameUUIDFromBytes("schedule-time-$index".toByteArray())
    }

    private fun testGroupItemEntity(
        uuid: String,
        groupUuid: String,
        medicineUuid: String? = "aaaaaaaa-0000-0000-0000-000000000000",
    ): MedicationGroupItemEntity {
        return MedicationGroupItemEntity(
            uuid = uuid,
            groupUuid = groupUuid,
            sortOrder = 0,
            count = 1,
            medicineUuid = medicineUuid,
            applicationType = "ORAL",
            doseInstructionKind = DoseInstructionKind.TABLET_FRACTION.name,
            tabletFractionNumerator = 1,
            tabletFractionDenominator = 1,
            doseVolumeMl = null,
            doseWeightGrams = null,
            gelApplicationArea = "DEFAULT",
        )
    }

    private fun testGroupWithItem(
        groupUuid: UUID,
        itemUuid: UUID,
        medicineUuid: UUID,
    ): MedicationGroupWithItemsEntity {
        return testGroupEntity(
            groupUuid = groupUuid,
            times = listOf(LocalTime.of(8, 0)),
            items = listOf(
                testGroupItemEntity(
                    uuid = itemUuid.toString(),
                    groupUuid = groupUuid.toString(),
                    medicineUuid = medicineUuid.toString(),
                ),
            ),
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

    // Regression: observeGroups() resolves Medicine references via a separate
    // point-in-time fetch off the groups Flow, so a medicines-table change
    // (displayName, archive, etc.) used to not re-emit until the groups table
    // also changed — i.e., effectively only on app relaunch. The combined
    // medicineDao.observeMedicineChangeVersion() signal forces re-resolution
    // on any medicines mutation.
    @kotlinx.coroutines.ExperimentalCoroutinesApi
    @Test
    fun observeGroups_reEmitsWhenMedicineTableSignalChanges() = runTest {
        val groupUuid = UUID.fromString("dddddddd-0000-0000-0000-000000000001")
        val itemUuid = UUID.fromString("eeeeeeee-0000-0000-0000-000000000002")
        val medicineUuid = UUID.fromString("ffffffff-0000-0000-0000-000000000003")

        val medicineDao = mockk<MedicineDao>()
        val groupsSource =
            MutableStateFlow(listOf(testGroupWithItem(groupUuid, itemUuid, medicineUuid)))
        val medicineChangeVersion = MutableStateFlow(0)
        val medicineState = MutableStateFlow(
            MedicineEntity(
                uuid = medicineUuid.toString(),
                selectionKind = "CATALOG",
                medicationKey = "ESTRADIOL",
                customMedicationName = null,
                customMedicationNameNormalized = null,
                category = com.mkx.hrttracker.model.medication.MedicationCategory.ESTRADIOL.name,
                preparationType = "PILL",
                strengthMgPerTablet = 2.0,
                strengthMgPerVial = null,
                concentrationMgPerMl = null,
                vialVolumeMl = null,
                concentrationPercent = null,
                sachetWeightGrams = null,
                containerWeightGrams = null,
                patchTotalMg = null,
                patchReleaseRateMcgPerDay = null,
                displayName = "Original",
                identityKey = "C|ESTRADIOL|PILL|strengthMgPerTablet=2|name=original",
                createdAtEpochMillis = 0,
                updatedAtEpochMillis = 0,
                archivedAtEpochMillis = null,
            )
        )

        every { databaseHolder.databaseFlow } returns MutableStateFlow(database)
        every { database.medicineDao() } returns medicineDao
        every { medicationGroupDao.observeGroups() } returns groupsSource
        every { medicineDao.observeMedicineChangeVersion() } returns medicineChangeVersion
        coEvery { medicineDao.getByUuids(any()) } answers { listOf(medicineState.value) }

        val freshRepository = MedicationGroupRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            appScope = CoroutineScope(
                backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)
            ),
        )

        advanceUntilIdle()
        val before = freshRepository.observeGroups().first { it != null }
        assertEquals(
            "Original",
            before?.first()?.medications?.first()?.medicine?.displayName,
        )

        medicineState.value = medicineState.value.copy(
            displayName = "Renamed",
            identityKey = "C|ESTRADIOL|PILL|strengthMgPerTablet=2|name=renamed",
            updatedAtEpochMillis = 500,
        )
        medicineChangeVersion.value = medicineChangeVersion.value + 1
        advanceUntilIdle()

        val after = freshRepository.observeGroups().first {
            it?.firstOrNull()?.medications?.firstOrNull()?.medicine?.displayName == "Renamed"
        }
        assertEquals(
            "Renamed",
            after?.first()?.medications?.first()?.medicine?.displayName,
        )
    }

    // Regression for the "Plan screen doesn't update after restore until app
    // restart" bug. A backup restore swaps every medicine UUID inside one
    // transaction. Room delivers the medicines-table invalidation independently
    // from the medication_groups invalidation, so the combine() backing
    // observeGroups() can re-run its transform with the still-stale OLD group
    // (which references the OLD medicine UUID) paired against the already-swapped
    // medicines table. The separate point-in-time getByUuids() then fails to
    // resolve the old UUID and toMedicationGroupModel()'s checkNotNull(medicine)
    // throws.
    //
    // That transient failure must NOT permanently terminate the flow. The bug was
    // a `.catch { emit(emptyList()) }` sitting INSIDE flatMapLatest: catch is
    // terminal, so it completed the upstream Room observation and froze
    // observeGroups() at emptyList() until the process (and thus databaseFlow)
    // was rebuilt — i.e. an app restart.
    @kotlinx.coroutines.ExperimentalCoroutinesApi
    @Test
    fun observeGroups_recoversAfterTransientUnresolvedMedicineDuringRestore() = runTest {
        val oldGroupUuid = UUID.fromString("dddddddd-0000-0000-0000-0000000000a1")
        val oldItemUuid = UUID.fromString("eeeeeeee-0000-0000-0000-0000000000a2")
        val oldMedicineUuid = UUID.fromString("ffffffff-0000-0000-0000-0000000000a3")
        val newGroupUuid = UUID.fromString("dddddddd-0000-0000-0000-0000000000b1")
        val newItemUuid = UUID.fromString("eeeeeeee-0000-0000-0000-0000000000b2")
        val newMedicineUuid = UUID.fromString("ffffffff-0000-0000-0000-0000000000b3")

        val medicineDao = mockk<MedicineDao>()
        val groupsSource =
            MutableStateFlow(listOf(testGroupWithItem(oldGroupUuid, oldItemUuid, oldMedicineUuid)))
        val medicineChangeVersion = MutableStateFlow(0)
        // The set of medicine UUIDs the (post-restore) medicines table can resolve.
        var resolvableMedicineUuids = setOf(oldMedicineUuid.toString())

        every { databaseHolder.databaseFlow } returns MutableStateFlow(database)
        every { database.medicineDao() } returns medicineDao
        every { medicationGroupDao.observeGroups() } returns groupsSource
        every { medicineDao.observeMedicineChangeVersion() } returns medicineChangeVersion
        coEvery { medicineDao.getByUuids(any()) } answers {
            firstArg<List<String>>()
                .filter { it in resolvableMedicineUuids }
                .map { uuid ->
                    testMedicineEntity(
                        uuid = uuid,
                        medicationKey = MedicationKey.ESTRADIOL,
                        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
                    )
                }
        }

        val freshRepository = MedicationGroupRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            appScope = CoroutineScope(
                backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)
            ),
        )

        val emissions = mutableListOf<List<com.mkx.hrttracker.model.medication.MedicationGroup>?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            freshRepository.observeGroups().collect { emissions += it }
        }

        advanceUntilIdle()
        assertEquals(oldGroupUuid, emissions.last()?.singleOrNull()?.uuid)

        // Restore commits: the medicines table is swapped to the NEW UUID set and
        // its invalidation arrives FIRST, while the groups flow still holds the old
        // group. combine() re-resolves -> getByUuids can't find the old UUID ->
        // checkNotNull(medicine) throws.
        resolvableMedicineUuids = setOf(newMedicineUuid.toString())
        medicineChangeVersion.value += 1
        advanceUntilIdle()

        // The inconsistent pairing must be SUPPRESSED, not degraded to a
        // fabricated empty list: an empty emission propagates to the Plan
        // combine and renders a one-frame empty/stale mixture before the
        // consistent emission lands.
        assertEquals(
            "the inconsistent emission must be suppressed, not degraded to an empty list",
            oldGroupUuid,
            emissions.last()?.singleOrNull()?.uuid,
        )

        // The groups flow finally catches up with the restored group set.
        groupsSource.value =
            listOf(testGroupWithItem(newGroupUuid, newItemUuid, newMedicineUuid))
        advanceUntilIdle()

        // With the terminal catch, the flow died at the throw above and never
        // re-emits, so this stays at the empty list -> assertion fails. After the
        // fix the flow survives the transient failure and reflects the restore.
        assertEquals(
            "observeGroups() must recover after a transient unresolved-medicine failure during restore",
            newGroupUuid,
            emissions.last()?.singleOrNull()?.uuid,
        )
    }

    // The suppression guard exists for recoverable cross-table races; JVM
    // Errors (OOM, linkage failures) must keep failing loud — propagating to
    // the app scope — instead of being logged away as a suppression or
    // degraded into the terminal catch's empty-list fallback.
    @Test
    fun groupsFlow_propagatesErrorsInsteadOfSuppressingOrDegrading() = runTest {
        val medicationGroupDao = mockk<MedicationGroupDao>()
        val medicineDao = mockk<MedicineDao>()
        // Anonymous subclass: no (String) copy constructor, so coroutine
        // stacktrace recovery can't clone it and assertSame stays meaningful.
        val vmError = object : Error("simulated vm error") {}
        var escapedToAppScope: Throwable? = null

        every { databaseHolder.databaseFlow } returns MutableStateFlow(database)
        every { database.medicationGroupDao() } returns medicationGroupDao
        every { database.medicineDao() } returns medicineDao
        every { medicationGroupDao.observeGroups() } returns MutableStateFlow(
            listOf(
                testGroupWithItem(
                    UUID.fromString("dddddddd-0000-0000-0000-0000000000a1"),
                    UUID.fromString("eeeeeeee-0000-0000-0000-0000000000a2"),
                    UUID.fromString("ffffffff-0000-0000-0000-0000000000a3"),
                )
            )
        )
        every { medicineDao.observeMedicineChangeVersion() } returns MutableStateFlow(0)
        coEvery { medicineDao.getByUuids(any()) } throws vmError

        val freshRepository = MedicationGroupRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            appScope = CoroutineScope(
                StandardTestDispatcher(testScheduler) +
                        CoroutineExceptionHandler { _, error -> escapedToAppScope = error }
            ),
        )
        advanceUntilIdle()

        assertSame(
            "Errors must escape to the app scope, not be absorbed as a suppression",
            vmError,
            escapedToAppScope,
        )
        assertEquals(
            "an Error must not degrade the groups cache to a fabricated fallback",
            null,
            freshRepository.getCachedGroups(),
        )
    }
}
