package com.mkx.hrttracker.model.pk

import com.mkx.hrttracker.shared.readTestFixtureText
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.uuid.Uuid

/**
 * Pins the testosterone v1 curve to exact numbers computed independently from the
 * analytical equations in the v1 offline refit, on both the host JVM and the iOS simulator.
 */
class PkTestosteroneGoldenTest {
    @Test
    fun testosteroneCurveMatchesGoldenFixture() {
        val rows = tGoldenRows()
        assertTrue(rows.isNotEmpty(), "empty testosterone golden fixture")
        val scenarioNames = TGoldenScenarios.map(TGoldenScenario::id).toSet()
        assertTrue(
            rows.map { it.scenario }.toSet() == scenarioNames,
            "fixture covers ${rows.map { it.scenario }.toSet()}, scenarios are $scenarioNames",
        )

        for (scenario in TGoldenScenarios) {
            val expected = rows.filter { row -> row.scenario == scenario.id }
            val result = PkSimulationEngine(
                events = scenario.events(),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = TGoldenBodyWeightKg,
                startTimeH = 0.0,
                endTimeH = TGoldenSampleTimeH.last(),
                numberOfSteps = 2,
            ).run(sampleTimeH = TGoldenSampleTimeH)

            assertEquals(PkConcentrationUnit.NG_PER_DL, result.metadata.concentrationUnit)
            for (row in expected) {
                val actual = result.concentrationAt(row.timeH)
                    ?: fail("${scenario.id}: no sample at ${row.timeH} h")
                assertTrue(
                    row.concentration.isFinite(),
                    "${scenario.id} at ${row.timeH} h: non-finite expected ${row.concentration}",
                )
                assertTrue(
                    actual.isFinite(),
                    "${scenario.id} at ${row.timeH} h: non-finite actual $actual",
                )
                val tolerance = abs(row.concentration) * 1e-9 + 1e-12
                if (abs(actual - row.concentration) > tolerance) {
                    fail("${scenario.id} at ${row.timeH} h: expected ${row.concentration}, was $actual")
                }
            }
        }
    }

    @Test
    fun oralTuRisesGraduallyFromIngestionAndPreservesExposure() {
        val doseMg = 225.0 * PkCatalog.activeFactor(PkCompound.TU)
        val result = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.parse("00000000-0000-4000-8000-000000000101"),
                    sourceGroupUuid = null,
                    hormone = PkHormone.TESTOSTERONE,
                    route = PkRoute.ORAL,
                    timeH = 0.0,
                    doseMg = doseMg,
                    compound = PkCompound.TU,
                ),
            ),
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            startTimeH = -1.0,
            endTimeH = 96.0,
            numberOfSteps = 97 * 60 + 1,
        ).run()

        assertEquals(0.0, result.concentrationAt(-0.5))
        assertEquals(0.0, result.concentrationAt(0.0))
        assertEquals(0.000376024, result.concentrations[61], 1e-9)
        assertEquals(221.554, requireNotNull(result.concentrationAt(2.0)), 0.001)
        assertEquals(434.663, requireNotNull(result.concentrationAt(3.0)), 0.001)
        assertTrue(result.concentrations.all { it.isFinite() && it >= 0.0 })
        val expectedAuc = doseMg * 0.020 * 100_000.0 / (1.3 * 70.0 * 0.55)
        assertEquals(expectedAuc, result.auc, 1e-5)
    }

    @Test
    fun testosteronePatchRemovalStopsReleaseForMatchingHormoneAndCompound() {
        val apply = PkDoseEvent(
            id = Uuid.parse("00000000-0000-4000-8000-000000000201"),
            sourceGroupUuid = null,
            hormone = PkHormone.TESTOSTERONE,
            route = PkRoute.PATCH_APPLY,
            timeH = 0.0,
            doseMg = 0.0,
            compound = PkCompound.T,
            releaseRateMcgPerDay = 4000.0,
        )
        val tRemove = PkDoseEvent(
            id = Uuid.parse("00000000-0000-4000-8000-000000000202"),
            sourceGroupUuid = null,
            hormone = PkHormone.TESTOSTERONE,
            route = PkRoute.PATCH_REMOVE,
            timeH = 12.0,
            doseMg = 0.0,
            compound = PkCompound.T,
        )
        val e2Remove = PkDoseEvent(
            id = Uuid.parse("00000000-0000-4000-8000-000000000203"),
            sourceGroupUuid = null,
            hormone = PkHormone.ESTRADIOL,
            route = PkRoute.PATCH_REMOVE,
            timeH = 12.0,
            doseMg = 0.0,
            compound = PkCompound.E2,
        )

        fun levelAt24(events: List<PkDoseEvent>): Double = requireNotNull(
            PkSimulationEngine(
                events = events,
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                startTimeH = 0.0,
                endTimeH = 24.0,
                numberOfSteps = 2,
            ).run(sampleTimeH = listOf(0.0, 12.0, 24.0)).concentrationAt(24.0),
        )

        val continuous = levelAt24(listOf(apply))
        val withTRemove = levelAt24(listOf(apply, tRemove))
        val withE2Remove = levelAt24(listOf(apply, e2Remove))

        assertTrue(withTRemove < continuous * 0.01, "T removal should decay patch by t=24 h")
        assertEquals(continuous, withE2Remove, 0.0, "E2 removal must not stop T patch")
    }
}

