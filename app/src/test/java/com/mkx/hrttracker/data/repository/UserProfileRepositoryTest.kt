package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.UserProfileDao
import com.mkx.hrttracker.data.local.UserProfileEntity
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.personalization.WeightUnit
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

class UserProfileRepositoryTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val database: HrtTrackerDatabase = mockk()
    private val dao: UserProfileDao = mockk(relaxed = true)
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk(relaxed = true)

    private lateinit var repository: UserProfileRepository

    @Before
    fun setUp() {
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        coEvery { databaseHolder.get() } returns database
        every { database.userProfileDao() } returns dao
        coEvery { homeSnapshotRepository.runHomeDataMutation<Any?>(any()) } coAnswers {
            firstArg<suspend () -> Any?>().invoke()
        }

        val testScope = CoroutineScope(StandardTestDispatcher())
        repository = UserProfileRepository(databaseHolder, homeSnapshotRepository, testScope)
    }

    @Test
    fun setWeight_kg_stores_value_unchanged_as_kg() = runTest {
        val captured = slot<UserProfileEntity>()
        coEvery { dao.upsertProfile(capture(captured)) } returns Unit

        repository.setWeight(
            originalValue = 72.5,
            originalUnit = WeightUnit.KILOGRAMS,
            now = Instant.ofEpochMilli(1_700_000_000_000L)
        )

        assertEquals(72.5, captured.captured.weightKg!!, 1e-9)
        assertEquals(72.5, captured.captured.weightOriginalValue!!, 1e-9)
        assertEquals("KILOGRAMS", captured.captured.weightOriginalUnit)
        assertEquals(1_700_000_000_000L, captured.captured.updatedAtEpochMillis)
        assertEquals(UserProfileEntity.SINGLETON_ID, captured.captured.id)
        // A typed weight is dated when it's saved.
        assertEquals(1_700_000_000_000L, captured.captured.weightMeasuredAtEpochMillis)
    }

    @Test
    fun setWeight_fromTheSheetOrOnboarding_isDatedWhenSaved() = runTest {
        // Both call it without a clock.
        val captured = slot<UserProfileEntity>()
        coEvery { dao.upsertProfile(capture(captured)) } returns Unit
        val before = Instant.now().toEpochMilli()

        repository.setWeight(62.4, WeightUnit.KILOGRAMS)

        val measuredAt = captured.captured.weightMeasuredAtEpochMillis!!
        assertTrue(measuredAt in before..Instant.now().toEpochMilli())
        assertEquals(captured.captured.updatedAtEpochMillis, measuredAt)
    }

    @Test
    fun setWeight_lb_converts_to_kg_using_standard_factor() = runTest {
        val captured = slot<UserProfileEntity>()
        coEvery { dao.upsertProfile(capture(captured)) } returns Unit

        repository.setWeight(
            originalValue = 160.0,
            originalUnit = WeightUnit.POUNDS,
            now = Instant.ofEpochMilli(0L)
        )

        val expectedKg = 160.0 * 0.45359237
        assert(abs(captured.captured.weightKg!! - expectedKg) < 1e-9)
        assertEquals(160.0, captured.captured.weightOriginalValue!!, 1e-9)
        assertEquals("POUNDS", captured.captured.weightOriginalUnit)
        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) }
    }

    @Test
    fun setWeight_runsWriteInsideHomeDataMutation() = runTest {
        val events = mutableListOf<String>()
        coEvery { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) } coAnswers {
            events += "mutation-start"
            firstArg<suspend () -> Unit>().invoke()
            events += "mutation-end"
        }
        coEvery { dao.upsertProfile(any()) } coAnswers {
            events += "write"
        }

        repository.setWeight(
            originalValue = 72.5,
            originalUnit = WeightUnit.KILOGRAMS,
            now = Instant.ofEpochMilli(1_700_000_000_000L)
        )

        assertEquals(listOf("mutation-start", "write", "mutation-end"), events)
    }

    @Test
    fun clearWeight_nullsWeightButKeepsUnit() = runTest {
        val captured = slot<UserProfileEntity>()
        coEvery { dao.getProfile() } returns UserProfileEntity(
            weightKg = 52.2,
            weightOriginalValue = 115.0,
            weightOriginalUnit = WeightUnit.POUNDS.name,
            updatedAtEpochMillis = 1L,
            weightMeasuredAtEpochMillis = 1L,
        )
        coEvery { dao.upsertProfile(capture(captured)) } returns Unit

        repository.clearWeight(now = Instant.ofEpochMilli(42L))

        assertNull(captured.captured.weightKg)
        assertNull(captured.captured.weightOriginalValue)
        // The unit is kept so a Health Connect reading adopted later shows in it.
        assertEquals(WeightUnit.POUNDS.name, captured.captured.weightOriginalUnit)
        assertEquals(42L, captured.captured.updatedAtEpochMillis)
        assertNull(captured.captured.weightMeasuredAtEpochMillis)
        coVerify(exactly = 1) { dao.upsertProfile(any()) }
        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Unit>(any()) }
    }

    @Test
    fun adoptHcWeight_roundsInLastUnit_andKeepsKgConsistentWithIt() = runTest {
        val captured = mutableListOf<UserProfileEntity>()
        coEvery { dao.upsertProfile(capture(captured)) } returns Unit
        val samplesKg = listOf(61.83, 70.0, 49.96, 103.456, 58.04999)
        for (unit in WeightUnit.entries) {
            for (kg in samplesKg) {
                coEvery { dao.getProfile() } returns UserProfileEntity(
                    weightKg = null,
                    weightOriginalValue = null,
                    weightOriginalUnit = unit.name,
                    updatedAtEpochMillis = 0L,
                )
                assertTrue(repository.adoptHcWeight(kg, Instant.ofEpochMilli(5L)))
                val row = captured.last()
                val original = row.weightOriginalValue!!
                assertEquals(unit.name, row.weightOriginalUnit)
                // One decimal place in the user's unit...
                assertEquals(original, Math.round(original * 10.0) / 10.0, 0.0)
                // ...kg derived from it, as the backup validator checks (eps 1e-6)...
                assertTrue(abs(unit.toKg(original) - row.weightKg!!) <= 1e-6)
                // ...and at most 0.05 of a unit from the reading.
                assertTrue(abs(original - kg / unit.kgPerUnit) <= 0.05 + 1e-9)
                assertEquals(5L, row.weightMeasuredAtEpochMillis)
            }
        }
    }

    @Test
    fun adoptHcWeight_isNoOpOnlyWhenTimeAndRoundedValueAreUnchanged() = runTest {
        coEvery { dao.getProfile() } returns UserProfileEntity(
            weightKg = 60.0,
            weightOriginalValue = 60.0,
            weightOriginalUnit = WeightUnit.KILOGRAMS.name,
            updatedAtEpochMillis = 0L,
            weightMeasuredAtEpochMillis = 1_000L,
        )

        // Same millisecond (sub-millisecond precision ignored), same rounded value.
        assertFalse(repository.adoptHcWeight(60.04, Instant.ofEpochMilli(1_000L).plusNanos(500)))
        coVerify(exactly = 0) { dao.upsertProfile(any()) }
        // Not even a mutation: one would bump Home's generation and rebuild.
        coVerify(exactly = 0) { homeSnapshotRepository.runHomeDataMutation<Any?>(any()) }
        // HC is the source: an older reading or a new value at the same time is adopted.
        assertTrue(repository.adoptHcWeight(60.0, Instant.ofEpochMilli(999L)))
        assertTrue(repository.adoptHcWeight(61.0, Instant.ofEpochMilli(1_000L)))
        coVerify(exactly = 2) { dao.upsertProfile(any()) }
    }

    @Test
    fun adoptHcWeight_whenSyncIsOff_doesNotRebuildHome() = runTest {
        assertFalse(repository.adoptHcWeight(60.0, Instant.ofEpochMilli(1_000L)) { false })

        coVerify(exactly = 0) { homeSnapshotRepository.runHomeDataMutation<Any?>(any()) }
        coVerify(exactly = 0) { dao.upsertProfile(any()) }
    }

    @Test
    fun adoptHcWeight_rechecksSyncAfterAcquiringTheMutationLock() = runTest {
        var syncEnabled = true
        coEvery { homeSnapshotRepository.runHomeDataMutation<Any?>(any()) } coAnswers {
            // Disabled after the fast check, while waiting for the mutation lock.
            syncEnabled = false
            firstArg<suspend () -> Any?>().invoke()
        }

        assertFalse(repository.adoptHcWeight(60.0, Instant.ofEpochMilli(1_000L)) { syncEnabled })

        coVerify(exactly = 1) { homeSnapshotRepository.runHomeDataMutation<Any?>(any()) }
        coVerify(exactly = 0) { dao.upsertProfile(any()) }
    }

    @Test
    fun theStoredRowTellsATypedWeightFromAHealthConnectReading() = runTest {
        var row: UserProfileEntity? = null
        coEvery { dao.getProfile() } answers { row }
        coEvery { dao.upsertProfile(any()) } answers { row = firstArg() }
        fun isReading() = row!!.toUserProfileModel().isHealthConnectReading

        repository.setWeight(62.4, WeightUnit.KILOGRAMS, now = Instant.ofEpochMilli(5_000L))
        assertFalse(isReading())
        assertTrue(repository.adoptHcWeight(61.0, Instant.ofEpochMilli(4_000L), now = Instant.ofEpochMilli(6_000L)))
        assertTrue(isReading())
        // The unit switch with sync on keeps the reading's date.
        repository.setWeightUnit(WeightUnit.POUNDS, now = Instant.ofEpochMilli(7_000L))
        assertTrue(isReading())
        repository.clearWeight(now = Instant.ofEpochMilli(8_000L))
        assertFalse(isReading())
        // A weight typed before weights were dated.
        assertFalse(UserProfile(weightKg = 60.0, updatedAt = Instant.ofEpochMilli(1L)).isHealthConnectReading)
    }

    @Test
    fun setWeightUnit_convertsBothWays_deriving_kgFromTheRoundedValue() = runTest {
        var row = UserProfileEntity(
            weightKg = WeightUnit.POUNDS.toKg(136.3), // 61.825… kg
            weightOriginalValue = 136.3,
            weightOriginalUnit = WeightUnit.POUNDS.name,
            updatedAtEpochMillis = 0L,
            weightMeasuredAtEpochMillis = 1_000L,
        )
        coEvery { dao.getProfile() } answers { row }
        coEvery { dao.upsertProfile(any()) } answers { row = firstArg() }

        // lb -> kg, rounded as a sync rounds it; kg follows the rounded value.
        repository.setWeightUnit(WeightUnit.KILOGRAMS, now = Instant.ofEpochMilli(7L))
        assertEquals(61.8, row.weightOriginalValue!!, 0.0)
        assertEquals(WeightUnit.KILOGRAMS.name, row.weightOriginalUnit)
        assertEquals(61.8, row.weightKg!!, 0.0)
        assertEquals(1_000L, row.weightMeasuredAtEpochMillis)
        assertEquals(7L, row.updatedAtEpochMillis)

        // kg -> lb: from 61.8 kg, so the round trip lands 0.1 lb off, the accepted drift.
        repository.setWeightUnit(WeightUnit.POUNDS)
        assertEquals(136.2, row.weightOriginalValue!!, 0.0)
        assertEquals(WeightUnit.POUNDS.name, row.weightOriginalUnit)
        assertEquals(WeightUnit.POUNDS.toKg(136.2), row.weightKg!!, 0.0)
        assertEquals(1_000L, row.weightMeasuredAtEpochMillis)

        // And back to kg: a kg value survives the round trip.
        repository.setWeightUnit(WeightUnit.KILOGRAMS)
        assertEquals(61.8, row.weightOriginalValue!!, 0.0)
        assertEquals(61.8, row.weightKg!!, 1e-9)
    }

    @Test
    fun setWeightUnit_withNoWeight_orOneThatRoundsTo0_writesNothing() = runTest {
        coEvery { dao.getProfile() } returns UserProfileEntity(
            weightKg = null,
            weightOriginalValue = null,
            weightOriginalUnit = WeightUnit.KILOGRAMS.name,
            updatedAtEpochMillis = 0L,
        )
        repository.setWeightUnit(WeightUnit.POUNDS)

        // 0.1 lb is 0.045 kg, which rounds to 0: backup restore rejects a 0 weight.
        coEvery { dao.getProfile() } returns UserProfileEntity(
            weightKg = WeightUnit.POUNDS.toKg(0.1),
            weightOriginalValue = 0.1,
            weightOriginalUnit = WeightUnit.POUNDS.name,
            updatedAtEpochMillis = 0L,
        )
        repository.setWeightUnit(WeightUnit.KILOGRAMS)

        coVerify(exactly = 0) { dao.upsertProfile(any()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun observeProfile_seedsFromCurrentHomeData_beforeRoomIsOpen() = runTest {
        // Home data alone: the profile seed waits for the load, but the E2
        // parts no longer reject it.
        val seeded = UserProfile(
            weightKg = 61.0,
            weightOriginalValue = 61.0,
            weightOriginalUnit = WeightUnit.KILOGRAMS,
            updatedAt = Instant.ofEpochMilli(5L),
        )
        coEvery { homeSnapshotRepository.currentState() } returns HomeCacheState(
            generation = 0L,
            homeData = HomeSnapshotRecord(
                schemaVersion = HOME_SNAPSHOT_SCHEMA_VERSION,
                generatedAtEpochMillis = 0L,
                anchorDateEpochDay = 0L,
                zoneId = "UTC",
                activeGroups = emptyList(),
                scheduleEntries = emptyList(),
                antiandrogenHistoryEntries = emptyList(),
                userProfile = seeded,
            ),
            e2Inputs = null,
        )
        val repository = UserProfileRepository(databaseHolder, homeSnapshotRepository, backgroundScope)
        val profiles = mutableListOf<UserProfile?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeProfile().collect { profile -> profiles += profile }
        }

        runCurrent()

        assertEquals(seeded, profiles.last())
        coVerify(exactly = 1) { homeSnapshotRepository.currentState() }
    }

    @Test
    fun getCurrentProfile_returns_default_when_no_row_exists() = runTest {
        coEvery { dao.getProfile() } returns null

        val profile = repository.getCurrentProfile()

        assertEquals(null, profile.weightKg)
        assertEquals(null, profile.weightOriginalValue)
        assertEquals(WeightUnit.KILOGRAMS, profile.weightOriginalUnit)
        assertEquals(null, profile.updatedAt)
    }

    @Test
    fun getCurrentProfile_maps_stored_profile() = runTest {
        coEvery { dao.getProfile() } returns UserProfileEntity(
            weightKg = 52.2,
            weightOriginalValue = 115.0,
            weightOriginalUnit = WeightUnit.POUNDS.name,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )

        val profile = repository.getCurrentProfile()

        assertEquals(52.2, profile.weightKg!!, 1e-9)
        assertEquals(115.0, profile.weightOriginalValue!!, 1e-9)
        assertEquals(WeightUnit.POUNDS, profile.weightOriginalUnit)
        assertEquals(Instant.ofEpochMilli(1_700_000_000_000L), profile.updatedAt)
    }
}
