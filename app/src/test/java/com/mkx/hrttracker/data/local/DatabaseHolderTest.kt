package com.mkx.hrttracker.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** The open everyone waits for. SQLCipher isn't on the JVM, so every attempt here fails in the end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseHolderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val keyReads = AtomicInteger()
    private val readingKey = CountDownLatch(1)
    private val keyRead = CountDownLatch(1)
    private val passphraseProvider: DatabasePassphraseProvider = mockk {
        every { getPassphrase() } answers {
            keyReads.incrementAndGet()
            readingKey.countDown()
            keyRead.await()
            throw DatabaseKeyUnavailableException("no key")
        }
    }
    private val holder = DatabaseHolder(context, passphraseProvider, AppDiagnosticsLogger())

    @Before
    fun skipTheNativeLibrary() {
        DatabaseHolder::class.java.getDeclaredField("sqlCipherLoaded").apply { isAccessible = true }.set(null, true)
    }

    @Test
    fun get_duringASlowKeyRead_leavesItsThreadFree_andSharesTheOneAttempt() {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { main ->
            runBlocking(main) {
                // Undispatched: a get() that held the thread would never come back here.
                val waiting = List(3) {
                    async(start = CoroutineStart.UNDISPATCHED) { runCatching { holder.get() } }
                }
                withTimeout(5_000) { withContext(kotlinx.coroutines.Dispatchers.IO) { readingKey.await() } }
                assertTrue(waiting.none { it.isCompleted })
                assertEquals(1, keyReads.get())

                keyRead.countDown()
                val failures = withTimeout(5_000) { waiting.awaitAll() }.map { it.exceptionOrNull() }
                assertTrue("$failures", failures.all { it is IOException })
                assertTrue(holder.openFailed.value)
                assertEquals(1, keyReads.get())

                // The next call is a new attempt.
                assertTrue(runCatching { holder.get() }.exceptionOrNull() is IOException)
                assertEquals(2, keyReads.get())
            }
        }
    }
}
