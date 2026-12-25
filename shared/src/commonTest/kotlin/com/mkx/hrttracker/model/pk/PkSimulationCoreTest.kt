package com.mkx.hrttracker.model.pk

import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class PkSimulationCoreTest {
    @Test
    fun estradiolUndecylate_usesTransmtfImDepotV1Parameters() {
        val depot = requireNotNull(PkCatalog.twoPartDepotParams(PkCompound.EU))

        assertEquals(0.0, depot.fracFast, 0.0)
        assertEquals(0.00082, depot.k1Fast, 0.0)
        assertEquals(0.00082, depot.k1Slow, 0.0)
        assertEquals(0.542, requireNotNull(PkCatalog.formationFraction(PkCompound.EU)), 0.0)
        assertEquals(2.0, requireNotNull(PkCatalog.hydrolysisK2(PkCompound.EU)), 0.0)
        assertEquals(272.38 / 440.66, PkCatalog.activeFactor(PkCompound.EU), 1e-12)
    }

    @Test
    fun estradiolUndecylate_matchesSharedEngineLiteratureAnchors() {
        fun event(day: Int) = PkDoseEvent(
            id = Uuid.random(),
            sourceGroupUuid = null,
            hormone = PkHormone.ESTRADIOL,
            route = PkRoute.INJECTION,
            timeH = day * 24.0,
            doseMg = 100.0 * PkCatalog.activeFactor(PkCompound.EU),
            compound = PkCompound.EU,
        )

        val singleDose = PkSimulationEngine(
            events = listOf(event(day = 0)),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 42.0 * 24.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = listOf(24.0, 14.0 * 24.0, 42.0 * 24.0))

        val day1 = requireNotNull(singleDose.concentrationAt(24.0))
        val day14 = requireNotNull(singleDose.concentrationAt(14.0 * 24.0))
        val day42 = requireNotNull(singleDose.concentrationAt(42.0 * 24.0))
        assertTrue(day1 in 400.0..650.0)
        assertTrue(day14 in 250.0..450.0)
        assertTrue(day42 in 0.0..<day14)

        val monthlyDoses = (0..6).map { month -> event(day = month * 30) }
        val monthly = PkSimulationEngine(
            events = monthlyDoses,
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 180.0 * 24.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = listOf(90.0 * 24.0, 180.0 * 24.0))

        assertTrue(requireNotNull(monthly.concentrationAt(90.0 * 24.0)) in 400.0..600.0)
        assertTrue(requireNotNull(monthly.concentrationAt(180.0 * 24.0)) in 450.0..650.0)
    }

    @Test
    fun oralAndSublingualEstradiol_matchLiteratureAnchors() {
        fun simulate(
            route: PkRoute,
            doseMg: Double,
            days: Int,
            sampleTimeH: List<Double>,
            compound: PkCompound = PkCompound.E2,
        ) =
            PkSimulationEngine(
                events = (0 until days).map { day ->
                    PkDoseEvent(
                        id = Uuid.random(),
                        sourceGroupUuid = null,
                        hormone = PkHormone.ESTRADIOL,
                        route = route,
                        timeH = day * 24.0,
                        doseMg = doseMg,
                        compound = compound,
                    )
                },
                hormone = PkHormone.ESTRADIOL,
                bodyWeightKg = 70.0,
                startTimeH = 0.0,
                endTimeH = days * 24.0,
                numberOfSteps = 2,
            ).run(sampleTimeH = sampleTimeH)

        // 2 mg/day steady state at 70 kg: 57 / 27 pg/mL peak / trough, spread 2.1x. Cattani 2023
        // measured 62 / 35 on 2 mg valerate in trans women, including endogenous E2.
        val oral = simulate(PkRoute.ORAL, 2.0, days = 10, listOf(9 * 24.0 + 5.0, 10 * 24.0))
        val oralPeak = requireNotNull(oral.concentrationAt(9 * 24.0 + 5.0))
        val oralTrough = requireNotNull(oral.concentrationAt(10 * 24.0))
        assertTrue(oralPeak in 50.0..65.0)
        assertTrue(oralTrough in 22.0..32.0)
        assertTrue(oralPeak / oralTrough in 1.9..2.4)

        // 1 mg sublingual at 1 h: 120 above baseline in Doll 2022, 441 in Price 1997. Both fall
        // to ~0.15x of that by 4 h.
        val sublingual = simulate(PkRoute.SUBLINGUAL, 1.0, days = 1, listOf(1.0, 4.0))
        val oneHour = requireNotNull(sublingual.concentrationAt(1.0))
        assertTrue(oneHour in 150.0..350.0)
        assertTrue(requireNotNull(sublingual.concentrationAt(4.0)) / oneHour in 0.1..0.25)

        // Estrana tape 0.72 mg (total-content entry): ~52-60 pg/mL in ~55 kg women, ~41 at 70 kg.
        val estrana = simulate(PkRoute.PATCH_APPLY, 0.72, days = 1, listOf(0.0, 24.0))
        assertTrue(requireNotNull(estrana.concentrationAt(24.0)) in 35.0..55.0)

        // Gel 1.5 mg/day: Oestrogel UK SmPC day-12 average 76.8 pg/mL and the Melbourne trans
        // cohort median 77.6, both including endogenous E2; the model averages 65 at 70 kg.
        val gel = simulate(PkRoute.GEL, 1.5, days = 14, listOf(0.0, 13 * 24.0 + 12.0))
        assertTrue(requireNotNull(gel.concentrationAt(13 * 24.0 + 12.0)) in 55.0..80.0)

        // The swallowed limb's recycling share keeps a sublingual dose at or above the same-dose
        // oral curve once the mouth-absorbed part is gone (Doll 2022, Price 1997, Fiet 1982).
        val oralSingle = simulate(PkRoute.ORAL, 1.0, days = 1, listOf(8.0, 24.0))
        val sublingualTail = simulate(PkRoute.SUBLINGUAL, 1.0, days = 1, listOf(8.0, 24.0))
        for (t in listOf(8.0, 24.0)) {
            val sl = requireNotNull(sublingualTail.concentrationAt(t))
            val po = requireNotNull(oralSingle.concentrationAt(t))
            assertTrue(sl >= po, "sublingual $sl below oral $po at $t h")
        }

        // EV tracks E2 at equal E2 content on both routes.
        for (route in listOf(PkRoute.ORAL, PkRoute.SUBLINGUAL)) {
            val times = listOf(1.0, 6.0, 30.0)
            assertEquals(
                simulate(route, 1.0, days = 2, times).concentrations,
                simulate(route, 1.0, days = 2, times, PkCompound.EV).concentrations,
            )
        }
    }

    @Test
    fun estradiolCypionateInOil_peaksAroundDayFour() {
        // Oriowo 1980 (arachis oil): 5 mg peaks on day 3.9 (2.4-6.2); Aly's oil fit gives 155 pg/mL
        // at day 4.3. 5 mg of cypionate is 3.43 mg of estradiol.
        val result = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = null,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.INJECTION,
                    timeH = 0.0,
                    doseMg = 5.0 * PkCatalog.activeFactor(PkCompound.EC),
                    compound = PkCompound.EC,
                ),
            ),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 28.0 * 24.0,
            numberOfSteps = 2,
        ).run(sampleTimeH = listOf(2.0 * 24.0, 3.8 * 24.0, 7.0 * 24.0, 14.0 * 24.0, 28.0 * 24.0))

        val peak = requireNotNull(result.concentrationAt(3.8 * 24.0))
        assertTrue(peak in 135.0..175.0)
        assertTrue(peak > requireNotNull(result.concentrationAt(2.0 * 24.0)))
        assertTrue(peak > requireNotNull(result.concentrationAt(7.0 * 24.0)))
        assertTrue(requireNotNull(result.concentrationAt(14.0 * 24.0)) in 45.0..70.0)
        assertTrue(requireNotNull(result.concentrationAt(28.0 * 24.0)) < 25.0)
    }

    @Test
    fun oneCompartmentAmount_matchesBatemanEquation() {
        val params = PkParams(
            fracFast = 1.0,
            k1Fast = 0.32,
            k1Slow = 0.0,
            k2 = 0.0,
            k3 = 0.41,
            bioavailability = 0.03,
            rateMgH = 0.0,
            fastBioavailability = 0.03,
            slowBioavailability = 0.03,
        )

        val amount = ThreeCompartmentModel.oneCompartmentAmount(
            tau = 1.0,
            doseMg = 2.0,
            p = params,
        )

        val expected = 2.0 * 0.03 * 0.32 / (0.32 - 0.41) *
            (exp(-0.41) - exp(-0.32))
        assertEquals(expected, amount, 1e-12)
    }

    @Test
    fun patchAmount_zeroOrderDecaysAfterRemoval() {
        val params = PkParams(
            fracFast = 1.0,
            k1Fast = 0.0,
            k1Slow = 0.0,
            k2 = 0.0,
            k3 = 0.5,
            bioavailability = 1.0,
            rateMgH = 0.1,
            fastBioavailability = 1.0,
            slowBioavailability = 1.0,
        )

        val amount = ThreeCompartmentModel.patchAmount(
            tau = 3.0,
            doseMg = 0.0,
            wearH = 2.0,
            p = params,
        )

        val expectedAtRemoval = 0.1 / 0.5 * (1.0 - exp(-0.5 * 2.0))
        val expected = expectedAtRemoval * exp(-0.5)
        assertEquals(expected, amount, 1e-12)
    }

    @Test
    fun patchSimulation_pairsAcrossGroupsForRemoveAll() {
        // A "remove all" record must end a patch applied under another plan group.
        val groupA = Uuid.random()
        val groupB = Uuid.random()
        val releaseRate = 50.0

        fun simulate(events: List<PkDoseEvent>): List<Double> {
            return PkSimulationEngine(
                events = events,
                hormone = PkHormone.ESTRADIOL,
                bodyWeightKg = 70.0,
                startTimeH = 0.0,
                endTimeH = 200.0,
                numberOfSteps = 201,
            ).run(sampleTimeH = listOf(0.0, 84.0, 150.0)).concentrations
        }

        val crossGroup = simulate(
            listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 0.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupB,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_REMOVE,
                    timeH = 84.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                ),
            )
        )
        val sameGroup = simulate(
            listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 0.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_REMOVE,
                    timeH = 84.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                ),
            )
        )

        assertEquals(sameGroup, crossGroup)
        // Sanity: the patch must actually have been removed — concentration at
        // t=150 should be strictly lower than at t=84 (decay phase).
        assertTrue(crossGroup[2] < crossGroup[1])
    }

    @Test
    fun patchSimulation_removeAtSameInstantAsApplyPairsWithPreviousApply() {
        // Logging "remove old patch" and "apply new patch" at the same instant
        // (common when swapping patches) must pair the remove with the previous
        // apply, not the new one — the new patch should still be on at the end
        // of the run.
        val groupA = Uuid.random()
        val releaseRate = 50.0

        val swapResult = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 0.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_REMOVE,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
            ),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 400.0,
            numberOfSteps = 401,
        ).run(sampleTimeH = listOf(0.0, 168.0, 200.0))

        val firstPatchOnly = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 0.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_REMOVE,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                ),
            ),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 400.0,
            numberOfSteps = 401,
        ).run(sampleTimeH = listOf(0.0, 168.0, 200.0))
        val secondPatchOnly = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
            ),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 400.0,
            numberOfSteps = 401,
        ).run(sampleTimeH = listOf(0.0, 168.0, 200.0))

        // Equivalent decomposition: a removed first patch + a still-on second patch.
        // The sum of the two single-event runs must match the combined run, which
        // is only true if the REMOVE bound the FIRST apply (not the second one).
        for (timeH in listOf(0.0, 168.0, 200.0)) {
            val expected = (firstPatchOnly.concentrationAt(timeH) ?: 0.0) +
                (secondPatchOnly.concentrationAt(timeH) ?: 0.0)
            val actual = swapResult.concentrationAt(timeH) ?: 0.0
            assertEquals(expected, actual, 1e-9, "at t=$timeH")
        }
        // Sanity: at t=200 the second (still-on) patch must dominate.
        assertTrue((secondPatchOnly.concentrationAt(200.0) ?: 0.0) > 0.0)
    }

    @Test
    fun patchSimulation_unmatchedApplyKeepsReleasingIndefinitely() {
        // Without an explicit PATCH_REMOVE, a patch wears forever. The engine
        // does not infer a removal from a later PATCH_APPLY — users who don't
        // log removals must accept that their PK projection shows an indefinitely
        // worn patch.
        val groupA = Uuid.random()
        val releaseRate = 50.0

        val unmatchedResult = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 0.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
            ),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 400.0,
            numberOfSteps = 401,
        ).run(sampleTimeH = listOf(0.0, 200.0, 400.0))

        // The first patch should still be saturating at zero-order rate (no
        // implicit removal at t=168). A test for that: concentration at t=400
        // must exceed any pure-decay scenario where the patch was actually
        // removed.
        val firstStaysOn = unmatchedResult.concentrationAt(400.0) ?: 0.0
        val removedAt168 = PkSimulationEngine(
            events = listOf(
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 0.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_REMOVE,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                ),
                PkDoseEvent(
                    id = Uuid.random(),
                    sourceGroupUuid = groupA,
                    hormone = PkHormone.ESTRADIOL,
                    route = PkRoute.PATCH_APPLY,
                    timeH = 168.0,
                    doseMg = 0.0,
                    compound = PkCompound.E2,
                    releaseRateMcgPerDay = releaseRate,
                ),
            ),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            startTimeH = 0.0,
            endTimeH = 400.0,
            numberOfSteps = 401,
        ).run(sampleTimeH = listOf(0.0, 200.0, 400.0)).concentrationAt(400.0) ?: 0.0

        assertTrue(firstStaysOn > removedAt168)
    }

    @Test
    fun planner_excludesUnrelatedHormoneDoseMarkers() {
        val testosteroneEvent = PkDoseEvent(
            id = Uuid.random(),
            sourceGroupUuid = null,
            hormone = PkHormone.TESTOSTERONE,
            route = PkRoute.INJECTION,
            timeH = 12.0,
            doseMg = 70.0,
            compound = PkCompound.TC,
        )
        val estradiolEvent = PkDoseEvent(
            id = Uuid.random(),
            sourceGroupUuid = null,
            hormone = PkHormone.ESTRADIOL,
            route = PkRoute.INJECTION,
            timeH = 24.0,
            doseMg = 4.0,
            compound = PkCompound.EV,
        )

        val trend = PkSimulationPlanner.simulateMainTrend(
            events = listOf(testosteroneEvent),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            predictionStartTimeH = 72.0,
        )
        assertTrue(trend.doseMarkers.isEmpty())

        val projection = PkSimulationPlanner.simulateMainProjection(
            events = listOf(testosteroneEvent),
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = 70.0,
            windowStartEpochMillis = 0L,
            windowEndEpochMillis = 7L * 24L * 3_600_000L,
        )
        assertTrue(projection.doseMarkers.isEmpty())

        val tTrend = PkSimulationPlanner.simulateMainTrend(
            events = listOf(estradiolEvent),
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            predictionStartTimeH = 72.0,
        )
        assertTrue(tTrend.doseMarkers.isEmpty())

        val tProjection = PkSimulationPlanner.simulateMainProjection(
            events = listOf(estradiolEvent),
            hormone = PkHormone.TESTOSTERONE,
            bodyWeightKg = 70.0,
            windowStartEpochMillis = 0L,
            windowEndEpochMillis = 7L * 24L * 3_600_000L,
        )
        assertTrue(tProjection.doseMarkers.isEmpty())
    }

    @Test
    fun oralTuProjection_samplesExactAbsorptionOnsetAndRetainsIngestionMarker() {
        val millisPerHour = 3_600_000L
        val millisPerMinute = 60_000L
        val doseHour = 8.0 + 3.0 / 60.0 // 08:03
        val onsetHour = doseHour + PkCatalog.oralLagH(PkCompound.TU) // 11:03
        val event = PkDoseEvent(
            id = Uuid.random(),
            sourceGroupUuid = null,
            hormone = PkHormone.TESTOSTERONE,
            route = PkRoute.ORAL,
            timeH = doseHour,
            doseMg = 225.0 * PkCatalog.activeFactor(PkCompound.TU),
            compound = PkCompound.TU,
        )
        val analyticalAt1104 = requireNotNull(
            PkSimulationEngine(
                events = listOf(event),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                startTimeH = 0.0,
                endTimeH = 24.0,
                numberOfSteps = 2,
            ).run(sampleTimeH = listOf(0.0, 11.0 + 4.0 / 60.0)).concentrationAt(11.0 + 4.0 / 60.0),
        )

        for (option in HomeE2ChartWindowOption.entries) {
            val windowEndMillis = option.projectionWindowHours() * millisPerHour
            val projection = PkSimulationPlanner.simulateMainProjection(
                events = listOf(event),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                windowStartEpochMillis = 0L,
                windowEndEpochMillis = windowEndMillis,
                option = option,
            )

            // Ingestion-time marker stays at 08:03, with 0 concentration.
            assertEquals(1, projection.doseMarkers.size, "option=$option")
            assertEquals(doseHour, projection.doseMarkers.single().timeH, 1e-4, "option=$option")
            assertEquals(0.0, projection.doseMarkers.single().concentration, 0.0, "option=$option")

            // Exact onset sample is present and strictly zero through 11:03.
            assertTrue(onsetHour in projection.timeH, "option=$option missing onset $onsetHour")
            for (minute in listOf(10 * 60 + 58, 11 * 60 + 2, 11 * 60 + 3)) {
                val trend = requireNotNull(
                    projection.toMainHormoneTrend(
                        chartWindowStartEpochMillis = 0L,
                        nowEpochMillis = minute * millisPerMinute,
                        option = option,
                    ),
                )
                assertEquals(
                    0.0,
                    trend.currentConcentration,
                    0.0,
                    "option=$option at ${minute / 60}:${minute % 60}",
                )
            }

            // One minute after onset (11:04), absorption has started and tracks the analytical curve.
            val trendAfterOnset = requireNotNull(
                projection.toMainHormoneTrend(
                    chartWindowStartEpochMillis = 0L,
                    nowEpochMillis = (11 * 60 + 4) * millisPerMinute,
                    option = option,
                ),
            )
            assertTrue(
                trendAfterOnset.currentConcentration in (analyticalAt1104 * 0.75)..(analyticalAt1104 * 1.15),
                "option=$option at 11:04 got ${trendAfterOnset.currentConcentration} vs analytical $analyticalAt1104",
            )

            // Direct main trend also stays strictly zero up to onset and retains the ingestion marker.
            val directTrendAtOnset = PkSimulationPlanner.simulateMainTrend(
                events = listOf(event),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                predictionStartTimeH = onsetHour,
                option = option,
            )
            assertEquals(0.0, directTrendAtOnset.currentConcentration, 0.0, "direct option=$option")
            assertEquals(1, directTrendAtOnset.doseMarkers.size, "direct option=$option")
            assertEquals(doseHour, directTrendAtOnset.doseMarkers.single().timeH, 1e-4, "direct option=$option")
        }
    }

    @Test
    fun oralTuProjection_nonGridAlignedDoseTimeStillStaysZeroThroughExactOnset() {
        val millisPerHour = 3_600_000L
        val millisPerMinute = 60_000L
        // 08:01 has repeating decimal 8.016666..., whose onset 11.016666... rounds up under toChartXHour().
        val doseHour = 8.0 + 1.0 / 60.0
        val onsetHour = doseHour + PkCatalog.oralLagH(PkCompound.TU) // 11:01 exact
        val onsetMillis = (11 * 60 + 1) * millisPerMinute
        val event = PkDoseEvent(
            id = Uuid.random(),
            sourceGroupUuid = null,
            hormone = PkHormone.TESTOSTERONE,
            route = PkRoute.ORAL,
            timeH = doseHour,
            doseMg = 225.0 * PkCatalog.activeFactor(PkCompound.TU),
            compound = PkCompound.TU,
        )

        for (option in HomeE2ChartWindowOption.entries) {
            val projection = PkSimulationPlanner.simulateMainProjection(
                events = listOf(event),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                windowStartEpochMillis = 0L,
                windowEndEpochMillis = option.projectionWindowHours() * millisPerHour,
                option = option,
            )
            // Exact onset, 1 ms before onset (11:00:59.999), and 11:00 must all be strictly 0.0.
            for (nowMillis in listOf(
                11 * 60 * millisPerMinute,
                onsetMillis - 1L,
                onsetMillis,
            )) {
                val trend = requireNotNull(
                    projection.toMainHormoneTrend(
                        chartWindowStartEpochMillis = 0L,
                        nowEpochMillis = nowMillis,
                        option = option,
                    ),
                )
                assertEquals(
                    0.0,
                    trend.currentConcentration,
                    0.0,
                    "option=$option at nowMillis=$nowMillis",
                )
                // Chart X coordinates stay strictly increasing (no duplicate rounded X).
                for (i in 1 until trend.chartTimeH.size) {
                    assertTrue(
                        trend.chartTimeH[i] > trend.chartTimeH[i - 1],
                        "option=$option non-increasing chartTimeH at $i",
                    )
                }
            }

            // Direct main trend at exact onset and 1 ms before onset is also strictly 0.0.
            val directOneMsBefore = PkSimulationPlanner.simulateMainTrend(
                events = listOf(event),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                predictionStartTimeH = (onsetMillis - 1L).toDouble() / millisPerHour,
                option = option,
            )
            assertEquals(0.0, directOneMsBefore.currentConcentration, 0.0, "direct -1ms option=$option")

            val directAtOnset = PkSimulationPlanner.simulateMainTrend(
                events = listOf(event),
                hormone = PkHormone.TESTOSTERONE,
                bodyWeightKg = 70.0,
                predictionStartTimeH = onsetHour,
                option = option,
            )
            assertEquals(0.0, directAtOnset.currentConcentration, 0.0, "direct onset option=$option")

            // One minute after onset (11:02), absorption is positive.
            val afterOnset = requireNotNull(
                projection.toMainHormoneTrend(
                    chartWindowStartEpochMillis = 0L,
                    nowEpochMillis = onsetMillis + millisPerMinute,
                    option = option,
                ),
            )
            assertTrue(
                afterOnset.currentConcentration > 10.0,
                "option=$option expected positive absorption at 11:02, got ${afterOnset.currentConcentration}",
            )
        }
    }
}
