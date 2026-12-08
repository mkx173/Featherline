package com.mkx.hrttracker.data.importer

// hrt.mahiro.uk's patch pairing (patchRemovalTimes in src/domain/shared/patch.ts, 1.6.0), ported
// so an import keeps the wear its levels used. There a removal pairs with one patch, and may end a
// timed patch after its wear time: by plan within 24 h of it, or, for the newest patch, up to 240 h
// past it. Here a removal never lengthens a patch, so the importer puts the longer wear on the record.
// Pure, for the iOS port.

internal enum class PatchHormone { E2, T }

internal data class OyamaPatchEvent(
    val id: String,
    val timeH: Double,
    val isRemoval: Boolean,
    val hormone: PatchHormone?,
    val plannedWearH: Double? = null,
    val doseMg: Double = 0.0,
    val releaseRate: Double = 0.0,
    val ester: String = "",
)

private const val PATCH_MIN_WEAR_H = 1.0
private const val PATCH_REMOVAL_GRACE_H = 24.0
private const val PATCH_MAX_OVERWEAR_H = 240.0

/** Hours each patch application stayed on until the removal paired with it, by application id. */
internal fun oyamaPatchWornHours(events: List<OyamaPatchEvent>): Map<String, Double> {
    val applies = events.filter { !it.isRemoval }.sortedWith(
        compareBy<OyamaPatchEvent>(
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

    val removedAt = HashMap<Int, Double>() // index in applies -> removal time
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
            removedAt[byPlan] = removal.timeH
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
            if (!fits(i) || i in removedAt) continue
            if (removal.timeH > applies[i].timeH + (applies[i].plannedWearH ?: 0.0) + PATCH_MAX_OVERWEAR_H) continue
            removedAt[i] = removal.timeH
            break
        }
    }
    return removedAt.entries.associate { (i, timeH) -> applies[i].id to timeH - applies[i].timeH }
}
