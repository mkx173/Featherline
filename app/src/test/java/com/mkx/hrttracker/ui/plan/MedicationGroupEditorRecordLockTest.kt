package com.mkx.hrttracker.ui.plan

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationGroupDao
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.repository.ArchiveDateAfterTodayException
import com.mkx.hrttracker.data.repository.ArchiveDateBeforeRecordedDoseException
import com.mkx.hrttracker.data.repository.CurrentOrFuturePlannedSlotsBlockArchiveException
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.toEntity
import com.mkx.hrttracker.data.repository.toMedicationLogEntryModel
import com.mkx.hrttracker.model.medication.buildPlanDaySchedule
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.asksFor
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.buildNextMedicationReminderPlans
import com.mkx.hrttracker.ui.catalog.MedicineSlotResult
import com.mkx.hrttracker.util.medicationDayStart
import com.mkx.hrttracker.util.FakeAppTimeSource
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.withAppLanguage
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkStatic
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Whatever the editor holds when a record arrives, a save changes the plan from now on and leaves
 * its past as it was. Runs the editor over the real repository and database, so a save that
 * commits halfway shows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class MedicationGroupEditorRecordLockTest {
    private val dispatcher = StandardTestDispatcher()
    private val databaseHolder: DatabaseHolder = mockk()
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk()
    private val medicationLogRepository: MedicationLogRepository = mockk(relaxed = true)
    private val medicineRepository: MedicineRepository = mockk(relaxed = true)
    private val settingsRepository: SettingsRepository = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk(relaxed = true)
    private val context: Context = mockk(relaxed = true)
    private val entries = MutableStateFlow<List<MedicationLogEntry>?>(emptyList())
    private val now = LocalDateTime.of(2026, 11, 8, 12, 0)
    private val since = LocalDate.of(2026, 11, 1)
    private val medicine: Medicine = testMedicine(
        uuid = UUID.fromString("5a4b3c2d-0000-4000-8000-000000000001"),
    )
    private val secondMedicine: Medicine = testMedicine(
        uuid = UUID.fromString("5a4b3c2d-0000-4000-8000-000000000002"),
        key = MedicationKey.SPIRONOLACTONE,
        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0),
    )
    private val planMedicines = listOf(medicine, secondMedicine)

    private lateinit var room: HrtTrackerDatabase
    private lateinit var groupDao: MedicationGroupDao
    private lateinit var database: HrtTrackerDatabase
    private lateinit var repository: MedicationGroupRepository
    private var failNextUpsert = false

    // Null keeps the repository's groups flow quiet.
    private val databaseFlow = MutableStateFlow<HrtTrackerDatabase?>(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        // Inline executors keep Room on the test thread, so advanceUntilIdle waits for it.
        room = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HrtTrackerDatabase::class.java,
        )
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        groupDao = spyk(room.medicationGroupDao())
        // The one failure a test injects: the plan's own write, after anything before it.
        coEvery { groupDao.upsertGroupWithItems(any(), any(), any(), any(), any()) } coAnswers {
            if (failNextUpsert) {
                failNextUpsert = false
                throw IllegalStateException("Injected plan write failure")
            }
            callOriginal()
        }
        database = mockk {
            every { medicationGroupDao() } returns groupDao
            every { medicationLogDao() } returns room.medicationLogDao()
            every { medicineDao() } returns room.medicineDao()
        }
        every { databaseHolder.databaseFlow } returns databaseFlow
        coEvery { databaseHolder.get() } returns database
        coEvery { databaseHolder.withTransaction<Unit>(any()) } coAnswers {
            room.withTransaction { firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(database) }
        }
        coEvery { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) } coAnswers {
            firstArg<suspend () -> Unit>().invoke()
        }
        repository = MedicationGroupRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            appScope = CoroutineScope(dispatcher),
        )

        val settings = SettingsState(remindersEnabled = true)
        every { settingsRepository.settingsState } returns MutableStateFlow(settings)
        coEvery { settingsRepository.getCurrentSettings() } returns settings
        coEvery { settingsRepository.peekNextGroupNameIndex() } returns 1
        coEvery { settingsRepository.consumeNextGroupNameIndex() } returns 1
        every { medicationLogRepository.observeEntries() } returns entries
        every { medicineRepository.observeAllActive() } returns MutableStateFlow(planMedicines)
        every { context.getString(R.string.default_group_name_format, any()) } returns "Group 1"
        mockkStatic("com.mkx.hrttracker.util.LocalizationKt")
        every { context.withAppLanguage() } returns context
    }

    @After
    fun tearDown() {
        clearAllMocks()
        room.close()
        Dispatchers.resetMain()
        unmockkStatic("com.mkx.hrttracker.util.LocalizationKt")
    }

    @Test
    fun aRecordArrivingMidEditRevertsNothingAndStaysOnItsDoseOnceSaved() = runTest(dispatcher) {
        val edits = listOf<Pair<String, (MedicationGroupEditorViewModel) -> Unit>>(
            "weekly" to { viewModel -> viewModel.updateScheduleType(MedicationGroupScheduleType.WEEKLY) },
            "a time added" to { viewModel -> viewModel.addDailyTime(LocalTime.of(20, 0)) },
            "a time removed" to { viewModel ->
                viewModel.addDailyTime(LocalTime.of(21, 0))
                viewModel.removeDailyTime(viewModel.uiState.value.dailyTimes.first().localId)
            },
            "a medicine removed" to { viewModel ->
                viewModel.removeMedication(
                    viewModel.uiState.value.medications.single { it.medicineUuid == medicine.uuid }.localId
                )
            },
        )
        for ((name, edit) in edits) for (observed in listOf(true, false)) {
            val case = "$name, ${if (observed) "seen" else "unseen"}"
            val groupUuid = createDailyPlan(LocalTime.of(8, 0), medicines = planMedicines)
            val viewModel = editor(groupUuid)
            viewModel.updateGroupName("Mornings")
            edit(viewModel)
            val edited = viewModel.uiState.value

            val record = logRecord(groupUuid, now.toLocalDate().atTime(8, 0), observe = observed)
            assertEquals(case, observed, viewModel.uiState.value.hasPast)
            assertEquals(case, edited.toEditedDraft(), viewModel.uiState.value.toEditedDraft())
            val before = pastDays(groupUuid)
            viewModel.saveGroup()
            advanceUntilIdle()

            assertTrue(case, viewModel.uiState.value.isSaved)
            assertEquals(case, "Mornings", latest(groupUuid).name)
            assertEquals(case, before, pastDays(groupUuid))
            assertRecordOnItsDose(groupUuid, record)
        }
    }

    @Test
    fun aChangeThatTouchesNoDoseMakesNoRevision() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(8, 0), LocalTime.of(20, 0))
        logRecord(groupUuid, since.atTime(8, 0))
        val before = latest(groupUuid)
        val viewModel = editor(groupUuid)
        viewModel.updateGroupName("Mornings")
        assertFalse(viewModel.uiState.value.changesFromNowOn(now))
        viewModel.saveGroup()
        advanceUntilIdle()

        val after = latest(groupUuid)
        assertEquals("Mornings", after.name)
        assertEquals(before.schedule, after.schedule)
        assertEquals(groupUuid, after.uuid)
        assertEquals(1, revisions(groupUuid))
    }

    @Test
    fun aDeletedPlansSaveIsRefusedWithItsOwnReason() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(8, 0))
        val viewModel = editor(groupUuid)
        viewModel.updateGroupName("Mornings")

        repository.deleteGroup(groupUuid)
        viewModel.saveGroup()
        advanceUntilIdle()

        assertEquals(SaveMedicationGroupResult.GROUP_DELETED, viewModel.uiState.value.saveMedicationGroupResult)
        assertFalse(viewModel.uiState.value.isSaved)
        assertNull("The save brought the deleted plan back", repository.getGroup(groupUuid))
    }

    @Test
    fun aNewTimeAppliesFromNowOnAndMovesNoRecord() = runTest(dispatcher) {
        // 12:00, on a plan with 08:00 and 20:00. Taken today: 08:00.
        val groupUuid = createDailyPlan(LocalTime.of(8, 0), LocalTime.of(20, 0))
        val record = logRecord(groupUuid, now.toLocalDate().atTime(8, 0))
        val viewModel = editor(groupUuid)
        val times = viewModel.uiState.value.dailyTimes
        viewModel.updateDailyTime(times.single { it.time == LocalTime.of(8, 0) }.localId, LocalTime.of(13, 0))
        viewModel.updateDailyTime(times.single { it.time == LocalTime.of(20, 0) }.localId, LocalTime.of(21, 0))
        assertTrue(viewModel.uiState.value.changesFromNowOn(now))
        val preview = buildMedicationGroupEditorUpcomingOccurrences(viewModel.uiState.value, now)
        viewModel.saveGroup()
        advanceUntilIdle()

        assertEquals(
            now.toLocalDate().atTime(8, 0).toString(),
            room.medicationLogDao().getEntry(record)?.scheduledForIso,
        )
        val today = now.toLocalDate()
        val plan = latest(groupUuid)
        // 08:00 was taken, so 13:00 starts tomorrow; 20:00 wasn't, so it is tonight at 21:00.
        assertEquals(
            listOf(today.atTime(8, 0), today.atTime(21, 0), today.plusDays(1).atTime(13, 0), today.plusDays(1).atTime(21, 0)),
            doses(groupUuid, today, today.plusDays(1)),
        )
        assertEquals(
            preview,
            doses(groupUuid, today, today.plusDays(9)).filter { it.isAfter(now) }.take(preview.size),
        )
    }

    @Test
    fun theOnlyTimeIsTheSameOneBetweenDailyAndWeekly() = runTest(dispatcher) {
        // Sunday, 12:00, with the 08:00 dose taken: 14:00 starts at the plan's next dose.
        val today = now.toLocalDate()
        val daily = createDailyPlan(LocalTime.of(8, 0))
        logRecord(daily, today.atTime(8, 0))
        editor(daily).let { viewModel ->
            viewModel.updateScheduleType(MedicationGroupScheduleType.WEEKLY)
            viewModel.updateWeeklyTime(LocalTime.of(14, 0))
            viewModel.saveGroup()
            advanceUntilIdle()
        }
        assertEquals(
            listOf(today.atTime(8, 0), today.plusDays(7).atTime(14, 0)),
            doses(daily, today, today.plusDays(7)),
        )

        val weekly = createDailyPlan(LocalTime.of(8, 0), weeklyOn = setOf(DayOfWeek.SUNDAY))
        logRecord(weekly, today.atTime(8, 0))
        editor(weekly).let { viewModel ->
            viewModel.updateScheduleType(MedicationGroupScheduleType.DAILY)
            assertEquals(listOf(LocalTime.of(8, 0)), viewModel.uiState.value.dailyTimes.map { it.time })
            viewModel.updateDailyTime(viewModel.uiState.value.dailyTimes.single().localId, LocalTime.of(14, 0))
            viewModel.saveGroup()
            advanceUntilIdle()
        }
        assertEquals(
            listOf(today.atTime(8, 0), today.plusDays(1).atTime(14, 0)),
            doses(weekly, today, today.plusDays(1)),
        )
    }

    @Test
    fun aMissingDoseRingsOnAfterAChangeUntilThePlansNextDose() = runTest(dispatcher) {
        val zone = ZoneId.systemDefault()
        val today = now.toLocalDate()
        // The alerts ahead at 12:00, as times of today, with 11:55 not logged.
        suspend fun alerts(): List<LocalTime> = buildNextMedicationReminderPlans(
            groups = repository.getGroups(),
            entries = emptyList(),
            now = now.atZone(zone).toInstant(),
            repeats = ReminderRepeats(count = 3, intervalMinutes = 15),
            zone = zone,
        ).map { LocalDateTime.ofInstant(it.alertAt, zone) }.filter { it.toLocalDate() == today }.map { it.toLocalTime() }
        suspend fun TestScope.moveEvening(time: LocalTime): UUID {
            val groupUuid = createDailyPlan(LocalTime.of(11, 55), LocalTime.of(20, 0), notificationsEnabled = true)
            logRecord(groupUuid, today.minusDays(1).atTime(11, 55))
            val viewModel = editor(groupUuid)
            viewModel.updateDailyTime(viewModel.uiState.value.dailyTimes.last().localId, time)
            viewModel.saveGroup()
            advanceUntilIdle()
            assertEquals(2, revisions(groupUuid))
            return groupUuid
        }

        val groupUuid = moveEvening(LocalTime.of(21, 0))
        // One plan, one alarm at a time: after the 11:55's last, tonight's 21:00.
        assertEquals(listOf(LocalTime.of(12, 10)), alerts())

        // The reminders switch is the whole plan's, either way, and no change to its doses.
        for (enabled in listOf(false, true)) {
            val viewModel = editor(groupUuid)
            viewModel.updateNotificationsEnabled(enabled)
            viewModel.saveGroup()
            advanceUntilIdle()
            assertEquals(enabled, latest(groupUuid).notificationsEnabled)
            assertEquals(2, revisions(groupUuid))
            assertEquals(if (enabled) 1 else 0, alerts().size)
        }

        // Once the plan is over, nothing rings.
        repository.archiveGroup(latest(groupUuid).uuid, now = now.atZone(zone).toInstant())
        assertEquals(emptyList<LocalTime>(), alerts())

        // 12:10 isn't before the plan's next dose.
        moveEvening(LocalTime.of(12, 5))
        assertEquals(listOf(LocalTime.of(12, 5)), alerts())
    }

    @Test
    fun aPlansEarlierPartsCountForIt_fromTheStart_andOnAClockSetBack() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(11, 0), LocalTime.of(20, 0))
        logRecord(groupUuid, now.toLocalDate().atTime(11, 0))
        editor(groupUuid).let { viewModel ->
            viewModel.updateDailyTime(viewModel.uiState.value.dailyTimes.last().localId, LocalTime.of(21, 0))
            viewModel.saveGroup()
            advanceUntilIdle()
        }
        // Before the list of plans has come, which never does here.
        assertEquals(latest(groupUuid), editor(groupUuid).uiState.value.savedPlan)

        // At 10:30 again, the 11:00 logged on the earlier part is ahead.
        val before = repository.getGroups()
        val archived = runCatching {
            repository.archiveGroup(
                latest(groupUuid).uuid,
                now = now.withHour(10).withMinute(30).atZone(ZoneId.systemDefault()).toInstant(),
            )
        }
        assertTrue("$archived", archived.exceptionOrNull() is CurrentOrFuturePlannedSlotsBlockArchiveException)
        assertEquals(before, repository.getGroups())
    }

    @Test
    fun aChangeKeepsThePastAndTheRhythmInTheSamePlan() = runTest(dispatcher) {
        // Every 2 days at 20:00 from Nov 1; Nov 7's dose is logged, Nov 5's was missed.
        val groupUuid = createDailyPlan(LocalTime.of(20, 0), interval = 2)
        val record = logRecord(groupUuid, LocalDate.of(2026, 11, 7).atTime(20, 0))
        val before = pastDays(groupUuid)
        editor(groupUuid).let { viewModel ->
            viewModel.showMedicationEditor(viewModel.uiState.value.medications.single().localId)
            viewModel.increaseEditingMedicationCount()
            viewModel.saveEditingMedication()
            viewModel.saveGroup()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isSaved)
        }

        assertEquals(1, repository.getGroups().size)
        assertEquals(2, revisions(groupUuid))
        val plan = latest(groupUuid)
        assertNull(plan.archivedAt)
        assertEquals(2, plan.medications.single().count)
        assertEquals(before, pastDays(groupUuid))
        assertRecordOnItsDose(groupUuid, record)
        assertEquals(
            listOf(1, 3, 5, 7, 9, 11).map { day -> LocalDate.of(2026, 11, day).atTime(20, 0) },
            doses(groupUuid, since, now.toLocalDate().plusDays(3)),
        )
        coVerify { medicationReminderScheduler.rescheduleGroup(groupUuid, any()) }

        // Reopened it shows its start as entered, with no change. A new name leaves its revisions.
        val again = editor(groupUuid)
        assertEquals(since, again.uiState.value.sinceDate)
        assertEquals(ScheduleStart.WholeDay, again.uiState.value.scheduleStart)
        assertTrue(again.uiState.value.isStartLocked)
        assertFalse(again.hasUnsavedChanges.value)
        again.updateGroupName("Evenings")
        again.saveGroup()
        advanceUntilIdle()
        val renamed = latest(groupUuid)
        assertEquals("Evenings", renamed.name)
        assertEquals(plan.schedule, renamed.schedule)
        assertEquals(plan.earlierRevisions, renamed.earlierRevisions)

        // And changed once more, the past is still as it was.
        val third = editor(groupUuid)
        third.updateDailyIntervalDays("3")
        third.saveGroup()
        advanceUntilIdle()
        assertEquals(before, pastDays(groupUuid))

        // Deleted, all of it goes, records and all.
        editor(groupUuid).deleteGroupAndRelatedEntries()
        advanceUntilIdle()
        assertEquals(emptyList<Any>(), repository.getGroups())
        assertEquals(emptyList<Any>(), room.medicationLogDao().getEntries())
    }

    @Test
    fun aFailedSaveLeavesThePlanAsItWas() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(8, 0))
        logRecord(groupUuid, now.toLocalDate().atTime(8, 0))
        val before = repository.getGroups()
        val viewModel = editor(groupUuid)
        viewModel.updateDailyIntervalDays("2")

        failNextUpsert = true
        viewModel.saveGroup()
        advanceUntilIdle()

        assertEquals(SaveMedicationGroupResult.FAILURE, viewModel.uiState.value.saveMedicationGroupResult)
        assertEquals(before, repository.getGroups())
        viewModel.consumeSaveMedicationGroupResult()
        viewModel.saveGroup()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun aDoseLoggedAheadHoldsAChangeBackUntilItsRecordIsGone() = runTest(dispatcher) {
        // 12:00 now, and tonight's 20:00 dose is already logged.
        val groupUuid = createDailyPlan(LocalTime.of(20, 0))
        val record = logRecord(groupUuid, now.toLocalDate().atTime(20, 0))
        val before = repository.getGroups()
        val viewModel = editor(groupUuid)
        viewModel.updateDailyTime(viewModel.uiState.value.dailyTimes.single().localId, LocalTime.of(22, 0))
        viewModel.saveGroup()
        advanceUntilIdle()

        assertEquals(SaveMedicationGroupResult.DOSE_LOGGED_AHEAD, viewModel.uiState.value.saveMedicationGroupResult)
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(before, repository.getGroups())
        // The draft stays, and saves once the record is gone.
        assertEquals(LocalTime.of(22, 0), viewModel.uiState.value.dailyTimes.single().time)
        viewModel.consumeSaveMedicationGroupResult()
        room.medicationLogDao().deleteEntries(listOf(record))
        viewModel.saveGroup()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(listOf(LocalTime.of(22, 0)), latest(groupUuid).schedule?.times)

        // A name touches no dose, so it saves whatever is logged.
        logRecord(groupUuid, now.toLocalDate().atTime(22, 0))
        val renaming = editor(groupUuid)
        renaming.updateGroupName("Evenings")
        renaming.saveGroup()
        advanceUntilIdle()
        assertTrue(renaming.uiState.value.isSaved)
        assertEquals("Evenings", latest(groupUuid).name)
    }

    @Test
    fun archivedThroughADayItEndsWithThatDaysDosesWhateverEndingTheyHad() = runTest(dispatcher) {
        // Changed on Nov 8 and archived through Nov 6. The 01:00 of Nov 7 is a night owl's Nov 6, else
        // it is Nov 7's.
        val dose = LocalDate.of(2026, 11, 7).atTime(1, 0)
        fun archive(groupUuid: UUID) = suspend {
            repository.archiveGroup(
                latest(groupUuid).uuid, archivedThroughDate = LocalDate.of(2026, 11, 6), now = now.atZone(ZoneId.systemDefault()).toInstant(),
            )
        }
        for (saved in MedicationDayBoundary.entries) for (logged in listOf(false, true)) {
            val case = "$saved, logged $logged"
            val groupUuid = createDailyPlan(LocalTime.of(1, 0), startAt = medicationDayStart(since, saved), dayBoundary = saved)
            logRecord(groupUuid, since.plusDays(2).atTime(1, 0))
            if (logged) logRecord(groupUuid, dose)
            editor(groupUuid).let { viewModel ->
                viewModel.addDailyTime(LocalTime.of(22, 0))
                viewModel.saveGroup()
                advanceUntilIdle()
                assertTrue(case, viewModel.uiState.value.isSaved)
            }
            databaseFlow.value = database
            advanceUntilIdle()
            val earliest = editor(groupUuid).uiState.value.archiveDateWindow.minDate
            databaseFlow.value = null
            val result = runCatching { archive(groupUuid)() }
            if (logged && !saved.endsAtFourAm) {
                assertEquals(case, dose.toLocalDate(), earliest)
                assertTrue(case, result.exceptionOrNull() is ArchiveDateBeforeRecordedDoseException)
                continue
            }
            if (logged) assertEquals(case, dose.toLocalDate().minusDays(1), earliest)
            result.getOrThrow()
            assertEquals(
                case,
                if (saved.endsAtFourAm) dose else dose.minusDays(1),
                doses(groupUuid, since, now.toLocalDate()).last(),
            )
        }
    }

    @Test
    fun aPlanAnOlderBuildRecreatedKeepsToItself() = runTest(dispatcher) {
        // Archived and copied by an older build, which linked the two.
        val old = createDailyPlan(LocalTime.of(8, 0))
        val record = logRecord(old, since.atTime(8, 0))
        repository.archiveGroup(old, now = now.minusDays(1).atZone(ZoneId.systemDefault()).toInstant())
        val copy = createDailyPlan(LocalTime.of(20, 0))
        room.openHelper.writableDatabase.execSQL("UPDATE medication_groups SET replacedByGroupUuid = '$copy' WHERE uuid = '$old'")

        editor(copy).let { viewModel ->
            assertFalse(viewModel.uiState.value.hasPast)
            viewModel.updateGroupName("Evenings")
            viewModel.saveGroup()
            advanceUntilIdle()
        }
        assertEquals("Plan", repository.getGroup(old)?.name)
        repository.deleteGroupAndRelatedEntries(copy)
        assertEquals(listOf(old), repository.getGroups().map { it.uuid })
        assertNotNull(room.medicationLogDao().getEntry(record))
    }

    private suspend fun latest(groupUuid: UUID): MedicationGroup = checkNotNull(repository.getGroup(groupUuid))

    /** How many revisions the plan has, the latest included. */
    private suspend fun revisions(groupUuid: UUID): Int = latest(groupUuid).earlierRevisions.size + 1

    private suspend fun doses(groupUuid: UUID, from: LocalDate, to: LocalDate): List<LocalDateTime> =
        latest(groupUuid).timeline.dosesBetween(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).map { it.scheduledFor }.toList()

    /** Each day before the change, as the calendar and the day's list show it. */
    private suspend fun pastDays(groupUuid: UUID): List<Any> {
        val plan = latest(groupUuid)
        val records = room.medicationLogDao().getEntries()
            .filter { entry -> entry.sourceGroupUuid == groupUuid.toString() }
            .map { it.toMedicationLogEntryModel(planMedicines.associateBy { medicine -> medicine.uuid.toString() }) }
        val groups = mapOf(plan.uuid to plan)
        return generateSequence(since.minusDays(2)) { it.plusDays(1) }.takeWhile { it.isBefore(now.toLocalDate()) }
            .map { date ->
                val day = buildPlanDaySchedule(date, listOf(plan), records, now, groupsByUuid = groups)
                listOf(
                    buildPlanCalendarDayUiState(listOf(plan), records, date, date, now, groupsByUuid = groups),
                    day.scheduledEntries.map { listOf(it.scheduledFor, it.medication, it.isFulfilled, it.loggedCount) },
                    day.unplannedEntries,
                )
            }
            .toList()
    }

    @Test
    fun theArchiveShortcutStartsTheCopyAtTheArchiveInstant() = runTest(dispatcher) {
        // Archived now at 12:00; the 12:15 dose falls before the copy is saved at 13:00.
        val groupUuid = createDailyPlan(LocalTime.of(8, 0), LocalTime.of(12, 15))
        val clock = FakeAppTimeSource(now)
        val viewModel = editor(groupUuid, clock)

        viewModel.archiveGroup(archivedThroughDate = null, thenDuplicate = true)
        advanceUntilIdle()

        val draft = viewModel.uiState.value
        assertNotNull(latest(groupUuid).archivedAt)
        assertNull(draft.editingGroupId)
        assertFalse(draft.isFinishingAfterDeleteOrArchive)
        assertEquals(now.toLocalDate(), draft.sinceDate)
        assertEquals(ScheduleStart.At(LocalTime.of(12, 0)), draft.scheduleStart)
        // The copy was asked for, so leaving asks first; backing out leaves the plan archived, with no copy.
        assertTrue(viewModel.hasUnsavedChanges.value)
        assertEquals(listOf(groupUuid), repository.getGroups().map { it.uuid })

        clock.setCurrentSnapshot(now.plusHours(1), ZoneId.systemDefault())
        advanceUntilIdle()
        viewModel.saveGroup()
        advanceUntilIdle()

        val copy = checkNotNull(repository.getGroup(UUID.fromString(viewModel.uiState.value.editingGroupId)))
        assertEquals(listOf(now, now), copy.schedule.timeSlots.map { it.effectiveFrom })
        assertNull(copy.recreatedFromGroupUuid)
        assertEquals(
            listOf(now.toLocalDate().atTime(12, 15)),
            copy.timeline.dosesBetween(now.toLocalDate().atStartOfDay(), now.toLocalDate().plusDays(1).atStartOfDay()).map { it.scheduledFor }.toList(),
        )
    }

    @Test
    fun theArchiveShortcutThroughAPastDayStartsTheCopyWhereTheOldPlanStopped() = runTest(dispatcher) {
        for (nightOwl in listOf(false, true)) {
            val groupUuid = createDailyPlan(
                LocalTime.of(8, 0),
                dayBoundary = MedicationDayBoundary.fromSwitch(nightOwl),
            )
            val viewModel = editor(groupUuid)

            viewModel.archiveGroup(archivedThroughDate = now.toLocalDate().minusDays(2), thenDuplicate = true)
            advanceUntilIdle()

            // Where the archived plan's last day ends: the start of the day after it.
            val cutoff = now.toLocalDate().minusDays(1).atTime(if (nightOwl) 4 else 0, 0)
            assertEquals("$nightOwl", cutoff, viewModel.uiState.value.scheduleStartAt(now))
            viewModel.saveGroup()
            advanceUntilIdle()

            val copy = checkNotNull(repository.getGroup(UUID.fromString(viewModel.uiState.value.editingGroupId)))
            assertEquals("$nightOwl", cutoff.toLocalDate(), copy.schedule.since)
            assertEquals("$nightOwl", listOf(cutoff), copy.schedule.timeSlots.map { it.effectiveFrom })
            // Yesterday's dose, unlogged, is the copy's to show as missed.
            assertEquals(
                "$nightOwl",
                listOf(cutoff.toLocalDate().atTime(8, 0)),
                copy.timeline.dosesBetween(cutoff.toLocalDate().atStartOfDay(), cutoff.toLocalDate().plusDays(1).atStartOfDay()).map { it.scheduledFor }.toList(),
            )
        }
    }

    @Test
    fun theArchiveShortcutsCopySurvivesProcessDeathWithItsCutoffStart() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(8, 0))
        val handle = SavedStateHandle(mapOf(MedicationGroupEditorViewModel.GROUP_ID_ARG to groupUuid.toString()))
        val viewModel = editor(groupUuid, savedState = handle)
        viewModel.archiveGroup(archivedThroughDate = now.toLocalDate().minusDays(1), thenDuplicate = true)
        advanceUntilIdle()

        // A new process, an hour on, restores from what the first one saved.
        val restored = editor(
            groupUuid,
            FakeAppTimeSource(now.plusHours(1)),
            savedState = SavedStateHandle(handle.keys().associateWith { key -> handle.get<Any>(key) }),
        )

        val state = restored.uiState.value
        assertNull(state.editingGroupId)
        assertEquals(groupUuid.toString(), state.duplicateSourceGroupId)
        assertEquals(now.toLocalDate(), state.sinceDate)
        assertEquals(ScheduleStart.At(LocalTime.MIDNIGHT), state.scheduleStart)
        assertTrue(restored.hasUnsavedChanges.value)
    }

    @Test
    fun aReopenedStartShowsAsEnteredAndKeepsThePlanUntilItIsEdited() = runTest(dispatcher) {
        // Night owl, every 2 days at 03:00, started Nov 9 at 01:00: Nov 8's medication day.
        val start = LocalDate.of(2026, 11, 9).atTime(1, 0)
        for (nightOwl in listOf(true, false)) {
            val groupUuid = createThroughTheEditor(nightOwl, start)
            val saved = latest(groupUuid).schedule
            val firstDay = if (nightOwl) start.toLocalDate().minusDays(1) else start.toLocalDate()
            assertEquals("$nightOwl", firstDay, saved.since)
            for (edit in listOf("untouched", "time confirmed", "time 02:00", "night owl toggled")) {
                val case = "night owl $nightOwl, $edit"
                val viewModel = editor(groupUuid)
                // (a) As entered: the start's own date and time.
                assertEquals(case, start.toLocalDate(), viewModel.uiState.value.sinceDate)
                assertEquals(case, start, viewModel.uiState.value.scheduleStartAt(now))
                when (edit) {
                    "time confirmed" -> viewModel.updateStartTime(LocalTime.of(1, 0))
                    "time 02:00" -> viewModel.updateStartTime(LocalTime.of(2, 0))
                    "night owl toggled" -> viewModel.updateDayEndsAtFourAm(!nightOwl)
                }
                advanceUntilIdle()
                // (a), (b): nothing to lose when the start is as saved.
                assertEquals(case, edit in listOf("time 02:00", "night owl toggled"), viewModel.hasUnsavedChanges.value)
                viewModel.saveGroup()
                advanceUntilIdle()
                assertTrue(case, viewModel.uiState.value.isSaved)
                val after = latest(groupUuid).schedule
                when (edit) {
                    // (a), (b): the identical plan.
                    "untouched", "time confirmed" -> assertEquals(case, saved, after)
                    // (c): the same night, from the same first day.
                    "time 02:00" -> {
                        assertEquals(case, firstDay, after.since)
                        assertEquals(case, listOf(start.withHour(2)), after.timeSlots.map { it.effectiveFrom })
                    }
                    // (d): the first day stays, so each dose keeps its medication day.
                    "night owl toggled" -> assertEquals(case, saved.since, after.since)
                }
                // Back to the saved plan for the next edit.
                repository.saveGroup(
                    uuid = groupUuid, name = "Plan", colorKey = MedicationGroupColorKey.ROSE,
                    schedule = MedicationGroupScheduleInput(
                        type = saved.type, interval = saved.interval, since = saved.since,
                        weeklyDaysOfWeek = saved.weeklyDaysOfWeek, times = saved.times,
                        timeSlots = saved.timeSlots.map { MedicationGroupScheduleTimeInput(it.uuid, it.time) },
                        startAt = start, dayBoundary = saved.dayBoundary,
                    ),
                    medications = listOf(
                        MedicationGroupMedicationInput(
                            uuid = latest(groupUuid).medications.single().uuid,
                            medicineUuid = medicine.uuid,
                            applicationType = MedicationApplicationType.ORAL,
                            doseInstruction = DoseInstruction.TabletFraction(1, 1),
                        ),
                    ),
                    includePastScheduledSlots = true,
                    now = since.atStartOfDay().atZone(ZoneId.systemDefault()).toInstant(),
                )
                assertEquals(case, saved, latest(groupUuid).schedule)
            }
        }
    }

    @Test
    fun aReopenedPlanThatHidItsPastShowsItsStartAndRoundTrips() = runTest(dispatcher) {
        // (e) Every 5 days at 08:00 from Nov 1, saved on Nov 4 at 12:00 with its past hidden: it
        // starts then, and still counts from Nov 1 (doses Nov 6, 11, 16).
        val groupUuid = createDailyPlan(
            LocalTime.of(8, 0), interval = 5, includePastScheduledSlots = false, savedAt = since.plusDays(3).atTime(12, 0),
        )
        val saved = latest(groupUuid)
        assertEquals(since, saved.schedule.since)
        fun MedicationGroup.doseDays() = timeline.dosesBetween(since.atStartOfDay(), since.plusDays(30).plusDays(1).atStartOfDay()).map { it.scheduledFor.toLocalDate() }.toList()
        assertEquals(listOf(6, 11, 16, 21, 26, 31).map { since.plusDays(it - 1L) }, saved.doseDays())
        for (edit in listOf("untouched", "time confirmed", "time 13:00")) {
            val viewModel = editor(groupUuid)
            // The form's date is the first day as entered, Nov 1; when it took effect is its own row.
            assertEquals(edit, since, viewModel.uiState.value.sinceDate)
            assertEquals(edit, since.plusDays(3).atTime(12, 0), viewModel.uiState.value.effectiveFrom)
            when (edit) {
                "time confirmed" -> viewModel.updateStartTime(LocalTime.of(12, 0))
                "time 13:00" -> viewModel.updateStartTime(LocalTime.of(13, 0))
            }
            advanceUntilIdle()
            // It has no start time to edit.
            assertFalse(edit, viewModel.hasUnsavedChanges.value)
            viewModel.saveGroup()
            advanceUntilIdle()
            val after = latest(groupUuid)
            assertEquals(edit, saved.schedule, after.schedule)
        }
    }

    @Test
    fun aWholeDayStartStaysOneWhenNightOwlIsTurnedOnOrOff() = runTest(dispatcher) {
        for (saved in MedicationDayBoundary.entries) {
            // A night-owl whole day starts at 04:00, which is no time the user picked.
            val groupUuid = createDailyPlan(
                LocalTime.of(20, 0), startAt = medicationDayStart(since, saved), dayBoundary = saved,
            )
            val viewModel = editor(groupUuid)
            viewModel.updateDayEndsAtFourAm(!saved.endsAtFourAm)
            viewModel.saveGroup()
            advanceUntilIdle()

            assertNull("$saved", latest(groupUuid).schedule.pickedStartAt)
            assertEquals("$saved", ScheduleStart.WholeDay, editor(groupUuid).uiState.value.scheduleStart)
        }
    }

    @Test
    fun aPlanWithAPastKeepsItsStart() = runTest(dispatcher) {
        // Its start can be changed until a record comes, seen or not; then it is as saved again.
        for (observed in listOf(true, false)) {
            val groupUuid = createDailyPlan(LocalTime.of(20, 0), interval = 2, startAt = since.atTime(9, 30))
            val viewModel = editor(groupUuid)
            viewModel.updateSinceDate(now.toLocalDate())
            viewModel.updateStartTime(LocalTime.of(18, 0))
            viewModel.updateDayEndsAtFourAm(true)
            viewModel.addDailyTime(LocalTime.of(21, 0))
            assertEquals(now.toLocalDate().atTime(18, 0), viewModel.uiState.value.scheduleStartAt(now))
            logRecord(groupUuid, since.atTime(20, 0), observe = observed)
            if (observed) {
                assertEquals(since.atTime(9, 30), viewModel.uiState.value.scheduleStartAt(now))
                viewModel.updateSinceDate(now.toLocalDate())
                viewModel.updateStartTime(LocalTime.of(18, 0))
                viewModel.resetStartToNow()
                assertEquals(since.atTime(9, 30), viewModel.uiState.value.scheduleStartAt(now))
            }
            viewModel.saveGroup()
            advanceUntilIdle()
            if (!observed) {
                // Not dropped without a word: the save fails, and the form locks once it sees the record.
                assertEquals(SaveMedicationGroupResult.FAILURE, viewModel.uiState.value.saveMedicationGroupResult)
                assertEquals(1, revisions(groupUuid))
                observeRecords()
                advanceUntilIdle()
                assertEquals(since.atTime(9, 30), viewModel.uiState.value.scheduleStartAt(now))
                viewModel.saveGroup()
                advanceUntilIdle()
            }

            assertTrue(viewModel.uiState.value.isSaved)
            val plan = latest(groupUuid)
            assertEquals(2, revisions(groupUuid))
            assertEquals(since, plan.schedule.since)
            assertEquals(since.atTime(9, 30), plan.schedule.pickedStartAt)
            // Night owl is no part of the start: turned on, it is on from now.
            assertEquals(MedicationDayBoundary.Midnight to MedicationDayBoundary.FourAm, plan.earlierRevisions.single().schedule.dayBoundary to plan.schedule.dayBoundary)
            // Every 2 days from Nov 1: today, Nov 8, isn't one; the added 21:00 comes with tomorrow's.
            assertEquals(
                listOf(1, 3, 5, 7).map { LocalDate.of(2026, 11, it).atTime(20, 0) } +
                    listOf(20, 21).map { LocalDate.of(2026, 11, 9).atTime(it, 0) },
                doses(groupUuid, since, LocalDate.of(2026, 11, 9)),
            )
            // The records gone, the plan still has its earlier part, so its start stays.
            room.medicationLogDao().deleteAllEntries()
            observeRecords()
            assertTrue(editor(groupUuid).uiState.value.isStartLocked)
        }
    }

    /** Every 2 days at 00:30: on or off from now, in the same plan, with its past, its start and its dose times as they were. */
    @Test
    fun nightOwlTurnedOnOrOffOnAPlanWithRecordsAppliesFromNowOn() = runTest(dispatcher) {
        for (saved in MedicationDayBoundary.entries) for (startAt in listOf(medicationDayStart(since, saved), since.atTime(9, 30), since.atTime(2, 0))) {
            // A picked start in a night owl's small hours is of the day before.
            val isNightBefore = saved.endsAtFourAm && startAt.hour == 2
            val groupUuid = createDailyPlan(
                LocalTime.of(0, 30), interval = 2, startAt = startAt, dayBoundary = saved,
                firstDay = if (isNightBefore) since.minusDays(1) else since,
            )
            val case = "$saved from $startAt"
            val doses = doses(groupUuid, since, since.plusDays(30))
            val record = logRecord(groupUuid, doses.first())
            val past = pastDays(groupUuid)
            val viewModel = editor(groupUuid)
            val start = viewModel.uiState.value.let { listOf(it.sinceDate, it.scheduleStart, it.scheduleStartAt(now), it.effectiveFrom) }
            viewModel.updateDayEndsAtFourAm(!saved.endsAtFourAm)
            assertFalse(case, viewModel.uiState.value.isNextDoseUnclear(now))
            advanceUntilIdle()
            assertTrue(case, viewModel.hasUnsavedChanges.value)
            val shown = buildMedicationGroupEditorUpcomingOccurrences(viewModel.uiState.value, now)
            viewModel.saveGroup()
            advanceUntilIdle()

            assertTrue(case, viewModel.uiState.value.isSaved)
            val plan = latest(groupUuid)
            assertEquals(case, listOf(saved, MedicationDayBoundary.fromSwitch(!saved.endsAtFourAm)), (plan.earlierRevisions.map { it.schedule } + plan.schedule).map { it.dayBoundary })
            assertEquals(case, past, pastDays(groupUuid))
            assertRecordOnItsDose(groupUuid, record)
            assertEquals(case, doses, doses(groupUuid, since, since.plusDays(30)))
            assertEquals(case, doses.filter { it > now }.take(shown.size), shown)
            assertTrue(case, shown.isNotEmpty())

            // Reopened it shows the start it had and nothing to save, and a new name moves no dose.
            val again = editor(groupUuid)
            assertEquals(case, start, again.uiState.value.let { listOf(it.sinceDate, it.scheduleStart, it.scheduleStartAt(now), it.effectiveFrom) })
            assertFalse(case, again.hasUnsavedChanges.value)
            again.updateGroupName("Nights")
            again.saveGroup()
            advanceUntilIdle()
            assertTrue(case, again.uiState.value.isSaved)
            assertEquals(case, plan.schedule to plan.earlierRevisions, latest(groupUuid).let { it.schedule to it.earlierRevisions })
            assertEquals(case, doses, doses(groupUuid, since, since.plusDays(30)))
        }
    }

    /** Monday 00:30 is Sunday's night to a night owl: the weekdays move on the form, and no dose does. */
    @Test
    fun aWeeklyPlansWeekdaysMoveForItsDosesToStay() = runTest(dispatcher) {
        for (saved in MedicationDayBoundary.entries) for (interval in 1..3) for (weekdays in listOf(
            setOf(DayOfWeek.MONDAY), setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY), setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY), DayOfWeek.entries.toSet(),
        )) {
            val case = "$saved every $interval on $weekdays"
            val groupUuid = createDailyPlan(
                halfPastMidnight, interval = interval, startAt = medicationDayStart(since, saved), dayBoundary = saved, weeklyOn = weekdays,
            )
            val doses = doses(groupUuid, since, since.plusDays(60))
            val record = logRecord(groupUuid, doses.first())
            val past = pastDays(groupUuid)
            val viewModel = editor(groupUuid)
            viewModel.updateDayEndsAtFourAm(!saved.endsAtFourAm)
            val moved = weekdays.map { it.plus(if (saved.endsAtFourAm) 1 else -1) }.toSet()
            assertEquals(case, moved, viewModel.uiState.value.weeklyDaysOfWeek)
            assertFalse(case, viewModel.uiState.value.isNextDoseUnclear(now))
            // Back it is as it was, with nothing to save.
            viewModel.updateDayEndsAtFourAm(saved.endsAtFourAm)
            advanceUntilIdle()
            assertEquals(case, weekdays, viewModel.uiState.value.weeklyDaysOfWeek)
            assertFalse(case, viewModel.hasUnsavedChanges.value)

            viewModel.updateDayEndsAtFourAm(!saved.endsAtFourAm)
            val shown = buildMedicationGroupEditorUpcomingOccurrences(viewModel.uiState.value, now)
            viewModel.saveGroup()
            advanceUntilIdle()
            assertTrue(case, viewModel.uiState.value.isSaved)
            assertEquals(case, moved, latest(groupUuid).schedule.weeklyDaysOfWeek)
            assertEquals(case, doses, doses(groupUuid, since, since.plusDays(60)))
            assertEquals(case, doses.filter { it > now }.take(shown.size), shown)
            assertEquals(case, past, pastDays(groupUuid))
            assertRecordOnItsDose(groupUuid, record)
        }
    }

    @Test
    fun nightOwlWaitsForADoseLoggedAhead() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(20, 0))
        logRecord(groupUuid, now.toLocalDate().atTime(20, 0))
        val viewModel = editor(groupUuid)
        viewModel.updateDayEndsAtFourAm(true)
        viewModel.saveGroup()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(1, revisions(groupUuid))
    }

    /** The dates the editor offers to archive through are the ones the repository takes, before the switch too. */
    @Test
    fun aSwitchedPlanArchivesThroughADayAsItEndedThen() = runTest(dispatcher) {
        for (saved in MedicationDayBoundary.entries) {
            val groupUuid = createDailyPlan(LocalTime.of(0, 30), LocalTime.of(22, 0), dayBoundary = saved)
            // Nov 3's to a day ending at midnight, Nov 2's to a night owl.
            logRecord(groupUuid, since.plusDays(2).atTime(0, 30))
            editor(groupUuid).let { viewModel ->
                viewModel.updateDayEndsAtFourAm(!saved.endsAtFourAm)
                viewModel.saveGroup()
                advanceUntilIdle()
                assertTrue("$saved", viewModel.uiState.value.isSaved)
            }
            val later = now.plusDays(3)
            val window = editor(groupUuid, FakeAppTimeSource(later)).uiState.value.archiveDateWindow
            assertEquals("$saved", if (saved.endsAtFourAm) since.plusDays(1) else since.plusDays(2), window.minDate)
            suspend fun archive(through: LocalDate) = repository.archiveGroup(groupUuid, archivedThroughDate = through, now = later.atZone(ZoneId.systemDefault()).toInstant())
            assertTrue("$saved", runCatching { archive(window.minDate!!.minusDays(1)) }.exceptionOrNull() is ArchiveDateBeforeRecordedDoseException)
            assertEquals("$saved", medicationDayStart(window.minDate!!.plusDays(1), saved), archive(window.minDate!!))
            assertEquals("$saved", window.minDate, latest(groupUuid).timeline.dosesFrom(since.atStartOfDay()).last().medicationDay)
        }
    }

    /** With the clock set back to before the switch too, no day it offers to archive through ends after now. */
    @Test
    fun aSwitchedPlanNeverArchivesThroughADayNotOver() = runTest(dispatcher) {
        for (saved in MedicationDayBoundary.entries) for (switchedAt in listOf(LocalTime.of(3, 0), LocalTime.of(2, 0))) for (minutesBack in listOf(0L, 30, 90, 120, 600, 1_500, 3_000)) {
            val groupUuid = createDailyPlan(LocalTime.of(0, 30), LocalTime.of(2, 0), dayBoundary = saved)
            logRecord(groupUuid, since.plusDays(2).atTime(0, 30))
            val switch = now.with(switchedAt)
            editor(groupUuid, FakeAppTimeSource(switch)).let { viewModel ->
                viewModel.updateDayEndsAtFourAm(!saved.endsAtFourAm)
                viewModel.saveGroup()
                advanceUntilIdle()
            }
            assertEquals(2, revisions(groupUuid))
            val clock = switch.minusMinutes(minutesBack)
            val case = "$saved at $switch, now $clock"
            val latest = editor(groupUuid, FakeAppTimeSource(clock)).uiState.value.archiveDateWindow.maxDate
            val at = clock.atZone(ZoneId.systemDefault()).toInstant()
            assertTrue(case, runCatching { repository.archiveGroup(groupUuid, latest.plusDays(1), at) }.exceptionOrNull() is ArchiveDateAfterTodayException)
            assertTrue(case, repository.archiveGroup(groupUuid, latest, at) <= clock)
            // It is yesterday, or the day before by a day ending that isn't over.
            assertTrue("$case: $latest", latest in clock.toLocalDate().minusDays(2)..clock.toLocalDate().minusDays(1))
        }
    }

    @Test
    fun weekdaysThatFollowedAChangedStartGoBackWithIt_andPickedOnesStay() = runTest(dispatcher) {
        for (picksADay in listOf(false, true)) {
            val groupUuid = createDailyPlan(LocalTime.of(20, 0), weeklyOn = setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY))
            val viewModel = editor(groupUuid)
            viewModel.updateSinceDate(now.toLocalDate().plusDays(2))
            assertEquals(setOf(DayOfWeek.TUESDAY), viewModel.uiState.value.weeklyDaysOfWeek)
            if (picksADay) viewModel.toggleWeeklyDayOfWeek(DayOfWeek.FRIDAY)

            logRecord(groupUuid, since.atTime(20, 0))
            assertEquals(since, viewModel.uiState.value.sinceDate)
            assertEquals(
                if (picksADay) setOf(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY) else setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY),
                viewModel.uiState.value.weeklyDaysOfWeek,
            )
            assertEquals(picksADay, viewModel.hasUnsavedChanges.value)
        }
    }

    @Test
    fun weekdaysResetByTheUserStayAsTheClockTicks() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(20, 0), weeklyOn = setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY))
        logRecord(groupUuid, since.atTime(20, 0))
        val clock = FakeAppTimeSource(now)
        val viewModel = editor(groupUuid, clock)
        viewModel.resetWeeklyDaysOfWeekToDefault()
        clock.setCurrentMinute(now.plusMinutes(1))
        advanceUntilIdle()

        assertEquals(setOf(DayOfWeek.SUNDAY), viewModel.uiState.value.weeklyDaysOfWeek)
        viewModel.saveGroup()
        advanceUntilIdle()
        assertEquals(setOf(DayOfWeek.SUNDAY), latest(groupUuid).schedule.weeklyDaysOfWeek)
    }

    @Test
    fun aNightOwlPlanChangedOnItsFirstNightKeepsItsStartDate() = runTest(dispatcher) {
        // Every 2 days at 20:00 from Nov 1, its first dose taken, then changed at 01:00 that night.
        val groupUuid = createDailyPlan(LocalTime.of(20, 0), interval = 2, dayBoundary = MedicationDayBoundary.FourAm)
        val record = logRecord(groupUuid, since.atTime(20, 0))
        val night = since.plusDays(1).atTime(1, 0)
        editor(groupUuid, FakeAppTimeSource(night)).let { viewModel ->
            viewModel.addDailyTime(LocalTime.of(14, 0))
            viewModel.saveGroup()
            advanceUntilIdle()
        }

        assertEquals(since, latest(groupUuid).schedule.startDate)
        assertRecordOnItsDose(groupUuid, record)
        val viewModel = editor(groupUuid, FakeAppTimeSource(night))
        assertEquals(since, viewModel.uiState.value.sinceDate)
        assertNull(viewModel.uiState.value.effectiveFrom)
        assertFalse(viewModel.hasUnsavedChanges.value)
    }

    /** A new plan made in the editor, every 2 days at 03:00, started at [start]. */
    private suspend fun TestScope.createThroughTheEditor(nightOwl: Boolean, start: LocalDateTime): UUID {
        if (room.medicineDao().getByUuids(listOf(medicine.uuid.toString())).isEmpty()) {
            room.medicineDao().insert(medicine.toEntity())
        }
        val viewModel = MedicationGroupEditorViewModel(
            medicationGroupRepository = repository,
            medicationLogRepository = medicationLogRepository,
            medicineRepository = medicineRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            context = context,
            savedStateHandle = SavedStateHandle(),
            appTimeSource = FakeAppTimeSource(now),
        )
        advanceUntilIdle()
        viewModel.addCompletedMedicationSlot(
            localId = "slot",
            slot = MedicineSlotResult(medicine.uuid, MedicationApplicationType.ORAL, DoseInstruction.TabletFraction(1, 1), 1),
        )
        viewModel.updateDayEndsAtFourAm(nightOwl)
        viewModel.updateDailyTime(viewModel.uiState.value.dailyTimes.single().localId, LocalTime.of(3, 0))
        viewModel.updateDailyIntervalDays("2")
        viewModel.updateSinceDate(start.toLocalDate())
        viewModel.updateStartTime(start.toLocalTime())
        viewModel.saveGroup()
        advanceUntilIdle()
        return UUID.fromString(checkNotNull(viewModel.uiState.value.editingGroupId))
    }

    @Test
    fun duplicatingAnArchivedPlanStillStartsNowThroughProcessDeath() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(LocalTime.of(8, 0))
        repository.archiveGroup(groupUuid, now = now.minusDays(1).atZone(ZoneId.systemDefault()).toInstant())
        val handle = SavedStateHandle(mapOf(MedicationGroupEditorViewModel.GROUP_ID_ARG to groupUuid.toString()))
        val viewModel = editor(groupUuid, savedState = handle)
        viewModel.duplicateArchivedGroup()
        assertTrue(viewModel.uiState.value.startsNow)
        advanceUntilIdle()

        val restored = editor(
            groupUuid,
            savedState = SavedStateHandle(handle.keys().associateWith { key -> handle.get<Any>(key) }),
        )

        assertEquals(groupUuid.toString(), restored.uiState.value.duplicateSourceGroupId)
        assertTrue(restored.uiState.value.startsNow)
        // A plain duplicate, untouched, loses nothing on leaving.
        assertFalse(restored.hasUnsavedChanges.value)
    }

    /** Every 2 days at 00:30 and 22:00 not both can keep their time: nothing is saved until the user says when the next dose is. */
    @Test
    fun aSaveWaitsForTheNextDose() = runTest(dispatcher) {
        for (keepsTime in listOf(true, false)) {
            val groupUuid = createDailyPlan(halfPastMidnight, LocalTime.of(22, 0), interval = 2)
            logRecord(groupUuid, since.atTime(halfPastMidnight))
            val viewModel = editor(groupUuid)
            viewModel.updateDayEndsAtFourAm(true)
            assertTrue(viewModel.uiState.value.isNextDoseUnclear(now))
            viewModel.saveGroup()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isSaved)
            val answer = viewModel.uiState.value.nightOwlReadings(now).single { it.keepsTime == keepsTime }
            viewModel.answerNextDose(keepsTime)
            viewModel.saveGroup()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isSaved)
            assertEquals(answer.nextDose, next(groupUuid, now).first())
        }
    }

    /** 00:30 changed to 04:30, night owl turned on, and 00:30 put back: it asks as it would have, and the answer stands. */
    @Test
    fun aTimePutBackAfterTheSwitchIsAskedAbout() = runTest(dispatcher) {
        val groupUuid = createDailyPlan(halfPastMidnight, LocalTime.of(22, 0), interval = 2)
        logRecord(groupUuid, since.atTime(halfPastMidnight))
        val viewModel = editor(groupUuid)
        val slot = viewModel.uiState.value.dailyTimes.single { it.time == halfPastMidnight }.localId
        viewModel.updateDailyTime(slot, LocalTime.of(4, 30))
        viewModel.updateDayEndsAtFourAm(true)
        assertFalse(viewModel.uiState.value.isNextDoseUnclear(now))
        viewModel.updateDailyTime(slot, halfPastMidnight)
        assertTrue(viewModel.uiState.value.isNextDoseUnclear(now))
        viewModel.answerNextDose(keepsTime = true)
        viewModel.updateDailyIntervalDays("3")
        viewModel.updateDailyIntervalDays("2")
        assertFalse(viewModel.uiState.value.isNextDoseUnclear(now))
    }

    /** Any two things changed, night owl turned on or off, and both changed back in either order: as if neither had been. */
    @Test
    fun whateverIsChangedBackAroundTheSwitchLeavesNoTrace() = runTest(dispatcher) {
        class Change(val name: String, val make: (MedicationGroupEditorViewModel) -> Unit, val undo: (MedicationGroupEditorViewModel) -> Unit)
        fun MedicationGroupEditorViewModel.retime(from: LocalTime, to: LocalTime) = uiState.value.let { state ->
            if (state.scheduleType == MedicationGroupScheduleType.WEEKLY) updateWeeklyTime(to)
            else state.dailyTimes.firstOrNull { it.time == from }?.let { updateDailyTime(it.localId, to) }
        }
        val sunday = setOf(DayOfWeek.SUNDAY)
        val evening = LocalTime.of(22, 0)
        var compared = 0
        for (nightOwl in listOf(false, true)) for ((times, weekdays, interval) in listOf(
            Triple(listOf(halfPastMidnight), sunday, 1), Triple(listOf(evening), sunday, 2), Triple(listOf(halfPastMidnight), emptySet(), 2), Triple(listOf(halfPastMidnight, evening), emptySet(), 2),
        )) {
            val boundary = MedicationDayBoundary.fromSwitch(nightOwl)
            val groupUuid = createDailyPlan(*times.toTypedArray(), interval = interval, weeklyOn = weekdays, startAt = medicationDayStart(since, boundary), dayBoundary = boundary)
            logRecord(groupUuid, latest(groupUuid).timeline.dosesFrom(since.atStartOfDay()).first().scheduledFor)
            fun MedicationGroupEditorViewModel.saves() = uiState.value.run { toScheduleInput(now).copy(timeSlots = emptyList()) to isNextDoseUnclear(now) }
            val straight = editor(groupUuid).also { it.updateDayEndsAtFourAm(!nightOwl) }.saves()
            val first = times.first()
            val changes = listOf(
                Change("04:30", { it.retime(first, LocalTime.of(4, 30)) }, { it.retime(LocalTime.of(4, 30), first) }),
                Change("02:00", { it.retime(first, LocalTime.of(2, 0)) }, { it.retime(LocalTime.of(2, 0), first) }),
            ) + if (weekdays.isEmpty()) listOf(
                Change("every 1", { it.updateDailyIntervalDays("1") }, { it.updateDailyIntervalDays("$interval") }),
                Change("21:00 more", { it.addDailyTime(LocalTime.of(21, 0)) }, { model -> model.uiState.value.dailyTimes.firstOrNull { it.time.hour == 21 }?.let { model.removeDailyTime(it.localId) } }),
                Change("Weekly", { it.updateScheduleType(MedicationGroupScheduleType.WEEKLY) }, { it.updateScheduleType(MedicationGroupScheduleType.DAILY) }),
            ) else listOf(
                Change("every 3", { it.updateWeeklyIntervalWeeks("3") }, { it.updateWeeklyIntervalWeeks("$interval") }),
                // Taken off again as the form shows it, the day before or after where the switch moved it.
                Change("Thursday", { it.toggleWeeklyDayOfWeek(DayOfWeek.THURSDAY) }, { model ->
                    model.uiState.value.weeklyDaysOfWeek.filter { it in listOf(DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY) }.forEach(model::toggleWeeklyDayOfWeek)
                }),
                Change("Daily", { it.updateScheduleType(MedicationGroupScheduleType.DAILY) }, { it.updateScheduleType(MedicationGroupScheduleType.WEEKLY) }),
            )
            for (one in changes) for (other in changes) for (sameOrder in listOf(true, false)) {
                // Two that are one field, or that touch the times of a type the other leaves, are no pair.
                if (one !== other && (setOf(one.name, other.name).let { it == setOf("04:30", "02:00") || ("Weekly" in it || "Daily" in it) })) continue
                val case = "night owl $nightOwl, $times $weekdays every $interval: ${one.name}, ${other.name}, undone in the same order $sameOrder"
                val viewModel = editor(groupUuid)
                one.make(viewModel)
                if (other !== one) other.make(viewModel)
                viewModel.updateDayEndsAtFourAm(!nightOwl)
                (if (sameOrder) listOf(one, other) else listOf(other, one)).distinct().forEach { it.undo(viewModel) }
                assertEquals(case, straight, viewModel.saves())
                viewModel.updateDayEndsAtFourAm(nightOwl)
                advanceUntilIdle()
                assertFalse(case, viewModel.hasUnsavedChanges.value && times.size == viewModel.uiState.value.dailyTimes.size && weekdays.isEmpty())
                compared++
            }
        }
        assertTrue("$compared", compared > 80)
    }

    /** Any edits in any order with the switch turned somewhere among them, then the schedule put back field by field in any order. */
    @Test
    fun anyEditsPutBackAreAsIfOnlyTheSwitchWasTurned() = runTest(dispatcher) {
        val evening = LocalTime.of(22, 0)
        for (nightOwl in listOf(false, true)) for ((times, weekdays, interval) in listOf(
            Triple(listOf(halfPastMidnight), setOf(DayOfWeek.SUNDAY), 1), Triple(listOf(evening), setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY), 2),
            Triple(listOf(halfPastMidnight), emptySet(), 2), Triple(listOf(halfPastMidnight, evening), emptySet(), 2), Triple(listOf(halfPastMidnight, evening), emptySet(), 1),
        )) for (hasRecord in listOf(true, false)) {
            val boundary = MedicationDayBoundary.fromSwitch(nightOwl)
            entries.value = emptyList()
            val groupUuid = createDailyPlan(*times.toTypedArray(), interval = interval, weeklyOn = weekdays, startAt = medicationDayStart(since, boundary), dayBoundary = boundary)
            if (hasRecord) logRecord(groupUuid, latest(groupUuid).timeline.dosesFrom(since.atStartOfDay()).first().scheduledFor)
            fun MedicationGroupEditorViewModel.saves() = uiState.value.run { toScheduleInput(now).copy(timeSlots = emptyList()) to isNextDoseUnclear(now) }
            val straight = editor(groupUuid).also { it.updateDayEndsAtFourAm(!nightOwl) }.saves()
            val type = if (weekdays.isEmpty()) MedicationGroupScheduleType.DAILY else MedicationGroupScheduleType.WEEKLY
            repeat(40) { seed ->
                val random = Random(seed)
                fun anyTime() = listOf("00:30", "01:15", "03:59", "04:00", "08:00", "22:00").random(random).let(LocalTime::parse)
                val viewModel = editor(groupUuid)
                if (!hasRecord && random.nextBoolean()) viewModel.resetStartToNow()
                val history = mutableListOf<String>()
                fun edit() {
                    val time = anyTime()
                    val every = "${random.nextInt(1, 5)}"
                    val slot = viewModel.uiState.value.dailyTimes.random(random).localId
                    when (random.nextInt(7)) {
                        0 -> viewModel.updateScheduleType(MedicationGroupScheduleType.entries.random(random).also { history += "$it" })
                        1 -> viewModel.updateDailyIntervalDays(every).also { history += "daily $every" }
                        2 -> viewModel.updateWeeklyIntervalWeeks(every).also { history += "weekly $every" }
                        3 -> viewModel.updateWeeklyTime(time).also { history += "weekly $time" }
                        4 -> viewModel.updateDailyTime(slot, time).also { history += "daily $time" }
                        5 -> viewModel.addDailyTime(time).also { history += "+$time" }
                        6 -> viewModel.removeDailyTime(slot).also { history += "-a time" }
                    }
                }
                repeat(random.nextInt(5)) { edit() }
                viewModel.updateDayEndsAtFourAm(!nightOwl).also { history += "SWITCH" }
                repeat(random.nextInt(5)) { edit() }
                if (random.nextInt(4) == 0) {
                    viewModel.updateDayEndsAtFourAm(nightOwl)
                    edit()
                    viewModel.updateDayEndsAtFourAm(!nightOwl).also { history += "SWITCH back and again" }
                }
                listOf<() -> Unit>(
                    { viewModel.updateScheduleType(type) },
                    { viewModel.updateDailyIntervalDays(if (weekdays.isEmpty()) "$interval" else "1") },
                    { viewModel.updateWeeklyIntervalWeeks(if (weekdays.isEmpty()) "1" else "$interval") },
                    { viewModel.updateWeeklyTime(times.first()) },
                    {
                        while (viewModel.uiState.value.dailyTimes.size > times.size) viewModel.removeDailyTime(viewModel.uiState.value.dailyTimes.last().localId)
                        while (viewModel.uiState.value.dailyTimes.size < times.size) viewModel.addDailyTime(LocalTime.of(12, 34))
                        times.forEachIndexed { index, time -> viewModel.updateDailyTime(viewModel.uiState.value.dailyTimes[index].localId, time) }
                    },
                ).shuffled(random).forEach { it() }
                val case = "night owl $nightOwl, $times $weekdays every $interval, record $hasRecord, $seed: $history"
                if (hasRecord) assertEquals(case, straight, viewModel.saves()) else assertEquals(case, false to true, viewModel.uiState.value.run { isNextDoseUnclear(now) to countsFrom.isEmpty() })
            }
        }
    }

    /** A saved plan with no record, its start moved to any other, night owl turned on and off: every edit works, as nothing is settled. */
    @Test
    fun nightOwlOnAPlanWithoutRecordsTakesAnyStart() = runTest(dispatcher) {
        for (weekly in listOf(false, true)) for (start in listOf("now", "date", "time", "as saved")) {
            val groupUuid = createDailyPlan(halfPastMidnight, weeklyOn = if (weekly) setOf(DayOfWeek.SUNDAY) else emptySet())
            val viewModel = editor(groupUuid)
            when (start) {
                "now" -> viewModel.resetStartToNow()
                "date" -> viewModel.updateSinceDate(since.plusDays(3))
                "time" -> viewModel.updateStartTime(LocalTime.of(2, 0))
            }
            val weekdays = viewModel.uiState.value.scheduleWeekdays(now)
            for (nightOwl in listOf(true, false)) {
                viewModel.updateDayEndsAtFourAm(nightOwl)
                viewModel.updateDailyIntervalDays("2")
                viewModel.updateWeeklyIntervalWeeks("2")
                viewModel.updateWeeklyTime(LocalTime.of(1, 0))
                viewModel.addDailyTime(LocalTime.of(20, 0))
                viewModel.updateScheduleType(MedicationGroupScheduleType.DAILY)
                viewModel.updateScheduleType(MedicationGroupScheduleType.WEEKLY)
                viewModel.toggleWeeklyDayOfWeek(DayOfWeek.FRIDAY)
                viewModel.toggleWeeklyDayOfWeek(DayOfWeek.FRIDAY)
                advanceUntilIdle()
                assertFalse("$weekly $start", viewModel.uiState.value.isNextDoseUnclear(now))
                assertTrue(viewModel.uiState.value.countsFrom.isEmpty())
            }
            if (weekly && start != "now") assertEquals("$start", weekdays, viewModel.uiState.value.scheduleWeekdays(now))
        }
    }

    /** Until the form has the plan's records it can't tell whether a dose has to keep its time. */
    @Test
    fun nightOwlWaitsForTheRecords() = runTest(dispatcher) {
        val sunday = setOf(DayOfWeek.SUNDAY)
        val groupUuid = createDailyPlan(halfPastMidnight, weeklyOn = sunday)
        logRecord(groupUuid, now.toLocalDate().atTime(halfPastMidnight))
        entries.value = null
        val viewModel = editor(groupUuid)
        viewModel.updateDayEndsAtFourAm(true)
        assertEquals(MedicationDayBoundary.Midnight, viewModel.uiState.value.medicationDayBoundary)

        observeRecords()
        advanceUntilIdle()
        viewModel.updateDayEndsAtFourAm(true)
        assertEquals(setOf(DayOfWeek.SATURDAY), viewModel.uiState.value.weeklyDaysOfWeek)
    }

    /** A saved plan's first record comes from a reminder with the form open and night owl turned on in it: nothing on the form changes. */
    @Test
    fun aFirstRecordAfterTheSwitchLeavesTheFormAsItIs() = runTest(dispatcher) {
        val thursday = DayOfWeek.THURSDAY
        suspend fun check(groupUuid: UUID, record: LocalDateTime, edit: (MedicationGroupEditorViewModel) -> Unit) {
            val viewModel = editor(groupUuid)
            viewModel.updateDayEndsAtFourAm(true)
            edit(viewModel)
            val shown = viewModel.uiState.value
            // Unseen, the save is refused. Seen, it goes through, as the form has it.
            logRecord(groupUuid, record, observe = false)
            viewModel.saveGroup()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isSaved)
            observeRecords()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.hasPast)
            assertFalse(viewModel.uiState.value.isNextDoseUnclear(now))
            assertEquals(shown.scheduleWeekdays(now), viewModel.uiState.value.scheduleWeekdays(now))
            assertEquals(MedicationDayBoundary.FourAm, viewModel.uiState.value.medicationDayBoundary)
            viewModel.saveGroup()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isSaved)
            assertEquals(shown.scheduleWeekdays(now), latest(groupUuid).schedule.weeklyDaysOfWeek)
            entries.value = emptyList()
        }
        check(createDailyPlan(halfPastMidnight, weeklyOn = setOf(DayOfWeek.SUNDAY)), since.atTime(halfPastMidnight)) { it.toggleWeeklyDayOfWeek(thursday) }
        check(createDailyPlan(halfPastMidnight, LocalTime.of(22, 0)), since.atTime(halfPastMidnight)) {
            it.updateScheduleType(MedicationGroupScheduleType.WEEKLY)
            it.updateWeeklyTime(halfPastMidnight)
        }
    }

    /** 08:00 taken, Daily to Weekly and back, then moved to 13:00: it is the slot that had its dose today. */
    @Test
    fun aScheduleChangedAndChangedBackKeepsItsSlot() = runTest(dispatcher) {
        val today = now.toLocalDate()
        val groupUuid = createDailyPlan(LocalTime.of(8, 0))
        logRecord(groupUuid, today.atTime(8, 0))
        save(groupUuid, now) { it.updateScheduleType(MedicationGroupScheduleType.WEEKLY) }
        save(groupUuid, now.plusMinutes(1)) { it.updateScheduleType(MedicationGroupScheduleType.DAILY) }
        save(groupUuid, now.plusMinutes(2)) { it.updateDailyTime(it.uiState.value.dailyTimes.single().localId, LocalTime.of(13, 0)) }
        assertEquals(listOf(today.atTime(8, 0), today.plusDays(1).atTime(13, 0)), doses(groupUuid, today, today.plusDays(1)))
    }

    /** Every 2 days at 00:30, night owl and 22:00, and undone minutes later: the plan it was, and the same with another interval in one save or two. */
    @Test
    fun undoneInTheOtherOrderItIsThePlanItWas() = runTest(dispatcher) {
        suspend fun plan() = createDailyPlan(halfPastMidnight, interval = 2).also { logRecord(it, since.atTime(halfPastMidnight)) }
        fun MedicationGroupEditorViewModel.time(time: LocalTime) = updateDailyTime(uiState.value.dailyTimes.single().localId, time)
        val later = now.plusMinutes(5)
        suspend fun switched() = plan().also { id -> save(id, now) { it.updateDayEndsAtFourAm(true); it.time(LocalTime.of(22, 0)) } }
        val undone = switched().also { id -> save(id, later) { it.time(halfPastMidnight); it.updateDayEndsAtFourAm(false) } }
        assertEquals(next(plan(), later), next(undone, later))

        val one = switched().also { id -> save(id, later) { it.time(halfPastMidnight); it.updateDayEndsAtFourAm(false); it.updateDailyIntervalDays("3") } }
        save(undone, later.plusMinutes(1)) { it.updateDailyIntervalDays("3") }
        assertEquals(next(undone, later), next(one, later))
    }

    /** Every 2 days chosen before the switch or after it, in one form: the same doses. */
    @Test
    fun anIntervalChosenBeforeOrAfterTheSwitchIsTheSame() = runTest(dispatcher) {
        suspend fun plan() = createDailyPlan(halfPastMidnight).also { logRecord(it, since.atTime(halfPastMidnight)) }
        val before = plan().also { id -> save(id, now) { it.updateDailyIntervalDays("2"); it.updateDayEndsAtFourAm(true) } }
        val after = plan().also { id -> save(id, now) { it.updateDayEndsAtFourAm(true); it.updateDailyIntervalDays("2") } }
        assertEquals(next(before, now), next(after, now))
    }

    private val halfPastMidnight = LocalTime.of(0, 30)

    private suspend fun TestScope.save(groupUuid: UUID, at: LocalDateTime, edit: suspend (MedicationGroupEditorViewModel) -> Unit) {
        val viewModel = editor(groupUuid, FakeAppTimeSource(at))
        edit(viewModel)
        viewModel.saveGroup()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSaved)
    }

    private suspend fun next(groupUuid: UUID, from: LocalDateTime): List<LocalDateTime> =
        latest(groupUuid).timeline.dosesFrom(from).take(4).map { it.scheduledFor }.toList()

    private suspend fun createDailyPlan(
        vararg times: LocalTime,
        medicines: List<Medicine> = listOf(medicine),
        includePastScheduledSlots: Boolean = true,
        savedAt: LocalDateTime = since.atStartOfDay(),
        interval: Int = 1,
        startAt: LocalDateTime? = null,
        dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
        firstDay: LocalDate = since,
        // A weekly plan on those days instead.
        weeklyOn: Set<DayOfWeek> = emptySet(),
        notificationsEnabled: Boolean = false,
    ): UUID {
        medicines.forEach { planMedicine ->
            // Once, for every plan a test makes.
            if (room.medicineDao().getByUuids(listOf(planMedicine.uuid.toString())).isEmpty()) {
                room.medicineDao().insert(planMedicine.toEntity())
            }
        }
        return repository.saveGroup(
            uuid = null,
            name = "Plan",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupScheduleInput(
                type = if (weeklyOn.isNotEmpty()) MedicationGroupScheduleType.WEEKLY else MedicationGroupScheduleType.DAILY,
                interval = interval,
                since = firstDay,
                weeklyDaysOfWeek = weeklyOn,
                times = times.toList(),
                startAt = startAt,
                dayBoundary = dayBoundary,
            ),
            medications = medicines.map { planMedicine ->
                MedicationGroupMedicationInput(
                    medicineUuid = planMedicine.uuid,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                )
            },
            notificationsEnabled = notificationsEnabled,
            includePastScheduledSlots = includePastScheduledSlots,
            now = savedAt.atZone(ZoneId.systemDefault()).toInstant(),
        )
    }

    private suspend fun TestScope.editor(
        groupUuid: UUID,
        clock: FakeAppTimeSource = FakeAppTimeSource(now),
        savedState: SavedStateHandle? = null,
    ): MedicationGroupEditorViewModel {
        val viewModel = MedicationGroupEditorViewModel(
            medicationGroupRepository = repository,
            medicationLogRepository = medicationLogRepository,
            medicineRepository = medicineRepository,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            context = context,
            savedStateHandle = savedState
                ?: SavedStateHandle(mapOf(MedicationGroupEditorViewModel.GROUP_ID_ARG to latest(groupUuid).uuid.toString())),
            appTimeSource = clock,
        )
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isLoadingGroupForEditing)
        return viewModel
    }

    private suspend fun slotUuids(groupUuid: UUID): List<UUID> =
        latest(groupUuid).schedule.timeSlots
            .sortedBy { it.time }
            .map { it.uuid }

    /** Logs the slot at [scheduledFor], as a widget or reminder "Log" does; returns the record's uuid. */
    private suspend fun TestScope.logRecord(
        groupUuid: UUID,
        scheduledFor: LocalDateTime,
        observe: Boolean = true,
    ): String {
        val slot = latest(groupUuid).schedule.timeSlots
            .single { it.time == scheduledFor.toLocalTime() }
        val uuid = UUID.randomUUID().toString()
        room.medicationLogDao().insertEntry(
            MedicationLogEntryEntity(
                uuid = uuid,
                category = medicine.category.name,
                medicineUuid = medicine.uuid.toString(),
                applicationType = MedicationApplicationType.ORAL.name,
                doseInstructionKind = "TABLET_FRACTION",
                tabletFractionNumerator = 1,
                tabletFractionDenominator = 1,
                doseVolumeMl = null,
                doseWeightGrams = null,
                equivalentE2Mg = null,
                sourceGroupUuid = groupUuid.toString(),
                scheduleTimeUuid = slot.uuid.toString(),
                appliedAtEpochMillis = scheduledFor.atZone(ZoneId.systemDefault()).toInstant()
                    .toEpochMilli(),
                scheduledForIso = scheduledFor.toString(),
            )
        )
        if (observe) {
            observeRecords()
            advanceUntilIdle()
        }
        return uuid
    }

    private suspend fun observeRecords() {
        entries.value = room.medicationLogDao().getEntries().map { entry ->
            entry.toMedicationLogEntryModel(planMedicines.associateBy { it.uuid.toString() })
        }
    }

    /** The record's medicine and dose are still one of the plan's, so the plan doesn't call it off-plan. */
    private suspend fun assertRecordMatchesAPlanMedication(groupUuid: UUID, recordUuid: String) {
        val record = checkNotNull(room.medicationLogDao().getEntry(recordUuid))
            .toMedicationLogEntryModel(planMedicines.associateBy { it.uuid.toString() })
        val plan = checkNotNull(repository.getGroup(groupUuid))
        assertTrue(
            "Record of ${record.medicineUuid} matches none of the plan's medications " +
                    "${plan.medications.map { it.medicineUuid }}",
            plan.medications.any { medication ->
                MedicationSignature.fromGroupMedication(medication) ==
                        MedicationSignature.fromLogEntry(record)
            },
        )
    }

    /** The record is still on its dose, in the part it was logged on, and of one of its medications. */
    private suspend fun assertRecordOnItsDose(groupUuid: UUID, recordUuid: String) {
        val record = checkNotNull(room.medicationLogDao().getEntry(recordUuid))
            .toMedicationLogEntryModel(planMedicines.associateBy { it.uuid.toString() })
        val timeline = latest(groupUuid).timeline
        val dose = timeline.dosesAt(checkNotNull(record.scheduledFor)).singleOrNull { dose -> timeline.isFor(record, dose) }
        assertTrue("Record at ${record.scheduledFor} is on $dose", dose != null && dose.asksFor(record))
    }
}
