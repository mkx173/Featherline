package com.mkx.hrttracker.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

/**
 * Reads again after a failed read, for as long as it is collected: a database that opens late is
 * picked up without a restart. The wait doubles from 5 s to 60 s through a run of failures, and a
 * read that works ends the run. [onFailure] gets each failure, and whether it is the run's first.
 * Cancellation and fatal VM errors pass through.
 *
 * The wait is a plain delay, so it runs on virtual time under runTest; a test that ends with a read
 * still failing must cancel the collector's scope, or runTest's last advanceUntilIdle never returns.
 */
internal fun <T> Flow<T>.retryDatabaseRead(
    onFailure: suspend FlowCollector<T>.(error: Exception, isFirst: Boolean) -> Unit = { _, _ -> },
): Flow<T> = flow {
    var failures = 0
    emitAll(
        onEach { failures = 0 }.retryWhen { error, _ ->
            if (error is CancellationException) throw error
            if (error !is Exception) throw error
            onFailure(error, failures == 0)
            delay(databaseReadRetryDelayMs(failures))
            failures++
            true
        }
    )
}

// For the app-lifetime stateIn caches: catch alone COMPLETES the flow after one
// recoverable error, and since databaseFlow never re-emits, the eagerly-shared cache
// would freeze at the fallback for the rest of the process — every anchor surface and
// the Milestones screen degrading permanently on a single transient read error, and a
// failed open leaving every list empty until a restart. Emit the fallback (null: consumers
// read it as "not usable", and keep loading), then resubscribe the DAO flow.
// The observe* flows use it too: the Journal and All Notes ViewModels share them Eagerly for
// their own lives, so a flow that completed on its fallback would never read again.
internal fun <T> Flow<T>.retryRecoverableDatabaseError(
    fallback: T,
    onError: (Exception) -> Unit = {},
): Flow<T> = retryDatabaseRead { error, isFirst ->
    if (isFirst) onError(error)
    emit(fallback)
}

// 5 s, 10 s, 20 s, 40 s, then 60 s.
internal fun databaseReadRetryDelayMs(failuresBefore: Int): Long =
    (DB_READ_RETRY_DELAY_MS shl minOf(failuresBefore, 4)).coerceAtMost(DB_READ_MAX_RETRY_DELAY_MS)

internal const val DB_READ_RETRY_DELAY_MS = 5_000L
private const val DB_READ_MAX_RETRY_DELAY_MS = 60_000L
