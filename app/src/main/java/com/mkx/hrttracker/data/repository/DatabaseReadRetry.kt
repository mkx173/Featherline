package com.mkx.hrttracker.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.retryWhen

// For the app-lifetime stateIn caches: catch alone COMPLETES the flow after one
// recoverable error, and since databaseFlow never re-emits, the eagerly-shared cache
// would freeze at the fallback for the rest of the process — every anchor surface and
// the Milestones screen degrading permanently on a single transient read error, and a
// failed open leaving every list empty until a restart. Emit the fallback (null: consumers
// read it as "not usable", and keep loading), then resubscribe the DAO flow.
// The observe* flows use it too: the Journal and All Notes ViewModels share them Eagerly for
// their own lives, so a flow that completed on its fallback would never read again.
// Cancellation and fatal VM errors pass through.
// ponytail: 5 fixed retries per process, per subscription for observe* (retryWhen's attempt
// never resets on success);
// add reset-on-success bookkeeping if errors spread over a process lifetime show up.
internal fun <T> Flow<T>.retryRecoverableDatabaseError(
    fallback: T,
    onError: (Exception) -> Unit = {},
): Flow<T> =
    retryWhen { error, attempt ->
        if (error is CancellationException) throw error
        if (error !is Exception) throw error
        onError(error)
        emit(fallback)
        (attempt < DB_READ_MAX_RETRIES).also { retry ->
            if (retry) delay(DB_READ_RETRY_DELAY_MS)
        }
    }.catch { error ->
        // The last failure, after its fallback.
        if (error is CancellationException) throw error
        if (error !is Exception) throw error
    }

private const val DB_READ_MAX_RETRIES = 5L
internal const val DB_READ_RETRY_DELAY_MS = 5_000L
