package com.mkx.hrttracker.reminder

import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.PatchEnd
import com.mkx.hrttracker.model.medication.PatchFacts
import java.time.Instant
import java.util.UUID

/**
 * When the patch [record] comes off by its wear time, if it gets a removal reminder then: a patch
 * with a wear time, not removed by hand. One logged from a plan, [group], follows that plan's
 * reminders, archived or not, as the patch is still worn; one logged with no plan has only the
 * main reminders switch, which the caller reads. Null otherwise. The time is the shared end
 * rule's, [PatchFacts.endsAt]. A "Remove patch" record that ends it first is not read here: the
 * records come from MedicationLogDao.getPatchesWithWearTime, which leaves such a patch out.
 */
internal fun patchRemovalReminderAt(record: MedicationLogEntry, group: MedicationGroup?): Instant? {
    if (record.applicationType != MedicationApplicationType.PATCH_ON) return null
    if (record.sourceGroupUuid != null &&
        (group == null || group.uuid != record.sourceGroupUuid || !group.notificationsEnabled)
    ) {
        return null
    }
    val facts = PatchFacts(record)
    return facts.endsAt.takeIf { facts.end is PatchEnd.WearTime }
}

/**
 * The removal alarms to arm at [now], by patch record: each patch's removal time still ahead, or
 * one [armed] for that same time that has passed and not come (the phone was off, an inexact
 * alarm runs late), armed again to fire at once. Its delivery posts only while it is current.
 */
internal fun buildPatchRemovalAlarms(
    records: List<MedicationLogEntry>,
    groupsByUuid: Map<UUID, MedicationGroup>,
    now: Instant,
    armed: Map<UUID, Instant> = emptyMap(),
): Map<UUID, Instant> =
    records.mapNotNull { record ->
        val at = patchRemovalReminderAt(record, record.sourceGroupUuid?.let(groupsByUuid::get))
            ?: return@mapNotNull null
        (record.uuid to at).takeIf { at.isAfter(now) || armed[record.uuid] == at }
    }.toMap()

/**
 * Whether a delivery of the removal alarm armed for [alertAt] posts at [now]: the patch still
 * comes off then with a reminder, and that time has come and is less than [ALERT_CURRENT_FOR]
 * old, as a late dose alert.
 */
internal fun patchRemovalDue(
    record: MedicationLogEntry?,
    group: MedicationGroup?,
    alertAt: Instant,
    now: Instant,
): Boolean {
    val at = record?.let { patchRemovalReminderAt(it, group) } ?: return false
    return at == alertAt && !at.isAfter(now) && now.isBefore(at.plus(ALERT_CURRENT_FOR))
}

/**
 * The removal reminders on screen, [shown] by patch record with the removal time each was posted
 * for, that no longer stand at [now]: the patch was removed, deleted, kept on ("Still wearing
 * it"), its wear time changed, or its plan's reminders turned off.
 */
internal fun patchRemovalRemindersToCancel(
    shown: Map<UUID, Instant>,
    records: List<MedicationLogEntry>,
    groupsByUuid: Map<UUID, MedicationGroup>,
    now: Instant,
): Set<UUID> {
    val recordsByUuid = records.associateBy(MedicationLogEntry::uuid)
    return shown.filter { (uuid, removalAt) ->
        val record = recordsByUuid[uuid]
        val at = record?.let { patchRemovalReminderAt(it, it.sourceGroupUuid?.let(groupsByUuid::get)) }
        at != removalAt || removalAt.isAfter(now)
    }.keys
}
