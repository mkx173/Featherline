package com.mkx.hrttracker.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockMutator
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.toEntity
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.SettingsState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * The removal reminder against real Room, the real repository writes and the real schedule
 * store: after each write the patch sheet, the record editor, the plan editor or a delivery
 * makes, its pass leaves the removal alarm armed for the time it should be, or none.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PatchRemovalReminderTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseHolder: DatabaseHolder = mockk()
    private val gate: HomeSnapshotRepository = mockk()
    private val groupRepository: MedicationGroupRepository = mockk()
    private val settingsRepository: SettingsRepository = mockk()
    private val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
    private lateinit var database: HrtTrackerDatabase
    private lateinit var repository: MedicationLogRepository
    private lateinit var store: ReminderScheduleStore
    private lateinit var scheduler: MedicationReminderScheduler

    private val patch = testMedicine(
        uuid = UUID.fromString("9a7c0000-0000-0000-0000-000000000001"),
        key = MedicationKey.ESTRADIOL_PATCH,
        preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0)),
    )
    private val t0 = Instant.parse("2026-12-01T08:00:00Z")
    private fun h(hours: Long): Instant = t0.plus(Duration.ofHours(hours))
    private var clock = h(1)
    private var settings = SettingsState(remindersEnabled = true)
    private var plan = MedicationGroup(
        uuid = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001"),
        name = "Patches",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 11, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(9, 0)),
        ),
        medications = emptyList(),
        notificationsEnabled = true,
        createdAt = t0,
        updatedAt = t0,
    )
    private val shown = mutableMapOf<UUID, Instant>()

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, HrtTrackerDatabase::class.java)
            .allowMainThreadQueries().build()
        coEvery { databaseHolder.get() } returns database
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        coEvery { databaseHolder.withTransaction<Any?>(any()) } coAnswers {
            database.withTransaction { firstArg<suspend (HrtTrackerDatabase) -> Any?>().invoke(database) }
        }
        coEvery { gate.runHomeDataMutation<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        every { gate.generation } returns MutableStateFlow(1L)
        repository = MedicationLogRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = gate,
            stockMutator = MedicineStockMutator(),
            appScope = CoroutineScope(StandardTestDispatcher()),
        )
        runTest { database.medicineDao().insert(patch.toEntity()) }
        coEvery { groupRepository.getGroups() } answers { listOf(plan) }
        coEvery { groupRepository.getGroup(any()) } answers { plan.takeIf { it.uuid == firstArg() } }
        coEvery { settingsRepository.getCurrentSettings() } answers { settings }
        every { notificationManager.activePatchRemovalReminders() } answers { shown.toMap() }
        every { notificationManager.cancelPatchRemovalNotification(any()) } answers { shown.remove(firstArg()) }
        every { notificationManager.patchRemovalReminderIsCurrent(any(), any(), any()) } returns true
        store = ReminderScheduleStore(
            PreferenceDataStoreFactory.create(
                scope = TestScope(UnconfinedTestDispatcher()),
                produceFile = { tmpFolder.root.resolve("schedule.preferences_pb") },
            )
        )
        scheduler = MedicationReminderScheduler(
            context = context,
            medicationGroupRepository = groupRepository,
            medicationLogRepository = repository,
            settingsRepository = settingsRepository,
            reminderScheduleStore = store,
            reminderNotificationManager = notificationManager,
            homeSnapshotRepository = gate,
            sdkInt = 34,
            instantNow = { clock },
        )
    }

    @After
    fun tearDown() = database.close()

    private suspend fun logPatch(source: UUID? = plan.uuid, wearHours: Double? = 84.0): UUID {
        val before = database.medicationLogDao().getEntries().map { it.uuid }.toSet()
        repository.saveEntry(
            uuid = null,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = source,
            appliedAt = t0,
            patchWearHours = wearHours,
        )
        return UUID.fromString(database.medicationLogDao().getEntries().single { it.uuid !in before }.uuid)
    }

    private suspend fun armed(): Map<UUID, Instant> = store.getPatchRemovalAlarms()

    private fun alarmsSet(): Int = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.size

    @Test
    fun eachWrite_armsOrCancelsTheRemovalAlarm() = runTest {
        val uuid = logPatch()
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(84)), armed())
        assertEquals(1, alarmsSet())

        // Extend, in the record editor.
        repository.saveEntry(
            uuid = uuid,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = plan.uuid,
            appliedAt = t0,
            patchWearHours = 96.0,
        )
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(96)), armed())
        assertEquals(1, alarmsSet())

        // Remove now.
        repository.removePatchNow(uuid, h(2))
        scheduler.rescheduleAll()
        assertEquals(emptyMap<UUID, Instant>(), armed())
        assertEquals(0, alarmsSet())

        // Still wearing it: on again, with no wear time.
        repository.keepWearingPatch(uuid)
        scheduler.rescheduleAll()
        assertEquals(emptyMap<UUID, Instant>(), armed())
        assertEquals(0, alarmsSet())

        // A wear time again, on the worn patch's sheet.
        repository.saveEntry(
            uuid = uuid,
            medicineUuid = patch.uuid,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = plan.uuid,
            appliedAt = t0,
            patchWearHours = 96.0,
        )
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(96)), armed())
    }

    @Test
    fun aDeletedPatch_aMutedPlan_andRemindersOff_cancelIt_andAPlanSaveArmsItAgain() = runTest {
        val uuid = logPatch()
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(84)), armed())

        // The plan's reminders turned off, in the editor: its save reschedules the plan.
        plan = plan.copy(notificationsEnabled = false)
        scheduler.rescheduleGroup(plan.uuid)
        assertEquals(emptyMap<UUID, Instant>(), armed())
        plan = plan.copy(notificationsEnabled = true)
        scheduler.rescheduleGroup(plan.uuid)
        assertEquals(mapOf(uuid to h(84)), armed())

        settings = settings.copy(remindersEnabled = false)
        scheduler.rescheduleAll()
        assertEquals(emptyMap<UUID, Instant>(), armed())
        assertEquals(0, alarmsSet())
        settings = settings.copy(remindersEnabled = true)
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(84)), armed())

        repository.deleteEntries(listOf(uuid))
        scheduler.rescheduleAll()
        assertEquals(emptyMap<UUID, Instant>(), armed())
        assertEquals(0, alarmsSet())
    }

    @Test
    fun aRemovePatchRecordBeforeTheWearTime_endsThePatch_soNoReminderComes() = runTest {
        suspend fun logRemoval(at: Instant): UUID {
            val before = database.medicationLogDao().getEntries().map { it.uuid }.toSet()
            repository.saveEntry(
                uuid = null,
                medicineUuid = null,
                applicationType = MedicationApplicationType.PATCH_OFF,
                doseInstruction = DoseInstruction.Noop,
                sourceGroupUuid = null,
                appliedAt = at,
            )
            return UUID.fromString(database.medicationLogDao().getEntries().single { it.uuid !in before }.uuid)
        }
        val uuid = logPatch()
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(84)), armed())

        // One after the wear time changes nothing.
        val late = logRemoval(h(90))
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(84)), armed())
        repository.deleteEntries(listOf(late))

        // One before it ends the patch. With the alarm still armed (no pass since), its delivery
        // posts nothing; the pass after it arms none.
        logRemoval(h(40))
        clock = h(84).plusSeconds(5)
        deliver(uuid, h(84))
        verify(exactly = 0) { notificationManager.showPatchRemovalNotification(any(), any(), any(), any()) }
        assertEquals(emptyMap<UUID, Instant>(), armed())
        clock = h(41)
        scheduler.rescheduleAll()
        assertEquals(emptyMap<UUID, Instant>(), armed())
    }

    @Test
    fun theDelivery_postsOnce_andAReminderOnScreenGoesWhenThePatchIsRemoved() = runTest {
        val uuid = logPatch(wearHours = 2.0)
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(2)), armed())
        every { notificationManager.showPatchRemovalNotification(any(), any(), any(), any()) } answers {
            shown[firstArg<com.mkx.hrttracker.model.medication.MedicationLogEntry>().uuid] = h(2)
        }

        clock = h(2).plusSeconds(5)
        repeat(2) { deliver(uuid, h(2)) } // the alarm comes twice: one posts
        verify(exactly = 1) { notificationManager.showPatchRemovalNotification(any(), any(), any(), silent = false) }
        assertEquals(emptyMap<UUID, Instant>(), armed())
        assertEquals(setOf(uuid), shown.keys)

        // A pass keeps it while the removal stands, and takes it down once removed.
        scheduler.rescheduleAll()
        assertEquals(setOf(uuid), shown.keys)
        verify(exactly = 0) { notificationManager.showPatchRemovalNotification(any(), any(), any(), silent = true) }
        // Its plan renamed, or the phone's zone changed: it no longer reads as it would now, so
        // the next pass reposts it silently.
        every { notificationManager.patchRemovalReminderIsCurrent(any(), any(), any()) } returns false
        scheduler.rescheduleAll()
        verify(exactly = 1) { notificationManager.showPatchRemovalNotification(any(), any(), any(), silent = true) }
        repository.removePatchNow(uuid, clock)
        scheduler.rescheduleAll()
        assertEquals(emptySet<UUID>(), shown.keys)
    }

    @Test
    fun aPatchLoggedWithNoPlan_isArmedAndPosted_byTheMainSwitchAlone() = runTest {
        val uuid = logPatch(source = null, wearHours = 2.0)
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(2)), armed())

        settings = settings.copy(remindersEnabled = false)
        scheduler.rescheduleAll()
        assertEquals(emptyMap<UUID, Instant>(), armed())
        settings = settings.copy(remindersEnabled = true)
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(2)), armed())

        clock = h(2).plusSeconds(5)
        deliver(uuid, h(2))
        verify(exactly = 1) { notificationManager.showPatchRemovalNotification(any(), null, any(), silent = false) }
        assertEquals(emptyMap<UUID, Instant>(), armed())
    }

    @Test
    fun aMissedRemovalAlarm_isArmedAgainByTheNextPass_andPostsOnlyWithinTheHour() = runTest {
        val uuid = logPatch(wearHours = 2.0)
        scheduler.rescheduleAll()

        // The phone was off at the removal time; boot's pass arms it again, to fire at once.
        clock = h(2).plusSeconds(30 * 60)
        scheduler.rescheduleAll()
        assertEquals(mapOf(uuid to h(2)), armed())
        deliver(uuid, h(2))
        verify(exactly = 1) { notificationManager.showPatchRemovalNotification(any(), any(), any(), any()) }
        assertEquals(emptyMap<UUID, Instant>(), armed())

        val stale = logPatch(wearHours = 4.0)
        scheduler.rescheduleAll()
        clock = h(5).plusSeconds(1)
        scheduler.rescheduleAll()
        deliver(stale, h(4))
        verify(exactly = 1) { notificationManager.showPatchRemovalNotification(any(), any(), any(), any()) }
        assertEquals(emptyMap<UUID, Instant>(), armed())
    }

    private suspend fun deliver(uuid: UUID, alertAt: Instant) {
        val finished = CompletableDeferred<Unit>()
        val pendingResult: BroadcastReceiver.PendingResult = mockk {
            every { finish() } answers { finished.complete(Unit) }
        }
        val scope = CoroutineScope(Dispatchers.Default)
        handlePatchRemovalReminder(
            recordUuid = uuid,
            alertAt = alertAt,
            clock = { clock },
            appScope = scope,
            settingsRepository = settingsRepository,
            medicationGroupRepository = groupRepository,
            medicationLogRepository = repository,
            medicationReminderScheduler = scheduler,
            reminderNotificationManager = notificationManager,
            diagnosticsLogger = mockk(relaxed = true),
            pendingResult = pendingResult,
        )
        withContext(Dispatchers.Default) { withTimeout(10_000) { finished.await() } }
    }
}
