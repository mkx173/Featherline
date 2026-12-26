package com.mkx.hrttracker.model.medication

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
