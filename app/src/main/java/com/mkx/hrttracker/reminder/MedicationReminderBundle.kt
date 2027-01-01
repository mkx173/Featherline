package com.mkx.hrttracker.reminder

import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.askedCounts
import com.mkx.hrttracker.model.medication.isActive
import com.mkx.hrttracker.model.medication.toStorageValue
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.statusOf
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.util.UUID

data class MedicationReminderSlot(
    val groupUuid: UUID,
    val scheduledAt: LocalDateTime,
    val scheduleTimeUuid: UUID?,
)

data class MedicationReminderBundleItem(
    val slot: MedicationReminderSlot,
    val groupName: String,
    /** What the dose still misses. */
    val medications: List<MedicationGroupMedication>,
    /** How much of each the dose asks for, taken or not. */
    val askedCounts: Map<MedicationSignature, Int> = emptyMap(),
)

/**
 * One unit-of-work for the "Log all" notification action: a slot plus the
 * signature of one medication that was displayed at notification time.
 * Shipped in PendingIntent extras so the action handler logs exactly what
 * the user saw — never something added (or deleted) between the notification
 * appearing and the tap.
 */
data class MedicationReminderLogTarget(
    val slot: MedicationReminderSlot,
    val signature: MedicationSignature,
    /** How much of it the dose asked for then. Null from a reminder an older version posted. */
    val askedCount: Int? = null,
)

data class MedicationReminderBundle(
    val scheduledAt: LocalDateTime,
    val items: List<MedicationReminderBundleItem>,
) {
    val slots: List<MedicationReminderSlot>
        get() = items.map(MedicationReminderBundleItem::slot)

    val logTargets: List<MedicationReminderLogTarget>
        get() = items.flatMap { item ->
            item.medications.map { medication ->
                val signature = MedicationSignature.fromGroupMedication(medication)
                MedicationReminderLogTarget(item.slot, signature, item.askedCounts[signature])
            }
        }

    val notificationTag: String
        get() = medicationReminderNotificationTag(slots)

    /**
     * Changes whenever what the notification shows or logs would: its doses, plan
     * names, and each medication's signature, count, name, strength and unit. Not
     * stock, which every log moves. Built from strings so it survives a restart.
     */
    val contentHash: String
        get() = UUID.nameUUIDFromBytes(
            items.joinToString(separator = "\n") { item ->
                listOf(item.slot.toStorageValue(), item.groupName)
                    .plus(
                        item.medications.map { medication ->
                            listOf(
                                MedicationSignature.fromGroupMedication(medication).toStorageValue(),
                                medication.count,
                                medication.medicine?.displayName,
                                medication.medicine?.preparation,
                                medication.medicine?.displayDoseUnit,
                            ).joinToString(separator = "|")
                        }
                    )
                    .joinToString(separator = ";")
            }.toByteArray(StandardCharsets.UTF_8)
        ).toString()
}

/**
 * [MedicationReminderBundle.contentHash], and whether the post hid its medications: a change to
 * either calls for a repost. The same as the plain hash when shown, as an older build posted it.
 */
internal fun MedicationReminderBundle.postedContentHash(hideMedicationDetails: Boolean): String =
    if (hideMedicationDetails) "$contentHash/hidden" else contentHash

/** A dose reminder on screen: the doses it names, and [postedContentHash] when posted. */
data class ShownDoseReminder(
    val slots: List<MedicationReminderSlot>,
    val contentHash: String?,
)

/** [group]'s reminder for its doses at [scheduledAt], with what each still misses; null with none. */
internal fun buildMedicationReminderBundle(
    scheduledAt: LocalDateTime,
    group: MedicationGroup,
    entries: List<MedicationLogEntry>,
): MedicationReminderBundle? {
    if (!group.isActive() || !group.notificationsEnabled || group.medications.isEmpty()) {
        return null
    }
    val timeline = group.timeline
    val items = timeline.dosesAt(scheduledAt)
        .mapNotNull { dose ->
            val missingCounts = timeline.statusOf(dose, entries).missing
            // A dose logged late, outside its window, is taken: only what the slot
            // still misses is reminded, and nothing once it misses nothing. One row per
            // medication, with what is left of it, as Log now writes.
            val displayedMedications = dose.medications
                .distinctBy(MedicationSignature::fromGroupMedication)
                .mapNotNull { medication ->
                    missingCounts[MedicationSignature.fromGroupMedication(medication)]
                        ?.let { missing -> medication.copy(count = missing) }
                }
            if (displayedMedications.isEmpty()) {
                return@mapNotNull null
            }
            MedicationReminderBundleItem(
                slot = MedicationReminderSlot(
                    groupUuid = group.uuid,
                    scheduledAt = dose.scheduledFor,
                    scheduleTimeUuid = dose.scheduleTimeUuid,
                ),
                groupName = group.name,
                medications = displayedMedications,
                askedCounts = dose.medications.askedCounts(),
            )
        }
        .toList()

    return items
        .takeIf(List<MedicationReminderBundleItem>::isNotEmpty)
        ?.let { bundleItems ->
            MedicationReminderBundle(
                scheduledAt = scheduledAt,
                items = bundleItems,
            )
        }
}

