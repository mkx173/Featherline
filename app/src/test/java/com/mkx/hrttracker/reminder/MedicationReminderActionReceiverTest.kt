package com.mkx.hrttracker.reminder

import android.content.BroadcastReceiver
import androidx.work.ListenableWorker
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationReminderActionReceiverTest {
    private val actionHandler: MedicationReminderActionHandler = mockk(relaxed = true)
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk()
    private val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)
    private val pendingResult: BroadcastReceiver.PendingResult = mockk(relaxed = true)
    private val slot = MedicationReminderSlot(
        groupUuid = UUID.fromString("1246f246-6e7d-4fac-a16c-0a557dd0c7fd"),
        scheduledAt = LocalDateTime.of(2026, 4, 20, 9, 0),
        scheduleTimeUuid = null,
    )

    @Test
    fun logNow_finishesOnlyOnceItsRebuildAndWarmUpLanded() = runTest {
        // A killed process after the finish used to leave Home without a
        // snapshot or an estimate for the next open.
        val rebuilt = CompletableDeferred<Unit>()
        coEvery { homeSnapshotRepository.rebuildNow() } coAnswers { rebuilt.await() }

        logNow()
        runCurrent()
        coVerify(exactly = 1) { actionHandler.logNow(listOf(slot), null, null, any()) }
        verify(exactly = 0) { pendingResult.finish() }

        rebuilt.complete(Unit)
        runCurrent()
        verify(exactly = 1) { pendingResult.finish() }
    }

    @Test
    fun logNow_finishesWhenTheBudgetRunsOut() = runTest {
        coEvery { homeSnapshotRepository.rebuildNow() } coAnswers { awaitCancellation() }

        logNow()
        runCurrent()
        advanceTimeBy(7_000L)
        runCurrent()
        verify(exactly = 0) { pendingResult.finish() }

        advanceTimeBy(1_100L)
        runCurrent()
        verify(exactly = 1) { pendingResult.finish() }
    }

    @Test
    fun logNow_whileTheDatabaseIsStillOpening_goesOnOutsideTheBroadcast() = runTest {
        // Android killed the app at ~10 s, and the dose was lost with no message.
        awaitDatabase = { awaitCancellation() }

        logNow()
        advanceTimeBy(7_000L)
        runCurrent()
        verify(exactly = 0) { pendingResult.finish() }
        advanceTimeBy(1_100L)
        runCurrent()

        assertEquals(1, loggedLater)
        verify(exactly = 1) { pendingResult.finish() }
        coVerify(exactly = 0) { actionHandler.logNow(any(), any(), any(), any()) }
        coVerify(exactly = 0) { actionHandler.showSaveFailed() }
    }

    @Test
    fun logNow_whenTheDatabaseDoesNotOpen_saysSo() = runTest {
        awaitDatabase = { throw IOException("database open failed") }

        logNow()
        runCurrent()

        coVerify(exactly = 1) { actionHandler.showSaveFailed() }
        verify(exactly = 1) { pendingResult.finish() }
    }

    @Test
    fun skip_heldUpByTheDatabase_finishesTheBroadcastInTime() = runTest {
        coEvery { actionHandler.skip(any(), any()) } coAnswers { awaitCancellation() }

        handle(ACTION_MEDICATION_REMINDER_SKIP)
        advanceTimeBy(8_100L)
        runCurrent()

        verify(exactly = 1) { pendingResult.finish() }
    }

    @Test
    fun theLogThatGoesOn_isOfTheTapsTime_andSaysWhenItFails() = runTest {
        val tappedAt = Instant.parse("2026-04-20T00:03:00Z")
        val input = logNowInput(listOf(slot), logTargets = null, notificationTag = "tag", tappedAt = tappedAt)
        coEvery { homeSnapshotRepository.rebuildNow() } returns Unit

        val logged = runReminderAction(input, actionHandler, homeSnapshotRepository, diagnosticsLogger)

        assertEquals(ListenableWorker.Result.success(), logged)
        coVerify(exactly = 1) { actionHandler.logNow(listOf(slot), null, "tag", tappedAt) }

        coEvery { actionHandler.logNow(any(), any(), any(), any()) } throws IOException("database open failed")
        val failed = runReminderAction(input, actionHandler, homeSnapshotRepository, diagnosticsLogger)
        assertEquals(ListenableWorker.Result.failure(), failed)
        coVerify(exactly = 1) { actionHandler.showSaveFailed() }
    }

    private var awaitDatabase: suspend () -> Unit = {}
    private var loggedLater = 0

    private fun TestScope.logNow() = handle(ACTION_MEDICATION_REMINDER_LOG_NOW)

    private fun TestScope.handle(action: String) = handleReminderAction(
        action = action,
        slots = listOf(slot),
        logTargets = null,
        notificationTag = null,
        deadline = testTimeSource.markNow() + 8.seconds,
        appScope = backgroundScope,
        actionHandler = actionHandler,
        homeSnapshotRepository = homeSnapshotRepository,
        diagnosticsLogger = diagnosticsLogger,
        pendingResult = pendingResult,
        tappedAt = Instant.parse("2026-04-20T00:03:00Z"),
        awaitDatabase = { awaitDatabase() },
        logLater = { loggedLater++ },
    )
}
