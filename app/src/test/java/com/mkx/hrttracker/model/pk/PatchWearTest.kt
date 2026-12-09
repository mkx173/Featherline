package com.mkx.hrttracker.model.pk

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class PatchWearTest {
    // The rule of v1.4.2, before patches had a wear time: the tests below that use apply are about
    // legacy patches, which only a removal ends.
    private fun apply(timeH: Double, plannedWearH: Double? = null) =
        event(PkRoute.PATCH_APPLY, timeH, plannedWearH).copy(patchLegacy = true)
    private fun newPatch(timeH: Double, plannedWearH: Double? = null, removedAtH: Double? = null) =
        event(PkRoute.PATCH_APPLY, timeH, plannedWearH).copy(patchRemovedAtH = removedAtH)
    private fun remove(timeH: Double, isPlanned: Boolean = false) = event(PkRoute.PATCH_REMOVE, timeH, null, isPlanned)
    private fun event(route: PkRoute, timeH: Double, plannedWearH: Double?, isPlanned: Boolean = false) = PkDoseEvent(
        id = UUID.randomUUID(),
        sourceGroupUuid = null,
        hormone = PkHormone.ESTRADIOL,
        route = route,
        timeH = timeH,
        doseMg = 0.0,
        compound = PkCompound.E2,
        releaseRateMcgPerDay = 100.0,
        plannedWearH = plannedWearH,
        isPlanned = isPlanned,
    )

    private fun wear(target: PkDoseEvent, vararg others: PkDoseEvent) =
        resolvePatchWearH(target, listOf(target, *others))

    @Test
    fun `without a plan a patch stays on until the next removal, or forever`() {
        assertEquals(50.0, wear(apply(0.0), remove(50.0)), 0.0)
        assertEquals(Double.POSITIVE_INFINITY, wear(apply(0.0)), 0.0)
    }

    @Test
    fun `a legacy patch's wear time counts for nothing, as before patches had one`() {
        assertEquals(Double.POSITIVE_INFINITY, wear(apply(0.0, 84.0)), 0.0)
        assertEquals(104.0, wear(apply(0.0, 84.0), remove(104.0)), 0.0)
    }

    @Test
    fun `a removal ends every patch on at its time`() {
        val old = apply(0.0, 84.0)
        val newer = apply(84.0, 84.0)
        val removal = remove(120.0)
        assertEquals(120.0, wear(old, newer, removal), 0.0)
        assertEquals(36.0, wear(newer, old, removal), 0.0)
    }

    @Test
    fun `a removal at the same instant as an apply ends the previous patch only`() {
        val old = apply(0.0)
        val swap = remove(84.0)
        val next = apply(84.0)
        assertEquals(84.0, wear(old, swap, next), 0.0)
        assertEquals(Double.POSITIVE_INFINITY, wear(next, old, swap), 0.0)
    }

    @Test
    fun `a scheduled removal ends a legacy patch at its time`() {
        assertEquals(40.0, wear(apply(0.0, 84.0), remove(40.0, isPlanned = true)), 0.0)
        assertEquals(96.0, wear(apply(0.0, 84.0), remove(96.0, isPlanned = true)), 0.0)
    }

    @Test
    fun `a scheduled removal leaves the estimate before it unchanged`() {
        val patch = apply(0.0, 84.0)
        fun estimateAt(hour: Double, vararg events: PkDoseEvent) = requireNotNull(
            PkSimulationEngine(
                events = listOf(*events),
                hormone = PkHormone.ESTRADIOL,
                bodyWeightKg = 60.0,
                startTimeH = 0.0,
                endTimeH = 168.0,
                numberOfSteps = 2,
            ).run(sampleTimeH = listOf(0.0, hour)).concentrationAt(hour)
        )
        val without = estimateAt(120.0, patch)
        val with = estimateAt(120.0, patch, remove(168.0, isPlanned = true))
        assertEquals(without, with, 0.0)
        // A removal recorded ahead for hour 104 and one scheduled for 96: neither reaches back to 90.
        val recorded = remove(104.0)
        assertEquals(estimateAt(90.0, patch, recorded), estimateAt(90.0, patch, recorded, remove(96.0, isPlanned = true)), 0.0)
    }

    @Test
    fun `a new patch ends at its removal time, else its wear time, else never`() {
        assertEquals(30.0, wear(newPatch(10.0, 84.0, removedAtH = 40.0)), 0.0)
        assertEquals(100.0, wear(newPatch(10.0, 84.0, removedAtH = 110.0)), 0.0)
        assertEquals(84.0, wear(newPatch(10.0, 84.0)), 0.0)
        assertEquals(Double.POSITIVE_INFINITY, wear(newPatch(10.0)), 0.0)
    }

    @Test
    fun `a removal record never touches a new patch, and still ends the legacy ones`() {
        val legacy = apply(0.0, 84.0)
        val new = newPatch(0.0, 84.0)
        val unplanned = newPatch(0.0)
        val removal = remove(40.0)
        assertEquals(40.0, wear(legacy, new, unplanned, removal), 0.0)
        assertEquals(84.0, wear(new, legacy, removal), 0.0)
        assertEquals(Double.POSITIVE_INFINITY, wear(unplanned, legacy, removal, remove(50.0, isPlanned = true)), 0.0)
    }
}
