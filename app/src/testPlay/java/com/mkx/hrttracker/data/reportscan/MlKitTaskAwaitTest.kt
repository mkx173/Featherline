package com.mkx.hrttracker.data.reportscan

import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MlKitTaskAwaitTest {
    @Test
    fun await_returnsResultOnSuccess() = runTest {
        assertEquals("ok", Tasks.forResult("ok").await())
    }

    @Test
    fun await_rethrowsExceptionOnFailure() {
        val failure = IllegalArgumentException("boom")
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            runTest { Tasks.forException<String>(failure).await() }
        }
        assertEquals("boom", thrown.message)
    }

    @Test
    fun await_resumesWithExceptionWhenTaskIsCanceled() {
        assertThrows(IllegalStateException::class.java) {
            runTest { Tasks.forCanceled<String>().await() }
        }
    }
}
