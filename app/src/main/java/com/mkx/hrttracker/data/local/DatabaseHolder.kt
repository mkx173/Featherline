package com.mkx.hrttracker.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Inject
import javax.inject.Singleton

internal const val DATABASE_NAME = "hrt_tracker.db"

@Singleton
class DatabaseHolder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val databasePassphraseProvider: DatabasePassphraseProvider,
    private val diagnosticsLogger: AppDiagnosticsLogger,
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _databaseFlow = MutableStateFlow<HrtTrackerDatabase?>(null)
    val databaseFlow: StateFlow<HrtTrackerDatabase?> = _databaseFlow.asStateFlow()

    // Terminal open-failure signal. warmUp swallows a build/open exception (so it can't crash
    // startup), which would otherwise leave databaseFlow null forever and spin the Milestones
    // screen on a fresh install with no snapshot. Flips true so the journal's seeded flow can
    // fall through to an empty journal exactly when the open genuinely can't succeed.
    private val _openFailed = MutableStateFlow(false)
    val openFailed: StateFlow<Boolean> = _openFailed.asStateFlow()

    // Set only after writableDatabase succeeds. databaseFlow is NOT that signal: it
    // publishes the built Room instance before the SQLCipher open runs (and keeps it if
    // the open fails), so awaiting it would hand out a handle whose first query blocks
    // uncancellably through a stalled or failed open.
    private val _openedDatabase = MutableStateFlow<HrtTrackerDatabase?>(null)

    fun get(): HrtTrackerDatabase {
        _databaseFlow.value?.let { return it }

        return synchronized(this) {
            _databaseFlow.value ?: buildDatabase().also { _databaseFlow.value = it }
        }
    }

    fun warmUp() {
        // Clear a stale failure synchronously, before the retry launches: awaitOpen and
        // the journal's await/seeded flows subscribe to openFailed right after this call,
        // and a leftover true from an earlier attempt must not be consumed as THIS
        // attempt's outcome. ponytail: last-write-wins across overlapping attempts;
        // version attempts if overlapping opens ever show up in practice.
        _openFailed.value = false
        scope.launch {
            runCatching {
                openAndSignal()
            }.onFailure { throwable ->
                // Swallowed by contract (warm-up must never crash startup), but recorded so
                // the failure is diagnosable; openAndSignal already flipped openFailed.
                diagnosticsLogger.warning(TAG, "database_warmup_failed", throwable)
            }
        }
    }

    // Cancellable open for suspend paths that must respect a caller's timeout: get()
    // blocks uninterruptibly through a stuck SQLCipher open, so a withTimeoutOrNull
    // around it is illusory (see JournalRepository.awaitTrackedDates). Runs the open on
    // this holder's scope and awaits an actually-OPENED database (never the merely-built
    // instance databaseFlow carries); warmUp's synchronous reset guarantees the failure
    // arm reflects this attempt, not a stale earlier one.
    suspend fun awaitOpen(): HrtTrackerDatabase {
        _openedDatabase.value?.let { return it }
        warmUp()
        val database = merge(
            _openedDatabase.filterNotNull(),
            openFailed.filter { it }.map<Boolean, HrtTrackerDatabase?> { null },
        ).first()
        return database ?: throw java.io.IOException("database open failed")
    }

    // Blocking build + open shared by EVERY warm-up path (the async warmUp above, the
    // in-app StartupPreloader). Centralized so openFailed flips no matter which path hit
    // the failure — a flag set only by warmUp would leave the journal's seeded flow
    // spinning forever when the in-app cold start was the one that failed. Success clears
    // the flag so a later retry (e.g. passphrase newly available) recovers. Throws the
    // underlying failure for the caller to log/handle.
    fun openAndSignal(): HrtTrackerDatabase {
        try {
            val database = synchronized(this) {
                _databaseFlow.value ?: buildDatabase().also { _databaseFlow.value = it }
            }
            database.openHelper.writableDatabase
            _openedDatabase.value = database
            _openFailed.value = false
            return database
        } catch (error: Throwable) {
            // Throwable, not Exception: an UnsatisfiedLinkError from loadLibrary("sqlcipher")
            // recurs on every retry and is swallowed by the callers' runCatching — Exception
            // here would leave openFailed false and the seeded flow spinning forever.
            _openFailed.value = true
            throw error
        }
    }

    suspend fun <T> withTransaction(
        block: suspend (HrtTrackerDatabase) -> T,
    ): T {
        val database = get()
        return database.withTransaction {
            block(database)
        }
    }

    suspend fun runTransaction(
        block: suspend (HrtTrackerDatabase) -> Unit,
    ) {
        withTransaction(block)
    }

    private fun buildDatabase(): HrtTrackerDatabase {
        ensureSqlCipherLoaded()
        val openHelperFactory =
            SupportOpenHelperFactory(databasePassphraseProvider.getPassphrase())

        val builder: RoomDatabase.Builder<HrtTrackerDatabase> = Room.databaseBuilder(
            context,
            HrtTrackerDatabase::class.java,
            DATABASE_NAME
        )
            .openHelperFactory(openHelperFactory)
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18,
                MIGRATION_18_19,
            )
        return builder.build()
    }

    private companion object {
        private const val TAG = "DatabaseHolder"
        private val SQL_CIPHER_LOAD_LOCK = Any()

        @Volatile
        private var sqlCipherLoaded = false

        fun ensureSqlCipherLoaded() {
            if (sqlCipherLoaded) {
                return
            }
            synchronized(SQL_CIPHER_LOAD_LOCK) {
                if (!sqlCipherLoaded) {
                    System.loadLibrary("sqlcipher")
                    sqlCipherLoaded = true
                }
            }
        }
    }
}
