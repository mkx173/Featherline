package com.mkx.hrttracker.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.TrackedDateEntity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate

/** An edited date and its pin change are one write: both, or neither. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JournalDateAndPinWriteTest {
    private lateinit var database: HrtTrackerDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), HrtTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun unpinningWithAnEdit_writesBoth_andClosesTheGapInTheOrder() = runTest {
        val journal = journalOf(date("first", 0), date("second", 1))

        journal.updateTrackedDate("first", "Renamed", "event", LocalDate.of(2025, 3, 14), null, pinned = false)

        assertEquals(mapOf("Renamed" to null, "second" to 0), stored())
    }

    @Test
    fun anUnpinThatFails_leavesTheDateAsItWas() = runTest {
        // The sheet says it wasn't saved, and the new name was there all the same.
        val journal = journalOf(date("first", 0), date("second", 1))
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER fail_pin BEFORE UPDATE OF pinnedOrder ON tracked_dates
            WHEN NEW.pinnedOrder IS NOT OLD.pinnedOrder BEGIN SELECT RAISE(ABORT, 'disk full'); END
            """
        )

        val result = runCatching {
            journal.updateTrackedDate("first", "Renamed", "event", LocalDate.of(2025, 3, 14), null, pinned = false)
        }

        assertTrue("$result", result.isFailure)
        assertEquals(mapOf("first" to 0, "second" to 1), stored())
    }

    private suspend fun stored(): Map<String, Int?> =
        database.journalDao().getTrackedDates().associate { it.name to it.pinnedOrder }

    private suspend fun TestScope.journalOf(vararg dates: TrackedDateEntity): JournalRepository {
        database.journalDao().insertTrackedDates(dates.toList())
        val holder = mockk<DatabaseHolder> {
            coEvery { get() } returns database
            every { databaseFlow } returns MutableStateFlow(null)
        }
        val gate = mockk<HomeSnapshotRepository> {
            coEvery { runHomeDataMutation<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>()() }
        }
        return JournalRepository(
            databaseHolder = holder,
            clock = Clock.systemUTC(),
            homeSnapshotRepository = gate,
            anchorSnapshotStore = mockk(relaxed = true),
            appScope = backgroundScope,
        )
    }

    private fun date(name: String, pinnedOrder: Int?) = TrackedDateEntity(
        uuid = name,
        name = name,
        iconKey = "event",
        dateIso = "2025-03-14",
        paletteKey = null,
        heroBackgroundKey = null,
        pinnedOrder = pinnedOrder,
        createdAtEpochMillis = 0L,
        updatedAtEpochMillis = 0L,
    )
}
