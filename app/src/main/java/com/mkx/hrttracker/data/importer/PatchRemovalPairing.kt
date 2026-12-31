package com.mkx.hrttracker.data.importer

// Which removal row ends which patch application, as each source pairs them, so an import gives
// each patch the removal time its own levels used, and no "Remove patch" record. Pure, for the
// iOS port.

internal enum class PatchHormone { E2, T }

internal data class ImportPatchEvent(
    val id: String,
    val timeH: Double,
    val isRemoval: Boolean,
    val hormone: PatchHormone?,
    // hrt.mahiro.uk: the planned wear, and what it sorts patches put on at the same moment by.
    val plannedWearH: Double? = null,
    val doseMg: Double = 0.0,
    val releaseRate: Double = 0.0,
    val ester: String = "",
    // hrt.transmtf.com and Kira: extras.patchInstanceId of an application, extras.patchRemovalFor
    // of a removal.
    val instanceId: String? = null,
    val removalFor: String? = null,
    // Kira: the HRT mode the row is in. Each mode is simulated on its own.
    val mode: String? = null,
)

private const val PATCH_MIN_WEAR_H = 1.0
private const val PATCH_REMOVAL_GRACE_H = 24.0
private const val PATCH_MAX_OVERWEAR_H = 240.0

/**
 * hrt.mahiro.uk's pairing (patchRemovalTimes in src/domain/shared/patch.ts, 1.6.0): a removal
 * ends one patch, by plan within 24 h after its wear time, or else the newest patch up to 240 h
 * past it. Each mode is paired on its own. The removal ending each application, by application id.
 */
internal fun oyamaPatchRemovals(events: List<ImportPatchEvent>): Map<String, ImportPatchEvent> =
    events.groupBy { it.mode }.values.fold(emptyMap()) { pairs, inMode -> pairs + oyamaModePatchRemovals(inMode) }

private fun oyamaModePatchRemovals(events: List<ImportPatchEvent>): Map<String, ImportPatchEvent> {
    val applies = events.filter { !it.isRemoval }.sortedWith(
        compareBy<ImportPatchEvent>(
            { it.timeH },
            { it.plannedWearH ?: Double.POSITIVE_INFINITY },
            { it.doseMg },
            { it.releaseRate },
            { it.ester },
            { it.id },
        ),
    )
    // A removal naming a hormone goes before one that names neither, which can take either.
    val removals = events.filter { it.isRemoval }
        .sortedWith(compareBy({ it.timeH }, { it.hormone?.ordinal ?: PatchHormone.entries.size }))

    val removedBy = HashMap<Int, ImportPatchEvent>() // index in applies -> removal
    val open = mutableListOf<Int>() // unpaired applications, oldest first
    var next = 0
    for (removal in removals) {
        while (next < applies.size && applies[next].timeH <= removal.timeH - PATCH_MIN_WEAR_H) open += next++
        // A patch whose wear time ended more than the grace period ago is never matched by plan again.
        open.removeAll { i ->
            val wear = applies[i].plannedWearH
            wear != null && applies[i].timeH + wear + PATCH_REMOVAL_GRACE_H < removal.timeH
        }
        fun fits(i: Int) = removal.hormone == null || applies[i].hormone == removal.hormone
        val byPlan = open.firstOrNull(::fits)
        if (byPlan != null) {
            removedBy[byPlan] = removal
            open.remove(byPlan)
            continue
        }
        // Otherwise the newest patch of that hormone put on before it, if unpaired and within
        // PATCH_MAX_OVERWEAR_H of its plan. Patches put on at the same moment go in sorted order.
        var last = next - 1
        while (last >= 0 && !fits(last)) last--
        if (last < 0) continue
        var first = last
        while (first > 0 && applies[first - 1].timeH == applies[last].timeH) first--
        for (i in first..last) {
            if (!fits(i) || i in removedBy) continue
            if (removal.timeH > applies[i].timeH + (applies[i].plannedWearH ?: 0.0) + PATCH_MAX_OVERWEAR_H) continue
            removedBy[i] = removal
            break
        }
    }
    return removedBy.entries.associate { (i, removal) -> applies[i].id to removal }
}

