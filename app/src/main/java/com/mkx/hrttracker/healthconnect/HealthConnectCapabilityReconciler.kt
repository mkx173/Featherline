package com.mkx.hrttracker.healthconnect

import androidx.health.connect.client.permission.HealthPermission
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.di.AppScope
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class HealthConnectCapabilityState(
    val sdkAvailable: Boolean = false,
    val hasAccess: Boolean = false,
    /** Not available, but installing or updating Health Connect from Play fixes that. */
    val providerUpdateRequired: Boolean = false,
    /** The last reconcile or sync threw; cleared when the next one starts. */
    val syncFailed: Boolean = false,
    /** READ history can be asked for alongside READ weight. */
    val readHistorySupported: Boolean = false,
    /**
     * [hasAccess] isn't settled yet: no reconcile has finished (cold start, or
     * the first one threw), sync was just turned on and no reconcile has
     * finished since, or access is gone but turning sync off hasn't gone
     * through.
     */
    val accessPending: Boolean = false,
    /**
     * No sync has finished since this process started or sync was turned on,
     * so the weight shown isn't a sync's result yet. Only read while sync is on.
     */
    val syncPending: Boolean = false,
    /**
     * Sync was switched on and the flag isn't stored yet: the enable waits for
     * a reconcile that holds the lock, as one with a slow Health Connect does.
     */
    val enabling: Boolean = false,
) {
    /**
     * Sync is on from the user's side: the flag is set and Health Connect is
     * the source, including while it only needs an update (the reconciler
     * keeps sync on then) or while access is pending, so a weight typed before
     * the first reconcile can't be replaced by its sync. From the tap that
     * turns it on, too ([enabling]), for the same reason. Drives the sheet's
     * switch and the "No records" text; the "· Health Connect" suffix outside
     * needs [hasAccess] and a weight that is a Health Connect reading.
     */
    fun isSyncOn(syncEnabled: Boolean): Boolean =
        enabling || syncEnabled && (hasAccess || providerUpdateRequired || accessPending)

    /**
     * What turning sync on asks for: READ weight, plus history where supported,
     * since without it HC hides records from over 30 days before the first
     * grant. History is optional; sync only needs READ weight.
     */
    val weightPermissionsToRequest: Set<String>
        get() = if (readHistorySupported) {
            setOf(HEALTH_CONNECT_READ_WEIGHT_PERMISSION, HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
        } else {
            setOf(HEALTH_CONNECT_READ_WEIGHT_PERMISSION)
        }
}

/**
 * Works like ReminderCapabilityReconciler: refreshes whether Health Connect is
 * usable (SDK available and READ weight granted) on every resume, and turns sync
 * off when it isn't, so a later grant can't replace a weight typed meanwhile.
 * Syncs on reconcile, at most once a minute (a burst guard for resumes seconds
 * apart, like the round trip through Health Connect's settings), and whenever
 * a caller asks for it.
 */
@Singleton
class HealthConnectCapabilityReconciler @Inject constructor(
    @param:AppScope private val appScope: CoroutineScope,
    private val healthConnectManager: HealthConnectManager,
    private val weightSyncCoordinator: WeightSyncCoordinator,
    private val settingsRepository: SettingsRepository,
    private val clock: Clock,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    // Seeded with SDK availability (a package lookup, on the UI thread at
    // injection) so the weight sheet doesn't flash "not available" before the
    // first reconcile lands.
    private val _state = MutableStateFlow(
        healthConnectManager.isAvailable().let { sdkAvailable ->
            HealthConnectCapabilityState(
                sdkAvailable = sdkAvailable,
                providerUpdateRequired = !sdkAvailable && healthConnectManager.isProviderUpdateRequired(),
                accessPending = true,
                syncPending = true,
            )
        }
    )
    val state: StateFlow<HealthConnectCapabilityState> = _state.asStateFlow()

    // Like ReminderCapabilityReconciler's: runs one at a time, failure included,
    // so an older run can't publish its state (or syncFailed) over a newer one.
    private val reconcileMutex = Mutex()

    // Guarded by reconcileMutex. Null until the first sync of this process.
    private var lastSyncAt: Instant? = null

    /** The last enable, for [disableSync] to cancel. */
    @Volatile
    private var enableJob: Job? = null

    /** [sync] forces a sync even if one just ran (Sync now, backup restore). */
    fun requestReconcile(reason: String, sync: Boolean = false) {
        appScope.launch { reconcileMutex.withLock { reconcileLocked(reason, sync) } }
    }

    /** Whether it went through. A failed one leaves sync on: only turning it on gives up. */
    private suspend fun reconcileLocked(reason: String, sync: Boolean = false): Boolean =
        runCatching { reconcile(reason, sync) }
            .onFailure { throwable ->
                // Whatever threw, the access check included: the next
                // reconcile syncs, inside the minute too.
                lastSyncAt = null
                _state.update { it.copy(syncFailed = true) }
                diagnosticsLogger.warning(
                    TAG,
                    "health_connect_reconcile_failed reason=$reason",
                    throwable,
                )
            }
            .isSuccess

    /**
     * Queues enable with disable and reconcile so the last toggle wins. Clears
     * the last sync's problem before the flag goes on: a restore that turned
     * sync off can leave it behind. The guard is reset so the reconcile
     * syncs, and the sheet reads "Syncing…" until it has.
     *
     * The weight is read-only from the call on ([HealthConnectCapabilityState.enabling]),
     * not from the flag: while this waited for a slow reconcile's lock, the
     * sheet took a typed weight, which the sync that followed replaced.
     *
     * Sync goes on only if its reconcile goes through within
     * [HEALTH_CONNECT_TIMEOUT_MILLIS] of the call, whichever part is slow. If it
     * throws, or the time is up, the flag goes off again under the same lock:
     * a resume queued behind it, as on the way back from the permission screen,
     * must not find sync on and replace the weight. Only here: a reconcile that
     * fails with sync already on leaves it on.
     *
     * Runs in the app's scope, so a caller that leaves can't skip that.
     *
     * @return false when it didn't go through. Canceled by [disableSync], it
     * throws CancellationException.
     */
    suspend fun enableSync(): Boolean {
        val enable = appScope.async(start = CoroutineStart.LAZY) {
            var wentThrough = false
            withTimeoutOrNull(HEALTH_CONNECT_TIMEOUT_MILLIS) {
                reconcileMutex.withLock {
                    try {
                        weightSyncCoordinator.clearSyncResult()
                        settingsRepository.setHealthConnectWeightSyncEnabled(true)
                        lastSyncAt = null
                        _state.update { it.copy(syncPending = true, accessPending = !it.hasAccess) }
                        wentThrough = reconcileLocked("weight_sync_enabled")
                    } finally {
                        if (!wentThrough) withContext(NonCancellable) { disableLocked() }
                    }
                }
            }
            if (!wentThrough) diagnosticsLogger.warning(TAG, "health_connect_enable_canceled")
            wentThrough
        }
        enableJob = enable
        _state.update { it.copy(enabling = true) }
        // Not a finally in the body: canceled before it starts, the body never runs.
        enable.invokeOnCompletion {
            // Not over a newer enable's, as on, off and on again.
            _state.update { if (enableJob === enable) it.copy(enabling = false) else it }
        }
        return enable.await()
    }

    /**
     * Turns sync off and resets the burst guard under one lock, so a quick
     * off-then-on can't reconcile before the old time is cleared. An enable
     * still running is canceled first: its sync would replace the weight
     * after the user turned it off.
     */
    suspend fun disableSync() {
        enableJob?.cancel()
        reconcileMutex.withLock { disableLocked() }
    }

    private suspend fun disableLocked() {
        weightSyncCoordinator.disable()
        lastSyncAt = null
    }

    private suspend fun reconcile(reason: String, sync: Boolean) {
        val now = clock.instant()
        // Read before access: sync turned on after a stale access check must stay on.
        val syncEnabled = settingsRepository.getCurrentSettings().healthConnectWeightSyncEnabled
        val sdkAvailable = healthConnectManager.isAvailable()
        val hasAccess = sdkAvailable && healthConnectManager.hasWeightAccess()
        val providerUpdateRequired = !sdkAvailable && healthConnectManager.isProviderUpdateRequired()
        // Health Connect needing an update is passing: sync resumes once it is
        // updated, and the sheet says so meanwhile.
        val disableSync = !hasAccess && syncEnabled && !providerUpdateRequired
        if (!hasAccess || !syncEnabled) {
            lastSyncAt = null
        }
        val readHistorySupported = sdkAvailable && healthConnectManager.supportsReadHistory()
        val syncPending = lastSyncAt == null
        _state.update { old ->
            HealthConnectCapabilityState(
                sdkAvailable = sdkAvailable,
                hasAccess = hasAccess,
                providerUpdateRequired = providerUpdateRequired,
                readHistorySupported = readHistorySupported,
                // Read-only until the flag is off, so a failed disable can't let a
                // weight be typed that a later grant's sync would replace.
                accessPending = disableSync,
                syncPending = syncPending,
                // An enable waiting for this reconcile's lock is still waiting.
                enabling = old.enabling,
            )
        }
        diagnosticsLogger.info(
            TAG,
            "health_connect_reconcile reason=$reason sdk=$sdkAvailable access=$hasAccess",
        )
        when {
            disableSync -> {
                weightSyncCoordinator.disable()
                _state.update { it.copy(accessPending = false) }
                diagnosticsLogger.info(TAG, "health_connect_reconcile_disabled_sync reason=$reason")
            }
            hasAccess && syncEnabled && (sync || lastSyncAt.isNotWithinInterval(now)) -> {
                weightSyncCoordinator.sync(reason, now)
                lastSyncAt = now
                _state.update { it.copy(syncPending = false) }
            }
        }
    }

    private fun Instant?.isNotWithinInterval(now: Instant): Boolean =
        // A backward clock correction must not suppress sync until the old time catches up.
        this == null || now < this || Duration.between(this, now) >= RESUME_SYNC_INTERVAL

    private companion object {
        const val TAG = "HealthConnectCapabilityReconciler"
        val RESUME_SYNC_INTERVAL: Duration = Duration.ofMinutes(1)
    }
}
