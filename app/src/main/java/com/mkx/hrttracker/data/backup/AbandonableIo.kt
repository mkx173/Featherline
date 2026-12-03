package com.mkx.hrttracker.data.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Runs [io] so that cancelling the caller returns at once. A read or write stuck in a
 * document provider (a cloud folder that doesn't answer) can't be interrupted, so [io]
 * runs on in [scope] instead, and when it ends [onAbandoned] gets what it made, to undo
 * it: a file to delete, bytes to zero. A failure of [io] is thrown to the caller; one
 * that comes after the caller left is dropped.
 */
suspend fun <T> abandonableIo(
    scope: CoroutineScope,
    onAbandoned: suspend (T) -> Unit = {},
    io: suspend () -> T,
): T {
    // runCatching: a failure is the waiting caller's to hear, never the scope's.
    val work = scope.async { runCatching { io() } }
    val result = try {
        work.await()
    } catch (error: CancellationException) {
        scope.launch { work.await().onSuccess { onAbandoned(it) } }
        throw error
    }
    return result.getOrThrow()
}
