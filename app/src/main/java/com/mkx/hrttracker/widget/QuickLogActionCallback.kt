package com.mkx.hrttracker.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.mkx.hrttracker.model.medication.isArchived
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.askedText
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import com.mkx.hrttracker.reminder.captureStockStatesForLog
import com.mkx.hrttracker.reminder.showPostLogToast
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

// Glance builds it with no arguments; a test passes its virtual clock.
class QuickLogActionCallback internal constructor(
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val deadline = timeSource.markNow() + HANDLE_BUDGET_MS.milliseconds
        val groupUuidStr = parameters[GroupUuidKey] ?: return
        val scheduleTimeUuidStr = parameters[ScheduleTimeUuidKey]
        val scheduledAtStr = parameters[ScheduledAtKey] ?: return
        val medicationUuidStr = parameters[MedicationUuidKey]
        val shownAsked = parameters[AskedKey]?.takeIf { it.isNotEmpty() }
        val wasRenderedAsArchivedGroup = parameters[ArchivedGroupRowKey] ?: false

        val groupUuid = runCatching { UUID.fromString(groupUuidStr) }.getOrNull() ?: return
        val scheduleTimeUuid = scheduleTimeUuidStr?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val scheduledAt = runCatching { LocalDateTime.parse(scheduledAtStr) }.getOrNull() ?: return
        val medicationUuid = medicationUuidStr?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val appContext = context.applicationContext

        val entryPoint = EntryPointAccessors.fromApplication(
            appContext,
            WidgetEntryPoint::class.java,
        )
        val groupRepository = entryPoint.medicationGroupRepository()
        val logRepository = entryPoint.medicationLogRepository()
        val medicineStockRepository = entryPoint.medicineStockRepository()
        val settingsRepository = entryPoint.settingsRepository()
        val reminderNotificationManager = entryPoint.reminderNotificationManager()
        val diagnosticsLogger = entryPoint.diagnosticsLogger()

        val zoneId = ZoneId.systemDefault()
        val appliedAt = Instant.now()
        val slot = MedicationReminderSlot(
            groupUuid = groupUuid,
            scheduledAt = scheduledAt,
            scheduleTimeUuid = scheduleTimeUuid,
        )

        try {
            // First: each toast below, the failure's too, reads the app language from it.
            val settings = settingsRepository.getCurrentSettings()
            // In the try, as a database that can't open throws here first.
            val group = groupRepository.getGroup(groupUuid) ?: run {
                diagnosticsLogger.warning(TAG, "widget_quick_log_group_not_found uuid=$groupUuid")
                updateAllHrtWidgets(appContext)
                return
            }

            if (group.isArchived() && !wasRenderedAsArchivedGroup) {
                // The group may have been archived after an active widget row was rendered.
                // Only rows that were already rendered as archived are allowed to re-log
                // archived-group doses.
                diagnosticsLogger.info(
                    TAG,
                    "widget_quick_log_stale_active_row_archived_group uuid=$groupUuid"
                )
                updateAllHrtWidgets(appContext)
                return
            }

            // Restrict to the tapped medication so the callback doesn't log all
            // medications in the group when only one row was tapped. A non-null
            // uuid that no longer resolves means the snapshot is stale (e.g. the
            // medication was removed) — refresh and bail rather than logging the
            // remaining siblings.
            // By its signature: a row stands for every item of the dose with it, and shows their sum.
            val doseMedications = group.timeline.doseNamed(slot.scheduleTimeUuid, slot.scheduledAt).medications
            val tappedSignature = doseMedications.firstOrNull { medication -> medication.uuid == medicationUuid }
                ?.let(MedicationSignature::fromGroupMedication)
            if (medicationUuid != null && tappedSignature == null) {
                diagnosticsLogger.warning(
                    TAG,
                    "widget_quick_log_medication_not_found uuid=$medicationUuid"
                )
                updateAllHrtWidgets(appContext)
                return
            }

            // The dose was changed since the row was drawn: log nothing that it doesn't show.
            val asked = doseMedications
                .filter { medication -> tappedSignature == null || MedicationSignature.fromGroupMedication(medication) == tappedSignature }
                .askedText()
            if (shownAsked != null && shownAsked != asked) {
                diagnosticsLogger.info(TAG, "widget_quick_log_stale_dose uuid=$groupUuid")
                updateAllHrtWidgets(appContext)
                return
            }

            // Load entries from scheduledAt onward — same approach used by the reminder action handler.
            val entries = logRepository.getScheduledGroupEntriesSince(scheduledAt)

            val missingEntries = buildMissingScheduledLogEntries(
                group = group,
                slot = slot,
                entries = entries,
                appliedAt = appliedAt,
                zoneId = zoneId,
                restrictToSignatures = tappedSignature?.let(::setOf),
            )

            // Snapshot stock before the deduction so the toast only fires for
            // medicines this quick-log pushed into a worse tier.
            val beforeStockStates = if (missingEntries.isNotEmpty()) {
                captureStockStatesForLog(
                    medicineStockRepository = medicineStockRepository,
                    now = Instant.from(appliedAt.atZone(zoneId)),
                )
            } else {
                emptyMap()
            }
            // saveNewEntries goes through runHomeDataMutation, which asks for a run.
            // HomeWidgetManager's cache observer picks up its publish and re-derives
            // the widget snapshot — no explicit widget refresh needed. It decides again
            // under the write lock: the notification or the app may have logged the
            // dose since the read above.
            val savedEntries = if (missingEntries.isNotEmpty()) {
                logRepository.saveNewEntries(missingEntries)
            } else {
                emptyList()
            }
            // A reminder and its repeats may still name the dose, also when another writer
            // logged it first, and the Home rebuild below doesn't reconcile them.
            reconcileReminders(entryPoint, slot, diagnosticsLogger)
            if (savedEntries.isNotEmpty()) {
                showPostLogToast(
                    entriesToSave = savedEntries,
                    now = appliedAt,
                    medicineStockRepository = medicineStockRepository,
                    reminderNotificationManager = reminderNotificationManager,
                    beforeStatesByUuid = beforeStockStates,
                    hideMedicationDetails = settings.hideMedicationDetails,
                )
                // Finish only once a run that read the log, and its warm-up,
                // stored Home's estimate, so the next open shows it at once.
                // Bounded by what is left of the budget; the run itself
                // carries on in the app scope.
                val rebuilt = withTimeoutOrNull(-deadline.elapsedNow()) {
                    entryPoint.homeSnapshotRepository().rebuildNow()
                }
                if (rebuilt == null) {
                    diagnosticsLogger.warning(TAG, "widget_quick_log_rebuild_timeout")
                }
            } else {
                diagnosticsLogger.info(
                    TAG,
                    "widget_quick_log_already_fulfilled slot=$scheduledAt group=$groupUuid"
                )
                updateAllHrtWidgets(appContext)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            diagnosticsLogger.warning(
                TAG,
                "widget_quick_log_failed slot=$scheduledAt group=$groupUuid",
                error,
            )
            refreshWidgetsBestEffort(appContext)
            reminderNotificationManager.showQuickLogFailedToast()
        }
    }

    /**
     * As the notification's Log now does after its write: the plan's next alert is armed past
     * the logged dose, and the reminder naming it is cleared, or reposted with what is left.
     * A failure here leaves the committed log as it is.
     */
    private suspend fun reconcileReminders(
        entryPoint: WidgetEntryPoint,
        slot: MedicationReminderSlot,
        diagnosticsLogger: AppDiagnosticsLogger,
    ) {
        try {
            entryPoint.medicationReminderScheduler().rescheduleGroup(slot.groupUuid)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            diagnosticsLogger.warning(
                TAG,
                "widget_quick_log_reminders_failed slot=${slot.scheduledAt} group=${slot.groupUuid}",
                error,
            )
        }
    }

    private suspend fun refreshWidgetsBestEffort(context: Context) {
        try {
            updateAllHrtWidgets(context)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The stale widget state is secondary to surfacing the quick-log failure.
        }
    }

    companion object {
        private const val TAG = "QuickLogActionCallback"

        // The callback runs inside Glance's broadcast receiver, so inside the
        // ~10s goAsync allowance, as in WidgetDateReceiver; the log itself is
        // never cut short.
        private const val HANDLE_BUDGET_MS = 8_000L
    }
}

val GroupUuidKey = ActionParameters.Key<String>("widget_group_uuid")
val ScheduleTimeUuidKey = ActionParameters.Key<String>("widget_schedule_time_uuid")
val ScheduledAtKey = ActionParameters.Key<String>("widget_scheduled_at")
val MedicationUuidKey = ActionParameters.Key<String>("widget_medication_uuid")
/** What the row showed the dose asks for (WidgetDoseRow.asked); empty from a row an older version drew. */
val AskedKey = ActionParameters.Key<String>("widget_asked")
val ArchivedGroupRowKey = ActionParameters.Key<Boolean>("widget_archived_group_row")
