package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.medication.testPatchOffMedicine
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkCalibrationConfig
import com.mkx.hrttracker.model.pk.PkCalibrationEngine
import com.mkx.hrttracker.model.pk.PkCalibrationGlobalState
import com.mkx.hrttracker.model.pk.PkCalibrationLab
import com.mkx.hrttracker.model.pk.PkCalibrationLabIgnoreReason
import com.mkx.hrttracker.model.pk.PkCalibrationRoute
import com.mkx.hrttracker.model.pk.PkE2ForwardModel
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.ui.calibration.pkCalibrationUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.exp

/** Testosterone results calibrate the testosterone estimate through the estradiol solver. */
class TestosteroneCalibrationTest {
    private val zoneId = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2026, 12, 24, 12, 0)
    private val nowEpochMillis = now.atZone(zoneId).toInstant().toEpochMilli()

    @Test
    fun resultsAboveThePopulationRaiseTheInjectionScaleTheCurveAndShadeTheBand() {
        // Cypionate 100 mg weekly for 20 weeks, and three results 30% above the model.
        val entries = (0 until 20).map { week -> injection(MedicationKey.TESTOSTERONE_CYPIONATE, 100.0, 7L * week + 1) }
        val labTimes = listOf(now.minusDays(2), now.minusDays(20).minusHours(60), now.minusDays(45).plusHours(30))
            .map { time -> time.atZone(zoneId).toInstant().toEpochMilli() }
        val placeholder = labTimes.mapIndexed { index, time -> PkCalibrationLab(labId(index), time, 1.0) }
        val population = calibrationInput(placeholder, entries).let { input ->
            val model = requireNotNull(PkE2ForwardModel.create(input.doseEvents, input.weightKg, PkHormone.TESTOSTERONE))
            labTimes.map { time ->
                requireNotNull(model.breakdownAt((time - input.originEpochMillis) / 3_600_000.0)).totalDrugPgml
            }
        }
        assertTrue("weekly cypionate reads in the hundreds of ng/dL: $population", population.all { it in 300.0..1500.0 })

        val input = calibrationInput(
            placeholder.mapIndexed { index, lab -> lab.copy(valuePgml = 1.3 * population[index]) },
            entries,
        )
        assertEquals(PkCalibrationConfig.Testosterone, input.config)
        val result = PkCalibrationEngine.evaluate(input).result
        assertEquals(PkCalibrationGlobalState.READY, result.globalState)
        assertEquals(listOf(PkCalibrationRoute.INJECTION), result.supportedPromotedRoutes)
        val scale = exp(result.displayParams.logScaleFor(PkCalibrationRoute.INJECTION))
        // The prior pulls three exact results a little toward 1.
        assertTrue("scale=$scale", scale in 1.2..1.3)
        // The page lists testosterone's four routes, so one of four is calibrated.
        assertEquals(
            PkCalibrationRoute.entries - PkCalibrationRoute.SUBLINGUAL,
            pkCalibrationUiState(result, render = null, hormone = PkHormone.TESTOSTERONE).routeRows.map { it.route },
        )
        assertEquals(PkCalibrationRoute.entries, pkCalibrationUiState(result, render = null).routeRows.map { it.route })

        val inputs = E2Inputs(
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
            weightKg = 70.0,
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            fit = E2FitRecord(E2Derivation.fitId(input), epoch = 0, FitOutcome.Solved(result, input.originEpochMillis)),
            hormone = PkHormone.TESTOSTERONE,
            testosteroneEntries = entries,
        )
        val calibrated = E2Derivation.deriveHomeEstimate(inputs, now, zoneId) { throw it }
        val uncalibrated = E2Derivation.deriveHomeEstimate(inputs.copy(fit = null), now, zoneId) { throw it }

        assertEquals(PkHormone.TESTOSTERONE, calibrated.hormone)
        assertEquals(true, calibrated.calibration?.adjusted)
        assertEquals(listOf(PkCalibrationRoute.INJECTION.stableId), calibrated.calibration?.effectiveRoutes)
        assertNull(uncalibrated.calibration)
        // The scale reaches the drawn curve, the widget's, and the band around it.
        assertEquals(
            scale,
            calibrated.projection.concentrations.last() / uncalibrated.projection.concentrations.last(),
            1e-9,
        )
        assertEquals(
            scale,
            E2Derivation.deriveWidgetEstimate(inputs, now, zoneId).concentrations.last() /
                E2Derivation.deriveWidgetEstimate(inputs.copy(fit = null), now, zoneId).concentrations.last(),
            1e-9,
        )
        assertTrue(calibrated.bandKnots.isNotEmpty())
        assertTrue(calibrated.bandKnots.all { knot -> knot.p025Pgml < knot.p50Pgml && knot.p50Pgml < knot.p975Pgml })
        // The band's median is the drawn curve, in ng/dL; it falls after the last logged dose.
        val drawn = calibrated.projection.concentrations
        assertTrue(calibrated.bandKnots.all { knot -> knot.p50Pgml in drawn.min() * 0.999..drawn.max() * 1.001 })
    }

    @Test
    fun inputReadsTestosteroneDosesFarEnoughBackAndSetsLowModeledResultsAside() {
        val estradiol = injection(MedicationKey.TESTOSTERONE_CYPIONATE, 100.0, 12).copy(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000609"),
            category = MedicationCategory.ESTRADIOL,
        )
        val entries = listOf(
            // Past estradiol's 180 days; an undecanoate injection is still releasing.
            injection(MedicationKey.TESTOSTERONE_UNDECYLATE, 1000.0, 400),
            injection(MedicationKey.TESTOSTERONE_CYPIONATE, 100.0, 300),
            estradiol,
        )
        val lab = PkCalibrationLab(labId(0), nowEpochMillis, 250.0)
        val input = calibrationInput(listOf(lab), entries)

        assertEquals(PkHormone.TESTOSTERONE, input.hormone)
        assertEquals(2, input.doseEvents.size)
        assertTrue(input.doseEvents.all { event -> event.hormone == PkHormone.TESTOSTERONE })
        // What is left of both is under the 100 ng/dL floor: the result would be mostly the person's own.
        val result = PkCalibrationEngine.evaluate(input).result
        assertEquals(mapOf(lab.resultId to PkCalibrationLabIgnoreReason.BELOW_INFORMATIVE_SIGNAL), result.ignoredLabs)
        assertTrue(result.supportedPromotedRoutes.isEmpty())
        // The same doses and result are a different fit from estradiol's.
        assertTrue(
            E2Derivation.fitId(input) !=
                E2Derivation.fitId(buildPkCalibrationInput(listOf(lab), entries, 70.0, emptyList(), nowEpochMillis)),
        )
    }

    @Test
    fun aPatchRemovalAloneIsNoDoseHistory() {
        val lab = PkCalibrationLab(labId(0), now.minusDays(1).atZone(zoneId).toInstant().toEpochMilli(), 500.0)

        val input = calibrationInput(listOf(lab), listOf(patchRemoval(daysAgo = 3)))

        assertEquals(1, input.doseEvents.size)
        assertEquals(PkCalibrationGlobalState.NO_DOSE_HISTORY, PkCalibrationEngine.evaluate(input).result.globalState)
    }

    @Test
    fun aPatchFromBeforeTheDoseWindowDeliversNothingIntoIt() {
        // 902 days before the result: outside its 900-day window.
        val lab = PkCalibrationLab(labId(0), now.minusDays(1).atZone(zoneId).toInstant().toEpochMilli(), 600.0)
        val patch = patch(daysAgo = 903)
        val histories = mapOf(
            "never removed" to listOf(patch),
            "removed before the window" to listOf(patch, patchRemoval(daysAgo = 902)),
            "removed inside the window" to listOf(patch, patchRemoval(daysAgo = 900)),
            // The patch is no longer the latest dose, and is not read at all.
            "a dose logged after the result" to listOf(patch, injection(MedicationKey.TESTOSTERONE_CYPIONATE, 100.0, 0)),
        )
        for ((history, entries) in histories) {
            val result = PkCalibrationEngine.evaluate(calibrationInput(listOf(lab), entries)).result

            assertEquals(
                history,
                mapOf(lab.resultId to PkCalibrationLabIgnoreReason.BELOW_INFORMATIVE_SIGNAL),
                result.ignoredLabs,
            )
            assertTrue(history, result.supportedPromotedRoutes.isEmpty())
        }

        // Put on inside the window and never removed, it is worn to the result and scaled to it.
        val worn = PkCalibrationEngine.evaluate(calibrationInput(listOf(lab), listOf(patch(daysAgo = 899)))).result
        assertEquals(listOf(PkCalibrationRoute.PATCH), worn.supportedPromotedRoutes)
    }

    @Test
    fun theCalibrationPageJudgesARouteWhereHomeSamplesIt() {
        // Patch is the calibrated route: one worn for a month explains the result.
        val lab = PkCalibrationLab(labId(0), now.minusDays(1).atZone(zoneId).toInstant().toEpochMilli(), 600.0)
        val fitInput = calibrationInput(listOf(lab), listOf(patch(daysAgo = 30)))
        val result = PkCalibrationEngine.evaluate(fitInput).result
        assertEquals(listOf(PkCalibrationRoute.PATCH), result.supportedPromotedRoutes)
        // Shown: an injection, and a patch worn for two hours, which passes the
        // support share only between the page's six-hour samples.
        val appliedAt = now.minusDays(2).withHour(7).atZone(zoneId).toInstant()
        val inputs = E2Inputs(
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
            weightKg = 70.0,
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            fit = E2FitRecord(E2Derivation.fitId(fitInput), epoch = 0, FitOutcome.Solved(result, fitInput.originEpochMillis)),
            hormone = PkHormone.TESTOSTERONE,
            testosteroneEntries = listOf(
                injection(MedicationKey.TESTOSTERONE_CYPIONATE, 100.0, 3),
                patch(daysAgo = 2).copy(appliedAt = appliedAt, patchRemovedAt = appliedAt.plusSeconds(2 * 3600)),
            ),
        )

        val home = E2Derivation.deriveHomeEstimate(inputs, now, zoneId) { throw it }
        val page = E2Derivation.deriveCalibrationRender(inputs, now, zoneId)

        assertEquals(true, home.calibration?.adjusted)
        assertEquals(listOf(PkCalibrationRoute.PATCH), page?.effectivePromotedRoutes)
    }

    private fun calibrationInput(labs: List<PkCalibrationLab>, entries: List<MedicationLogEntry>) =
        buildPkCalibrationInput(
            labs = labs,
            entries = entries,
            weightKg = 70.0,
            metadata = emptyList(),
            nowEpochMillis = nowEpochMillis,
            hormone = PkHormone.TESTOSTERONE,
        )

    private fun labId(index: Int): UUID = UUID.fromString("00000000-0000-4000-8000-00000000070$index")

    private fun patch(daysAgo: Long): MedicationLogEntry {
        val preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(4000.0))
        val logged = injection(MedicationKey.TESTOSTERONE_PATCH, 100.0, daysAgo)
        return logged.copy(
            medicine = logged.medicine?.copy(
                preparation = preparation,
                identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_PATCH, preparation),
            ),
            applicationType = MedicationApplicationType.PATCH_ON,
            equivalentE2Mg = null,
        )
    }

    /** Stored as estradiol whichever patch it ends, so the testosterone input keeps it. */
    private fun patchRemoval(daysAgo: Long): MedicationLogEntry =
        injection(MedicationKey.TESTOSTERONE_CYPIONATE, 100.0, daysAgo).copy(
            uuid = UUID.nameUUIDFromBytes("removal-$daysAgo".toByteArray()),
            medicine = testPatchOffMedicine(),
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            equivalentE2Mg = null,
        )

    private fun injection(key: MedicationKey, esterMg: Double, daysAgo: Long): MedicationLogEntry {
        val appliedAt = now.minusDays(daysAgo).atZone(zoneId).toInstant()
        val preparation = MedicinePreparation.InjectionSingleUseVial(esterMg)
        return MedicationLogEntry(
            uuid = UUID.nameUUIDFromBytes("$key-$daysAgo".toByteArray()),
            medicine = Medicine(
                uuid = UUID.nameUUIDFromBytes(key.name.toByteArray()),
                selection = MedicineSelection.Catalog(key),
                category = MedicationCategory.TESTOSTERONE,
                preparation = preparation,
                displayName = null,
                identityKey = MedicineIdentityKey.catalog(key, preparation),
                createdAt = appliedAt,
                updatedAt = appliedAt,
                archivedAt = null,
                stock = MedicineStock(),
            ),
            category = MedicationCategory.TESTOSTERONE,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.WholeUnit,
            // The ester's testosterone content, as the log snapshot stores it.
            equivalentE2Mg = esterMg * when (key) {
                MedicationKey.TESTOSTERONE_UNDECYLATE -> 0.6315305452156778
                else -> 0.6990135963743002
            },
            sourceGroupUuid = null,
            appliedAt = appliedAt,
            appliedAtTimeZoneId = zoneId.id,
        )
    }
}
