package com.mkx.hrttracker.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.actionParametersOf
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogEntryInput
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.askedText
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.ReminderNotificationManager
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.EntryPointAccessors
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class QuickLogActionCallbackTest {
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk {
        coEvery { rebuildNow() } just Runs
    }
    private val reminderScheduler: MedicationReminderScheduler = mockk(relaxed = true)

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun onAction_showsStockWarningToastAfterSavingWidgetQuickLog() = runTest {
        mockkStatic(EntryPointAccessors::class)
        val context: Context = mockk()
        val appContext: Context = mockk()
        val glanceId: GlanceId = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val logRepository: MedicationLogRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
        val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("1246f246-6e7d-4fac-a16c-0a557dd0c7fd"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val medicine = group.medications.single().medicine!!
        val parameters = actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
        )
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns notificationManager
        every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
        coEvery { medicineStockRepository.projectAllOnce(any()) } returnsMany listOf(
            emptyList(),
            listOf(stockProjection(medicine, MedicineStockState.USER_LOW)),
        )

        QuickLogActionCallback().onAction(context, glanceId, parameters)

        coVerify { logRepository.saveNewEntries(any()) }
        verify { notificationManager.showStockUserLowToast(medicine) }
        verify(exactly = 0) { notificationManager.showDoseReminderLoggedToast(any()) }
        // It finishes only once the log's rebuild, and its warm-up, are done.
        coVerifyOrder {
            logRepository.saveNewEntries(any())
            homeSnapshotRepository.rebuildNow()
        }
    }

    @Test
    fun onAction_finishesWhenTheBudgetRunsOut() = runTest {
        // The log is never cut short, only the wait for its run, which carries
        // on in the app scope.
        coEvery { homeSnapshotRepository.rebuildNow() } coAnswers { awaitCancellation() }
        mockkStatic(EntryPointAccessors::class)
        val context: Context = mockk()
        val appContext: Context = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val logRepository: MedicationLogRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("5b0f3a8e-2c51-4d0b-9a3e-7c6f1d2e8b40"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val parameters = actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
        )
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns mockk(relaxed = true)
        every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns emptyList()

        // The budget on the test's own clock: a slow real second (a GC pause) can't use it up.
        val action = launch { QuickLogActionCallback(testTimeSource).onAction(context, mockk(), parameters) }
        runCurrent()
        advanceTimeBy(7_000L)
        runCurrent()
        coVerify(exactly = 1) { logRepository.saveNewEntries(any()) }
        assertTrue(action.isActive)

        advanceTimeBy(1_100L)
        runCurrent()
        assertTrue(action.isCompleted)
        verify { diagnosticsLogger.warning(TAG, "widget_quick_log_rebuild_timeout") }
    }

    @Test
    fun onAction_hidesMedicationDetailsByUsingStockWarningCountToast() = runTest {
        mockkStatic(EntryPointAccessors::class)
        val context: Context = mockk()
        val appContext: Context = mockk()
        val glanceId: GlanceId = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val logRepository: MedicationLogRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
        val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("87a1f403-79b3-428d-b902-9dc0c89c4902"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val medicine = group.medications.single().medicine!!
        val parameters = actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
        )
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns notificationManager
        every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(
            hideMedicationDetails = true
        )
        coEvery { medicineStockRepository.projectAllOnce(any()) } returnsMany listOf(
            emptyList(),
            listOf(stockProjection(medicine, MedicineStockState.USER_LOW)),
        )

        QuickLogActionCallback().onAction(context, glanceId, parameters)

        coVerify { logRepository.saveNewEntries(any()) }
        verify { notificationManager.showStockUserLowCountToast(1) }
        verify(exactly = 0) { notificationManager.showStockUserLowToast(any()) }
        verify(exactly = 0) { notificationManager.showDoseReminderLoggedToast(any()) }
    }

    @Test
    fun onAction_showsFailureToastAndLogsWhenWidgetQuickLogWriteFails() = runTest {
        mockkStatic(EntryPointAccessors::class)
        mockkStatic("com.mkx.hrttracker.widget.HrtWidgetKt")
        val context: Context = mockk()
        val appContext: Context = mockk()
        val glanceId: GlanceId = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val logRepository: MedicationLogRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
        val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("7f8f2630-bf28-4d6c-994d-35e09bfe895e"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val failure = IllegalStateException("database write failed")
        val parameters = actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
        )
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns notificationManager
        every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } throws failure
        coEvery { updateAllHrtWidgets(appContext) } just Runs

        QuickLogActionCallback().onAction(context, glanceId, parameters)

        verify {
            diagnosticsLogger.warning(
                TAG,
                match { message -> message.startsWith("widget_quick_log_failed") },
                failure,
            )
        }
        coVerify { updateAllHrtWidgets(appContext) }
        // In the app language, as the notification manager's other toasts.
        verify { notificationManager.showQuickLogFailedToast() }
    }

    @Test
    fun onAction_logsForArchivedGroup() = runTest {
        mockkStatic(EntryPointAccessors::class)
        val context: Context = mockk()
        val appContext: Context = mockk()
        val glanceId: GlanceId = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val logRepository: MedicationLogRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
        val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        // Archived group: a record was manually deleted and the user re-logs it from the
        // widget. Quick-log must still write the entry rather than silently no-op.
        val group = medicationGroup(
            uuid = UUID.fromString("b6e0f0a2-3c1d-4f5e-9a7b-1c2d3e4f5a6b"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
            archivedAt = Instant.parse("2026-04-15T00:00:00Z"),
        )
        val medicine = group.medications.single().medicine!!
        val parameters = actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
            ArchivedGroupRowKey to true,
        )
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns notificationManager
        every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
        coEvery { medicineStockRepository.projectAllOnce(any()) } returnsMany listOf(
            emptyList(),
            listOf(stockProjection(medicine, MedicineStockState.USER_LOW)),
        )

        QuickLogActionCallback().onAction(context, glanceId, parameters)

        coVerify { logRepository.saveNewEntries(any()) }
    }

    @Test
    fun onAction_refreshesWithoutLoggingWhenActiveRenderedRowNowResolvesToArchivedGroup() =
        runTest {
            mockkStatic(EntryPointAccessors::class)
            mockkStatic("com.mkx.hrttracker.widget.HrtWidgetKt")
            val context: Context = mockk()
            val appContext: Context = mockk()
            val glanceId: GlanceId = mockk()
            val entryPoint: WidgetEntryPoint = mockk()
            val groupRepository: MedicationGroupRepository = mockk()
            val logRepository: MedicationLogRepository = mockk()
            val medicineStockRepository: MedicineStockRepository = mockk()
            val settingsRepository: SettingsRepository = mockk()
            val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
            val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
            val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
            val group = medicationGroup(
                uuid = UUID.fromString("49ea9a73-73d8-4760-81c9-efca554ef79e"),
                scheduledTime = scheduledAt.toLocalTime(),
                medicationKey = MedicationKey.ESTRADIOL,
                archivedAt = Instant.parse("2026-04-20T00:05:00Z"),
            )
            val medicine = group.medications.single().medicine!!
            val parameters = actionParametersOf(
                GroupUuidKey to group.uuid.toString(),
                ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
                ScheduledAtKey to scheduledAt.toString(),
            )
            every { context.applicationContext } returns appContext
            every {
                EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
            } returns entryPoint
            every { entryPoint.medicationGroupRepository() } returns groupRepository
            every { entryPoint.medicationLogRepository() } returns logRepository
            every { entryPoint.medicineStockRepository() } returns medicineStockRepository
            every { entryPoint.settingsRepository() } returns settingsRepository
            every { entryPoint.reminderNotificationManager() } returns notificationManager
            every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
            coEvery { groupRepository.getGroup(group.uuid) } returns group
            coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
            coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
            coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
            coEvery { medicineStockRepository.projectAllOnce(any()) } returnsMany listOf(
                emptyList(),
                listOf(stockProjection(medicine, MedicineStockState.USER_LOW)),
            )
            coEvery { updateAllHrtWidgets(appContext) } just Runs

            QuickLogActionCallback().onAction(context, glanceId, parameters)

            coVerify { updateAllHrtWidgets(appContext) }
            coVerify(exactly = 0) { logRepository.getScheduledGroupEntriesSince(any()) }
            coVerify(exactly = 0) { logRepository.saveNewEntries(any()) }
        }

    @Test
    fun onAction_whenAnotherWriterLoggedTheDoseFirst_refreshesAsAlreadyLogged() = runTest {
        mockkStatic(EntryPointAccessors::class)
        mockkStatic("com.mkx.hrttracker.widget.HrtWidgetKt")
        val context: Context = mockk()
        val appContext: Context = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val logRepository: MedicationLogRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("c2a4e8b1-5d3f-4a6c-8e9b-0f1d2c3b4a59"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val parameters = actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
        )
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns mockk {
            coEvery { getCurrentSettings() } returns SettingsState()
        }
        every { entryPoint.reminderNotificationManager() } returns notificationManager
        every { entryPoint.diagnosticsLogger() } returns mockk(relaxed = true)
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        // The notification logged the slot between this read and the write.
        coEvery { logRepository.saveNewEntries(any()) } returns emptyList()
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns emptyList()
        coEvery { updateAllHrtWidgets(appContext) } just Runs

        QuickLogActionCallback().onAction(context, mockk(), parameters)

        coVerify { updateAllHrtWidgets(appContext) }
        verify(exactly = 0) { notificationManager.showDoseReminderLoggedToast(any()) }
        verify(exactly = 0) { notificationManager.showQuickLogFailedToast() }
        coVerify(exactly = 0) { homeSnapshotRepository.rebuildNow() }
    }

    @Test
    fun onAction_afterLogging_reconcilesTheDosesReminder() = runTest {
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("3f9a2c6e-1b84-4d07-a5e3-8c2d6f1b9e40"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val logRepository: MedicationLogRepository = mockk()
        val context = givenQuickLogEntryPoint(group, logRepository)
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returnsMany listOf(
            emptyList(),
            listOf(recordFor(group, scheduledAt)),
        )
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }

        QuickLogActionCallback().onAction(context, mockk(), quickLogParameters(group, scheduledAt))

        coVerifyOrder {
            logRepository.saveNewEntries(any())
            reminderScheduler.rescheduleGroup(group.uuid, any())
        }
    }

    @Test
    fun onAction_whenTheDoseWasAlreadyLogged_stillReconcilesItsReminder() = runTest {
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("a7c41e9d-62b3-4f58-9e0a-d3b8f5c2a716"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val logRepository: MedicationLogRepository = mockk()
        val context = givenQuickLogEntryPoint(group, logRepository)
        // Logged in the app or from the notification, which may still be showing.
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns
                listOf(recordFor(group, scheduledAt))

        QuickLogActionCallback().onAction(context, mockk(), quickLogParameters(group, scheduledAt))

        coVerify(exactly = 0) { logRepository.saveNewEntries(any()) }
        coVerify { reminderScheduler.rescheduleGroup(group.uuid, any()) }
    }

    /** A row stands for every item of one medication and amount, and shows their sum, so a tap logs the sum. */
    @Test
    fun onAction_onARowOfTwoEqualItems_logsBoth() = runTest {
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val group = medicationGroup(
            uuid = UUID.fromString("c2b6f0d4-7a19-4e35-8f5c-1d9e3a7b6c28"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        ).let { group -> group.copy(medications = group.medications + group.medications.single().copy(uuid = UUID.randomUUID())) }
        val logRepository: MedicationLogRepository = mockk()
        val context = givenQuickLogEntryPoint(group, logRepository)
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }

        QuickLogActionCallback().onAction(
            context,
            mockk(),
            actionParametersOf(
                GroupUuidKey to group.uuid.toString(),
                ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
                ScheduledAtKey to scheduledAt.toString(),
                MedicationUuidKey to group.medications.first().uuid.toString(),
            ),
        )

        coVerify { logRepository.saveNewEntries(match { entries -> entries.map { it.count } == listOf(2) }) }
    }

    /** A missed dose from before a change is logged as it was, though the plan no longer has its item. */
    @Test
    fun onAction_onADoseFromBeforeAChange_logsWhatItAskedFor() = runTest {
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val before = medicationGroup(
            uuid = UUID.fromString("e7a3c5b1-4d82-4f60-9b17-6c0d2f8e5a94"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val group = before.copy(
            medications = listOf(before.medications.single().copy(uuid = UUID.randomUUID(), count = 3)),
            earlierRevisions = listOf(
                com.mkx.hrttracker.model.medication.PlanRevision(before.schedule, before.medications, scheduledAt.plusHours(3)),
            ),
        )
        val logRepository: MedicationLogRepository = mockk()
        val context = givenQuickLogEntryPoint(group, logRepository)
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }

        QuickLogActionCallback().onAction(
            context,
            mockk(),
            actionParametersOf(
                GroupUuidKey to group.uuid.toString(),
                ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
                ScheduledAtKey to scheduledAt.toString(),
                MedicationUuidKey to before.medications.single().uuid.toString(),
            ),
        )

        coVerify { logRepository.saveNewEntries(match { entries -> entries.map { it.count } == listOf(1) }) }
    }

    /** The widget still shows one tablet, for a moment after the plan went to two: a tap logs neither. */
    @Test
    fun onAction_onADoseChangedSinceTheRowWasDrawn_refreshesWithoutLogging() = runTest {
        val scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0)
        val shown = medicationGroup(
            uuid = UUID.fromString("0b7d9f3a-5e21-4c68-a4d0-7f1e2c3b4a59"),
            scheduledTime = scheduledAt.toLocalTime(),
            medicationKey = MedicationKey.ESTRADIOL,
        )
        val logRepository: MedicationLogRepository = mockk()
        coEvery { logRepository.getScheduledGroupEntriesSince(scheduledAt) } returns emptyList()
        coEvery { logRepository.saveNewEntries(any()) } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
        // A row of one medication, and one of the whole dose.
        for (medicationUuid in listOf(shown.medications.single().uuid.toString(), "")) {
            fun tap() = actionParametersOf(
                GroupUuidKey to shown.uuid.toString(),
                ScheduleTimeUuidKey to shown.schedule.timeSlots.single().uuid.toString(),
                ScheduledAtKey to scheduledAt.toString(),
                MedicationUuidKey to medicationUuid,
                AskedKey to shown.medications.askedText(),
            )
            val changed = shown.copy(medications = shown.medications.map { it.copy(count = 2) })
            QuickLogActionCallback().onAction(givenQuickLogEntryPoint(changed, logRepository), mockk(), tap())
            coVerify(exactly = 0) { logRepository.saveNewEntries(any()) }
            coVerify { updateAllHrtWidgets(any()) }

            QuickLogActionCallback().onAction(givenQuickLogEntryPoint(shown, logRepository), mockk(), tap())
            coVerify(exactly = 1) { logRepository.saveNewEntries(any()) }
            io.mockk.clearMocks(logRepository, answers = false)
        }
    }

    /** Wires the callback's entry point for [group], the reminder schedulers included. */
    private fun givenQuickLogEntryPoint(
        group: MedicationGroup,
        logRepository: MedicationLogRepository,
    ): Context {
        mockkStatic(EntryPointAccessors::class)
        mockkStatic("com.mkx.hrttracker.widget.HrtWidgetKt")
        val context: Context = mockk()
        val appContext: Context = mockk()
        val entryPoint: WidgetEntryPoint = mockk()
        val groupRepository: MedicationGroupRepository = mockk()
        val medicineStockRepository: MedicineStockRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.medicationLogRepository() } returns logRepository
        every { entryPoint.medicineStockRepository() } returns medicineStockRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns mockk(relaxed = true)
        every { entryPoint.medicationReminderScheduler() } returns reminderScheduler
        every { entryPoint.diagnosticsLogger() } returns mockk(relaxed = true)
        every { entryPoint.homeSnapshotRepository() } returns homeSnapshotRepository
        coEvery { groupRepository.getGroup(group.uuid) } returns group
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns emptyList()
        coEvery { updateAllHrtWidgets(appContext) } just Runs
        return context
    }

    private fun quickLogParameters(group: MedicationGroup, scheduledAt: LocalDateTime) =
        actionParametersOf(
            GroupUuidKey to group.uuid.toString(),
            ScheduleTimeUuidKey to group.schedule.timeSlots.single().uuid.toString(),
            ScheduledAtKey to scheduledAt.toString(),
        )

    /** An on-time record of the group's first medication for its dose at [scheduledAt]. */
    private fun recordFor(group: MedicationGroup, scheduledAt: LocalDateTime) =
        group.medications.first().let { medication ->
            testMedicationLogEntry(
                medicine = medication.medicine,
                applicationType = medication.applicationType,
                doseInstruction = medication.doseInstruction,
                sourceGroupUuid = group.uuid,
                appliedAt = testInstant(scheduledAt),
                scheduledFor = scheduledAt,
                scheduleTimeUuid = group.schedule.timeSlots.single().uuid,
            )
        }

    private fun medicationGroup(
        uuid: UUID,
        scheduledTime: LocalTime,
        medicationKey: MedicationKey,
        archivedAt: Instant? = null,
    ): MedicationGroup {
        return MedicationGroup(
            uuid = uuid,
            name = "Morning",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(scheduledTime),
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    medicine = testMedicine(key = medicationKey),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                    count = 1,
                )
            ),
            notificationsEnabled = true,
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
            archivedAt = archivedAt,
        )
    }

    private fun stockProjection(
        medicine: Medicine,
        state: MedicineStockState,
    ): MedicineStockProjection {
        return MedicineStockProjection(
            medicine = medicine,
            dosesPerDayMagnitude = 1.0,
            totalStockUnits = 4.0,
            runway = RunwayProjection.NoSchedule,
            intervalDays = null,
            maxPerAdministration = 1.0,
            state = state,
        )
    }

    // The database failing to open on a tap (getGroup throws) ends as every other quick-log
    // failure does, with the "couldn't log" toast, not as an exception that Glance only logs.
    @Test
    fun onAction_showsTheFailedToast_whenTheGroupReadThrows() = runTest {
        mockkStatic(EntryPointAccessors::class)
        val context: Context = mockk()
        val appContext: Context = mockk()
        val entryPoint: WidgetEntryPoint = mockk(relaxed = true)
        val groupRepository: MedicationGroupRepository = mockk()
        val settingsRepository: SettingsRepository = mockk()
        val notificationManager: ReminderNotificationManager = mockk(relaxed = true)
        val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
        val groupUuid = UUID.fromString("1246f246-6e7d-4fac-a16c-0a557dd0c7fd")
        every { context.applicationContext } returns appContext
        every {
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        } returns entryPoint
        every { entryPoint.medicationGroupRepository() } returns groupRepository
        every { entryPoint.settingsRepository() } returns settingsRepository
        every { entryPoint.reminderNotificationManager() } returns notificationManager
        every { entryPoint.diagnosticsLogger() } returns diagnosticsLogger
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState()
        // As SQLCipher failing to open: the key is unavailable, or the file can't be read.
        coEvery { groupRepository.getGroup(groupUuid) } throws IllegalStateException("database unavailable")

        val thrown = runCatching {
            QuickLogActionCallback().onAction(
                context,
                mockk<GlanceId>(),
                actionParametersOf(
                    GroupUuidKey to groupUuid.toString(),
                    ScheduledAtKey to "2026-04-20T09:00",
                ),
            )
        }.exceptionOrNull()

        assertNull("getGroup's failure left onAction", thrown)
        verify { notificationManager.showQuickLogFailedToast() }
    }

    private companion object {
        private const val TAG = "QuickLogActionCallback"
    }
}
