package com.mkx.hrttracker.widget

import android.content.Context
import com.mkx.hrttracker.data.repository.E2EstimateRepository
import com.mkx.hrttracker.data.repository.E2InputsRecord
import com.mkx.hrttracker.data.repository.HOME_SNAPSHOT_SCHEMA_VERSION
import com.mkx.hrttracker.data.repository.HomeCacheState
import com.mkx.hrttracker.data.repository.HomeSnapshotRecord
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkProjectionResult
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.uses24HourTimeFormat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetSnapshotRepositoryTest {
    private val today = LocalDate.of(2026, 5, 20)
    private val now = today.atTime(10, 0)
    private val clock = MutableClock(now.atZone(ZoneId.systemDefault()).toInstant())
    private val cache = MutableStateFlow<HomeCacheState?>(null)
    private val generation = MutableStateFlow(0L)
    private val homeSnapshotRepository = mockk<HomeSnapshotRepository>(relaxed = true) {
        every { cache } returns this@WidgetSnapshotRepositoryTest.cache
        every { generation } returns this@WidgetSnapshotRepositoryTest.generation
        coEvery { currentState() } answers {
            this@WidgetSnapshotRepositoryTest.cache.value
                ?.takeIf { state -> state.generation == this@WidgetSnapshotRepositoryTest.generation.value }
        }
    }
    private val estimates = mockk<E2EstimateRepository> {
        coEvery { widgetEstimate(any(), any()) } returns null
    }
    private val settingsRepository = mockk<SettingsRepository> {
        coEvery { getCurrentSettings() } returns SettingsState()
    }

    // The stored record, and each record written, by the tag of the state it
    // was built from.
    private var stored: WidgetSnapshotRecord? = null
    private val written = mutableListOf<String>()
    private val widgetSnapshotStore = mockk<WidgetSnapshotStore> {
        coEvery { readSnapshot() } answers { stored }
        coEvery { writeSnapshot(any()) } answers {
            stored = firstArg()
            written += firstArg<WidgetSnapshotRecord>().zoneId
        }
    }
    private val repository = WidgetSnapshotRepository(
        context = mockk(relaxed = true),
        homeSnapshotRepository = homeSnapshotRepository,
        e2EstimateRepository = estimates,
        settingsRepository = settingsRepository,
        widgetSnapshotStore = widgetSnapshotStore,
        clock = clock,
        diagnosticsLogger = mockk(relaxed = true),
    )

    @Before
    fun setUp() {
        // The record's builder and the push need the app's resources; the
        // builder stub carries the state's tag into the record, a derived
        // estimate as [derivedProjection], and the time it builds at.
        mockkStatic("com.mkx.hrttracker.widget.HrtWidgetKt")
        coEvery { pushHrtWidgets(any(), any()) } returns Unit
        mockkStatic("com.mkx.hrttracker.util.AppDateTimeFormattersKt")
        every { any<Context>().uses24HourTimeFormat() } returns true
        mockkStatic("com.mkx.hrttracker.widget.WidgetSnapshotBuilderKt")
        every { buildWidgetSnapshotRecord(any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            record(
                tag = secondArg<HomeSnapshotRecord>().zoneId,
                pkProjection = thirdArg<PkProjectionResult?>()?.let { derivedProjection },
                builtAt = arg(4),
                hormone = arg(8),
            )
        }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun refreshWidgetSnapshot_withNoCurrentState_asksForARun_andLeavesTheWidgetAlone() = runTest {
        // From a mutation until its run publishes: the widget keeps its last
        // snapshot, and the run's publish rewrites it.
        cache.value = state(generation = 0L, tag = "before-the-mutation")
        generation.value = 1L

        repository.refreshWidgetSnapshot()

        verify(exactly = 1) { homeSnapshotRepository.requestRebuild() }
        confirmVerified(widgetSnapshotStore)
    }

    @Test
    fun aStateWithCurrentHomeDataButNoE2Inputs_isNeverWritten_soTheWidgetKeepsItsEstimate() = runTest {
        // The first start after an engine bump: the load keeps Home data and
        // drops the inputs. Rows without their estimate would blank it.
        val homeDataOnly = state(generation = 0L, tag = "home-data-only").copy(e2Inputs = null)
        cache.value = homeDataOnly

        assertFalse(repository.writeWidgetSnapshot(homeDataOnly))
        repository.refreshWidgetSnapshot()

        verify(exactly = 1) { homeSnapshotRepository.requestRebuild() }
        confirmVerified(widgetSnapshotStore)
    }

    @Test
    fun aWriteInTheRepeatedHour_buildsOnThePassTheClockIsOn() = runTest {
        val defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            // 01:10 EST, the second pass: the wall clock alone would read 01:10 EDT, an hour earlier.
            val secondPass = Instant.parse("2026-11-01T06:10:00Z")
            clock.instant = secondPass
            val current = state(generation = 0L, tag = "current")
            cache.value = current

            assertTrue(repository.writeWidgetSnapshot(current))

            verify {
                buildWidgetSnapshotRecord(any(), any(), any(), any(), LocalDateTime.of(2026, 11, 1, 1, 10), any(), any(), secondPass, any())
            }
        } finally {
            TimeZone.setDefault(defaultZone)
        }
    }

    @Test
    fun aSlowWriteOfAnOlderState_landsBeforeTheNewerStatesWrite() = runTest {
        val before = state(generation = 0L, tag = "before-the-log")
        val after = state(generation = 1L, tag = "after-the-log")
        cache.value = before
        // The worker's estimate for the older state is a fresh derivation (a
        // process WorkManager just started); the newer one is ready.
        val slowDerivation = CompletableDeferred<Unit>()
        coEvery { estimates.widgetEstimate(checkNotNull(before.e2Inputs), any()) } coAnswers {
            slowDerivation.await()
            null
        }

        // The 15-minute worker finds a row that turned due soon.
        val worker = launch { refreshFromTheWorker() }
        runCurrent()
        // Meanwhile the user quick-logs that dose: the mutation commits, its
        // run publishes, and HomeWidgetManager's observer writes the result.
        generation.value = 1L
        cache.value = after
        val observer = launch { repository.writeWidgetSnapshot(after) }
        runCurrent()
        slowDerivation.complete(Unit)
        worker.join()
        observer.join()

        assertEquals(listOf("before-the-log", "after-the-log"), written)
        coVerify(exactly = 0) { homeSnapshotRepository.rebuildNow() }
    }

    @Test
    fun anOlderStateWrittenAfterTheNewerOne_isDropped() = runTest {
        val before = state(generation = 0L, tag = "before-the-log")
        val after = state(generation = 1L, tag = "after-the-log")
        cache.value = before

        // The worker reads the older state, and the log's run publishes, and
        // is written, before the worker writes.
        val read = CompletableDeferred<Unit>()
        coEvery { homeSnapshotRepository.currentState() } coAnswers {
            val state = cache.value
            read.await()
            state
        }
        val worker = launch { refreshFromTheWorker() }
        runCurrent()
        generation.value = 1L
        cache.value = after
        repository.writeWidgetSnapshot(after)
        read.complete(Unit)
        worker.join()

        assertEquals(listOf("after-the-log"), written)
        // Not written, so it waits for a run, which is only redundant.
        coVerify(exactly = 1) { homeSnapshotRepository.rebuildNow() }
    }

    @Test
    fun aStateTheMidnightRunSupersededAtTheSameGeneration_isDropped() = runTest {
        // A system run carries no newer generation: only the state's identity
        // tells the worker's older read from the midnight run's publish.
        val beforeMidnight = state(generation = 0L, tag = "before-midnight")
        val midnight = state(generation = 0L, tag = "midnight-run")
        cache.value = beforeMidnight

        val read = CompletableDeferred<Unit>()
        coEvery { homeSnapshotRepository.currentState() } coAnswers {
            val state = cache.value
            read.await()
            state
        }
        val worker = launch { refreshFromTheWorker() }
        runCurrent()
        cache.value = midnight
        repository.writeWidgetSnapshot(midnight)
        read.complete(Unit)
        worker.join()

        assertEquals(listOf("midnight-run"), written)
    }

    @Test
    fun aWriteSampledBeforeASectionStart_landingAfterTheSameStatesRewrite_isBuiltAfterItToo() = runTest {
        // No run publishes across 18:00 here, so both writes pass the identity check.
        val current = state(generation = 0L, tag = "current")
        cache.value = current

        // The worker starts at 17:59:30 and waits on its read: the disk load,
        // at a process start.
        val read = CompletableDeferred<Unit>()
        coEvery { homeSnapshotRepository.currentState() } coAnswers {
            read.await()
            current
        }
        val worker = launch { refreshFromTheWorker(at = today.atTime(17, 59, 30)) }
        runCurrent()
        // Meanwhile a write of the same state after 18:00 lands: a settings
        // change, or the next worker run.
        clock.instant = today.atTime(18, 0, 30).atZone(ZoneId.systemDefault()).toInstant()
        repository.writeWidgetSnapshot(current)
        read.complete(Unit)
        worker.join()

        // Not on the old side of 18:00, without its Coming up rows.
        assertEquals(listOf("current", "current"), written)
        assertEquals(today.atTime(18, 0, 30), stored?.builtAt)
    }

    @Test
    fun aFailedEstimate_keepsTheLastOne_whileTheRowsUpdate() = runTest {
        // The derivation threw, and stays failed under its key until midnight,
        // an estradiol dose, the weight or the fit moves it. A row that turns
        // due meanwhile is still written, under the last estimate.
        stored = record(tag = "upcoming", pkProjection = lastProjection)
        val dueSoon = state(generation = 0L, tag = "due-soon")
        cache.value = dueSoon

        assertTrue(repository.writeWidgetSnapshot(dueSoon))

        assertEquals(listOf("due-soon"), written)
        assertEquals(lastProjection, stored?.pkProjection)
    }

    @Test
    fun aDerivedEstimate_replacesTheLastOne() = runTest {
        stored = record(tag = "before-the-log", pkProjection = lastProjection)
        coEvery { estimates.widgetEstimate(any(), any()) } returns mockk()
        val afterTheLog = state(generation = 1L, tag = "after-the-log")
        generation.value = 1L
        cache.value = afterTheLog

        assertTrue(repository.writeWidgetSnapshot(afterTheLog))

        assertEquals(listOf("after-the-log"), written)
        assertEquals(derivedProjection, stored?.pkProjection)
    }

    /** The 15-minute worker with stale rows: no record at all. */
    private suspend fun refreshFromTheWorker(at: LocalDateTime = now) = handleWidgetDailyRefresh(
        now = at,
        snapshot = null,
        homeSnapshotRepository = homeSnapshotRepository,
        widgetSnapshotRepository = repository,
        e2EstimateRepository = mockk(relaxed = true),
        settingsKey = widgetSettingsKey(SettingsState(), uses24HourFormat = true),
        rerender = {},
    )

    // What the builder stub writes for a derived estimate, and an older one.
    private val derivedProjection = projection(windowEndEpochMillis = 2_000L)
    private val lastProjection = projection(windowEndEpochMillis = 1_000L)

    private fun projection(windowEndEpochMillis: Long) = WidgetPkProjectionRecord(
        generatedAtEpochMillis = 0L,
        windowStartEpochMillis = 0L,
        windowEndEpochMillis = windowEndEpochMillis,
        pkProjectionExpiresAtEpochMillis = windowEndEpochMillis,
        concentrationUnit = "PG_PER_ML",
        timeH = emptyList(),
        concentrations = emptyList(),
        doseMarkers = emptyList(),
    )

    @Test
    fun whenDerivationThrows_doesNotReuseCachedProjectionFromDifferentHormone() = runTest {
        val cachedEstradiol = projection(windowEndEpochMillis = 99_999L).copy(
            hormone = PkHormone.ESTRADIOL.name,
        )
        stored = record(
            tag = "old-e2",
            pkProjection = cachedEstradiol,
            hormone = PkHormone.ESTRADIOL,
        )
        coEvery { estimates.widgetEstimate(any(), any()) } returns null
        val tState = state(generation = 1L, tag = "new-t").let { base ->
            base.copy(e2Inputs = base.e2Inputs?.copy(hormone = PkHormone.TESTOSTERONE))
        }
        cache.value = tState
        generation.value = 1L

        assertTrue(repository.writeWidgetSnapshot(tState))

        assertEquals(PkHormone.TESTOSTERONE.name, stored?.hormone)
        assertNull(stored?.pkProjection)
    }

    // The tag stands in for the rows.
    private fun record(
        tag: String,
        pkProjection: WidgetPkProjectionRecord?,
        builtAt: LocalDateTime = now,
        hormone: PkHormone = PkHormone.ESTRADIOL,
    ) = WidgetSnapshotRecord(
        schemaVersion = WIDGET_SNAPSHOT_SCHEMA_VERSION,
        zoneId = tag,
        anchorDateEpochDay = today.toEpochDay(),
        fourAmAnchorDateEpochDay = today.toEpochDay(),
        builtAt = builtAt,
        doneCount = 0,
        totalCount = 0,
        manualCount = 0,
        hasActiveGroups = false,
        hideMedicationDetails = false,
        adaptiveColorEnabled = false,
        e2DisplayUnit = "pg_ml",
        appLanguageTag = "en",
        doseRows = emptyList(),
        pkProjection = pkProjection,
        hormone = hormone.name,
    )

    // The tag stands in for the rows: the builder stub copies it into the record.
    private fun state(generation: Long, tag: String) = HomeCacheState(
        generation = generation,
        homeData = HomeSnapshotRecord(
            schemaVersion = HOME_SNAPSHOT_SCHEMA_VERSION,
            generation = generation,
            generatedAtEpochMillis = 0L,
            anchorDateEpochDay = today.toEpochDay(),
            zoneId = tag,
            activeGroups = emptyList(),
            scheduleEntries = emptyList(),
            antiandrogenHistoryEntries = emptyList(),
        ),
        e2Inputs = E2InputsRecord(
            generation = generation,
            anchorDateEpochDay = today.toEpochDay(),
            zoneId = tag,
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            weightKg = 62.0,
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
        ),
    )

    private class MutableClock(@Volatile var instant: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneId.systemDefault()
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = instant
    }
}