/**
 * hrt.transmtf.com's pairing (findPatchRemovalForApply in pk.ts, F22): the earliest removal naming
 * the patch (patchRemovalFor = its patchInstanceId, else its id) at or after it went on; failing
 * that, the earliest removal naming none (data from before F22) strictly after it, whatever its
 * hormone. One removal naming none can end several patches.
 */
internal fun transmtfPatchRemovals(events: List<ImportPatchEvent>): Map<String, ImportPatchEvent> {
    val removals = events.filter { it.isRemoval }
    return events.filter { !it.isRemoval }.mapNotNull { apply ->
        val instanceId = apply.instanceId ?: apply.id
        val removal = removals.earliest { it.removalFor == instanceId && it.timeH >= apply.timeH }
            ?: removals.earliest { it.removalFor == null && it.timeH > apply.timeH }
        removal?.let { apply.id to it }
    }.toMap()
}

/**
 * Kira HRT Tracker's pairing (patchRemovalTimes in logic.ts, 2.7.0): a removal naming a patch ends
 * that one. Then each removal naming none ends a patch of its hormone that went on before it: the
 * oldest with no wear time or within 24 h after it, or else the newest with a wear time, up to
 * 240 h past it. A row of neither hormone fits any. One removal ends one patch.
 */
internal fun kiraPatchRemovals(events: List<ImportPatchEvent>): Map<String, ImportPatchEvent> = buildMap {
    events.groupBy { it.mode }.values.forEach { inMode ->
        val sorted = inMode.sortedBy { it.timeH }
        sorted.filter { it.isRemoval && it.removalFor != null }.forEach { removal ->
            sorted.firstOrNull { apply ->
                !apply.isRemoval && apply.timeH <= removal.timeH && apply.id !in this &&
                    (apply.instanceId ?: apply.id) == removal.removalFor
            }?.let { apply -> put(apply.id, removal) }
        }
        val onSkin = mutableListOf<ImportPatchEvent>()
        sorted.forEach { event ->
            if (!event.isRemoval) {
                if (event.id !in this) onSkin += event
                return@forEach
            }
            if (event.removalFor != null) return@forEach
            // Whether the removal comes no more than [pastPlan] hours after the patch's wear time.
            fun ImportPatchEvent.within(pastPlan: Double) =
                plannedWearH?.let { event.timeH <= timeH + it + pastPlan }
            fun fits(apply: ImportPatchEvent) = apply.timeH < event.timeH &&
                (event.hormone == null || apply.hormone == null || apply.hormone == event.hormone)
            val index = onSkin.indexOfFirst { fits(it) && it.within(PATCH_REMOVAL_GRACE_H) != false }
                .takeIf { it >= 0 }
                ?: onSkin.indexOfLast { fits(it) && it.within(PATCH_MAX_OVERWEAR_H) == true }
            if (index >= 0) put(onSkin.removeAt(index).id, event)
        }
    }
}

/**
 * HRT Recorder's pairing (EventModel.wearH in PkEngine.kt): the earliest removal of the patch's
 * hormone strictly after it went on. One removal can end several patches.
 */
internal fun noMtfPatchRemovals(events: List<ImportPatchEvent>): Map<String, ImportPatchEvent> {
    val removals = events.filter { it.isRemoval }
    return events.filter { !it.isRemoval }.mapNotNull { apply ->
        removals.earliest { it.hormone == apply.hormone && it.timeH > apply.timeH }?.let { apply.id to it }
    }.toMap()
}

// The first of the earliest, as the sources take it from a list sorted by time.
private fun List<ImportPatchEvent>.earliest(predicate: (ImportPatchEvent) -> Boolean): ImportPatchEvent? =
    filter(predicate).minByOrNull { it.timeH }
