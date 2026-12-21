package com.mkx.hrttracker.reminder

import android.content.Context
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderCapabilityReconcilerTest {
    private val context: Context = mockk()
    private val settingsRepository: SettingsRepository = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk()
    private val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
    private val appScope = CoroutineScope(UnconfinedTestDispatcher())

    @Before
    fun setUp() {
        mockkStatic("com.mkx.hrttracker.reminder.NotificationPermissionsKt")
        coEvery { medicationReminderScheduler.rescheduleAll(any(), any()) } just Runs
        every { medicationReminderScheduler.deliveryHealth } returns MutableStateFlow(ReminderDeliveryHealth())
        coEvery { settingsRepository.turnRemindersOffUnless(any()) } returns true
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun seedsInitialStateFromCurrentCapabilities() {
        givenCapabilities(notification = false, exactAlarm = false)

        val reconciler = createReconciler()

        assertEquals(
            ReminderCapabilityState(hasNotificationAccess = false, hasExactAlarmAccess = false),
            reconciler.state.value,
        )
    }

    @Test
    fun reconcile_publishesCurrentCapabilityState() = runTest {
        givenCapabilities(notification = true, exactAlarm = true)
        val reconciler = createReconciler()
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        givenCapabilities(notification = false, exactAlarm = true)
        reconciler.reconcile()

        assertEquals(
            ReminderCapabilityState(hasNotificationAccess = false, hasExactAlarmAccess = true),
            reconciler.state.value,
        )
    }

    @Test
    fun reconcile_disablesMasterRemindersWhenNotificationAccessLost() = runTest {
        givenCapabilities(notification = false, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        reconciler.reconcile()

        coVerify(exactly = 1) { settingsRepository.turnRemindersOffUnless(any()) }
    }

    @Test
    fun reconcile_doesNotDisableMasterRemindersWhenAlreadyDisabled() = runTest {
        givenCapabilities(notification = false, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = false)

        val reconciler = createReconciler()
        reconciler.reconcile()

        coVerify(exactly = 0) { settingsRepository.turnRemindersOffUnless(any()) }
    }

    @Test
    fun reconcile_doesNotAutoEnableRemindersWhenAccessReturns() = runTest {
        givenCapabilities(notification = true, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = false)

        val reconciler = createReconciler()
        reconciler.reconcile()

        coVerify(exactly = 0) { settingsRepository.turnRemindersOffUnless(any()) }
    }

    @Test
    fun reconcile_reschedulesOnFirstRunEvenWhenCapabilityMatchesSeed() = runTest {
        // The first reconcile of a process always applies once, so a fresh
        // process self-heals even if capability matches the construction seed.
        givenCapabilities(notification = true, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        reconciler.reconcile()

        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any(), any()) }
    }

    @Test
    fun reconcile_skipsAllWorkWhenCapabilityUnchangedSinceLastReconcile() = runTest {
        // Resume fires this on every foreground; once a snapshot has been
        // applied, an unchanged repeat must do no AlarmManager or DataStore work.
        givenCapabilities(notification = false, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        reconciler.reconcile()
        reconciler.reconcile()

        coVerify(exactly = 1) { settingsRepository.getCurrentSettings() }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any(), any()) }
    }

    @Test
    fun reconcile_reschedulesAgainWhenCapabilityChanges() = runTest {
        givenCapabilities(notification = true, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        reconciler.reconcile()

        givenCapabilities(notification = true, exactAlarm = false)
        reconciler.reconcile()

        coVerify(exactly = 2) { medicationReminderScheduler.rescheduleAll(any(), any()) }
    }

    @Test
    fun reconcile_forceReschedulesEvenWhenCapabilityUnchanged() = runTest {
        // The boot / time-change receiver path forces a reschedule because those
        // events invalidate the scheduled alarms without flipping capability.
        givenCapabilities(notification = true, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        reconciler.reconcile()
        reconciler.reconcile(forceReschedule = true)

        coVerify(exactly = 2) { medicationReminderScheduler.rescheduleAll(any(), any()) }
    }

    @Test
    fun reconcile_persistsRemindersDisabledBeforeRescheduling() = runTest {
        givenCapabilities(notification = false, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        reconciler.reconcile()

        coVerifyOrder {
            settingsRepository.turnRemindersOffUnless(any())
            medicationReminderScheduler.rescheduleAll(any(), any())
        }
    }

    // B11: a restore's reconcile turns a restored switch off on a phone without access.
    @Test
    fun aRestoresReconcile_turnsRemindersOffWithoutAccess_andRepostsWhatIsShown() = runTest {
        givenCapabilities(notification = false, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)
        val reconciler = createReconciler()
        reconciler.reconcile()

        reconciler.reconcile(reason = "backup_restore", forceReschedule = true, repostShown = true)

        coVerifyOrder {
            settingsRepository.turnRemindersOffUnless(any())
            medicationReminderScheduler.rescheduleAll(any(), repostShown = false)
            settingsRepository.turnRemindersOffUnless(any())
            medicationReminderScheduler.rescheduleAll(any(), repostShown = true)
        }
    }

    @Test
    fun reconcile_publishesExactAlarmAccessChange() = runTest {
        givenCapabilities(notification = true, exactAlarm = true)
        coEvery { settingsRepository.getCurrentSettings() } returns SettingsState(remindersEnabled = true)

        val reconciler = createReconciler()
        assertTrue(reconciler.state.value.hasExactAlarmAccess)

        givenCapabilities(notification = true, exactAlarm = false)
        reconciler.reconcile()

        assertFalse(reconciler.state.value.hasExactAlarmAccess)
        assertTrue(reconciler.state.value.hasNotificationAccess)
    }

    private fun givenCapabilities(notification: Boolean, exactAlarm: Boolean) {
        io.mockk.every { canPostNotifications(context) } returns notification
        io.mockk.every { canScheduleExactAlarms(context) } returns exactAlarm
    }

    private fun createReconciler(): ReminderCapabilityReconciler {
        return ReminderCapabilityReconciler(
            context = context,
            appScope = appScope,
            settingsRepository = settingsRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            diagnosticsLogger = diagnosticsLogger,
        )
    }
}
