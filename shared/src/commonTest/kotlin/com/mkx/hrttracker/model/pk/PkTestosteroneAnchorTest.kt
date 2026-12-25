package com.mkx.hrttracker.model.pk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * Broad literature range checks for the testosterone v1 model at 70 kg.
 * Kept separate from [PkTestosteroneGoldenTest] so exact regression pins and study
 * comparisons evolve independently.
 */
class PkTestosteroneAnchorTest {
    @Test
    fun v1CoreAndEsterParametersMatchOfflineFit() {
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
        val scShort = TwoPartDepotParams(0.10, 0.5, 0.0028881132523331052)
        assertEquals(scShort, PkCatalog.twoPartDepotParams(PkCompound.TC, isSubcutaneous = true))
        assertEquals(scShort, PkCatalog.twoPartDepotParams(PkCompound.TE, isSubcutaneous = true))
        assertEquals(
            TwoPartDepotParams(0.0, 0.00055, 0.00055),
            PkCatalog.twoPartDepotParams(PkCompound.TU, isSubcutaneous = true),
        )
        assertEquals(0.020, requireNotNull(PkCatalog.oralBioavailability(PkCompound.TU)), 0.0)
        assertEquals(0.54, requireNotNull(PkCatalog.oralKAbs(PkCompound.TU)), 0.0)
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

        val avg = result.auc / (sampleTimes.last() - sampleTimes.first())
        val trough = result.concentrations.min()
        val peak = result.concentrations.max()
        assertTrue(avg in 450.0..850.0, "Xyosted 75 mg/wk Cavg was $avg ng/dL")
        assertEquals(17.0, result.timeH[result.concentrations.indexOf(peak)] - windowStart, 1.0)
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

        val avg = result.auc / (sampleTimes.last() - sampleTimes.first())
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

        val avg = result.auc / (sampleTimes.last() - sampleTimes.first())
        val peak = result.concentrations.max()
        assertTrue(avg in 350.0..600.0, "Tlando 225 mg BID Cavg was $avg ng/dL")
        // The fit targets the mean profile (about 720 at 5 h), not mean individual maxima.
        assertTrue(peak in 680.0..760.0, "Tlando profile peak was $peak ng/dL")
        assertEquals(5.35, result.timeH[result.concentrations.indexOf(peak)] - start, 0.25)
        assertEquals(335.79, requireNotNull(result.concentrationAt(start + 2.0)), 0.01)
    }

    @Test
    fun imTeAndTuUseTheFittedDepotsOnRepeatedSchedules() {
        fun level(ester: PkCompound, mg: Double, weeks: List<Int>, sampleWeek: Int, kg: Double): Double {
            val events = weeks.map { week ->
                dose(PkRoute.INJECTION, ester, mg * PkCatalog.activeFactor(ester), week * 168.0)
            }
            return PkSimulationEngine(
                events, PkHormone.TESTOSTERONE, kg, 0.0, sampleWeek * 168.0, 2,
            ).run().concentrations.last()
        }

        // Schubert IM TE and the long-interval TU extension, at the offline weight proxies.
        assertEquals(236.505, level(PkCompound.TE, 250.0, (0..27 step 3).toList(), 30, 89.7), 0.001)
        val tuWeeks = listOf(0, 6, 12, 18, 24, 30, 38, 46, 56, 67, 78, 90, 102)
        assertEquals(505.239, level(PkCompound.TU, 1000.0, tuWeeks, 108, 85.7), 0.001)
        assertEquals(356.900, level(PkCompound.TU, 1000.0, tuWeeks, 114, 85.7), 0.001)
    }

    private fun dose(
        route: PkRoute,
        compound: PkCompound,
        doseMg: Double,
        timeH: Double,
        isSubcutaneous: Boolean = false,
    ) = PkDoseEvent(
        id = Uuid.random(),
        sourceGroupUuid = null,
        hormone = PkHormone.TESTOSTERONE,
        route = route,
        timeH = timeH,
        doseMg = doseMg,
        compound = compound,
        isSubcutaneous = isSubcutaneous,
    )
}
