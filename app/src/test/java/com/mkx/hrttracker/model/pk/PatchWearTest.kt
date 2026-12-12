package com.mkx.hrttracker.model.pk

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class PatchWearTest {
    private fun apply(timeH: Double, plannedWearH: Double? = null) = event(PkRoute.PATCH_APPLY, timeH, plannedWearH)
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
    fun `a planned patch with no removal comes off on plan`() {
        assertEquals(84.0, wear(apply(0.0, 84.0)), 0.0)
    }

    @Test
    fun `a removal before the wear time ends it, one after changes nothing`() {
        assertEquals(40.0, wear(apply(0.0, 84.0), remove(40.0)), 0.0)
        assertEquals(84.0, wear(apply(0.0, 84.0), remove(84.0 + 20.0)), 0.0)
        assertEquals(84.0, wear(apply(0.0, 84.0), remove(200.0)), 0.0)
    }

    @Test
    fun `a removal ends every patch on at its time, each no later than its own wear time`() {
        val old = apply(0.0, 84.0)
        val newer = apply(84.0, 84.0)
        val removal = remove(120.0)
        assertEquals(84.0, wear(old, newer, removal), 0.0)
        assertEquals(36.0, wear(newer, old, removal), 0.0)
    }

    @Test
    fun `a removal at the same instant as an apply ends the previous patch only`() {
        val old = apply(0.0, 84.0)
        val swap = remove(84.0)
        val next = apply(84.0, 84.0)
        assertEquals(84.0, wear(old, swap, next), 0.0)
        assertEquals(84.0, wear(next, old, swap), 0.0)
    }

    @Test
    fun `a scheduled removal ends a patch early and never extends it`() {
        assertEquals(40.0, wear(apply(0.0, 84.0), remove(40.0, isPlanned = true)), 0.0)
        assertEquals(84.0, wear(apply(0.0, 84.0), remove(96.0, isPlanned = true)), 0.0)
        assertEquals(84.0, wear(apply(0.0, 84.0), remove(168.0, isPlanned = true)), 0.0)
    }

    @Test
    fun `a scheduled removal after the wear time leaves the estimate before it unchanged`() {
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
    fun `its own removal time stands in for its wear time, and a removal record still ends it sooner`() {
        fun removed(timeH: Double, plannedWearH: Double?, removedAtH: Double) =
            apply(timeH, plannedWearH).copy(patchRemovedAtH = removedAtH)
        assertEquals(30.0, wear(removed(10.0, 84.0, removedAtH = 40.0)), 0.0)
        // Worn past its wear time, until it was taken off.
        assertEquals(100.0, wear(removed(10.0, 84.0, removedAtH = 110.0)), 0.0)
        assertEquals(20.0, wear(removed(10.0, 84.0, removedAtH = 110.0), remove(30.0)), 0.0)
        assertEquals(30.0, wear(removed(10.0, null, removedAtH = 40.0), remove(50.0)), 0.0)
    }
}
