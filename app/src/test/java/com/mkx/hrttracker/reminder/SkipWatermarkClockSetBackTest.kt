package com.mkx.hrttracker.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

/** A Skip tapped while the phone's clock was ahead, on the real schedule store. */
@OptIn(ExperimentalCoroutinesApi::class)
class SkipWatermarkClockSetBackTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()

    private val context: Context = mockk()
    private val alarmManager: AlarmManager = mockk(relaxed = true)
    private val groupRepository: MedicationGroupRepository = mockk()
    private val logRepository: MedicationLogRepository = mockk()
    private val settingsRepository: SettingsRepository = mockk()
    private val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk {
        every { generation } returns MutableStateFlow(1L)
    }
    private val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)

    private val group = MedicationGroup(
        uuid = UUID.fromString("5b0e4c1a-7d21-4f3b-9a55-0c1d2e3f4a5b"),
        name = "Daily",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(9, 0)),
        ),
        medications = listOf(
            testMedicationGroupMedication(
                uuid = UUID.fromString("aa111111-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
                medicine = testMedicine(
                    uuid = UUID.fromString("11111111-1111-1111-1111-111111111111"),
                    key = MedicationKey.ESTRADIOL,
                ),
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
            )
        ),
        notificationsEnabled = true,
        createdAt = Instant.parse("2026-04-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
    )

    @Before
    fun setUp() {
        mockkStatic(PendingIntent::class)
        mockkStatic(Uri::class)
        every { PendingIntent.getBroadcast(any(), any(), any(), any<Int>()) } returns mockk(relaxed = true)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        every { context.getSystemService(AlarmManager::class.java) } returns alarmManager
        every { context.packageName } returns "com.mkx.hrttracker.test"
        every { alarmManager.canScheduleExactAlarms() } returns true
        every { notificationManager.activeDoseReminders() } returns emptyMap()
        every { notificationManager.activePatchRemovalReminders() } returns emptyMap()
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)
        coEvery { groupRepository.getGroups() } returns listOf(group)
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(any()) } returns emptyList()
        coEvery { logRepository.getPatchesWithWearTime() } returns emptyList()
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun aSkipMadeWhileTheClockWasAhead_silencesNoDoseOnceTheClockIsRight() = runTest(dispatcher) {
        val store = ReminderScheduleStore(
            PreferenceDataStoreFactory.create(
                scope = TestScope(dispatcher),
                produceFile = { tmpFolder.root.resolve("schedule.preferences_pb") },
            )
        )
        // The phone's clock is ten days ahead: April 30's 09:00 reminder comes, and you tap Skip.
        var clock = testInstant(LocalDateTime.of(2026, 4, 30, 9, 5))
        val scheduler = MedicationReminderScheduler(
            context = context,
            medicationGroupRepository = groupRepository,
            medicationLogRepository = logRepository,
            settingsRepository = settingsRepository,
            reminderScheduleStore = store,
            reminderNotificationManager = notificationManager,
            homeSnapshotRepository = homeSnapshotRepository,
            diagnosticsLogger = diagnosticsLogger,
            sdkInt = Build.VERSION_CODES.S,
            instantNow = { clock },
        )
        scheduler.skipThrough(group.uuid, doseAt = LocalDateTime.of(2026, 4, 30, 9, 0))

        // The clock is put right, and TIME_SET runs the forced pass.
        clock = testInstant(LocalDateTime.of(2026, 4, 20, 8, 0))
        scheduler.rescheduleAll()

        // Today it is armed for May 1 09:00: ten days of doses, never skipped, don't ring.
        assertEquals(
            mapOf<UUID, Instant?>(group.uuid to testInstant(LocalDateTime.of(2026, 4, 20, 9, 0))),
            store.getScheduledReminders(),
        )
    }
}
