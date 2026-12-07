package com.mkx.hrttracker.model.pk

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class PatchWearTest {
    private fun apply(timeH: Double, plannedWearH: Double? = null) = event(PkRoute.PATCH_APPLY, timeH, plannedWearH)
    private fun remove(timeH: Double) = event(PkRoute.PATCH_REMOVE, timeH, null)
    private fun event(route: PkRoute, timeH: Double, plannedWearH: Double?) = PkDoseEvent(
        id = UUID.randomUUID(),
        sourceGroupUuid = null,
        hormone = PkHormone.ESTRADIOL,
        route = route,
        timeH = timeH,
        doseMg = 0.0,
        compound = PkCompound.E2,
        releaseRateMcgPerDay = 100.0,
        plannedWearH = plannedWearH,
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
    fun `an early removal or one within the grace ends it`() {
        assertEquals(40.0, wear(apply(0.0, 84.0), remove(40.0)), 0.0)
        assertEquals(84.0 + 24.0, wear(apply(0.0, 84.0), remove(84.0 + 24.0)), 0.0)
    }

    @Test
    fun `a late removal moves the newest patch's end later, up to the overwear cap`() {
        assertEquals(200.0, wear(apply(0.0, 84.0), remove(200.0)), 0.0)
        assertEquals(84.0, wear(apply(0.0, 84.0), remove(84.0 + 241.0)), 0.0)
    }

    @Test
    fun `a late removal leaves an older, replaced patch on plan`() {
        val old = apply(0.0, 84.0)
        val newer = apply(84.0, 84.0)
        val removal = remove(168.0)
        assertEquals(84.0, wear(old, newer, removal), 0.0)
        assertEquals(84.0, wear(newer, old, removal), 0.0)
    }

    @Test
    fun `a removal at the same instant as an apply ends the previous patch only`() {
        val old = apply(0.0, 84.0)
        val swap = remove(84.0)
        val next = apply(84.0, 84.0)
        assertEquals(84.0, wear(old, swap, next), 0.0)
        assertEquals(84.0, wear(next, old, swap), 0.0)
    }
}
