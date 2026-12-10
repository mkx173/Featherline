package com.mkx.hrttracker.model.medication

import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToLong

/** When a patch comes off, in hours after it went on, and what takes it off. */
sealed interface PatchEnd<out R> {
    val afterH: Double

    /** Worn until removed. */
    data object Never : PatchEnd<Nothing> {
        override val afterH = Double.POSITIVE_INFINITY
    }

    /** Its wear time ran out: removed automatically. */
    data class WearTime(override val afterH: Double) : PatchEnd<Nothing>

    /** Its own removal time (a new patch). */
    data class OwnRemoval(override val afterH: Double) : PatchEnd<Nothing>

    /** A "Remove patch" record (a legacy patch). */
    data class RemovalRecord<R>(override val afterH: Double, val removal: R) : PatchEnd<R>
}

/**
 * The one end rule, for the estimate and for a patch's status. [removals] are the "Remove patch"
 * events of the patch's hormone and compound, at [removalAfterH] hours after it went on.
 *
 * A legacy patch ends at the first removal after it, else never, as before patches had a wear
 * time (v1.4.2): its wear time, if it has one, counts for nothing. A removal at the same instant
 * as it went on ends the patch before it. Any other patch ends at its own removal time, else its
 * wear time, else never; removals never touch it.
 */
fun <R> patchEnd(
    legacy: Boolean,
    wearHours: Double?,
    ownRemovalAfterH: Double?,
    removals: Sequence<R>,
    removalAfterH: (R) -> Double,
): PatchEnd<R> {
    val wearH = wearHours?.takeIf { it.isFinite() && it > 0.0 }
    if (!legacy) {
        return ownRemovalAfterH?.let { PatchEnd.OwnRemoval(it) }
            ?: wearH?.let { PatchEnd.WearTime(it) }
            ?: PatchEnd.Never
    }
    val removal = removals
        .map { removal -> removal to removalAfterH(removal) }
        .filter { (_, afterH) -> afterH > 0.0 }
        .minByOrNull { (_, afterH) -> afterH }
        ?: return PatchEnd.Never
    return PatchEnd.RemovalRecord(removal.second, removal.first)
}

sealed interface PatchStatus {
    /** On at the time; [until] is when it comes off, null when it is worn until removed. */
    data class Wearing(val until: Instant?) : PatchStatus

    /** Ended by its wear time. */
    data class RemovedAutomatically(val at: Instant) : PatchStatus

    /**
     * Ended by its own removal time, or, for a legacy patch, by the "Remove patch" record
     * [legacyRemovalRecordUuid]: that time is edited on the record, not on the patch.
     */
    data class RemovedManually(val at: Instant, val legacyRemovalRecordUuid: UUID?) : PatchStatus
}

/**
 * A PATCH_ON [record] and the "Remove patch" records that can end it: the first one of its
 * category after it went on, when it is legacy. Nothing here follows the clock, so it can be
 * cached; the status is read from it at a time.
 */
data class PatchFacts(
    val record: MedicationLogEntry,
    val laterRemoval: MedicationLogEntry? = null,
) {
    val end: PatchEnd<MedicationLogEntry>
        get() = patchEnd(
            legacy = record.patchLegacy,
            wearHours = record.patchWearHours,
            ownRemovalAfterH = record.patchRemovedAt?.let(::hoursAfterApplied),
            removals = listOfNotNull(laterRemoval).asSequence(),
        ) { removal -> hoursAfterApplied(removal.appliedAt) }

    /** When it comes off; null when worn until removed. */
    val endsAt: Instant?
        get() = when (val end = end) {
            PatchEnd.Never -> null
            is PatchEnd.WearTime -> patchWearEndsAt(record.appliedAt, end.afterH)
            is PatchEnd.OwnRemoval -> record.patchRemovedAt
            is PatchEnd.RemovalRecord -> end.removal.appliedAt
        }

    fun statusAt(now: Instant): PatchStatus {
        val endsAt = endsAt
        if (endsAt == null || endsAt.isAfter(now)) return PatchStatus.Wearing(endsAt)
        return when (val end = end) {
            is PatchEnd.RemovalRecord -> PatchStatus.RemovedManually(endsAt, end.removal.uuid)
            is PatchEnd.OwnRemoval -> PatchStatus.RemovedManually(endsAt, null)
            else -> PatchStatus.RemovedAutomatically(endsAt)
        }
    }

    /** How much of its wear time is worn, 0..1, for the ring; null when off or without one (legacy: always). */
    fun wornShareAt(now: Instant): Double? {
        if (record.patchLegacy) return null
        val wearH = record.patchWearHours?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        if (statusAt(now) !is PatchStatus.Wearing) return null
        return (hoursAfterApplied(now) / wearH).coerceIn(0.0, 1.0)
    }

    private fun hoursAfterApplied(at: Instant): Double =
        Duration.between(record.appliedAt, at).toMillis() / MILLIS_PER_HOUR
}

/** The status line of a day-list row that shows a patch's put-on record. */
enum class PatchRecordStatus { WEARING, REMOVED }

