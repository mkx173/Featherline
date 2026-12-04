package com.mkx.hrttracker.data.backup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AbandonableIoTest {
    @Test
    fun returns_what_the_work_made() = runTest {
        assertEquals(7, abandonableIo(backgroundScope) { 7 })
    }

    @Test
    fun a_failure_reaches_the_caller_and_leaves_the_scope_alive() = runTest {
        val error = runCatching { abandonableIo<Int>(backgroundScope) { throw IOException("provider") } }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(backgroundScope.isActive)
    }

    @Test
    fun a_cancelled_caller_returns_at_once_and_the_late_result_is_undone() = runTest {
        val stuck = CompletableDeferred<Unit>()
        val undone = mutableListOf<String>()
        val caller = launch {
            abandonableIo<String>(backgroundScope, onAbandoned = { undone.add(it) }) {
                stuck.await()
                "file"
            }
        }
        runCurrent()

        // Returns though the work is still stuck.
        caller.cancelAndJoin()
        assertTrue(undone.isEmpty())

        stuck.complete(Unit)
        runCurrent()
        assertEquals(listOf("file"), undone)
    }

    @Test
    fun a_failure_after_the_caller_left_is_dropped() = runTest {
        val stuck = CompletableDeferred<Unit>()
        val undone = mutableListOf<String>()
        val caller = launch {
            abandonableIo<String>(backgroundScope, onAbandoned = { undone.add(it) }) {
                stuck.await()
                throw IOException("provider")
            }
        }
        runCurrent()
        caller.cancelAndJoin()

        stuck.complete(Unit)
        runCurrent()
        assertTrue(undone.isEmpty())
        assertTrue(backgroundScope.isActive)
    }
}
