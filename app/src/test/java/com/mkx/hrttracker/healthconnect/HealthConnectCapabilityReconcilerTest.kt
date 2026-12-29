package com.mkx.hrttracker.healthconnect

import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.settings.SettingsState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HealthConnectCapabilityReconcilerTest {
    private val hc = FakeHealthConnectManager()
    private val coordinator: WeightSyncCoordinator = mockk(relaxed = true)
    private val settingsRepository: SettingsRepository = mockk()
    private val clock: Clock = mockk()
    private var syncEnabled = true
    private var now = Instant.parse("2026-10-16T09:00:00Z")

    init {
        coEvery { settingsRepository.getCurrentSettings() } answers {
            SettingsState(healthConnectWeightSyncEnabled = syncEnabled)
        }
        coEvery { settingsRepository.setHealthConnectWeightSyncEnabled(any()) } answers {
            syncEnabled = firstArg()
        }
        coEvery { coordinator.disable() } answers { syncEnabled = false }
        every { clock.instant() } answers { now }
    }

    private fun TestScope.reconciler() =
        HealthConnectCapabilityReconciler(this, hc, coordinator, settingsRepository, clock)

    @Test
    fun resumesSyncAtMostOnceAMinute_andWhenAsked() = runTest {
        val reconciler = reconciler()

        // App start, then more resumes within the minute.
        reconciler.requestReconcile("resume")
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }

        reconciler.requestReconcile("weight_sync_now", sync = true)
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), now) }

        now += Duration.ofMinutes(1)
        reconciler.requestReconcile("resume")
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }
        coVerify(exactly = 3) { coordinator.sync(any(), any()) }
    }

    @Test
    fun backwardClockCorrection_expiresTheGuardAndStartsANewInterval() = runTest {
        val reconciler = reconciler()
        reconciler.requestReconcile("resume")
        advanceUntilIdle()

        now -= Duration.ofHours(1)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), any()) }

        now += Duration.ofSeconds(59)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), any()) }

        now += Duration.ofSeconds(1)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 3) { coordinator.sync(any(), any()) }
    }

    @Test
    fun syncOff_doesNotSyncOrConsumeTodaysSync_andTurningOnSyncsOnce() = runTest {
        val reconciler = reconciler()
        syncEnabled = false

        // Access is already granted, but sync is off: resume mustn't sync or
        // arm the burst guard.
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }

        // A permission grant returns to MainActivity (resume) and calls
        // onEnable (weight_sync_enabled): only one sync runs.
        reconciler.enableSync()
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }

        // Turned off and back on within the minute: disables through the coordinator
        // and syncs again.
        reconciler.disableSync()
        coVerify(exactly = 1) { coordinator.disable() }
        reconciler.enableSync()
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), now) }
    }

    @Test
    fun enableSync_clearsTheLastResultBeforeTheFlag_andSyncsItBack() = runTest {
        // Off, with a problem a restore that turned sync off left.
        syncEnabled = false
        val reconciler = reconciler()

        reconciler.enableSync()
        advanceUntilIdle()

        coVerifyOrder {
            coordinator.clearSyncResult()
            settingsRepository.setHealthConnectWeightSyncEnabled(true)
            coordinator.sync(any(), now)
        }

        // Already on and synced this minute: what it cleared is still synced back.
        reconciler.enableSync()
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), now) }
    }

    @Test
    fun syncPending_untilASyncFinishes_andAgainOnceSyncIsTurnedOn() = runTest {
        val reconciler = reconciler()
        assertTrue(reconciler.state.value.syncPending)

        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(reconciler.state.value.syncPending)
        // A resume within the minute doesn't sync, and the last one still stands.
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(reconciler.state.value.syncPending)

        // Turning sync on keeps the weight's date, so only this says a sync is due.
        val readGate = CompletableDeferred<Unit>()
        coEvery { coordinator.sync(any(), any()) } coAnswers { readGate.await() }
        // It returns with its reconcile's result, so it runs beside the checks.
        launch { reconciler.enableSync() }
        runCurrent()
        assertTrue(reconciler.state.value.syncPending)
        readGate.complete(Unit)
        advanceUntilIdle()
        assertFalse(reconciler.state.value.syncPending)
    }

    @Test
    fun aForcedSyncThatThrowsInsideTheMinute_readsFailed_andIsRetriedOnTheNextResume() = runTest {
        val reconciler = reconciler()
        reconciler.requestReconcile("resume")
        advanceUntilIdle()

        // Sync now, or the sync after a unit switch, a few seconds later.
        coEvery { coordinator.sync(any(), any()) } throws IllegalStateException("hc ipc")
        now += Duration.ofSeconds(10)
        reconciler.requestReconcile("weight_sync_now", sync = true)
        advanceUntilIdle()
        assertTrue(reconciler.state.value.syncFailed)

        // A resume inside the minute retries it, rather than reading "Synced".
        coEvery { coordinator.sync(any(), any()) } returns Unit
        now += Duration.ofSeconds(10)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }
        assertFalse(reconciler.state.value.syncFailed)
        assertFalse(reconciler.state.value.syncPending)

        // A sync that worked still arms the guard.
        now += Duration.ofSeconds(10)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 3) { coordinator.sync(any(), any()) }
    }

    @Test
    fun syncTurnedOffWithoutDisable_publishesPending_soARestoreThatTurnsItBackOnReadsSyncing() = runTest {
        val reconciler = reconciler()
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(reconciler.state.value.syncPending)

        // A restore writes the flag directly, not through disableSync().
        syncEnabled = false
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        // Published now, so the state the sheet reads once a later restore turns
        // the flag back on, before its own reconcile lands, says a sync is due.
        assertTrue(reconciler.state.value.syncPending)
    }

    @Test
    fun offThenOnWhileReconciling_finishesEnabledAndSyncsAgain() = runTest {
        val reconciler = reconciler()
        val readGate = CompletableDeferred<Unit>()
        coEvery { coordinator.sync(any(), any()) } coAnswers { readGate.await() }
        reconciler.requestReconcile("resume")
        runCurrent()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }

        // Both toggles must queue behind the in-flight reconcile, in order.
        launch { reconciler.disableSync() }
        runCurrent()
        launch { reconciler.enableSync() }
        runCurrent()
        coVerify(exactly = 0) { settingsRepository.setHealthConnectWeightSyncEnabled(any()) }

        readGate.complete(Unit)
        advanceUntilIdle()

        assertTrue(syncEnabled)
        coVerify(exactly = 1) { coordinator.disable() }
        coVerify(exactly = 2) { coordinator.sync(any(), now) }
    }

    @Test
    fun enableBehindASlowReconcile_readsOnFromTheCall_andIsCanceledAtTheLimit() = runTest {
        val reconciler = reconciler()
        syncEnabled = false
        // Health Connect is slow to answer the access check, which holds the lock.
        val accessGate = CompletableDeferred<Unit>()
        hc.accessGate = accessGate
        reconciler.requestReconcile("resume")
        runCurrent()

        val enabled = async { reconciler.enableSync() }
        runCurrent()
        // Read-only before the flag: a weight typed now would be replaced by the sync.
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled = false))
        coVerify(exactly = 0) { settingsRepository.setHealthConnectWeightSyncEnabled(any()) }

        advanceTimeBy(10_001)
        assertFalse(enabled.await())
        assertFalse(reconciler.state.value.isSyncOn(syncEnabled = false))

        // The slow answer comes: nothing was left queued to turn sync on.
        accessGate.complete(Unit)
        advanceUntilIdle()
        assertFalse(syncEnabled)
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
    }

    @Test
    fun enableBehindAReconcileThatAnswersInTime_turnsSyncOn() = runTest {
        val reconciler = reconciler()
        syncEnabled = false
        val accessGate = CompletableDeferred<Unit>()
        hc.accessGate = accessGate
        reconciler.requestReconcile("resume")
        runCurrent()

        val enabled = async { reconciler.enableSync() }
        advanceTimeBy(3_000)
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled = false))
        accessGate.complete(Unit)
        advanceUntilIdle()

        assertTrue(enabled.await())
        assertTrue(syncEnabled)
        assertFalse(reconciler.state.value.enabling)
        coVerify(exactly = 1) { coordinator.sync(any(), now) }
    }

    @Test
    fun enableWhoseOwnCheckIsSlow_isCanceledAtTheLimit_andSyncIsOff() = runTest {
        val reconciler = reconciler()
        syncEnabled = false
        // The lock is free: the flag goes on, then Health Connect doesn't answer.
        val accessGate = CompletableDeferred<Unit>()
        hc.accessGate = accessGate

        val enabled = async { reconciler.enableSync() }
        advanceTimeBy(9_999)
        assertTrue(syncEnabled)
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled))

        advanceTimeBy(2)
        assertFalse(enabled.await())
        assertFalse(syncEnabled)
        assertFalse(reconciler.state.value.isSyncOn(syncEnabled))

        // The late answer has no one waiting, and the next reconcile finds sync off.
        accessGate.complete(Unit)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
    }

    @Test
    fun enableCanceledAtTheLimit_leavesNoSyncToAResumeQueuedBehindIt() = runTest {
        val reconciler = reconciler()
        syncEnabled = false
        // The check answers in time, the read doesn't.
        val readGate = CompletableDeferred<Unit>()
        coEvery { coordinator.sync(any(), any()) } coAnswers { readGate.await() }

        val enabled = async { reconciler.enableSync() }
        runCurrent()
        // On the way back from the permission screen.
        reconciler.requestReconcile("resume")
        advanceTimeBy(10_001)
        readGate.complete(Unit)
        advanceUntilIdle()

        assertFalse(enabled.await())
        assertFalse(syncEnabled)
        coVerify(exactly = 1) { coordinator.sync("weight_sync_enabled", any()) }
        coVerify(exactly = 1) { coordinator.sync(any(), any()) }
    }

    @Test
    fun enableWhoseCallerLeaves_stillGoesOffAtTheLimit() = runTest {
        val reconciler = reconciler()
        syncEnabled = false
        val accessGate = CompletableDeferred<Unit>()
        hc.accessGate = accessGate

        val caller = launch { reconciler.enableSync() }
        advanceTimeBy(3_000)
        assertTrue(syncEnabled)
        caller.cancel()
        runCurrent()
        // Still trying, so still read-only.
        assertTrue(reconciler.state.value.enabling)

        advanceTimeBy(7_001)
        assertFalse(syncEnabled)
        assertFalse(reconciler.state.value.enabling)

        accessGate.complete(Unit)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
    }

    @Test
    fun offWhileTurningOn_cancelsItsSync_andOnAgainStaysReadOnly() = runTest {
        val reconciler = reconciler()
        syncEnabled = false
        var synced = 0
        val readGate = CompletableDeferred<Unit>()
        coEvery { coordinator.sync(any(), any()) } coAnswers {
            readGate.await()
            synced++
        }

        launch { reconciler.enableSync() }
        runCurrent()
        launch { reconciler.disableSync() }
        runCurrent()
        // At once, not once Health Connect has answered.
        assertFalse(syncEnabled)
        assertFalse(reconciler.state.value.enabling)

        // Off and on again before the first one has ended: the newer enable holds.
        launch { reconciler.enableSync() }
        runCurrent()
        launch { reconciler.disableSync() }
        val enabled = async { reconciler.enableSync() }
        runCurrent()
        assertTrue(reconciler.state.value.enabling)

        readGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(enabled.await())
        assertTrue(syncEnabled)
        assertFalse(reconciler.state.value.enabling)
        assertEquals(1, synced)
    }

    @Test
    fun onThenOffWhileReconciling_finishesDisabledWithoutAnotherSync() = runTest {
        val reconciler = reconciler()
        val readGate = CompletableDeferred<Unit>()
        coEvery { coordinator.sync(any(), any()) } coAnswers { readGate.await() }
        reconciler.requestReconcile("resume")
        runCurrent()

        launch { reconciler.enableSync() }
        runCurrent()
        launch { reconciler.disableSync() }
        runCurrent()
        readGate.complete(Unit)
        advanceUntilIdle()

        assertFalse(syncEnabled)
        coVerify(exactly = 1) { coordinator.disable() }
        coVerify(exactly = 1) { coordinator.sync(any(), now) }
    }

    @Test
    fun aSyncThatThrew_isRetriedOnTheNextReconcile() = runTest {
        val reconciler = reconciler()
        coEvery { coordinator.sync(any(), any()) } throws IllegalStateException("hc ipc")

        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertTrue(reconciler.state.value.syncFailed)

        coEvery { coordinator.sync(any(), any()) } returns Unit
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), any()) }
        assertFalse(reconciler.state.value.syncFailed)
    }

    @Test
    fun providerUpdateRequired_leavesSyncOn_untilHealthConnectIsUpdated() = runTest {
        val reconciler = reconciler()
        // Synced just before Health Connect needed an update.
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }

        hc.available = false
        hc.providerUpdateRequired = true

        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 0) { coordinator.disable() }
        assertTrue(reconciler.state.value.providerUpdateRequired)

        hc.available = true
        hc.providerUpdateRequired = false
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 2) { coordinator.sync(any(), now) }
    }

    @Test
    fun syncStaysOn_untilAReconcileKnowsTheAccess_soATypedWeightCantBeReplaced() = runTest {
        val reconciler = reconciler()
        hc.accessError = IllegalStateException("hc ipc")
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled = true))

        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertTrue(reconciler.state.value.syncFailed)
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled = true))

        hc.accessError = null
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(reconciler.state.value.accessPending)
        coVerify(exactly = 1) { coordinator.sync(any(), any()) }
    }

    @Test
    fun lostAccessTurnsSyncOff_soALaterGrantCantReplaceATypedWeight() = runTest {
        val reconciler = reconciler()
        hc.access = false

        reconciler.requestReconcile("resume")
        advanceUntilIdle()

        coVerify(exactly = 1) { coordinator.disable() }
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
        assertFalse(reconciler.state.value.hasAccess)
    }

    @Test
    fun lostAccess_staysReadOnly_untilTurningSyncOffGoesThrough() = runTest {
        val reconciler = reconciler()
        hc.access = false
        coEvery { coordinator.disable() } throws IllegalStateException("datastore")

        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled = true))

        coEvery { coordinator.disable() } answers { syncEnabled = false }
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(reconciler.state.value.accessPending)
        assertFalse(reconciler.state.value.isSyncOn(syncEnabled))
    }

    @Test
    fun unavailableHealthConnectTurnsSyncOff_butSyncAlreadyOffIsLeftAlone() = runTest {
        val reconciler = reconciler()
        hc.available = false

        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.disable() }

        syncEnabled = false
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.disable() }
    }

    @Test
    fun aSyncThatTimesOut_readsFailed_andLetsSyncBeTurnedOff() = runTest {
        val reconciler = reconciler()
        coEvery { coordinator.sync(any(), any()) } coAnswers {
            // As the manager's timeout: a plain failure once Health Connect hasn't answered.
            delay(10_000)
            throw IOException("Health Connect did not answer in time")
        }
        reconciler.requestReconcile("resume")
        runCurrent()

        launch { reconciler.disableSync() }
        advanceUntilIdle()

        assertTrue(reconciler.state.value.syncFailed)
        assertFalse(syncEnabled)
        assertFalse(reconciler.state.value.isSyncOn(syncEnabled))
    }

    @Test
    fun turnedOnButTheAccessCheckThrows_staysOff_soATypedWeightCantBeReplaced() = runTest {
        // Settled without access, as before a first grant.
        syncEnabled = false
        hc.access = false
        val reconciler = reconciler()
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(reconciler.state.value.accessPending)

        hc.access = true
        hc.accessError = IllegalStateException("hc ipc")
        assertFalse(reconciler.enableSync())
        assertFalse(syncEnabled)
        assertFalse(reconciler.state.value.isSyncOn(syncEnabled))

        // Health Connect answers again: nothing was left to sync by itself.
        hc.accessError = null
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        assertFalse(syncEnabled)
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
    }

    @Test
    fun turnedOnButTheFirstSyncThrows_staysOff_whileOneThatFailsLaterStaysOn() = runTest {
        syncEnabled = false
        val reconciler = reconciler()
        coEvery { coordinator.sync(any(), any()) } throws IllegalStateException("hc ipc")
        assertFalse(reconciler.enableSync())
        assertFalse(syncEnabled)

        // On, and then a sync fails: it stays on and reads failed.
        coEvery { coordinator.sync(any(), any()) } returns Unit
        assertTrue(reconciler.enableSync())
        coEvery { coordinator.sync(any(), any()) } throws IllegalStateException("hc ipc")
        reconciler.requestReconcile("weight_sync_now", sync = true)
        advanceUntilIdle()
        assertTrue(syncEnabled)
        assertTrue(reconciler.state.value.syncFailed)
        assertTrue(reconciler.state.value.isSyncOn(syncEnabled))
    }

    @Test
    fun aForcedSyncWhoseAccessCheckThrowsInsideTheMinute_isRetriedOnTheNextResume() = runTest {
        val reconciler = reconciler()
        reconciler.requestReconcile("resume")
        advanceUntilIdle()

        hc.accessError = IllegalStateException("hc ipc")
        now += Duration.ofSeconds(10)
        reconciler.requestReconcile("backup_restore", sync = true)
        advanceUntilIdle()
        assertTrue(reconciler.state.value.syncFailed)

        hc.accessError = null
        now += Duration.ofSeconds(10)
        reconciler.requestReconcile("resume")
        advanceUntilIdle()
        coVerify(exactly = 1) { coordinator.sync(any(), now) }
        assertFalse(reconciler.state.value.syncFailed)
    }
}