/**
 * What the day-list row of the records [recordUuids] reads under its time: Wearing while one of
 * their patches is on at [now], Removed once they are all off; null when none is a patch put on by
 * [now] (a record logged ahead of time), for the row's usual status.
 */
fun patchRecordStatus(
    recordUuids: Collection<UUID>,
    patchesByUuid: Map<UUID, PatchFacts>,
    now: Instant,
): PatchRecordStatus? {
    val patches = recordUuids.mapNotNull(patchesByUuid::get)
        .filter { patch -> !patch.record.appliedAt.isAfter(now) }
        .ifEmpty { return null }
    return if (patches.any { patch -> patch.statusAt(now) is PatchStatus.Wearing }) {
        PatchRecordStatus.WEARING
    } else {
        PatchRecordStatus.REMOVED
    }
}

/** When a patch put on at [appliedAt] comes off by its wear time of [wearHours]. */
fun patchWearEndsAt(appliedAt: Instant, wearHours: Double): Instant =
    appliedAt.plusMillis((wearHours * MILLIS_PER_HOUR).roundToLong())

/** Every PATCH_ON in [records] with the first PATCH_OFF of its category after it, when legacy. */
fun patchFacts(records: List<MedicationLogEntry>): List<PatchFacts> {
    val removals = records.filter { record -> record.applicationType == MedicationApplicationType.PATCH_OFF }
    return records
        .filter { record -> record.applicationType == MedicationApplicationType.PATCH_ON }
        .map { patch -> PatchFacts(record = patch, laterRemoval = legacyRemovalOf(patch, removals)) }
}

/**
 * The one pairing rule: a legacy patch of [category] put on at [appliedAt] ends at the first of
 * [removals] of its category after it (of two at the same instant, the first listed).
 */
fun <R, C> firstRemovalAfter(
    category: C,
    appliedAt: Instant,
    removals: Iterable<R>,
    categoryOf: (R) -> C,
    removedAt: (R) -> Instant,
): R? = removals.asSequence()
    .filter { removal -> categoryOf(removal) == category && removedAt(removal).isAfter(appliedAt) }
    .minByOrNull(removedAt)

/** The "Remove patch" record of [removals] that ends [patch] ([firstRemovalAfter]); null unless it is legacy. */
fun legacyRemovalOf(patch: MedicationLogEntry, removals: Iterable<MedicationLogEntry>): MedicationLogEntry? =
    if (!patch.patchLegacy) {
        null
    } else {
        firstRemovalAfter(
            patch.category,
            patch.appliedAt,
            removals.asSequence().filter { removal -> removal.applicationType == MedicationApplicationType.PATCH_OFF }.asIterable(),
            MedicationLogEntry::category,
            MedicationLogEntry::appliedAt,
        )
    }

/**
 * The keys of [removals] that end one of [legacyPatches] ([firstRemovalAfter]). Deleting any other
 * removal moves none of those patches' ends; list the removals to keep first, so a tie keeps one of
 * them. Each patch and removal is its category and its time.
 */
fun <K, C> removalsEndingLegacyPatches(
    legacyPatches: Iterable<Pair<C, Instant>>,
    removals: Map<K, Pair<C, Instant>>,
): Set<K> = legacyPatches.mapNotNullTo(mutableSetOf()) { (category, appliedAt) ->
    firstRemovalAfter(category, appliedAt, removals.entries, { it.value.first }, { it.value.second })?.key
}

/**
 * The patches that are, or may still be, on the Patch card at [now] or later: on (or put on
 * later; with no end, for [PatchWornAtMost]), or removed automatically in the last 24 hours. Time
 * only takes patches off it.
 */
fun <T> List<T>.shownFrom(now: Instant, patch: (T) -> PatchFacts): List<T> = filter { item ->
    when (val status = patch(item).statusAt(now)) {
        is PatchStatus.Wearing -> status.until != null || !patch(item).record.appliedAt.isBefore(now.minus(PatchWornAtMost))
        is PatchStatus.RemovedAutomatically -> !status.at.isBefore(now.minus(PatchCardRemovedFor))
        is PatchStatus.RemovedManually -> false
    }
}

/** The Patch card at [now]: each patch on, or removed automatically in the last 24 hours, oldest first. */
fun <T> List<T>.onCardAt(now: Instant, patch: (T) -> PatchFacts): List<Pair<T, PatchStatus>> =
    shownFrom(now, patch)
        .filter { item -> !patch(item).record.appliedAt.isAfter(now) }
        .sortedBy { item -> patch(item).record.appliedAt }
        .map { item -> item to patch(item).statusAt(now) }

private val PatchCardRemovedFor: Duration = Duration.ofHours(24)

/**
 * How long the screens show a patch with no end as on: the estimate's dose lookback
 * (PK_CALIBRATION_DOSE_LOOKBACK). One put on before that was taken off without a record.
 */
val PatchWornAtMost: Duration = Duration.ofDays(180)
private const val MILLIS_PER_HOUR = 3_600_000.0
