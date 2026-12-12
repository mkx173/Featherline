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

    /** Its own removal time: taken off by hand. */
    data class OwnRemoval(override val afterH: Double) : PatchEnd<Nothing>

    /** A "Remove patch" record after it went on. */
    data class RemovalRecord<R>(override val afterH: Double, val removal: R) : PatchEnd<R>
}

/**
 * The one end rule, for the estimate and for a patch's status. A patch's own end is its removal
 * time, else its wear time; it ends then, or at the first "Remove patch" after it went on when
 * that comes sooner, else never. [removals] are the "Remove patch" events that can end it, at
 * [removalAfterH] hours after it went on; one at the same instant as it went on ends the patch
 * before it, and one at the instant of its own end leaves that end its own. A patch with no wear
 * time and no removal time of its own ends at the next "Remove patch", as every patch did in
 * v1.4.2.
 */
fun <R> patchEnd(
    wearHours: Double?,
    ownRemovalAfterH: Double?,
    removals: Sequence<R>,
    removalAfterH: (R) -> Double,
): PatchEnd<R> {
    val removal = removals
        .map { removal -> removal to removalAfterH(removal) }
        .filter { (_, afterH) -> afterH > 0.0 }
        .minByOrNull { (_, afterH) -> afterH }
    val own = ownRemovalAfterH?.let { PatchEnd.OwnRemoval(it) }
        ?: wearHours?.takeIf { it.isFinite() && it > 0.0 }?.let { PatchEnd.WearTime(it) }
    // Its own end first: a tie stays its own.
    return listOfNotNull(own, removal?.let { (record, afterH) -> PatchEnd.RemovalRecord(afterH, record) })
        .minByOrNull { end -> end.afterH }
        ?: PatchEnd.Never
}

sealed interface PatchStatus {
    /** On at the time; [until] is when it comes off, null when it is worn until removed. */
    data class Wearing(val until: Instant?) : PatchStatus

    /** Ended by its wear time. */
    data class RemovedAutomatically(val at: Instant) : PatchStatus

    /**
     * Ended by its own removal time, or by the "Remove patch" record [removalRecordUuid]: that
     * time is edited on the record, not on the patch.
     */
    data class RemovedManually(val at: Instant, val removalRecordUuid: UUID?) : PatchStatus
}

/**
 * A PATCH_ON [record] and the "Remove patch" record that can end it: the first one after it went
 * on. Nothing here follows the clock, so it can be cached; the status is read from it at a time.
 */
data class PatchFacts(
    val record: MedicationLogEntry,
    val laterRemoval: MedicationLogEntry? = null,
) {
    val end: PatchEnd<MedicationLogEntry>
        get() = patchEnd(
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

    /** How much of its wear time is worn, 0..1, for the ring; null when off or without one. */
    fun wornShareAt(now: Instant): Double? {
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

/** Every PATCH_ON in [records] with the first PATCH_OFF after it. */
fun patchFacts(records: List<MedicationLogEntry>): List<PatchFacts> {
    // By time, a stable sort: of two at one instant the first listed stays first, as [firstRemovalAfter].
    val removals = records
        .filter { record -> record.applicationType == MedicationApplicationType.PATCH_OFF }
        .sortedBy(MedicationLogEntry::appliedAt)
    return records
        .filter { record -> record.applicationType == MedicationApplicationType.PATCH_ON }
        .map { patch ->
            // Never 0, so the search lands on the first removal after the patch.
            val found = removals.binarySearch { removal -> if (removal.appliedAt.isAfter(patch.appliedAt)) 1 else -1 }
            PatchFacts(record = patch, laterRemoval = removals.getOrNull(-found - 1))
        }
}

/**
 * The one pairing rule: the "Remove patch" that can end a patch put on at [appliedAt] is the first
 * of [removals] after it (of two at the same instant, the first listed), whatever its hormone:
 * there is the one "Remove patch", and its records are all stored as estradiol.
 */
fun <R> firstRemovalAfter(
    appliedAt: Instant,
    removals: Iterable<R>,
    removedAt: (R) -> Instant,
): R? = removals.asSequence()
    .filter { removal -> removedAt(removal).isAfter(appliedAt) }
    .minByOrNull(removedAt)

/** The "Remove patch" record of [removals] that can end [patch] ([firstRemovalAfter]). */
fun removalOf(patch: MedicationLogEntry, removals: Iterable<MedicationLogEntry>): MedicationLogEntry? =
    firstRemovalAfter(
        patch.appliedAt,
        removals.asSequence().filter { removal -> removal.applicationType == MedicationApplicationType.PATCH_OFF }.asIterable(),
        MedicationLogEntry::appliedAt,
    )

/**
 * The keys of [removals] that end one of [patches], each its application time and its own end (its
 * removal time, else its wear time's end; null with neither): the first removal after the patch,
 * when that comes before its own end ([patchEnd]). Deleting any other removal moves none of
 * those patches' ends; list the removals to keep first, so a tie keeps one of them.
 */
fun <K> removalsEndingPatches(
    patches: Iterable<Pair<Instant, Instant?>>,
    removals: Map<K, Instant>,
): Set<K> = patches.mapNotNullTo(mutableSetOf()) { (appliedAt, ownEnd) ->
    firstRemovalAfter(appliedAt, removals.entries) { it.value }
        ?.takeIf { removal -> ownEnd == null || removal.value.isBefore(ownEnd) }
        ?.key
}

/**
 * The patches that are, or may still be, on the Patch card at [now] or later: on (or put on
 * later; with no end, for [EndlessPatchOnCardFor]), or removed automatically in the last 24 hours. Time
 * only takes patches off it.
 */
fun <T> List<T>.shownFrom(now: Instant, patch: (T) -> PatchFacts): List<T> = filter { item ->
    when (val status = patch(item).statusAt(now)) {
        is PatchStatus.Wearing -> status.until != null || !patch(item).record.appliedAt.isBefore(now.minus(EndlessPatchOnCardFor))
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
 * How long the Patch card shows a patch with no end: one put on before that was most likely taken
 * off without a record. Ten days, the longest wear time the wheels offer, so a weekly patch
 * changed late is still on the card (the user's calls, 2026-12-12; it was the estimate's 180-day
 * lookback, which listed every patch of someone who never logged a removal). Its status still
 * reads worn, and the estimate still counts it.
 */
val EndlessPatchOnCardFor: Duration = Duration.ofDays(10)
private const val MILLIS_PER_HOUR = 3_600_000.0
