package com.mkx.hrttracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Counts reasons the top-level navigation chrome must ignore taps: an open
 * modal window (sheet or dialog) or an in-flight mutation. Modal windows
 * already block taps behind their scrim; this lock closes the transition
 * windows around them — the frames while a sheet is appearing where a
 * simultaneous chrome tap could still navigate, and the gap after a confirm
 * dialog closes while the confirmed work is still being written.
 *
 * A deep link taking the user elsewhere waits only for the mutations ([isBusy]):
 * it closes open modal windows instead, through [dismissModals].
 */
@Stable
class NavigationLockState {
    private val lockCount = mutableIntStateOf(0)
    private val busyCount = mutableIntStateOf(0)
    private val modalDismissSignal = mutableIntStateOf(0)
    private val closingCount = mutableIntStateOf(0)

    val isLocked: Boolean
        get() = lockCount.intValue > 0

    /** Whether a mutation holds the lock, not only an open modal window. */
    val isBusy: Boolean
        get() = busyCount.intValue > 0

    /** Bumped by [dismissModals]; each modal window closes on a bump after it opened. */
    val modalDismissRequest: Int
        get() = modalDismissSignal.intValue

    fun acquire(busy: Boolean = true) {
        lockCount.intValue += 1
        if (busy) busyCount.intValue += 1
    }

    fun release(busy: Boolean = true) {
        // An unmatched release would drive the count negative and silently
        // disarm the lock for the rest of the session; fail loud instead.
        check(lockCount.intValue > 0 && (!busy || busyCount.intValue > 0)) {
            "NavigationLockState.release() called without a matching acquire()"
        }
        lockCount.intValue -= 1
        if (busy) busyCount.intValue -= 1
    }

    /** A window sliding out holds this from its first closing frame until it has gone. */
    fun closingStarted() {
        closingCount.intValue += 1
    }

    fun closingEnded() {
        check(closingCount.intValue > 0) { "NavigationLockState.closingEnded() called without closingStarted()" }
        closingCount.intValue -= 1
    }

    /**
     * Waits for the page to settle after a change: a window that the same change closes has slid
     * out. A message posted with a page closing then shows on the page left, not first in the
     * closing page and then jumping down.
     */
    suspend fun awaitWindowsClosed() {
        // ponytail: two frames, so the change that closes a window has been composed and its
        // closing counted before the count is read.
        repeat(2) { withFrameNanos { } }
        snapshotFlow { closingCount.intValue }.first { it == 0 }
    }

    /** Closes every open modal window, for a deep link taking the user elsewhere. */
    fun dismissModals() {
        modalDismissSignal.intValue += 1
    }

    /**
     * [dismissModals], then waits for every modal window to leave, for a deep link to navigate
     * once none is left over the page it leaves: a sheet closes a frame or more after the request.
     * First, though, for the app lock ([isAppLocked]) to go, which a leave restored after a
     * recreation can come back under: the windows hidden there would close, drafts and all.
     */
    suspend fun dismissModalsAndAwait(isAppLocked: () -> Boolean = { false }) {
        snapshotFlow(isAppLocked).first { !it }
        dismissModals()
        // ponytail: one that won't close (none should while nothing is busy) holds the deep link
        // only this long, then is left to close with its page.
        withTimeoutOrNull(MODAL_DISMISS_TIMEOUT_MILLIS) { snapshotFlow { isLocked }.first { !it } }
    }
}

private const val MODAL_DISMISS_TIMEOUT_MILLIS = 1_000L

// The default instance keeps previews, tests, and compositions outside the
// app shell (e.g. onboarding) working without an explicit provider.
val LocalNavigationLock = staticCompositionLocalOf { NavigationLockState() }

/**
 * Optional local lock for a full-screen window's own overlays (sheets or dialogs over it):
 * [NavigationLockEffect] acquires and releases this alongside [LocalNavigationLock], so the
 * window can tell when an overlay is over it without conflating its own lock.
 */
val LocalOverlayNavigationLock = staticCompositionLocalOf<NavigationLockState?> { null }

/**
 * Holds the navigation lock while [active] and this composable is composed. [busy] for a
 * mutation, which deep links wait for too; false for an open modal window, which they close.
 */
@Composable
fun NavigationLockEffect(active: Boolean, busy: Boolean = true) {
    val lock = LocalNavigationLock.current
    val overlayLock = LocalOverlayNavigationLock.current
    DisposableEffect(lock, overlayLock, active, busy) {
        if (active) {
            lock.acquire(busy)
            overlayLock?.acquire(busy)
        }
        onDispose {
            if (active) {
                lock.release(busy)
                overlayLock?.release(busy)
            }
        }
    }
}
