package com.mkx.hrttracker.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mkx.hrttracker.data.repository.E2EstimateRepository
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.hasDueLab
import com.mkx.hrttracker.model.medication.isDueSoon
import com.mkx.hrttracker.model.medication.isPastDue
import com.mkx.hrttracker.model.medication.orRepeatedHourEnd
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.uses24HourTimeFormat
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class WidgetDailyRefreshWorker(
    private val appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint =
            EntryPointAccessors.fromApplication(appContext, WidgetEntryPoint::class.java)
        // The record first: one written after the clock was read would look built after now.
        val snapshot = entryPoint.widgetSnapshotStore().readSnapshot()
        val clockNow = Instant.now()
        val settingsKey = try {
            widgetSettingsKey(entryPoint.settingsRepository().getCurrentSettings(), appContext.uses24HourTimeFormat())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            entryPoint.diagnosticsLogger().warning(TAG, "widget_daily_refresh_settings_read_failed", exception)
            null
        }
        handleWidgetDailyRefresh(
            now = LocalDateTime.ofInstant(clockNow, ZoneId.systemDefault()),
            clockNow = clockNow,
            snapshot = snapshot,
            homeSnapshotRepository = entryPoint.homeSnapshotRepository(),
            widgetSnapshotRepository = entryPoint.widgetSnapshotRepository(),
            e2EstimateRepository = entryPoint.e2EstimateRepository(),
            settingsKey = settingsKey,
            rerender = { updateAllHrtWidgets(appContext) },
        )
        return Result.success()
    }
}

/**
 * One run of the 15-minute worker. When [snapshot]'s rows are stale at
 * [now], or there is no widget record yet, it rebuilds the record from the
 * current cache state, with no Room read and no solve. Without a current
 * state that has both parts it waits for a run instead, whose publish
 * rewrites the widget; so the worker also retries a run that failed.
 * Otherwise it only re-renders the widget. Either way it then warms Home's
 * estimate.
 *
 * The rows are stale once the calendar day or the medication day at 04:00
 * moves on: a night-owl plan's rows leave Today at 04:00, whatever the plans are,
 * or once the time zone isn't the one they were built in, or the clock is before the time
 * they were built at (set back since).
 * They are also stale once a section start passes after they were built:
 * noon and 18:00 move no date and may leave no row to turn stale, so this
 * run rebuilds what a late, missed or unarmed date alarm left. A dose
 * status is stale once the builder would give it another, between instants
 * as it does. So are they once an archived plan's dose was missed after they were
 * built: it is listed from then on, and its cutoff can be ahead of the clock after
 * westward travel. And the record is stale when it wasn't built from the current
 * state or [settingsKey]: the write that followed the change threw, and nothing else
 * writes it again. A rewrite that throws is logged, and the widget re-rendered from
 * its record. And when the rebuild worker gave up behind a write, or a lab dated ahead
 * of the last run is due, this asks for the run.
 */
internal suspend fun handleWidgetDailyRefresh(
    now: LocalDateTime,
    snapshot: WidgetSnapshotRecord?,
    homeSnapshotRepository: HomeSnapshotRepository,
    widgetSnapshotRepository: WidgetSnapshotRepository,
    e2EstimateRepository: E2EstimateRepository,
    /** [widgetSettingsKey] now. Null when it couldn't be read: the record isn't checked against it then. */
    settingsKey: String?,
    rerender: suspend () -> Unit,
    /** The clock's instant: which pass of a fall-back hour [now] is on. */
    clockNow: Instant = now.atZone(ZoneId.systemDefault()).toInstant(),
    diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    val zoneId = ZoneId.systemDefault()
    // A record built in another zone is stale too: after westward travel its dates are ahead of
    // now's, which the date checks don't see.
    val anchorDateStale = snapshot?.let { it.zoneId != zoneId.id || it.isAnchoredBefore(now) } == true
    // Built after now: the clock was set back in the same zone, and the time-change rebuild didn't
    // publish. Its statuses, sections and dates may all be ahead of now's, which the checks above
    // and below only look past.
    // ponytail: wall-clock compare, so the second pass of a fall-back hour rebuilds once too.
    val builtInTheFuture = snapshot?.let { now.isBefore(it.builtAt) } == true
    val doseStatusStale = snapshot?.doseRows?.any { row ->
        val pastDue = isPastDue(row.scheduledAt, now, zoneId, clockNow)
        when (row.status) {
            WidgetDoseStatus.UPCOMING -> pastDue || isDueSoon(row.scheduledAt, now, zoneId, clockNow)
            WidgetDoseStatus.DUE_SOON -> pastDue
            else -> false
        }
    } == true

    try {
        val state = homeSnapshotRepository.currentState()
        val notFromState = state?.homeData?.generatedAtEpochMillis
            ?.let { stamp -> snapshot?.sourceGeneratedAtEpochMillis != stamp } == true
        // Behind a write, missing a part, or withheld by the handout's zone and
        // date rule, with no run pending or going: the rebuild worker gave up
        // after its retries (see rebuilding), and nothing else may ask again
        // soon. A withheld state's own request may already have set
        // rebuilding; a stale record still waits for that run below. A run that
        // publishes between the two reads only makes this ask for a redundant one.
        val gaveUp = (state?.homeData == null || state.e2Inputs == null) &&
            !homeSnapshotRepository.rebuilding.value
        val notFromSettings = settingsKey != null && snapshot?.settingsKey != settingsKey
        val archivedDoseMissed = snapshot != null && state?.homeData?.archivedGroups.orEmpty().any { group ->
            // Until the builder's own cutoff for them.
            group.timeline.dosesBetween(snapshot.builtAt, now.orRepeatedHourEnd(clockNow, zoneId)).any()
        }
        // Home's observation asks for it too, but only while Home is in view.
        val labDue = state?.e2Inputs?.hasDueLab(clockNow.toEpochMilli()) == true
        val isStale = snapshot == null || anchorDateStale || builtInTheFuture || doseStatusStale || archivedDoseMissed ||
            notFromState || notFromSettings
        var needsRun = labDue || gaveUp
        try {
            if (!isStale) {
                // Before the run, which can fail and publish nothing: the level still follows the clock.
                rerender()
            } else {
                try {
                    // A state a newer publish superseded isn't written either: the observer writes
                    // that one, and the run is only redundant.
                    if (state?.let { widgetSnapshotRepository.writeWidgetSnapshot(it) } != true) needsRun = true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    // Every run would throw the same way: keep drawing the record, and try again next run.
                    diagnosticsLogger.warning(TAG, "widget_daily_refresh_write_failed", throwable)
                    rerender()
                }
            }
        } finally {
            // Even when drawing throws. HomeWidgetManager's cache observer rewrites the widget from
            // the run's publish. Waited for, so the job, and the process with it, outlive the run.
            if (needsRun) homeSnapshotRepository.rebuildNow()
        }
    } finally {
        // Even when the widget write throws. A slot can pass without a reminder
        // (reminders off, or Doze delayed the alarm): store Home's estimate
        // without it. Only a key when the stored estimate already matches.
        e2EstimateRepository.warmHome()
    }
}

private const val TAG = "WidgetDailyRefreshWorker"

internal fun WidgetSnapshotRecord.isAnchoredBefore(now: LocalDateTime): Boolean =
    anchorDateEpochDay < now.toLocalDate().toEpochDay() ||
        fourAmAnchorDateEpochDay < medicationDay(now, MedicationDayBoundary.FourAm).toEpochDay() ||
        !now.isBefore(nextWidgetDateRefreshAt(builtAt))
