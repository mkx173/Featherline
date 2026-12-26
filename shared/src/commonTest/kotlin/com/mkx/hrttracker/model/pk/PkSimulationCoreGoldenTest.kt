package com.mkx.hrttracker.model.pk

import com.mkx.hrttracker.shared.readTestFixtureText
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.uuid.Uuid

/**
 * Pins the estradiol curve to exact numbers, on the host JVM and on the iOS simulator.
 *
 * The literature anchors in [PkSimulationCoreTest] only check ranges, so a change to the catalog
 * or to [ThreeCompartmentModel] can move every level by tens of percent without failing anything.
 * This test fails on any change, in either direction, and on a difference between the two
 * platforms. A deliberate model change means regenerating
 * `shared/src/commonTest/fixtures/pk/estradiol-golden.csv` (see docs/testing.md) and saying so in
 * the commit; never regenerate it to make this test pass.
 */
class PkSimulationCoreGoldenTest {
    @Test
    fun estradiolCurveMatchesGoldenFixture() {
        val rows = goldenRows()
        assertTrue(rows.isNotEmpty(), "empty golden fixture")
        val scenarioNames = GoldenScenarios.map(GoldenScenario::id).toSet()
        assertTrue(
            rows.map { it.scenario }.toSet() == scenarioNames,
            "fixture covers ${rows.map { it.scenario }.toSet()}, scenarios are $scenarioNames",
        )

        for (scenario in GoldenScenarios) {
            val expected = rows.filter { row -> row.scenario == scenario.id }
            val result = PkSimulationEngine(
                events = scenario.events(),
                hormone = PkHormone.ESTRADIOL,
                bodyWeightKg = GoldenBodyWeightKg,
                startTimeH = 0.0,
                endTimeH = GoldenSampleTimeH.last(),
                numberOfSteps = 2,
            ).run(sampleTimeH = GoldenSampleTimeH)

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
}

private data class GoldenRow(val scenario: String, val timeH: Double, val concentration: Double)

private fun goldenRows(): List<GoldenRow> =
    readTestFixtureText("pk/estradiol-golden.csv")
        .lineSequence()
        .map(String::trim)
        .filter { line -> line.isNotEmpty() && !line.startsWith("#") }
        .map { line ->
            val parts = line.split(",")
            require(parts.size == 3) { "bad golden row: $line" }
            GoldenRow(
                scenario = parts[0],
                timeH = parts[1].toDouble(),
                concentration = parts[2].toDouble(),
            )
        }
        .toList()

internal const val GoldenBodyWeightKg: Double = 63.7

/** Off every round hour, so the sample times cannot coincide with a dose or a model boundary. */
internal val GoldenSampleTimeH: List<Double> =
    listOf(0.5, 2.3, 6.7, 13.1, 25.9, 49.3, 97.7, 169.1, 337.3, 719.9)

internal class GoldenScenario(
    val id: String,
    private val route: PkRoute,
    private val compound: PkCompound,
    private val doseMg: Double,
    private val releaseRateMcgPerDay: Double? = null,
    private val plannedWearH: Double? = null,
) {
    /** Four doses 96 h apart: enough accumulation to show the tail, inside the 720 h window. */
    fun events(): List<PkDoseEvent> = (0..3).map { index ->
        PkDoseEvent(
            // The id is not read by the engine; a fixed one keeps the events reproducible.
            id = Uuid.parse("00000000-0000-4000-8000-00000000000$index"),
            sourceGroupUuid = null,
            hormone = PkHormone.ESTRADIOL,
            route = route,
            timeH = index * 96.0,
            doseMg = doseMg,
            compound = compound,
            releaseRateMcgPerDay = releaseRateMcgPerDay,
            plannedWearH = plannedWearH,
        )
    }
}

/** One scenario per route and per injection ester, so the fixture covers the whole catalog. */
internal val GoldenScenarios: List<GoldenScenario> = listOf(
    // Zero throughout on purpose: unesterified estradiol has no injection depot in the catalog,
    // so an injected E2 dose contributes nothing. Adding depot parameters for it fails this row.
    GoldenScenario("injection-e2", PkRoute.INJECTION, PkCompound.E2, doseMg = 2.5),
    GoldenScenario("injection-eb", PkRoute.INJECTION, PkCompound.EB, doseMg = 2.5),
    GoldenScenario("injection-ev", PkRoute.INJECTION, PkCompound.EV, doseMg = 2.5),
    GoldenScenario("injection-ec", PkRoute.INJECTION, PkCompound.EC, doseMg = 2.5),
    GoldenScenario("injection-en", PkRoute.INJECTION, PkCompound.EN, doseMg = 2.5),
    GoldenScenario("injection-eu", PkRoute.INJECTION, PkCompound.EU, doseMg = 2.5),
    GoldenScenario("oral-e2", PkRoute.ORAL, PkCompound.E2, doseMg = 2.0),
    GoldenScenario("oral-ev", PkRoute.ORAL, PkCompound.EV, doseMg = 2.0),
    GoldenScenario("sublingual-e2", PkRoute.SUBLINGUAL, PkCompound.E2, doseMg = 1.0),
    GoldenScenario("gel-e2", PkRoute.GEL, PkCompound.E2, doseMg = 1.5),
    GoldenScenario("patch-total-mg", PkRoute.PATCH_APPLY, PkCompound.E2, doseMg = 0.72, plannedWearH = 84.0),
    GoldenScenario(
        "patch-release-rate",
        PkRoute.PATCH_APPLY,
        PkCompound.E2,
        doseMg = 0.0,
        releaseRateMcgPerDay = 50.0,
        plannedWearH = 84.0,
    ),
)
