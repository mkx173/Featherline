package com.mkx.hrttracker.reminder

import com.mkx.hrttracker.data.backup.isDailyRunLate
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.mkx.hrttracker.data.backup.ScheduledBackupStore
import com.mkx.hrttracker.data.backup.isDailyWorkStalled
import com.mkx.hrttracker.data.backup.showsBackupCheck
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** When the "Check permissions" line shows: Dose reminders' and Back up automatically's. */
class ReminderDeliveryRulesTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val boot = Instant.parse("2026-12-01T00:00:00Z")
    private val nine = Instant.parse("2026-12-01T09:00:00Z")
    private fun minutes(n: Long) = Duration.ofMinutes(n)

    @Test
    fun delivery_lateFails_andALaterOnTimeOneClears() {
        val late = ReminderDeliveryHealth().afterDelivery(nine, nine + minutes(15), boot)
        assertTrue(late.hasFailed)
        // An earlier alert delivered on time is older news: the late one stands.
        assertTrue(late.afterDelivery(nine - minutes(60), nine - minutes(50), boot).hasFailed)
        val later = nine + minutes(60 * 12)
        assertFalse(late.afterDelivery(later, later + minutes(14), boot).hasFailed)
        // The phone was off at its time: says nothing.
        assertFalse(ReminderDeliveryHealth().afterDelivery(boot - minutes(1), nine, boot).hasFailed)
    }

    @Test
    fun start_missedAfterBootFails_beforeBootOrNotYetLateDoesNot() {
        val start = { armed: Instant, now: Instant ->
            ReminderDeliveryHealth().afterStart(true, listOf(armed), now, boot)
        }
        assertTrue(start(nine, nine + minutes(15)).hasFailed)
        assertFalse(start(nine, nine + minutes(14)).hasFailed)
        assertFalse(start(boot - minutes(1), nine).hasFailed)
    }

    @Test
    fun missed_failsOnce_andAnOnTimeDeliveryAfterItClears() {
        // A force stop wiped the 09:00 alarm; the store still has it armed at the next start.
        val now = nine + minutes(30)
        val failed = ReminderDeliveryHealth().afterStart(true, listOf(nine), now, boot)
        assertTrue(failed.hasFailed)
        val cleared = failed.afterDelivery(nine + minutes(60), nine + minutes(61), boot)
        assertFalse(cleared.hasFailed)
        // The same alert read again at the next start doesn't bring it back.
        assertFalse(cleared.afterStart(true, listOf(nine), now + minutes(120), boot).hasFailed)
    }

    @Test
    fun start_aTimeAfterNow_countsAsNow() {
        // The clock was moved back: a failure stored days ahead doesn't pin the line until then.
        val stuck = ReminderDeliveryHealth(failedAt = nine + minutes(5 * 24 * 60), okAt = nine - minutes(60))
        val started = stuck.afterStart(true, emptyList(), nine, boot)
        assertEquals(nine, started.failedAt)
        // Turning reminders off clears it, and so does a delivery on time after now.
        assertFalse(stuck.afterStart(false, emptyList(), nine, boot).hasFailed)
        assertFalse(started.afterDelivery(nine + minutes(60), nine + minutes(61), boot).hasFailed)
    }

    @Test
    fun switchOff_clears_andTheLineShowsOnlyWhileOn() {
        val failed = ReminderDeliveryHealth().failed(nine)
        assertEquals(ReminderCheck.FAILED, reminderCheck(remindersOn = true, hasExactAlarmAccess = true, health = failed))
        assertEquals(ReminderCheck.NONE, reminderCheck(remindersOn = false, hasExactAlarmAccess = false, health = failed))
        // A start with reminders off clears, so a miss from then doesn't show once they are on.
        val off = failed.afterStart(false, listOf(nine + minutes(1)), nine + minutes(30), boot)
        assertEquals(ReminderCheck.NONE, reminderCheck(remindersOn = true, hasExactAlarmAccess = true, health = off))
    }

    @Test
    fun exactAlarm_comesFirst_andDontRemindHidesOnlyIt() {
        val failed = ReminderDeliveryHealth().failed(nine)
        assertEquals(ReminderCheck.EXACT_ALARM, reminderCheck(true, hasExactAlarmAccess = false, health = failed))
        val hidden = failed.copy(exactAlarmLineHidden = true)
        assertEquals(ReminderCheck.FAILED, reminderCheck(true, hasExactAlarmAccess = false, health = hidden))
        assertEquals(ReminderCheck.NONE, reminderCheck(true, hasExactAlarmAccess = false, health = hidden.ok(nine + minutes(1))))
    }

    @Test
    fun backup_stalledAfter36HoursFromTheLaterOfLastRunAndTurnedOn() {
        val ran = nine
        assertFalse(isDailyWorkStalled(true, ran, null, ran + minutes(36 * 60 - 1)))
        assertTrue(isDailyWorkStalled(true, ran, null, ran + minutes(36 * 60)))
        // Turned on since the last run: counts from then.
        assertFalse(isDailyWorkStalled(true, ran, ran + minutes(60), ran + minutes(36 * 60)))
        assertFalse(isDailyWorkStalled(false, ran, null, ran + minutes(48 * 60)))
    }

    @Test
    fun backup_aRunAfter36HoursIsLate_theFirstRunNever() {
        val ran = nine
        // Held by a freezer and run when the app opened: late, so the line stays.
        assertTrue(isDailyRunLate(true, ran, null, ran + minutes(37 * 60)))
        assertFalse(isDailyRunLate(true, ran, null, ran + minutes(24 * 60)))
        // No run before (a first run, or the first start after an update): never late.
        assertFalse(isDailyRunLate(true, null, ran - minutes(48 * 60), ran))
    }

    @Test
    fun dismiss_clearsTheFailureUntilANewerOne_andDontRemindHidesItForGood() {
        val dismissed = ReminderDeliveryHealth().failed(nine).ok(nine + minutes(5))
        assertEquals(ReminderCheck.NONE, reminderCheck(true, hasExactAlarmAccess = true, health = dismissed))
        assertEquals(ReminderCheck.FAILED, reminderCheck(true, true, dismissed.failed(nine + minutes(60))))
        val hidden = dismissed.copy(failureLineHidden = true).failed(nine + minutes(60))
        assertEquals(ReminderCheck.NONE, reminderCheck(true, true, hidden))
        // It hides failures only: the exact-alarm cause still shows.
        assertEquals(ReminderCheck.EXACT_ALARM, reminderCheck(true, false, hidden))
    }

    @Test
    fun backup_dismissHidesTheStallAndItsLateRun_untilANewOne() {
        val ran = nine
        val stalled = ran + minutes(40 * 60)
        val dismissedAt = ran + minutes(38 * 60)
        val shows = { ranAt: Instant, late: Boolean, dismissed: Instant?, hidden: Boolean, now: Instant ->
            showsBackupCheck(true, ranAt, null, late, dismissed, hidden, now)
        }
        assertTrue(shows(ran, false, null, false, stalled))
        assertFalse(shows(ran, false, dismissedAt, false, stalled))
        // The run that ends the dismissed stall isn't late; one that ends a stall begun after is.
        assertFalse(isDailyRunLate(true, ran, null, stalled, checkDismissedAt = dismissedAt))
        assertTrue(isDailyRunLate(true, ran, null, stalled, checkDismissedAt = ran + minutes(30 * 60)))
        // A run after the dismissal, then 36 h without one: a new stall.
        val nextRun = ran + minutes(41 * 60)
        assertTrue(shows(nextRun, false, dismissedAt, false, nextRun + minutes(36 * 60)))
        assertTrue(shows(nextRun, true, dismissedAt, false, nextRun))
        // Don't remind me again: neither a stall nor a late run shows.
        assertFalse(shows(nextRun, true, dismissedAt, true, nextRun + minutes(36 * 60)))
    }

    @Test
    fun backup_turningOffClearsTheDismissal_butNotDontRemind() = runTest(dispatcher) {
        val store = ScheduledBackupStore(
            PreferenceDataStoreFactory.create(
                scope = TestScope(dispatcher),
                produceFile = { tmpFolder.root.resolve("backup.preferences_pb") },
            )
        )
        store.setFolder("content://folder", nine)
        store.dismissCheck(nine + minutes(1), forever = true)
        assertEquals(nine + minutes(1), store.current().checkDismissedAt)
        store.setFolder(null)
        assertNull(store.current().checkDismissedAt)
        assertTrue(store.current().failureLineHidden)
    }

    @Test
    fun backup_aClockMovedBack_pullsAFutureDismissalAndOnSinceBackToNow() = runTest(dispatcher) {
        val store = ScheduledBackupStore(
            PreferenceDataStoreFactory.create(
                scope = TestScope(dispatcher),
                produceFile = { tmpFolder.root.resolve("backup.preferences_pb") },
            )
        )
        val ahead = nine + minutes(3 * 24 * 60)
        store.setFolder("content://folder", ahead)
        store.dismissCheck(ahead)
        store.pullTimesBackAtAppStart { nine }
        assertEquals(nine, store.current().onSince)
        assertEquals(nine, store.current().checkDismissedAt)
        // The first start that watches the daily run starts its time.
        assertEquals(nine, store.current().dailyWorkRanAt)
        // A stall that begins after the clock came back shows, not days later.
        val ranAt = nine + minutes(1)
        assertTrue(showsBackupCheck(true, ranAt, nine, false, nine, false, ranAt + minutes(37 * 60)))
        // Times not ahead stay.
        store.pullTimesBackAtAppStart { nine + minutes(60) }
        assertEquals(nine, store.current().checkDismissedAt)
        assertEquals(nine, store.current().dailyWorkRanAt)
    }

    @Test
    fun backup_appStart_neverClearsALateRun() = runTest(dispatcher) {
        val store = ScheduledBackupStore(
            PreferenceDataStoreFactory.create(
                scope = TestScope(dispatcher),
                produceFile = { tmpFolder.root.resolve("backup.preferences_pb") },
            )
        )
        store.setFolder("content://folder", nine)
        store.recordDailyWorkRun(nine)
        // Held by a phone that freezes the app, then released when it opens.
        val late = nine + minutes(40 * 60)
        store.recordDailyWorkRun(late)
        assertTrue(store.current().dailyWorkLate)
        // App start just after that run: nothing changes.
        store.pullTimesBackAtAppStart { late + Duration.ofMillis(10) }
        assertEquals(late, store.current().dailyWorkRanAt)
        assertTrue(store.current().dailyWorkLate)
        // The run is after the clock (moved back): its time is pulled back, and it stays late.
        val back = late - Duration.ofMillis(20)
        store.pullTimesBackAtAppStart { back }
        assertEquals(back, store.current().dailyWorkRanAt)
        assertTrue(store.current().dailyWorkLate)
    }

    @Test
    fun home_remindersFirst_thenBackup_neverExactAlarmsAlone() {
        val failed = ReminderDeliveryHealth().failed(nine)
        assertEquals(HomeCheck.REMINDERS, homeCheck(remindersOn = true, health = failed, backupCheckShows = true))
        assertEquals(HomeCheck.BACKUP, homeCheck(remindersOn = false, health = failed, backupCheckShows = true))
        assertEquals(HomeCheck.BACKUP, homeCheck(true, failed.ok(nine + minutes(1)), backupCheckShows = true))
        assertEquals(HomeCheck.NONE, homeCheck(true, failed.copy(failureLineHidden = true), backupCheckShows = false))
        // Exact alarms off says nothing here: a healthy, on reminder shows no line.
        assertEquals(HomeCheck.NONE, homeCheck(true, ReminderDeliveryHealth(), backupCheckShows = false))
    }
}
