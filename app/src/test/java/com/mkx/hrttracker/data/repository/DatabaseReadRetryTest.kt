package com.mkx.hrttracker.data.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseReadRetryTest {
    @Test
    fun aDatabaseThatOpensLate_isReadWithoutARestart() = runTest {
        // It gave up for good after six failures, 25 s, and Home stayed on its snapshot.
        var reads = 0
        val logged = mutableListOf<String?>()
        val fallbacks = mutableListOf<Int?>()

        val read = flow<Int?> { if (++reads <= 8) throw IOException("failure $reads") else emit(1) }
            .retryRecoverableDatabaseError(null) { error -> logged += error.message }
            .onEach { if (it == null) fallbacks += it }
            .first { it != null }

        assertEquals(1, read)
        assertEquals(8, fallbacks.size)
        assertEquals(listOf<String?>("failure 1"), logged)
        assertEquals((5 + 10 + 20 + 40 + 60 * 4) * 1_000L, currentTime)
    }
}
