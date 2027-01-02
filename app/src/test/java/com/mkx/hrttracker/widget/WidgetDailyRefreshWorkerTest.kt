package com.mkx.hrttracker.widget

import android.content.Context
import androidx.work.ListenableWorker
import com.mkx.hrttracker.data.repository.E2Derivation
import com.mkx.hrttracker.data.repository.E2EstimateRepository
import com.mkx.hrttracker.data.repository.E2InputsRecord
import com.mkx.hrttracker.data.repository.HOME_SNAPSHOT_SCHEMA_VERSION
import com.mkx.hrttracker.data.repository.HomeCacheState
import com.mkx.hrttracker.data.repository.HomeE2EstimateRecord
import com.mkx.hrttracker.data.repository.HomeE2EstimateStore
import com.mkx.hrttracker.data.repository.HomeEstimateKey
import com.mkx.hrttracker.data.repository.HomeSnapshotRecord
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.e2Inputs
import com.mkx.hrttracker.data.repository.Digest
import com.mkx.hrttracker.data.repository.E2FitRecord
import com.mkx.hrttracker.data.repository.FitOutcome
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkCalibrationLab
import com.mkx.hrttracker.model.pk.PkCalibrationLabIgnoreReason
import com.mkx.hrttracker.model.settings.AppLanguageOption
import com.mkx.hrttracker.model.settings.SettingsState
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetDailyRefreshWorkerTest {
    private val zoneId: ZoneId = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 5, 20)
    private val now = today.atTime(10, 0)

    // A run's publish, current: both parts at the durable generation.
    private val state = HomeCacheState(
        generation = 0L,
        homeData = HomeSnapshotRecord(
            schemaVersion = HOME_SNAPSHOT_SCHEMA_VERSION,
            generatedAtEpochMillis = 0L,
            anchorDateEpochDay = today.toEpochDay(),
            zoneId = zoneId.id,
            activeGroups = emptyList(),
            scheduleEntries = emptyList(),
            antiandrogenHistoryEntries = emptyList(),
        ),
        e2Inputs = E2InputsRecord(
            generation = 0L,
            anchorDateEpochDay = today.toEpochDay(),
            zoneId = zoneId.id,
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            weightKg = 62.0,
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
        ),
    )
    private val cache = MutableStateFlow<HomeCacheState?>(state)
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk(relaxed = true) {
        every { cache } returns this@WidgetDailyRefreshWorkerTest.cache
        every { generation } returns MutableStateFlow(state.generation)
        every { rebuilding } returns MutableStateFlow(false)
        coEvery { currentState() } returns state
    }
    private val widgetSnapshotStore: WidgetSnapshotStore = mockk()
    private val widgetSnapshotRepository = spyk(
        WidgetSnapshotRepository(
            context = mockk(),
            homeSnapshotRepository = homeSnapshotRepository,
            e2EstimateRepository = mockk(),
            settingsRepository = mockk(),
            widgetSnapshotStore = widgetSnapshotStore,
            diagnosticsLogger = mockk(relaxed = true),
        )
    )
    private val e2EstimateRepository: E2EstimateRepository = mockk(relaxed = true)
    private var rerenders = 0

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun staleRows_withACurrentStateWithBothParts_areRebuiltFromIt_withoutARun() = runTest {
        // The record's builder needs the app's resources; what matters here is
        // that the writer gets the state.
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        val stale = listOf(
            // No record yet.
            null,
            // Written yesterday.
            widget(anchorDate = today.minusDays(1)),
            // Written at 01:00 today: a night-owl plan's rows leave Today at 04:00.
            widget(fourAmAnchorDate = today.minusDays(1)),
            // A dose that turned due soon since.
            widget(rows = listOf(row(WidgetDoseStatus.UPCOMING, now.plusMinutes(30)))),
            // A dose due soon that turned overdue since.
            widget(rows = listOf(row(WidgetDoseStatus.DUE_SOON, now.minusMinutes(61)))),
        )

        for (snapshot in stale) refresh(snapshot)

        coVerify(exactly = 5) { widgetSnapshotRepository.writeWidgetSnapshot(state) }
        coVerify(exactly = 0) { homeSnapshotRepository.rebuildNow() }
        verify(exactly = 0) { homeSnapshotRepository.requestRebuild() }
        coVerify(exactly = 5) { e2EstimateRepository.warmHome() }
        assertEquals(0, rerenders)
    }

    @Test
    fun aRecordBuiltBeforeASectionStart_isRebuiltOnceItPasses_withNoRowToTurnStale() = runTest {
        // A midnight-ending plan whose only dose is tomorrow at 00:30: built at 17:30, the
        // record has no rows, and from 18:00 Home lists the dose under Coming up. The 18:00
        // alarm was late, missed, or never armed because setting it threw.
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        val builtBeforeSix = widget(builtAt = today.atTime(17, 30))

        refresh(builtBeforeSix, at = today.atTime(17, 59))
        assertEquals(1, rerenders)
        refresh(builtBeforeSix, at = today.atTime(18, 15))

        coVerify(exactly = 1) { widgetSnapshotRepository.writeWidgetSnapshot(state) }
        assertEquals(1, rerenders)
    }

    @Test
    fun aRecordBuiltAfterNow_isRebuilt_asAfterTheClockWasSetBackInTheSameZone() = runTest {
        // The time-change rebuild didn't publish (a database error, or the process killed first).
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        val overdue = widget(
            builtAt = today.atTime(11, 10),
            rows = listOf(row(WidgetDoseStatus.OVERDUE, today.atTime(10, 0))),
        )

        // Control: at the moment it was built the record is fresh, and only re-rendered.
        refresh(overdue, at = today.atTime(11, 10))
        assertEquals(1, rerenders)

        // Set back to 08:45: the 10:00 dose is upcoming again.
        refresh(overdue, at = today.atTime(8, 45))
        // Set back across the 18:00 section start, with no row to turn stale.
        refresh(widget(builtAt = today.atTime(18, 15)), at = today.atTime(17, 50))
        // Set back to the evening before: its dates are ahead of now's.
        refresh(widget(builtAt = today.atTime(0, 30)), at = today.minusDays(1).atTime(23, 50))

        coVerify(exactly = 3) { widgetSnapshotRepository.writeWidgetSnapshot(state) }
        assertEquals(1, rerenders)
    }

    @Test
    fun doWork_readsTheRecordBeforeTheClock() {
        // A widget write between the two reads would otherwise look built after now, and be
        // rewritten for nothing. doWork needs the Hilt entry point, so this reads its source.
        var root = File(requireNotNull(System.getProperty("user.dir"))).canonicalFile
        while (!File(root, "settings.gradle.kts").exists()) root = requireNotNull(root.parentFile)
        val doWork = File(root, "app/src/main/java/com/mkx/hrttracker/widget/WidgetDailyRefreshWorker.kt")
            .readText().substringAfter("override suspend fun doWork()").substringBefore("handleWidgetDailyRefresh(")
        assertTrue(doWork.indexOf("readSnapshot()") in 0 until doWork.indexOf("Instant.now()"))
    }

    @Test
    fun aRecordNotBuiltFromTheCurrentState_isRewrittenFromIt_asAfterAWidgetWriteThatThrew() = runTest {
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        val stamp = now.atZone(zoneId).toInstant().toEpochMilli()
        val published = state.copy(homeData = state.homeData?.copy(generatedAtEpochMillis = stamp))
        coEvery { homeSnapshotRepository.currentState() } returns published

        // Built from the state before, at this very minute; the publish's own write threw.
        refresh(widget(builtAt = now, source = stamp - 1))
        // A record from before the stamp existed.
        refresh(widget(source = null))
        // Built from it, even if earlier by the clock (set back since).
        refresh(widget(builtAt = now.minusHours(1), source = stamp))

        coVerify(exactly = 2) { widgetSnapshotRepository.writeWidgetSnapshot(published) }
        assertEquals(1, rerenders)
    }

    @Test
    fun aRecordBuiltFromOtherSettings_isRewritten_asAfterAWriteThatThrewOnceTheyChanged() = runTest {
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        // The clock's format and "Show archived records" too, which the record shows only in its rows.
        val settings = SettingsState()
        val others = listOf(
            widgetSettingsKey(settings.copy(appLanguageOption = AppLanguageOption.entries.first { it != settings.appLanguageOption }), true),
            widgetSettingsKey(settings.copy(showArchivedGroupRecords = !settings.showArchivedGroupRecords), true),
            widgetSettingsKey(settings, false),
            // A record from before the key.
            null,
        )

        for (key in others) refresh(widget().copy(settingsKey = key))
        coVerify(exactly = others.size) { widgetSnapshotRepository.writeWidgetSnapshot(state) }
        assertEquals(0, rerenders)
        refresh(widget())
        assertEquals(1, rerenders)
    }

    @Test
    fun anArchivedPlansDose_isRewrittenOnceMissed_afterFlyingWest() = runTest {
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        // Archived at 20:00 in Tokyo, with a 14:00 dose nobody took; then, the same day, the morning
        // in New York. The record has no row for it until 14:00 has passed there.
        fun archived(cutoff: LocalDateTime) = MedicationGroup(
            uuid = UUID(0, 1),
            name = "Archived",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = today.minusDays(3),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(java.time.LocalTime.of(14, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = testMedicine())),
            archivedAt = cutoff.atZone(zoneId).toInstant(),
            archivedAtLocal = cutoff,
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )
        fun handOut(cutoff: LocalDateTime) = state.copy(homeData = state.homeData?.copy(archivedGroups = listOf(archived(cutoff))))
            .also { coEvery { homeSnapshotRepository.currentState() } returns it }
        val built = widget(builtAt = today.atTime(13, 45))

        val west = handOut(today.atTime(20, 0))
        refresh(built, at = today.atTime(14, 0))
        assertEquals(1, rerenders)
        refresh(built, at = today.atTime(14, 15))
        coVerify(exactly = 1) { widgetSnapshotRepository.writeWidgetSnapshot(west) }
        // Once it is in the record, and for a plan archived before the dose, there is nothing to add.
        refresh(widget(builtAt = today.atTime(14, 15)), at = today.atTime(14, 30))
        handOut(today.atTime(13, 50))
        refresh(built, at = today.atTime(14, 15))
        coVerify(exactly = 1) { widgetSnapshotRepository.writeWidgetSnapshot(any()) }
        assertEquals(3, rerenders)
    }

    @Test
    fun aLabDatedAheadOfTheLastRun_getsARunOnceItIsDue() = runTest {
        val lab = UUID(0, 2)
        val dueAt = now.atZone(zoneId).toInstant()
        val inputs = checkNotNull(state.e2Inputs).copy(
            labs = listOf(mockk<PkCalibrationLab> {
                every { resultId } returns lab
                every { collectedAtEpochMillis } returns dueAt.toEpochMilli()
            }),
            fit = E2FitRecord(
                fitId = Digest("lab"),
                epoch = 0,
                outcome = FitOutcome.Solved(
                    result = mockk { every { ignoredLabs } returns mapOf(lab to PkCalibrationLabIgnoreReason.FUTURE) },
                    originEpochMillis = 0L,
                ),
            ),
        )
        coEvery { homeSnapshotRepository.currentState() } returns state.copy(e2Inputs = inputs)
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true

        refresh(widget(builtAt = now.minusMinutes(1)), at = now.minusMinutes(1))
        coVerify(exactly = 0) { homeSnapshotRepository.rebuildNow() }
        assertEquals(1, rerenders)
        // Re-rendered too, and stale rows rewritten: the run can fail and publish nothing.
        refresh(widget())
        coVerify(exactly = 1) { homeSnapshotRepository.rebuildNow() }
        assertEquals(2, rerenders)
        refresh(widget(source = null))
        coVerify(exactly = 1) { widgetSnapshotRepository.writeWidgetSnapshot(any()) }
        coVerify(exactly = 2) { homeSnapshotRepository.rebuildNow() }
        assertEquals(2, rerenders)

        // Whatever throws on the way: the rewrite, or the render.
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } throws IllegalStateException("disk full")
        refresh(widget(source = null))
        coVerify(exactly = 3) { homeSnapshotRepository.rebuildNow() }
        assertEquals(3, rerenders)
        assertTrue(runCatching { refresh(widget(), rerender = { error("render") }) }.isFailure)
        coVerify(exactly = 4) { homeSnapshotRepository.rebuildNow() }
    }

    @Test
    fun aFailedSettingsRead_stillReRendersAndWarms() = runTest {
        mockkStatic(EntryPointAccessors::class)
        mockkStatic("com.mkx.hrttracker.widget.HrtWidgetKt")
        coEvery { updateAllHrtWidgets(any()) } returns Unit
        val context: Context = mockk(relaxed = true)
        // Fresh whatever the real clock, which doWork reads, says.
        val record = widget(builtAt = LocalDateTime.now())
            .copy(anchorDateEpochDay = Long.MAX_VALUE, fourAmAnchorDateEpochDay = Long.MAX_VALUE)
        every { EntryPointAccessors.fromApplication(any(), WidgetEntryPoint::class.java) } returns mockk {
            every { widgetSnapshotStore() } returns mockk { coEvery { readSnapshot() } returns record }
            every { homeSnapshotRepository() } returns homeSnapshotRepository
            every { widgetSnapshotRepository() } returns widgetSnapshotRepository
            every { e2EstimateRepository() } returns e2EstimateRepository
            every { settingsRepository() } returns mockk { coEvery { getCurrentSettings() } throws IOException("read failed") }
            every { diagnosticsLogger() } returns mockk(relaxed = true)
        }

        assertEquals(ListenableWorker.Result.success(), WidgetDailyRefreshWorker(context, mockk(relaxed = true)).doWork())

        coVerify(exactly = 1) { updateAllHrtWidgets(any()) }
        coVerify(exactly = 0) { widgetSnapshotRepository.writeWidgetSnapshot(any()) }
        coVerify(exactly = 1) { e2EstimateRepository.warmHome() }
    }

    @Test
    fun aRewriteThatThrows_stillReRendersAndWarms() = runTest {
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } throws IllegalStateException("disk full")

        refresh(widget(source = null))

        assertEquals(1, rerenders)
        coVerify(exactly = 0) { homeSnapshotRepository.rebuildNow() }
        coVerify(exactly = 1) { e2EstimateRepository.warmHome() }
    }

    @Test
    fun aDoseStatus_isStaleByTheInstant_acrossBothDstChanges() = runTest {
        val defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
            // Fall back: at 01:10 EST a 00:30 dose is 100 minutes past, though the wall clock says 40.
            val fallBack = LocalDateTime.of(2026, 11, 1, 1, 10)
            val dueSoonAtMidnightThirty = widget(
                anchorDate = fallBack.toLocalDate(),
                builtAt = fallBack.minusMinutes(1),
                rows = listOf(row(WidgetDoseStatus.DUE_SOON, fallBack.withMinute(30).withHour(0))),
            )
            refresh(dueSoonAtMidnightThirty, at = fallBack, clockNow = fallBack.atOffset(ZoneOffset.ofHours(-5)).toInstant())
            // On the first pass, an hour earlier in real time, it is still due soon.
            refresh(dueSoonAtMidnightThirty, at = fallBack, clockNow = fallBack.atOffset(ZoneOffset.ofHours(-4)).toInstant())
            // And at 01:31 EST a 02:30 EST dose turns due soon.
            val secondPass = LocalDateTime.of(2026, 11, 1, 1, 31)
            refresh(
                widget(
                    anchorDate = fallBack.toLocalDate(),
                    builtAt = secondPass.minusMinutes(1),
                    rows = listOf(row(WidgetDoseStatus.UPCOMING, secondPass.withHour(2).withMinute(30))),
                ),
                at = secondPass,
                clockNow = secondPass.atOffset(ZoneOffset.ofHours(-5)).toInstant(),
            )
            // Spring forward: at 01:45 EST a 03:30 EDT dose is 45 minutes away, though the wall clock says 105.
            val springForward = LocalDateTime.of(2026, 3, 8, 1, 45)
            refresh(
                widget(
                    anchorDate = springForward.toLocalDate(),
                    builtAt = springForward.minusMinutes(1),
                    rows = listOf(row(WidgetDoseStatus.UPCOMING, springForward.withHour(3).withMinute(30))),
                ),
                at = springForward,
                clockNow = springForward.atOffset(ZoneOffset.ofHours(-5)).toInstant(),
            )

            coVerify(exactly = 3) { widgetSnapshotRepository.writeWidgetSnapshot(state) }
            assertEquals(1, rerenders)
        } finally {
            TimeZone.setDefault(defaultZone)
        }
    }

    @Test
    fun staleRows_withoutACurrentStateWithBothParts_waitForARun_andLeaveTheWidgetAlone() = runTest {
        // Behind a mutation whose run hasn't published; the first start after
        // an engine bump, whose load kept Home data and dropped the E2 inputs;
        // and the first start after a Home data schema bump, whose load kept
        // the E2 inputs. The run's publish rewrites the widget.
        for (current in listOf(null, state.copy(e2Inputs = null), state.copy(homeData = null))) {
            // The cache's latest state, so only the both-parts rule turns it away.
            if (current != null) cache.value = current
            coEvery { homeSnapshotRepository.currentState() } returns current
            val run = CompletableDeferred<Unit>()
            coEvery { homeSnapshotRepository.rebuildNow() } coAnswers { run.await() }
            var warmed = false
            coEvery { e2EstimateRepository.warmHome() } coAnswers { warmed = true }

            val refresh = launch { refresh(widget(anchorDate = today.minusDays(1))) }
            runCurrent()
            assertFalse(refresh.isCompleted)
            assertFalse(warmed)

            run.complete(Unit)
            runCurrent()
            assertTrue(refresh.isCompleted)
            assertTrue(warmed)
        }
        confirmVerified(widgetSnapshotStore)
        assertEquals(0, rerenders)
    }

    @Test
    fun freshRows_behindAWriteTheRebuildWorkerGaveUpOn_askForARun() = runTest {
        // Finding 1: behind a write, or missing a part, with no run pending or going.
        val rebuilding = MutableStateFlow(false)
        every { homeSnapshotRepository.rebuilding } returns rebuilding
        val fresh = widget(rows = listOf(row(WidgetDoseStatus.UPCOMING, now.plusHours(2))))
        for (current in listOf(null, state.copy(e2Inputs = null), state.copy(homeData = null))) {
            if (current != null) cache.value = current
            coEvery { homeSnapshotRepository.currentState() } returns current
            refresh(fresh)
        }
        coVerify(exactly = 3) { homeSnapshotRepository.rebuildNow() }
        // Each re-rendered too: the run can fail again.
        assertEquals(3, rerenders)

        // A run pending or going: its publish rewrites the widget, so this only re-renders.
        rebuilding.value = true
        coEvery { homeSnapshotRepository.currentState() } returns null
        refresh(fresh)
        coVerify(exactly = 3) { homeSnapshotRepository.rebuildNow() }
        assertEquals(4, rerenders)

        // And a render that throws doesn't keep the run from being asked for.
        rebuilding.value = false
        assertTrue(runCatching { refresh(fresh, rerender = { error("render") }) }.isFailure)
        coVerify(exactly = 4) { homeSnapshotRepository.rebuildNow() }
    }

    @Test
    fun anUnchangedKey_onlyComputesTheKey_andAfterTheDateChangesDerivesOnce() = runTest {
        stored = HomeE2EstimateRecord(
            key = keyAt(now),
            estimate = E2Derivation.deriveHomeEstimate(checkNotNull(state.e2Inputs).e2Inputs(), now, zoneId) {
                throw it
            },
        )
        var derivations = 0
        mockkObject(E2Derivation)
        every { E2Derivation.deriveHomeEstimate(any(), any(), any(), any(), any()) } answers {
            derivations++
            callOriginal()
        }
        coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
        val estimates = estimateRepository()

        // Fresh rows: the widget is re-rendered, and the stored estimate
        // already has Home's key.
        val fresh = widget(
            rows = listOf(
                row(WidgetDoseStatus.UPCOMING, now.plusHours(2)),
                row(WidgetDoseStatus.DUE_SOON, now.minusMinutes(30)),
            ),
        )
        refresh(fresh, e2EstimateRepository = estimates)
        assertEquals(1, rerenders)
        assertEquals(0, derivations)
        assertEquals(0, writes)

        // The date changed: the rows are rebuilt from the cache, and the
        // estimate for the new day is derived once.
        val tomorrow = now.plusDays(1)
        clock.instant = tomorrow.atZone(zoneId).toInstant()
        refresh(widget(), at = tomorrow, e2EstimateRepository = estimates)
        val later = tomorrow.plusMinutes(15)
        clock.instant = later.atZone(zoneId).toInstant()
        refresh(widget(anchorDate = later.toLocalDate()), at = later, e2EstimateRepository = estimates)

        assertEquals(1, derivations)
        assertEquals(1, writes)
        assertEquals(keyAt(tomorrow), stored?.key)
        coVerify(exactly = 1) { widgetSnapshotRepository.writeWidgetSnapshot(state) }
        assertEquals(2, rerenders)
        // No Room read and no solve: only a run does either.
        coVerify(exactly = 0) { homeSnapshotRepository.rebuildNow() }
        verify(exactly = 0) { homeSnapshotRepository.requestRebuild() }
    }

    @Test
    fun aRecordBuiltInAnotherZone_isStale_afterWestwardTravel() = runTest {
        val defaultZone = TimeZone.getDefault()
        try {
            coEvery { widgetSnapshotRepository.writeWidgetSnapshot(any()) } returns true
            // Built in Tokyo at 08:00 on May 21, now 16:00 on May 20 in Los Angeles: the same
            // instant, and every date of the record is a day ahead of now's.
            val tokyo = ZoneId.of("Asia/Tokyo")
            val builtInTokyo = widget(
                anchorDate = today.plusDays(1),
                builtAt = today.plusDays(1).atTime(8, 0),
                zone = tokyo,
            )
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val inLosAngeles = today.atTime(16, 0)

            // Before the zone-change run publishes, the handout withholds the old zone's cache:
            // the worker writes nothing from it and waits for the run.
            coEvery { homeSnapshotRepository.currentState() } returns null
            refresh(builtInTokyo, at = inLosAngeles)
            assertEquals(0, rerenders)
            coVerify(exactly = 0) { widgetSnapshotRepository.writeWidgetSnapshot(any()) }
            coVerify(exactly = 1) { homeSnapshotRepository.rebuildNow() }

            // The run's publish, built in Los Angeles: the record is rewritten from it.
            val losAngeles = "America/Los_Angeles"
            val published = state.copy(
                homeData = state.homeData!!.copy(zoneId = losAngeles),
                e2Inputs = state.e2Inputs!!.copy(zoneId = losAngeles),
            )
            coEvery { homeSnapshotRepository.currentState() } returns published
            refresh(builtInTokyo, at = inLosAngeles)
            assertEquals(0, rerenders)
            coVerify(exactly = 1) { widgetSnapshotRepository.writeWidgetSnapshot(published) }
            // Once the wall clock has passed builtAt, on the record's own date and before its next
            // section start, only the zone tells it apart.
            refresh(builtInTokyo, at = today.plusDays(1).atTime(9, 0))
            assertEquals(0, rerenders)
            coVerify(exactly = 2) { widgetSnapshotRepository.writeWidgetSnapshot(published) }
            coEvery { homeSnapshotRepository.currentState() } returns state

            // The same record in its own zone is fresh: only re-rendered.
            TimeZone.setDefault(TimeZone.getTimeZone(tokyo))
            refresh(builtInTokyo, at = today.plusDays(1).atTime(8, 0))
            assertEquals(1, rerenders)
        } finally {
            TimeZone.setDefault(defaultZone)
        }
    }

    private suspend fun refresh(
        snapshot: WidgetSnapshotRecord?,
        at: LocalDateTime = now,
        e2EstimateRepository: E2EstimateRepository = this.e2EstimateRepository,
        clockNow: Instant = at.atZone(ZoneId.systemDefault()).toInstant(),
        rerender: suspend () -> Unit = { rerenders++ },
    ) = handleWidgetDailyRefresh(
        now = at,
        snapshot = snapshot,
        homeSnapshotRepository = homeSnapshotRepository,
        widgetSnapshotRepository = widgetSnapshotRepository,
        e2EstimateRepository = e2EstimateRepository,
        settingsKey = settingsKey,
        rerender = rerender,
        clockNow = clockNow,
    )

    private val settingsKey = widgetSettingsKey(SettingsState(), uses24HourFormat = true)

    private val clock = MutableClock(now.atZone(zoneId).toInstant())
    private var stored: HomeE2EstimateRecord? = null
    private var writes = 0
    private val estimateStore: HomeE2EstimateStore = mockk {
        coEvery { read() } answers { stored }
        coEvery { write(any()) } answers {
            stored = firstArg()
            writes++
        }
    }

    private fun TestScope.estimateRepository(): E2EstimateRepository {
        val estimates = E2EstimateRepository(
            homeSnapshotRepository = homeSnapshotRepository,
            store = estimateStore,
            clock = clock,
            appScope = backgroundScope,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
        )
        // The stored estimate's load.
        runCurrent()
        return estimates
    }

    private fun keyAt(at: LocalDateTime): HomeEstimateKey =
        E2Derivation.homeEstimateKey(checkNotNull(state.e2Inputs).e2Inputs(), at, zoneId)

    private fun widget(
        anchorDate: LocalDate = today,
        fourAmAnchorDate: LocalDate = anchorDate,
        builtAt: LocalDateTime = anchorDate.atTime(now.toLocalTime()),
        rows: List<WidgetDoseRow> = emptyList(),
        // Built from [state] unless a test says otherwise.
        source: Long? = state.homeData?.generatedAtEpochMillis,
        zone: ZoneId = ZoneId.systemDefault(),
    ) = WidgetSnapshotRecord(
        schemaVersion = WIDGET_SNAPSHOT_SCHEMA_VERSION,
        zoneId = zone.id,
        anchorDateEpochDay = anchorDate.toEpochDay(),
        fourAmAnchorDateEpochDay = fourAmAnchorDate.toEpochDay(),
        builtAt = builtAt,
        doneCount = 0,
        totalCount = rows.size,
        manualCount = 0,
        hasActiveGroups = rows.isNotEmpty(),
        hideMedicationDetails = false,
        adaptiveColorEnabled = false,
        e2DisplayUnit = "pg_ml",
        appLanguageTag = "en",
        doseRows = rows,
        pkProjection = null,
        sourceGeneratedAtEpochMillis = source,
        settingsKey = settingsKey,
    )

    private fun row(status: WidgetDoseStatus, scheduledAt: LocalDateTime) = WidgetDoseRow(
        medicationName = "Estradiol",
        groupName = "Morning group",
        colorKey = null,
        routeLabel = "Oral",
        doseText = "2 mg",
        status = status,
        scheduledAt = scheduledAt,
        trailingText = null,
        isManualRecord = false,
        contextChip = null,
        groupUuid = null,
        scheduleTimeUuid = null,
    )

    private class MutableClock(@Volatile var instant: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneId.systemDefault()
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = instant
    }
}