private data class TGoldenRow(val scenario: String, val timeH: Double, val concentration: Double)

private fun tGoldenRows(): List<TGoldenRow> =
    readTestFixtureText("pk/testosterone-golden.csv")
        .lineSequence()
        .map(String::trim)
        .filter { line -> line.isNotEmpty() && !line.startsWith("#") }
        .map { line ->
            val parts = line.split(",")
            require(parts.size == 3) { "bad golden row: $line" }
            TGoldenRow(
                scenario = parts[0],
                timeH = parts[1].toDouble(),
                concentration = parts[2].toDouble(),
            )
        }
        .toList()

private const val TGoldenBodyWeightKg: Double = 70.0

private val TGoldenSampleTimeH: List<Double> =
    listOf(0.5, 2.3, 3.0, 3.5, 6.7, 13.1, 25.9, 49.3, 97.7, 169.1, 337.3, 719.9)

private class TGoldenScenario(
    val id: String,
    private val route: PkRoute,
    private val compound: PkCompound,
    private val doseMg: Double,
    private val doseTimesH: List<Double>,
    private val releaseRateMcgPerDay: Double? = null,
    private val plannedWearH: Double? = null,
    private val patchRemovedAtH: Double? = null,
    private val isSubcutaneous: Boolean = false,
) {
    fun events(): List<PkDoseEvent> = doseTimesH.mapIndexed { index, timeH ->
        PkDoseEvent(
            id = Uuid.parse("00000000-0000-4000-8000-00000000000$index"),
            sourceGroupUuid = null,
            hormone = PkHormone.TESTOSTERONE,
            route = route,
            timeH = timeH,
            doseMg = doseMg,
            compound = compound,
            releaseRateMcgPerDay = releaseRateMcgPerDay,
            plannedWearH = plannedWearH,
            patchRemovedAtH = patchRemovedAtH,
            isSubcutaneous = isSubcutaneous,
        )
    }
}

private val TGoldenScenarios: List<TGoldenScenario> = listOf(
    TGoldenScenario(
        id = "injection-tc-im",
        route = PkRoute.INJECTION,
        compound = PkCompound.TC,
        doseMg = 100.0 * PkCatalog.activeFactor(PkCompound.TC),
        doseTimesH = listOf(0.0, 168.0, 336.0, 504.0),
    ),
    TGoldenScenario(
        id = "injection-tc-sc",
        route = PkRoute.INJECTION,
        compound = PkCompound.TC,
        doseMg = 100.0 * PkCatalog.activeFactor(PkCompound.TC),
        doseTimesH = listOf(0.0, 168.0, 336.0, 504.0),
        isSubcutaneous = true,
    ),
    TGoldenScenario(
        id = "injection-te-im",
        route = PkRoute.INJECTION,
        compound = PkCompound.TE,
        doseMg = 100.0 * PkCatalog.activeFactor(PkCompound.TE),
        doseTimesH = listOf(0.0, 168.0, 336.0, 504.0),
    ),
    TGoldenScenario(
        id = "injection-te-sc",
        route = PkRoute.INJECTION,
        compound = PkCompound.TE,
        doseMg = 100.0 * PkCatalog.activeFactor(PkCompound.TE),
        doseTimesH = listOf(0.0, 168.0, 336.0, 504.0),
        isSubcutaneous = true,
    ),
    TGoldenScenario(
        id = "injection-tu-im",
        route = PkRoute.INJECTION,
        compound = PkCompound.TU,
        doseMg = 1000.0 * PkCatalog.activeFactor(PkCompound.TU),
        doseTimesH = listOf(0.0),
    ),
    TGoldenScenario(
        id = "injection-tu-sc",
        route = PkRoute.INJECTION,
        compound = PkCompound.TU,
        doseMg = 1000.0 * PkCatalog.activeFactor(PkCompound.TU),
        doseTimesH = listOf(0.0),
        isSubcutaneous = true,
    ),
    TGoldenScenario(
        id = "gel-t",
        route = PkRoute.GEL,
        compound = PkCompound.T,
        doseMg = 40.5,
        doseTimesH = listOf(0.0, 24.0, 48.0, 72.0),
    ),
    TGoldenScenario(
        id = "patch-release-rate",
        route = PkRoute.PATCH_APPLY,
        compound = PkCompound.T,
        doseMg = 0.0,
        doseTimesH = listOf(0.0, 24.0, 48.0, 72.0),
        releaseRateMcgPerDay = 4000.0,
        plannedWearH = 24.0,
    ),
    TGoldenScenario(
        id = "patch-release-removed-early",
        route = PkRoute.PATCH_APPLY,
        compound = PkCompound.T,
        doseMg = 0.0,
        doseTimesH = listOf(0.0),
        releaseRateMcgPerDay = 4000.0,
        plannedWearH = 24.0,
        patchRemovedAtH = 12.0,
    ),
    TGoldenScenario(
        id = "patch-total-mg",
        route = PkRoute.PATCH_APPLY,
        compound = PkCompound.T,
        doseMg = 12.2,
        doseTimesH = listOf(0.0),
        plannedWearH = 24.0,
    ),
    TGoldenScenario(
        id = "oral-tu",
        route = PkRoute.ORAL,
        compound = PkCompound.TU,
        doseMg = 225.0 * PkCatalog.activeFactor(PkCompound.TU),
        doseTimesH = listOf(0.0, 12.0, 24.0, 36.0),
    ),
)
