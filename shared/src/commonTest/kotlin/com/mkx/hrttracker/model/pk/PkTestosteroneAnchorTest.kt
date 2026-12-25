package com.mkx.hrttracker.model.pk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * Broad literature range checks for the testosterone v2 model at 70 kg.
 * Kept separate from [PkTestosteroneGoldenTest] so exact regression pins and study
 * comparisons evolve independently.
 */
class PkTestosteroneAnchorTest {
    @Test
    fun coreAndEsterParametersMatchOfflineFit() {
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
        assertEquals(TwoPartDepotParams(0.0, 0.0055, 0.0055), PkCatalog.twoPartDepotParams(PkCompound.TC))
        // 6.0-day slow half-life: ln 2 / 144 h.
        assertEquals(TwoPartDepotParams(0.10, 0.5, 0.004813522087221842), PkCatalog.twoPartDepotParams(PkCompound.TE))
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
    fun xyosted75MgWeeklyTeSteadyState() {
        val events = (0 until 12).map { week ->
            dose(
                route = PkRoute.INJECTION,
                compound = PkCompound.TE,
                doseMg = 75.0 * PkCatalog.activeFactor(PkCompound.TE),
                timeH = week * 168.0,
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
        // Measured peaks fall between 12 h (Xyosted label) and 45 h (Kaminetsky 2015).
        assertEquals(22.0, result.timeH[result.concentrations.indexOf(peak)] - windowStart, 1.0)
        assertTrue(peak > trough && trough > 350.0, "Xyosted peak=$peak trough=$trough")
    }

    @Test
    fun enanthatePeaksEarlyAndHalvesInAWeek() {
        fun profile(doseTimesH: List<Double>, fromH: Double, hours: Int): List<Double> = PkSimulationEngine(
            events = doseTimesH.map { timeH ->
                dose(PkRoute.INJECTION, PkCompound.TE, 200.0 * PkCatalog.activeFactor(PkCompound.TE), timeH)
            },
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = fromH + hours,
            numberOfSteps = 2,
        ).run(sampleTimeH = (0..hours).map { fromH + it }).concentrations

        // Single dose. Sokol 1982, Nieschlag 1976 and Ichihara 2020: highest at the first sample
        // (14-24 h), about half of that on day 7 and a fifth on day 14.
        val single = profile(listOf(0.0), fromH = 0.0, hours = 336)
        val peak = single.max()
        assertTrue(single.indexOf(peak) in 18..42, "peak at ${single.indexOf(peak)} h")
        assertTrue(single[168] / peak in 0.50..0.65, "day 7 is ${single[168] / peak} of the peak")
        assertTrue(single[336] / peak in 0.18..0.30, "day 14 is ${single[336] / peak} of the peak")

        // Steady state, peak over trough. Weekly: 1.83-1.88 (Anderson & Wu 1996). Every two
        // weeks: 4.4 (Dobs 1999, not corrected for a 182 ng/dL baseline).
        val weekly = profile((0 until 12).map { it * 168.0 }, fromH = 11 * 168.0, hours = 168)
        assertTrue(weekly.max() / weekly.min() in 1.7..2.0, "weekly ${weekly.max() / weekly.min()}")
        val fortnightly = profile((0 until 8).map { it * 336.0 }, fromH = 7 * 336.0, hours = 336)
        assertTrue(fortnightly.max() / fortnightly.min() in 3.5..4.6, "2-weekly ${fortnightly.max() / fortnightly.min()}")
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

        // Schubert 2004, TE 250 mg every 3 weeks: 231-239 ng/dL before the next dose, 77 of it the
        // men's own baseline, which the model leaves out. Then the long-interval TU extension.
        assertEquals(140.053, level(PkCompound.TE, 250.0, (0..27 step 3).toList(), 30, 89.7), 0.001)
        val tuWeeks = listOf(0, 6, 12, 18, 24, 30, 38, 46, 56, 67, 78, 90, 102)
        assertEquals(505.239, level(PkCompound.TU, 1000.0, tuWeeks, 108, 85.7), 0.001)
        assertEquals(356.900, level(PkCompound.TU, 1000.0, tuWeeks, 114, 85.7), 0.001)
    }

    private fun dose(
        route: PkRoute,
        compound: PkCompound,
        doseMg: Double,
        timeH: Double,
    ) = PkDoseEvent(
        id = Uuid.random(),
        sourceGroupUuid = null,
        hormone = PkHormone.TESTOSTERONE,
        route = route,
        timeH = timeH,
        doseMg = doseMg,
        compound = compound,
    )
}
