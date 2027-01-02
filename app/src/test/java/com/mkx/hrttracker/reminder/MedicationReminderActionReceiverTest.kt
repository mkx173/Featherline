package com.mkx.hrttracker.reminder

import android.content.BroadcastReceiver
import androidx.work.Data
import androidx.work.ListenableWorker
import com.mkx.hrttracker.data.repository.AnchorSnapshotCrypto
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.model.medication.MedicationSignature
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        advanceTimeBy(4_900L)
        runCurrent()
        verify(exactly = 0) { pendingResult.finish() }
        advanceTimeBy(200L)
        runCurrent()

        assertEquals(1, loggedLater)
        verify(exactly = 1) { pendingResult.finish() }
        coVerify(exactly = 0) { actionHandler.logNow(any(), any(), any(), any()) }
        coVerify(exactly = 0) { actionHandler.showSaveFailed() }
    }

    @Test
    fun logNow_endsBeforeAndroids10Seconds_howeverLongTheDatabaseTakes() = runTest {
        // One that opened just inside the wait left the log no time.
        coEvery { actionHandler.logNow(any(), any(), any(), any()) } coAnswers { delay(4_000L) }
        coEvery { homeSnapshotRepository.rebuildNow() } coAnswers { awaitCancellation() }

        listOf(0L, 4_900L, 5_100L, 7_900L).forEachIndexed { index, opensAfter ->
            awaitDatabase = { delay(opensAfter) }
            logNow()
            advanceTimeBy(9_600L)
            runCurrent()
            verify(exactly = index + 1) { pendingResult.finish() }
        }
        coVerify(exactly = 2) { actionHandler.logNow(any(), any(), any(), any()) }
        assertEquals(2, loggedLater)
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
        val input = logNowInput(listOf(slot), logTargets = null, notificationTag = "tag", tappedAt = tappedAt).sealed(crypto)
        coEvery { homeSnapshotRepository.rebuildNow() } returns Unit

        val logged = runReminderAction(input, crypto, actionHandler, homeSnapshotRepository, diagnosticsLogger)

        assertEquals(ListenableWorker.Result.success(), logged)
        coVerify(exactly = 1) { actionHandler.logNow(listOf(slot), null, "tag", tappedAt) }

        coEvery { actionHandler.logNow(any(), any(), any(), any()) } throws IOException("database open failed")
        val failed = runReminderAction(input, crypto, actionHandler, homeSnapshotRepository, diagnosticsLogger)
        assertEquals(ListenableWorker.Result.failure(), failed)
        coVerify(exactly = 1) { actionHandler.showSaveFailed() }
    }

    @Test
    fun theLogThatGoesOn_isStoredEncrypted() = runTest {
        // WorkManager keeps a job's input unencrypted, for a day past its end.
        val target = MedicationReminderLogTarget(
            slot = slot,
            signature = MedicationSignature(
                medicineUuid = UUID.randomUUID().toString(),
                applicationType = "ORAL",
                doseInstructionKind = "TABLET_FRACTION",
                tabletFractionNumerator = 1,
                tabletFractionDenominator = 4,
                doseVolumeMl = null,
                doseWeightGrams = null,
            ),
            askedCount = 1,
        )
        val input = logNowInput(listOf(slot), listOf(target), "medication-reminder/2026-04-20T09:00", Instant.EPOCH)
        fun Data.stored() = String(toByteArray(), Charsets.ISO_8859_1)
        assertTrue("ORAL" in input.stored())

        val sealed = input.sealed(crypto)

        for (plain in listOf("ORAL", "TABLET_FRACTION", "2026-04-20", slot.groupUuid.toString())) {
            assertFalse(plain, plain in sealed.stored())
        }
        coEvery { homeSnapshotRepository.rebuildNow() } returns Unit
        runReminderAction(sealed, crypto, actionHandler, homeSnapshotRepository, diagnosticsLogger)
        coVerify(exactly = 1) { actionHandler.logNow(listOf(slot), listOf(target), any(), Instant.EPOCH) }
    }

    @Test
    fun theBroadcast_endsOnlyOnceTheWorkIsStored() = runTest {
        // The app can go as soon as the broadcast ends, and the dose with it.
        awaitDatabase = { awaitCancellation() }
        val stored = CompletableDeferred<Unit>()
        logLater = { stored.await() }

        logNow()
        advanceTimeBy(8_100L)
        runCurrent()
        verify(exactly = 0) { pendingResult.finish() }

        stored.complete(Unit)
        runCurrent()
        verify(exactly = 1) { pendingResult.finish() }
        coVerify(exactly = 0) { actionHandler.showSaveFailed() }
    }

    @Test
    fun workThatCannotBeStored_saysSo() = runTest {
        awaitDatabase = { awaitCancellation() }
        logLater = { throw IOException("disk full") }

        logNow()
        advanceTimeBy(8_100L)
        runCurrent()

        coVerify(exactly = 1) { actionHandler.showSaveFailed() }
        verify(exactly = 1) { pendingResult.finish() }
    }

    @Test
    fun workNotKnownToBeStoredInTime_endsTheBroadcast_andSaysOnlyWhatItLearns() = runTest {
        // WorkManager can have it by then: the failure toast came up, and the dose was logged.
        awaitDatabase = { awaitCancellation() }
        for (fails in listOf(false, true)) {
            val stored = CompletableDeferred<Unit>()
            logLater = { stored.await() }
            logNow()
            // Before Android's 10 s are over.
            advanceTimeBy(9_600L)
            runCurrent()
            verify(exactly = if (fails) 2 else 1) { pendingResult.finish() }
            coVerify(exactly = 0) { actionHandler.showSaveFailed() }

            if (fails) stored.completeExceptionally(IOException("disk full")) else stored.complete(Unit)
            runCurrent()
            coVerify(exactly = if (fails) 1 else 0) { actionHandler.showSaveFailed() }
        }
    }

    private val crypto = object : AnchorSnapshotCrypto {
        override fun encrypt(plaintext: ByteArray) = plaintext.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(ciphertext: ByteArray) = encrypt(ciphertext)
    }
    private var awaitDatabase: suspend () -> Unit = {}
    private var loggedLater = 0
    private var logLater: suspend () -> Unit = { loggedLater++ }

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
        logLater = { logLater() },
    )
}
