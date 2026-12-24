package com.mkx.hrttracker.model.pk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * Broad literature range checks for the testosterone T0 v0 prototype model at 70 kg.
 * Kept separate from [PkTestosteroneGoldenTest] so exact regression pins and study
 * comparisons evolve independently.
 */
class PkTestosteroneAnchorTest {
    @Test
    fun t0v0CoreAndEsterParametersMatchPlan() {
        val core = PkCatalog.coreParams(PkHormone.TESTOSTERONE)
        assertEquals(1.3, core.vdPerKg, 0.0)
        assertEquals(0.55, core.kClear, 0.0)
        assertEquals(0.035, core.kClearInjection, 0.0)
        assertEquals(1.0, core.depotK1Correction, 0.0)
        assertEquals(0.0096, core.patchFallbackK1, 0.0)
        assertEquals(0.04, core.gelK1, 0.0)
        assertEquals(0.14, core.gelFMax, 0.0)

        assertEquals(0.6990135963743002, PkCatalog.activeFactor(PkCompound.TC), 1e-15)
        assertEquals(0.7199880176739311, PkCatalog.activeFactor(PkCompound.TE), 1e-15)
        assertEquals(0.6315305452156778, PkCatalog.activeFactor(PkCompound.TU), 1e-15)
        assertEquals(0.8, PkCatalog.subcutaneousK1Multiplier(PkCompound.TC), 0.0)
        assertEquals(0.8, PkCatalog.subcutaneousK1Multiplier(PkCompound.TE), 0.0)
        assertEquals(1.0, PkCatalog.subcutaneousK1Multiplier(PkCompound.TU), 0.0)
        assertEquals(0.020, requireNotNull(PkCatalog.oralBioavailability(PkCompound.TU)), 0.0)
        assertEquals(0.62, PkCatalog.oralFastedScale(PkCompound.TU), 0.0)
        assertEquals(0.4, requireNotNull(PkCatalog.oralKAbs(PkCompound.TU)), 0.0)
        assertEquals(3.0, PkCatalog.oralLagH(PkCompound.TU), 0.0)
    }

    @Test
    fun azmiro200MgImTcSingleDose() {
        val sampleTimes = (0..336).map { it.toDouble() }
        val result = PkSimulationEngine(
            events = listOf(
                dose(PkRoute.INJECTION, PkCompound.TC, 200.0 * PkCatalog.activeFactor(PkCompound.TC), 0.0),
            ),
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 336.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = sampleTimes)

        val peak = result.concentrations.max()
        val day14 = requireNotNull(result.concentrationAt(336.0))
        assertTrue(peak in 850.0..1350.0, "Azmiro 200 mg Cmax was $peak ng/dL")
        assertTrue(day14 in 180.0..450.0, "Azmiro 200 mg day 14 was $day14 ng/dL")
    }

    @Test
    fun xyosted75MgWeeklyScTeSteadyState() {
        val events = (0 until 12).map { week ->
            dose(
                route = PkRoute.INJECTION,
                compound = PkCompound.TE,
                doseMg = 75.0 * PkCatalog.activeFactor(PkCompound.TE),
                timeH = week * 168.0,
                isSubcutaneous = true,
            )
        }
        val windowStart = 11 * 168.0
        val sampleTimes = (0..168).map { windowStart + it }
        val result = PkSimulationEngine(
            events = events,
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 12 * 168.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = sampleTimes)

        val avg = result.concentrations.average()
        val trough = result.concentrations.min()
        val peak = result.concentrations.max()
        assertTrue(avg in 450.0..850.0, "Xyosted 75 mg/wk Cavg was $avg ng/dL")
        assertTrue(peak > trough && trough > 350.0, "Xyosted peak=$peak trough=$trough")
    }

    @Test
    fun nebido1000MgEvery12WeeksImTuSteadyState() {
        val intervalH = 84.0 * 24.0
        val events = (0 until 5).map { idx ->
            dose(PkRoute.INJECTION, PkCompound.TU, 1000.0 * PkCatalog.activeFactor(PkCompound.TU), idx * intervalH)
        }
        val start = 4 * intervalH
        val sampleTimes = (0..84).map { start + it * 24.0 }
        val result = PkSimulationEngine(
            events = events,
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 5 * intervalH,
            numberOfSteps = 2,
        ).run(sampleTimeH = sampleTimes)

        val peak = result.concentrations.max()
        val trough = result.concentrations.min()
        assertTrue(peak in 700.0..1200.0, "Nebido 1000 mg peak was $peak ng/dL")
        assertTrue(trough in 200.0..550.0, "Nebido 1000 mg trough was $trough ng/dL")
    }

    @Test
    fun androGel40Point5MgDailySteadyState() {
        val events = (0 until 14).map { day ->
            dose(PkRoute.GEL, PkCompound.T, 40.5, day * 24.0)
        }
        val start = 13 * 24.0
        val sampleTimes = (0..48).map { start + it * 0.5 }
        val result = PkSimulationEngine(
            events = events,
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 14 * 24.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = sampleTimes)

        val avg = result.concentrations.average()
        val peak = result.concentrations.max()
        assertTrue(avg in 350.0..650.0, "AndroGel 40.5 mg Cavg was $avg ng/dL")
        assertTrue(peak in 450.0..850.0, "AndroGel 40.5 mg Cmax was $peak ng/dL")
    }

    @Test
    fun tlando225MgBidFedOralTuSteadyState() {
        val events = (0 until 14).map { slot ->
            dose(
                route = PkRoute.ORAL,
                compound = PkCompound.TU,
                doseMg = 225.0 * PkCatalog.activeFactor(PkCompound.TU),
                timeH = slot * 12.0,
                isFasted = false,
            )
        }
        val start = 13 * 12.0
        val sampleTimes = (0..48).map { start + it * 0.25 }
        val result = PkSimulationEngine(
            events = events,
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 14 * 12.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = sampleTimes)

        val avg = result.concentrations.average()
        val peak = result.concentrations.max()
        assertTrue(avg in 350.0..600.0, "Tlando 225 mg BID Cavg was $avg ng/dL")
        assertTrue(peak in 750.0..1250.0, "Tlando 225 mg BID Cmax was $peak ng/dL")
    }

    private fun dose(
        route: PkRoute,
        compound: PkCompound,
        doseMg: Double,
        timeH: Double,
        isSubcutaneous: Boolean = false,
        isFasted: Boolean = false,
    ) = PkDoseEvent(
        id = Uuid.random(),
        sourceGroupUuid = null,
        hormone = PkHormone.TESTOSTERONE,
        route = route,
        timeH = timeH,
        doseMg = doseMg,
        compound = compound,
        isSubcutaneous = isSubcutaneous,
        isFasted = isFasted,
    )
}