/**
 * The part of a reminder on screen for [group]'s [slots] whose doses are still pending, built as
 * a fresh post for the same dose time would be, or null when none are left.
 */
internal fun remainingMedicationReminderBundle(
    slots: List<MedicationReminderSlot>,
    group: MedicationGroup,
    entries: List<MedicationLogEntry>,
): MedicationReminderBundle? {
    val items = slots.map(MedicationReminderSlot::scheduledAt).distinct().sorted()
        .flatMap { scheduledAt ->
            buildMedicationReminderBundle(scheduledAt = scheduledAt, group = group, entries = entries)
                ?.items.orEmpty()
        }
        .filter { item -> item.slot in slots }
    return items.takeIf(List<MedicationReminderBundleItem>::isNotEmpty)?.let { bundleItems ->
        MedicationReminderBundle(
            scheduledAt = bundleItems.minOf { item -> item.slot.scheduledAt },
            items = bundleItems,
        )
    }
}

/**
 * Whether the dose at [slot] has had its day at [now]: the plan's next dose at the same schedule
 * time has come (tomorrow's, for a daily plan), or would have if a change hadn't taken that time
 * away. Its reminder on screen goes then, so missed ones don't pile up. v1.4.2's snooze lifetime,
 * the same bound.
 */
internal fun MedicationGroup.doseLifetimeEnded(slot: MedicationReminderSlot, now: LocalDateTime): Boolean =
    timeline.slotAgainAt(slot.scheduleTimeUuid, slot.scheduledAt)?.isAfter(now) == false

internal fun medicationReminderNotificationTag(slots: List<MedicationReminderSlot>): String {
    val sortedSlotValues = slots.map(MedicationReminderSlot::toStorageValue).sorted()
    val joinedSlotValues = sortedSlotValues.joinToString(separator = ";")
    val bundleUuid = UUID.nameUUIDFromBytes(joinedSlotValues.toByteArray(StandardCharsets.UTF_8))
    val scheduledAt = slots.minOfOrNull(MedicationReminderSlot::scheduledAt)
        ?: LocalDateTime.MIN
    return "$DOSE_REMINDER_TAG_PREFIX$scheduledAt/$bundleUuid"
}

internal const val DOSE_REMINDER_TAG_PREFIX = "medication-reminder/"

internal fun MedicationReminderSlot.toStorageValue(): String {
    return listOf(
        groupUuid.toString(),
        scheduleTimeUuid?.toString().orEmpty(),
        scheduledAt.toString(),
    ).joinToString(separator = "|")
}

internal fun medicationReminderSlotFromStorageValue(value: String): MedicationReminderSlot? {
    val parts = value.split("|", limit = 3)
    if (parts.size != 3) {
        return null
    }
    return runCatching {
        MedicationReminderSlot(
            groupUuid = UUID.fromString(parts[0]),
            scheduleTimeUuid = parts[1].takeIf(String::isNotBlank)?.let(UUID::fromString),
            scheduledAt = LocalDateTime.parse(parts[2]),
        )
    }.getOrNull()
}

// `<slotStorageValue>;<signatureStorageValue>`, then `;<askedCount>` where it is known. The first
// two use `|` internally; `;` is unused by either, so the split is unambiguous.
internal fun MedicationReminderLogTarget.toStorageValue(): String {
    return listOfNotNull(slot.toStorageValue(), signature.toStorageValue(), askedCount).joinToString(separator = ";")
}

internal fun medicationReminderLogTargetFromStorageValue(value: String): MedicationReminderLogTarget? {
    val parts = value.split(";", limit = 3)
    if (parts.size < 2) {
        return null
    }
    val slot = medicationReminderSlotFromStorageValue(parts[0]) ?: return null
    val signature = MedicationSignature.fromStorageValue(parts[1]) ?: return null
    return MedicationReminderLogTarget(slot = slot, signature = signature, askedCount = parts.getOrNull(2)?.toIntOrNull())
}
