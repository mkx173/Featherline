package com.mkx.hrttracker.ui.main

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkDoseMarker
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkTrendResult
import com.mkx.hrttracker.util.formatMainE2ConcentrationValue
import com.mkx.hrttracker.util.MedicationDayBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

class MainUiModelsTest {
    private val testZoneId: ZoneId = ZoneId.systemDefault()

    // Shared estradiol medicine with a fixed UUID. Slot fulfillment matches a
    // logged entry to a planned slot by MedicationSignature (which keys on
    // medicineUuid), so the default group medication and the entries used to
    // fulfil it must reference the same medicine instance.
    private val defaultEstradiolMedicine = testMedicine(
        uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000001"),
        key = MedicationKey.ESTRADIOL,
    )

    @Test
    fun buildMainE2Hero_uses_pk_trend_and_latest_actual_estradiol_dose() {
        val latestEstradiolDoseTime = LocalDateTime.of(2026, 4, 18, 20, 5)
        val latestEstradiolMedicine = testMedicine(
            key = MedicationKey.ESTRADIOL_VALERATE,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 10.0,
                vialVolumeMl = 5.0,
            ),
        )
        val latestEstradiolDoseInstruction = DoseInstruction.VolumeMl(0.5)
        val trendResult = PkTrendResult(
            currentConcentration = 160.4,
            previousDayConcentration = 151.1,
            dailyConcentrations = listOf(120.0, 130.0, 140.0, 150.0, 151.1, 155.0, 160.4),
            concentrationUnit = PkConcentrationUnit.PG_PER_ML,
        )

        val hero = buildMainE2Hero(
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
                    applicationType = MedicationApplicationType.ORAL,
                    equivalentE2Mg = null,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(LocalDateTime.of(2026, 4, 18, 8, 0))
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = latestEstradiolMedicine,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = latestEstradiolDoseInstruction,
                    equivalentE2Mg = 3.82,
                    sourceGroupUuid = UUID.randomUUID(),
                    appliedAt = testInstant(latestEstradiolDoseTime)
                )
            ),
            trendResult = trendResult,
            zoneId = testZoneId
        )

        assertEquals(160.4, hero.currentValue, 1e-9)
        assertEquals(9.3, hero.changeSinceYesterday, 1e-9)
        assertEquals(100.0, hero.targetMin!!, 1e-9)
        assertEquals(200.0, hero.targetMax!!, 1e-9)
        assertEquals("pg/mL", hero.unit)
        assertEquals(latestEstradiolDoseTime, hero.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(latestEstradiolMedicine, hero.lastDose?.medicine)
        assertEquals(MedicationApplicationType.INJECTION, hero.lastDose?.applicationType)
        assertEquals(latestEstradiolDoseInstruction, hero.lastDose?.doseInstruction)
    }

    @Test
    fun buildMainE2Hero_ignores_future_dated_dose_when_now_is_provided() {
        // A pre-logged dose stamped after `now` has not actually been taken yet,
        // so it must not be reported as the last dose. Otherwise the elapsed
        // label clamps the negative duration to "0 min ago" (see the Room path
        // which surfaces future-but-today entries), diverging from the snapshot
        // path which renders "no log yet".
        val now = LocalDateTime.of(2026, 5, 31, 12, 0)
        val futureDoseTime = now.plusHours(3)

        val hero = buildMainE2Hero(
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = defaultEstradiolMedicine,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(futureDoseTime),
                )
            ),
            zoneId = testZoneId,
            now = now,
        )

        assertNull(hero.lastDoseAt)
        assertNull(hero.lastDose)
    }

    @Test
    fun buildMainE2Hero_keeps_past_dose_when_now_is_provided() {
        val now = LocalDateTime.of(2026, 5, 31, 12, 0)
        val pastDoseTime = now.minusHours(2)

        val hero = buildMainE2Hero(
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = defaultEstradiolMedicine,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(pastDoseTime),
                )
            ),
            zoneId = testZoneId,
            now = now,
        )

        assertEquals(pastDoseTime, hero.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
    }

    @Test
    fun buildMainE2Hero_includes_dose_logged_within_current_displayed_minute() {
        // The home clock is minute-granular: a dose logged at 12:00:05 while the
        // UI still says 12:00 must count as the last dose, not be hidden as
        // "future" until the next tick.
        val now = LocalDateTime.of(2026, 5, 31, 12, 0)
        val doseTime = now.plusSeconds(5)

        val hero = buildMainE2Hero(
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = defaultEstradiolMedicine,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(doseTime),
                )
            ),
            zoneId = testZoneId,
            now = now,
        )

        assertEquals(doseTime, hero.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
    }

    @Test
    fun buildMainE2Chart_converts_pk_chart_concentrations_to_display_unit() {
        val chart = buildMainE2Chart(
            trendResult = PkTrendResult(
                currentConcentration = 70.0,
                previousDayConcentration = 60.0,
                dailyConcentrations = listOf(10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0),
                chartConcentrations = listOf(10.0, 20.0, 10.0, 40.0, 15.0),
                chartSampleIntervalHours = 1,
                chartTimeH = listOf(0.0, 0.5, 1.0, 2.0, 4.0),
                doseMarkers = listOf(PkDoseMarker(timeH = 0.5, concentration = 20.0)),
                chartWindowHours = 168,
                predictionStartTimeH = 2.0,
                concentrationUnit = PkConcentrationUnit.PG_PER_ML,
            ),
            displayUnit = BloodUnitKey.NG_DL,
        )

        assertEquals(5, chart.points.size)
        assertEquals(1, chart.sampleIntervalHours)
        assertEquals(listOf(1.0, 2.0, 1.0, 4.0, 1.5), chart.points)
        assertEquals(listOf(0.0, 0.5, 1.0, 2.0, 4.0), chart.pointXHours)
        assertEquals(
            listOf(MainE2DoseMarkerUiState(xHours = 0.5, concentration = 2.0)),
            chart.doseMarkers
        )
        assertEquals(168, chart.windowHours)
        assertEquals(2.0, chart.predictionStartXHours, 1e-9)
    }

    @Test
    fun formatMainE2ConcentrationValue_rounds_by_unit_and_hormone() {
        fun e2(value: Double, unit: BloodUnitKey) =
            formatMainE2ConcentrationValue(value, unit, PkHormone.ESTRADIOL)

        fun t(value: Double, unit: BloodUnitKey) =
            formatMainE2ConcentrationValue(value, unit, PkHormone.TESTOSTERONE)

        // A half step rounds up in every unit: 4.015 is stored just below itself, and still reads 4.02.
        assertEquals("402", t(401.5, BloodUnitKey.NG_DL))
        assertEquals("4.02", t(BloodTestCatalog.fromCanonical(BloodAnalyteKey.T, 401.5, BloodUnitKey.NG_ML), BloodUnitKey.NG_ML))
        assertEquals("3.00", t(BloodTestCatalog.fromCanonical(BloodAnalyteKey.T, 299.5, BloodUnitKey.NG_ML), BloodUnitKey.NG_ML))

        assertEquals("160", e2(160.4, BloodUnitKey.PG_ML))
        assertEquals("589", e2(588.8, BloodUnitKey.PMOL_L))
        assertEquals("16.0", e2(16.04, BloodUnitKey.NG_DL))
        assertEquals("16.1", e2(16.06, BloodUnitKey.NG_DL))
        assertEquals("300", t(300.0, BloodUnitKey.NG_DL))
        assertEquals("543", t(542.6, BloodUnitKey.NG_DL))
        assertEquals("3.00", t(3.0, BloodUnitKey.NG_ML))
        assertEquals("10.00", t(10.0, BloodUnitKey.NG_ML))
        assertEquals("17.3", t(17.34, BloodUnitKey.NMOL_L))
    }

    @Test
    fun isMainE2TrendDeltaDisplayZero_uses_rounded_display_value() {
        val e2 = PkHormone.ESTRADIOL
        assertEquals(true, isMainE2TrendDeltaDisplayZero(0.0, BloodUnitKey.PG_ML, e2))
        assertEquals(true, isMainE2TrendDeltaDisplayZero(-0.4, BloodUnitKey.PG_ML, e2))
        assertEquals(true, isMainE2TrendDeltaDisplayZero(-0.04, BloodUnitKey.NG_DL, e2))
        assertEquals(false, isMainE2TrendDeltaDisplayZero(-0.06, BloodUnitKey.NG_DL, e2))
        assertEquals(true, isMainE2TrendDeltaDisplayZero(-0.4, BloodUnitKey.NG_DL, PkHormone.TESTOSTERONE))
    }

    @Test
    fun formatMainE2TrendDeltaValue_formats_signed_non_zero_delta() {
        assertEquals("-0.1", formatMainE2TrendDeltaValue(-0.06, BloodUnitKey.NG_DL, PkHormone.ESTRADIOL))
        assertEquals("+1", formatMainE2TrendDeltaValue(0.6, BloodUnitKey.PG_ML, PkHormone.ESTRADIOL))
        assertEquals("-12", formatMainE2TrendDeltaValue(-12.4, BloodUnitKey.NG_DL, PkHormone.TESTOSTERONE))
    }

    @Test
    fun mainE2ChartNoonTickHours_centers_current_day_as_fourth_tick() {
        val ticks = mainE2ChartNoonTickHours(
            now = LocalDateTime.of(2026, 5, 5, 23, 37),
            windowHours = 168,
        )

        assertEquals(7, ticks.size)
        assertEquals(listOf(12.0, 36.0, 60.0, 84.0, 108.0, 132.0, 156.0), ticks)
        assertEquals(84.0, ticks[3], 1e-9)
    }

    @Test
    fun mainE2ChartNoonTickHours_keeps_exact_noon_window_to_seven_labels() {
        val ticks = mainE2ChartNoonTickHours(
            now = LocalDateTime.of(2026, 5, 5, 12, 0),
            windowHours = 168,
        )

        assertEquals(listOf(12.0, 36.0, 60.0, 84.0, 108.0, 132.0, 156.0), ticks)
    }

    @Test
    fun mainE2ChartAxisGridHours_centresFiveLabelsAndNestsFinerSteps() {
        // Days 2, 8, 14, 20, 26 of a 30-day window: 2 days in from the first
        // day, 3 from the last.
        val base = mainE2ChartAxisGridHours(720, stepDays = 6)
        assertEquals(listOf(60.0, 204.0, 348.0, 492.0, 636.0), base)
        // Finer steps keep every base label; the coarser fallback is a subset.
        assertTrue(mainE2ChartAxisGridHours(720, stepDays = 3).containsAll(base))
        assertEquals(30, mainE2ChartAxisGridHours(720, stepDays = 1).size)
        assertEquals(listOf(60.0, 348.0, 636.0), mainE2ChartAxisGridHours(720, stepDays = 12))
    }

    @Test
    fun splitMainE2ChartSeries_overlaps_observed_to_now_with_predicted_from_today_start() {
        // Observed series extends to "now" (x = 60), predicted starts from
        // "today start" (x = 36). The two ranges overlap on [36, 60].
        val series = splitMainE2ChartSeries(
            xHours = listOf(0.0, 24.0, 48.0, 72.0),
            points = listOf(10.0, 20.0, 30.0, 40.0),
            observedEndXHours = 60.0,
            predictedStartXHours = 36.0,
        )

        // Observed: window-start (0) → now (60), interpolated boundary at 60
        assertEquals(listOf(0.0, 24.0, 48.0, 60.0), series.observedXHours)
        assertEquals(listOf(10.0, 20.0, 30.0, 35.0), series.observedPoints)
        // Predicted: today-start (36) → end, interpolated boundary at 36
        assertEquals(listOf(36.0, 48.0, 72.0), series.predictedXHours)
        assertEquals(listOf(25.0, 30.0, 40.0), series.predictedPoints)
    }

    @Test
    fun mainE2ChartYAxisSpec_uses_consistent_nice_steps() {
        assertEquals(
            MainE2ChartYAxisSpec(maxY = 80.0, tickStep = 20.0),
            mainE2ChartYAxisSpec(points = listOf(0.0, 63.0, 72.0))
        )
        assertEquals(
            MainE2ChartYAxisSpec(maxY = 200.0, tickStep = 50.0),
            mainE2ChartYAxisSpec(points = listOf(128.0, 174.0))
        )
        assertEquals(
            MainE2ChartYAxisSpec(maxY = 1000.0, tickStep = 250.0),
            mainE2ChartYAxisSpec(
                points = listOf(410.0),
                doseMarkers = listOf(MainE2DoseMarkerUiState(xHours = 12.0, concentration = 860.0))
            )
        )
    }

    @Test
    fun mainE2ChartYAxisSpec_uses_whole_number_ticks_for_tiny_ranges() {
        val expected = MainE2ChartYAxisSpec(maxY = 2.0, tickStep = 1.0)

        assertEquals(expected, mainE2ChartYAxisSpec(points = emptyList()))
        assertEquals(expected, mainE2ChartYAxisSpec(points = listOf(0.4)))
    }

    @Test
    fun mainE2ChartYAxisSpec_bumps_when_sample_is_flush_with_tick_boundary() {
        // Catmull-Rom interpolation overshoots between samples; a peak sitting
        // exactly on the top tick would clip in the rendered curve and minimap.
        assertEquals(
            MainE2ChartYAxisSpec(maxY = 80.0, tickStep = 20.0),
            mainE2ChartYAxisSpec(points = listOf(60.0, 75.0))
        )
    }

    @Test
    fun mainE2ChartYAxisSpec_prefers_larger_step_when_multiple_steps_yield_same_maxY() {
        // Peak ≈80 produces maxY=100 from both step=20 and step=25; prefer
        // step=25 so ticks read 0/25/50/75/100 instead of 0/20/40/60/80/100.
        assertEquals(
            MainE2ChartYAxisSpec(maxY = 100.0, tickStep = 25.0),
            mainE2ChartYAxisSpec(points = listOf(60.0, 80.0))
        )
    }

    @Test
    fun buildMainAntiandrogenCards_returns_one_card_per_antiandrogen_with_real_last_and_next_values() {
        // Shared medicine instances: the doses below are group-linked logs,
        // so each antiandrogen plan row can report the plan's own last dose.
        val spiroMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000010"),
            key = MedicationKey.SPIRONOLACTONE,
        )
        val cyproMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000011"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val spiroActualDoseInstruction = DoseInstruction.TabletFraction(1, 2)
        val cyproDoseInstruction = DoseInstruction.TabletFraction(1, 4)
        val antiandrogenGroup = MedicationGroup(
            uuid = UUID.fromString("efea64bc-0f6d-4813-a39d-428bdce6fd6a"),
            name = "Daily antiandrogen",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = spiroMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = spiroActualDoseInstruction,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("e1a7c6d6-6ef2-4c8b-9a56-3a4f4f1298ce"),
                    medicine = cyproMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = cyproDoseInstruction,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val now = LocalDateTime.of(2026, 4, 18, 11, 0)
        val spiroLastDoseTime = LocalDateTime.of(2026, 4, 18, 8, 4)
        val cyproLastDoseTime = LocalDateTime.of(2026, 4, 17, 20, 2)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = spiroMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = spiroActualDoseInstruction,
                    equivalentE2Mg = null,
                    sourceGroupUuid = antiandrogenGroup.uuid,
                    appliedAt = testInstant(spiroLastDoseTime),
                    count = 2,
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = cyproMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = cyproDoseInstruction,
                    equivalentE2Mg = null,
                    sourceGroupUuid = antiandrogenGroup.uuid,
                    appliedAt = testInstant(cyproLastDoseTime),
                )
            ),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(2, cards.size)
        assertEquals(
            listOf(
                MedicineSelection.Catalog(MedicationKey.SPIRONOLACTONE),
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
            ),
            cards.map { it.medication.medicine?.selection }
        )
        assertEquals(listOf(spiroLastDoseTime, cyproLastDoseTime), cards.map { it.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime() })
        assertEquals(
            listOf(spiroActualDoseInstruction, cyproDoseInstruction),
            cards.map { it.lastDose?.doseInstruction }
        )
        assertEquals(
            listOf(2, 1),
            cards.map { it.lastDose?.count }
        )
        assertEquals(listOf(false, false), cards.map { it.isManualRow })
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 18, 8, 0),
                LocalDateTime.of(2026, 4, 18, 8, 0)
            ),
            cards.map { it.nextDoseAt }
        )
        assertEquals(listOf(true, true), cards.map { it.isNextDosePastDue })
    }

    @Test
    fun buildMainAntiandrogenCards_filters_to_the_requested_category() {
        // A group holding both an antiandrogen and a SERM: the grouped home card
        // renders one card per category, so the builder must return only the rows
        // for the category it is asked about, not every non-estradiol medication.
        val spiroMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000030"),
            key = MedicationKey.SPIRONOLACTONE,
        )
        val raloxifeneMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000031"),
            key = MedicationKey.RALOXIFENE,
        )
        val group = MedicationGroup(
            uuid = UUID.fromString("bbbb0000-0000-0000-0000-000000000030"),
            name = "Mixed",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0)),
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4c0"),
                    medicine = spiroMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4c1"),
                    medicine = raloxifeneMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                ),
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
        )
        val now = LocalDateTime.of(2026, 4, 18, 11, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
            category = MedicationCategory.SERM,
        )

        assertEquals(
            listOf(MedicineSelection.Catalog(MedicationKey.RALOXIFENE)),
            cards.map { it.medication.medicine?.selection },
        )
    }

    @Test
    fun buildMainAntiandrogenCards_emits_manual_row_by_medication_name_ignoring_preparation() {
        // The slot is a 50mg CPA tablet; the user manually logged a 100mg CPA
        // tablet (a different preparation, hence a different medicine UUID, and
        // not linked to the group). The plan row stays tied to the plan, while
        // the manual log gets a trailing row matched by medication name.
        val cardMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000020"),
            key = MedicationKey.CYPROTERONE_ACETATE,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0),
        )
        val loggedMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000021"),
            key = MedicationKey.CYPROTERONE_ACETATE,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 100.0),
        )
        val doseInstruction = DoseInstruction.TabletFraction(1, 4)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-1111-4aaa-9999-000000000001"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = cardMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val lastDoseTime = LocalDateTime.of(2026, 4, 18, 20, 3)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = loggedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(lastDoseTime),
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 21, 0),
            zoneId = testZoneId,
        )

        assertEquals(2, cards.size)
        val planRow = cards[0]
        val manualRow = cards[1]
        assertEquals(cardMedicine, planRow.medication.medicine)
        assertNull(planRow.lastDoseAt)
        assertNull(planRow.lastDose)
        assertEquals(false, planRow.isManualRow)
        assertEquals(LocalDateTime.of(2026, 4, 18, 20, 0), planRow.nextDoseAt)
        assertEquals(true, planRow.isNextDosePastDue)

        assertEquals(
            "${group.uuid}:C|${MedicationKey.CYPROTERONE_ACETATE.name}:manual",
            manualRow.id
        )
        assertEquals(cardMedicine, manualRow.medication.medicine)
        assertEquals(lastDoseTime, manualRow.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(loggedMedicine, manualRow.lastDose?.medicine)
        assertEquals(true, manualRow.isManualRow)
        assertNull(manualRow.nextDoseAt)
        assertEquals(false, manualRow.isNextDosePastDue)
    }

    @Test
    fun buildMainAntiandrogenCards_routes_group_linked_last_dose_to_card_matching_its_dose_type() {
        // One group holds the same antiandrogen at two dose types (1/4 and 1/3
        // of a tablet), producing two cards. Group-linked logs are matched by
        // their full signature, so each card's last dose reflects the latest log
        // of *its* dose type, not whichever log is newest overall.
        val sharedMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000030"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val quarterDose = DoseInstruction.TabletFraction(1, 4)
        val thirdDose = DoseInstruction.TabletFraction(1, 3)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-2222-4aaa-9999-000000000002"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = sharedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = quarterDose,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("e1a7c6d6-6ef2-4c8b-9a56-3a4f4f1298ce"),
                    medicine = sharedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val quarterDoseTime = LocalDateTime.of(2026, 4, 18, 8, 0)
        val thirdDoseTime = LocalDateTime.of(2026, 4, 18, 9, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = sharedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = quarterDose,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(quarterDoseTime),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = sharedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(thirdDoseTime),
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(2, cards.size)
        assertEquals(
            listOf(quarterDose, thirdDose),
            cards.map { it.medication.doseInstruction }
        )
        assertEquals(
            listOf(quarterDoseTime, thirdDoseTime),
            cards.map { it.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime() }
        )
        assertEquals(
            listOf(quarterDose, thirdDose),
            cards.map { it.lastDose?.doseInstruction }
        )
        assertEquals(listOf(false, false), cards.map { it.isManualRow })
    }

    @Test
    fun buildMainAntiandrogenCards_manual_dose_adds_one_row_after_all_plan_slots_for_that_medication() {
        // Same two-card setup (CPA at 1/4 and 1/3), but the latest dose is a
        // single manual log of a third preparation (100mg) at yet another dose
        // type. Manual logs match by medication name alone, but they render as
        // one trailing row instead of replacing either plan row.
        val cardMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000040"),
            key = MedicationKey.CYPROTERONE_ACETATE,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0),
        )
        val manualMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000041"),
            key = MedicationKey.CYPROTERONE_ACETATE,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 100.0),
        )
        val quarterDose = DoseInstruction.TabletFraction(1, 4)
        val thirdDose = DoseInstruction.TabletFraction(1, 3)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-3333-4aaa-9999-000000000003"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = cardMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = quarterDose,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("e1a7c6d6-6ef2-4c8b-9a56-3a4f4f1298ce"),
                    medicine = cardMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val manualDoseTime = LocalDateTime.of(2026, 4, 18, 10, 30)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = manualMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(manualDoseTime),
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(3, cards.size)
        assertEquals(
            listOf(quarterDose, thirdDose, quarterDose),
            cards.map { it.medication.doseInstruction }
        )
        assertEquals(
            listOf(null, null, manualDoseTime),
            cards.map { it.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime() }
        )
        assertEquals(
            listOf(null, null, manualMedicine),
            cards.map { it.lastDose?.medicine }
        )
        assertEquals(listOf(false, false, true), cards.map { it.isManualRow })
        assertEquals(listOf(null), cards.filter { it.isManualRow }.map { it.nextDoseAt })
    }

    @Test
    fun buildMainAntiandrogenCards_last_dose_excludes_future_logs() {
        // A dose pre-logged for later today has not been taken yet, so the card's
        // manual row must reflect the most recent manual dose at or before `now`,
        // not the future one. The plan row remains empty because manual logs do
        // not fill plan last-dose state.
        val medicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000050"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val doseInstruction = DoseInstruction.TabletFraction(1, 4)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-4444-4aaa-9999-000000000004"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val now = LocalDateTime.of(2026, 4, 18, 11, 0)
        val pastDoseTime = LocalDateTime.of(2026, 4, 18, 8, 0)
        val futureDoseTime = LocalDateTime.of(2026, 4, 18, 20, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(pastDoseTime),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(futureDoseTime),
                )
            ),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(2, cards.size)
        assertNull(cards[0].lastDoseAt)
        assertEquals(false, cards[0].isManualRow)
        assertEquals(pastDoseTime, cards[1].lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(true, cards[1].isManualRow)
    }

    @Test
    fun buildMainAntiandrogenCards_suppresses_manual_row_when_group_linked_dose_is_newer() {
        val medicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000060"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val doseInstruction = DoseInstruction.TabletFraction(1, 4)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-5555-4aaa-9999-000000000005"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val manualDoseTime = LocalDateTime.of(2026, 4, 18, 8, 0)
        val groupLinkedDoseTime = LocalDateTime.of(2026, 4, 18, 9, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(manualDoseTime),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(groupLinkedDoseTime),
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(1, cards.size)
        assertEquals(groupLinkedDoseTime, cards.single().lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(doseInstruction, cards.single().lastDose?.doseInstruction)
        assertEquals(false, cards.single().isManualRow)
    }

    @Test
    fun buildMainAntiandrogenCards_includes_logs_within_current_displayed_minute() {
        val medicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000064"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val doseInstruction = DoseInstruction.TabletFraction(1, 4)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-8888-4aaa-9999-000000000008"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val displayedNow = LocalDateTime.of(2026, 4, 18, 9, 0)
        val groupLinkedDoseTime = displayedNow.plusSeconds(5)
        val manualDoseTime = displayedNow.plusSeconds(6)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(groupLinkedDoseTime),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(manualDoseTime),
                )
            ),
            now = displayedNow,
            zoneId = testZoneId,
        )

        assertEquals(2, cards.size)
        assertEquals(groupLinkedDoseTime, cards[0].lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(false, cards[0].isManualRow)
        assertEquals(manualDoseTime, cards[1].lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(true, cards[1].isManualRow)
    }

    @Test
    fun buildMainAntiandrogenCards_keeps_manual_row_when_manual_log_ties_group_linked_minute() {
        val medicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000065"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val doseInstruction = DoseInstruction.TabletFraction(1, 4)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-9999-4aaa-9999-000000000009"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val loggedMinute = LocalDateTime.of(2026, 4, 18, 9, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(loggedMinute),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(loggedMinute),
                )
            ),
            now = loggedMinute,
            zoneId = testZoneId,
        )

        assertEquals(2, cards.size)
        assertEquals(loggedMinute, cards[0].lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(false, cards[0].isManualRow)
        assertEquals(loggedMinute, cards[1].lastDoseAt?.atZone(testZoneId)?.toLocalDateTime())
        assertEquals(true, cards[1].isManualRow)
    }

    @Test
    fun buildMainAntiandrogenCards_emits_manual_row_when_manual_dose_is_newer_than_group_linked_doses() {
        val medicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000061"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val quarterDose = DoseInstruction.TabletFraction(1, 4)
        val thirdDose = DoseInstruction.TabletFraction(1, 3)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-6666-4aaa-9999-000000000006"),
            name = "CPA",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = quarterDose,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("e1a7c6d6-6ef2-4c8b-9a56-3a4f4f1298ce"),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val quarterDoseTime = LocalDateTime.of(2026, 4, 18, 8, 0)
        val thirdDoseTime = LocalDateTime.of(2026, 4, 18, 9, 0)
        val manualDoseTime = LocalDateTime.of(2026, 4, 18, 10, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = quarterDose,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(quarterDoseTime),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                    sourceGroupUuid = group.uuid,
                    appliedAt = testInstant(thirdDoseTime),
                ),
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = medicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(manualDoseTime),
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(3, cards.size)
        assertEquals(
            listOf(quarterDoseTime, thirdDoseTime, manualDoseTime),
            cards.map { it.lastDoseAt?.atZone(testZoneId)?.toLocalDateTime() }
        )
        assertEquals(
            listOf(false, false, true),
            cards.map { it.isManualRow }
        )
        assertNull(cards.last().nextDoseAt)
    }

    @Test
    fun buildMainAntiandrogenCards_orders_manual_row_after_its_medication_plan_slots_before_next_medication() {
        val cpaMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000062"),
            key = MedicationKey.CYPROTERONE_ACETATE,
        )
        val spiroMedicine = testMedicine(
            uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000063"),
            key = MedicationKey.SPIRONOLACTONE,
        )
        val quarterDose = DoseInstruction.TabletFraction(1, 4)
        val thirdDose = DoseInstruction.TabletFraction(1, 3)
        val group = MedicationGroup(
            uuid = UUID.fromString("c3b6f0a1-7777-4aaa-9999-000000000007"),
            name = "Blockers",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("96f31e44-2059-4f89-a3f4-5477cbbce4b3"),
                    medicine = cpaMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = quarterDose,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("e1a7c6d6-6ef2-4c8b-9a56-3a4f4f1298ce"),
                    medicine = cpaMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("bc722321-7c11-4318-a7d5-cbd712ad1621"),
                    medicine = spiroMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val manualDoseTime = LocalDateTime.of(2026, 4, 18, 10, 0)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                testMedicationLogEntry(
                    uuid = UUID.randomUUID(),
                    medicine = cpaMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = thirdDose,
                    sourceGroupUuid = null,
                    appliedAt = testInstant(manualDoseTime),
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(
            listOf(
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                MedicineSelection.Catalog(MedicationKey.SPIRONOLACTONE),
            ),
            cards.map { card ->
                card.lastDose?.medicine?.selection ?: card.medication.medicine?.selection
            }
        )
        assertEquals(listOf(false, false, true, false), cards.map { it.isManualRow })
    }

    @Test
    fun buildMainAntiandrogenCards_skips_fulfilled_upcoming_due_slot() {
        val antiandrogenGroup = antiandrogenGroup(
            uuid = UUID.fromString("d4d0d2d5-3201-4bf1-84e0-64d95d37599d"),
            times = listOf(LocalTime.of(19, 30))
        )
        val now = LocalDateTime.of(2026, 4, 18, 19, 18)
        val scheduledFor = LocalDateTime.of(2026, 4, 18, 19, 30)

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = listOf(
                scheduledAntiandrogenEntry(
                    group = antiandrogenGroup,
                    appliedAt = now,
                    scheduledFor = scheduledFor
                )
            ),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 4, 19, 19, 30), cards.single().nextDoseAt)
        assertEquals(false, cards.single().isNextDosePastDue)
    }

    @Test
    fun buildMainAntiandrogenCards_marks_due_slot_past_due_after_display_grace() {
        val antiandrogenGroup = antiandrogenGroup(
            uuid = UUID.fromString("1e0e149c-28bb-48e7-a037-64a57f571e57"),
            times = listOf(LocalTime.of(19, 30))
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 20, 31),
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 4, 18, 19, 30), cards.single().nextDoseAt)
        assertEquals(true, cards.single().isNextDosePastDue)
    }

    @Test
    fun buildMainAntiandrogenCards_marks_due_slot_past_due_at_exactlyOneHour() {
        val antiandrogenGroup = antiandrogenGroup(
            uuid = UUID.fromString("3af0ed19-8986-4a66-8ced-3a2b06c219e8"),
            times = listOf(LocalTime.of(19, 30))
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 20, 30),
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 4, 18, 19, 30), cards.single().nextDoseAt)
        assertEquals(true, cards.single().isNextDosePastDue)
    }

    @Test
    fun buildMainAntiandrogenCards_returns_next_scheduled_slot_after_past_due_window_expires() {
        val antiandrogenGroup = antiandrogenGroup(
            uuid = UUID.fromString("c240fd51-2797-47dc-a6ff-ad2e22309641"),
            times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 15, 0),
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 4, 18, 20, 0), cards.single().nextDoseAt)
        assertEquals(false, cards.single().isNextDosePastDue)
    }

    @Test
    fun buildMainAntiandrogenCards_skips_a_slot_taken_early_outside_its_window() {
        // 08:00 and 20:00 give each slot a 6h window; the 20:00 dose taken at 13:00
        // is early, outside it, but it was taken, so Home doesn't ask for it again.
        val antiandrogenGroup = antiandrogenGroup(
            uuid = UUID.fromString("5b7f3c1e-8a42-4d6e-9f1a-2c3d4e5f6a71"),
            times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = listOf(
                scheduledAntiandrogenEntry(
                    group = antiandrogenGroup,
                    appliedAt = LocalDateTime.of(2026, 4, 18, 13, 0),
                    scheduledFor = LocalDateTime.of(2026, 4, 18, 20, 0)
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 15, 0),
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 4, 19, 8, 0), cards.single().nextDoseAt)
        assertEquals(false, cards.single().isNextDosePastDue)
    }

    @Test
    fun buildMainAntiandrogenCards_keeps_a_slot_due_when_only_its_other_medicine_is_logged() {
        val spiro = testMedicationGroupMedication(
            uuid = UUID.randomUUID(),
            medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
            applicationType = MedicationApplicationType.ORAL,
        )
        val estradiol = testMedicationGroupMedication(
            uuid = UUID.randomUUID(),
            medicine = defaultEstradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
        )
        val group = medicationGroup(
            uuid = UUID.fromString("6c8e4d2f-9b53-4e7f-a02b-3d4e5f6a7b82"),
            name = "Evening",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
            ),
            medications = listOf(spiro, estradiol),
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = listOf(
                scheduledEntry(
                    groupUuid = group.uuid,
                    appliedAt = LocalDateTime.of(2026, 4, 18, 13, 0),
                    scheduledFor = LocalDateTime.of(2026, 4, 18, 20, 0)
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 15, 0),
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 4, 18, 20, 0), cards.single().nextDoseAt)
        assertEquals(false, cards.single().isNextDosePastDue)
    }

    @Test
    fun mainCompactElapsedTotalMinutes_counts_elapsed_minute_boundaries() {
        val appliedAt = testInstant(LocalDateTime.of(2026, 4, 18, 19, 18, 50))

        assertEquals(
            0L,
            mainCompactElapsedTotalMinutes(appliedAt, testInstant(LocalDateTime.of(2026, 4, 18, 19, 18)))
        )
        assertEquals(
            1L,
            mainCompactElapsedTotalMinutes(appliedAt, testInstant(LocalDateTime.of(2026, 4, 18, 19, 19)))
        )
        assertEquals(
            2L,
            mainCompactElapsedTotalMinutes(appliedAt, testInstant(LocalDateTime.of(2026, 4, 18, 19, 20)))
        )
        assertEquals(
            3L,
            mainCompactElapsedTotalMinutes(appliedAt, testInstant(LocalDateTime.of(2026, 4, 18, 19, 21)))
        )
    }

    @Test
    fun buildMainAntiandrogenCards_ignores_non_antiandrogen_groups() {
        val estradiolGroup = medicationGroup(
            uuid = UUID.fromString("b0fd2bf8-91f8-4cf8-a1ec-5d9f666c25db"),
            name = "Daily estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0))
            )
        )

        assertEquals(
            emptyList<MainAntiandrogenCardUiState>(),
            buildMainAntiandrogenCards(
                groups = listOf(estradiolGroup),
                entries = emptyList(),
                now = LocalDateTime.of(2026, 4, 18, 11, 0),
            )
        )
    }

    @Test
    fun buildMainAntiandrogenCards_collapses_duplicate_matching_rows_into_one_counted_card() {
        val sharedMedicine = testMedicine(key = MedicationKey.SPIRONOLACTONE)
        val antiandrogenGroup = MedicationGroup(
            uuid = UUID.fromString("0f32c3be-a63a-4a2f-aebd-f9c9bc2df942"),
            name = "Night blocker",
            colorKey = MedicationGroupColorKey.TEAL,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(22, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("725d4c60-1684-4c8f-b786-4d7df50a6400"),
                    medicine = sharedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                ),
                testMedicationGroupMedication(
                    uuid = UUID.fromString("74c29e3e-724d-4f3c-996f-6f4195ae7904"),
                    medicine = sharedMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(antiandrogenGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(1, cards.size)
        assertEquals(2, cards.single().medication.count)
    }

    @Test
    fun buildMainAntiandrogenCards_orders_groups_by_oldest_creation_time_first() {
        val olderGroup = medicationGroup(
            uuid = UUID.fromString("c806d3bb-61a6-4efa-883a-99b03cc503b8"),
            name = "Older blocker",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("bc722321-7c11-4318-a7d5-cbd712ad1621"),
                    medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val newerGroup = medicationGroup(
            uuid = UUID.fromString("d1e9086f-a911-46d6-a941-fb390dc09f9a"),
            name = "Newer blocker",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(20, 0))
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.fromString("c6d2a3e6-5f5f-4cb7-9e5b-3e6634745f1b"),
                    medicine = testMedicine(key = MedicationKey.CYPROTERONE_ACETATE),
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-10T00:00:00Z")
        )

        val cards = buildMainAntiandrogenCards(
            groups = listOf(newerGroup, olderGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(listOf("Older blocker", "Newer blocker"), cards.map { it.groupName })
    }

    @Test
    fun buildMainTodaySection_marks_done_overdue_dueSoon_and_upcoming_rows() {
        val group = medicationGroup(
            uuid = UUID.fromString("7b53f876-8809-4f64-91b0-c6c6a59b87c0"),
            name = "Daily estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(
                    LocalTime.of(8, 0),
                    LocalTime.of(9, 0),
                    LocalTime.of(11, 30),
                    LocalTime.of(20, 0)
                )
            )
        )

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = listOf(
                scheduledEntry(
                    groupUuid = group.uuid,
                    appliedAt = LocalDateTime.of(2026, 4, 18, 8, 5),
                    scheduledFor = LocalDateTime.of(2026, 4, 18, 8, 0)
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
        )

        assertEquals(1, todaySection.doneCount)
        assertEquals(4, todaySection.totalCount)
        assertEquals(
            listOf(
                MainTodayDoseStatus.DONE,
                MainTodayDoseStatus.OVERDUE,
                MainTodayDoseStatus.DUE_SOON,
                MainTodayDoseStatus.UPCOMING
            ),
            todaySection.rows.map { it.status }
        )
        assertEquals(
            listOf(
                MedicationGroupColorKey.PLUM,
                MedicationGroupColorKey.PLUM,
                MedicationGroupColorKey.PLUM,
                MedicationGroupColorKey.PLUM,
            ),
            todaySection.rows.map { it.groupColorKey }
        )
        assertNotNull(todaySection.rows.first().loggedAt)
    }

    @Test
    fun buildMainTodaySection_countsLoggedArchivedDose() {
        val now = LocalDateTime.of(2026, 5, 6, 12, 0)
        val archived = medicationGroup(
            uuid = UUID.fromString("c1d2e3f4-5678-49ab-8cde-f0123456789a"),
            name = "Archived estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0)),
            ),
        ).copy(
            archivedAt = testInstant(now.minusDays(1)),
            archivedAtLocal = now.minusDays(1),
        )
        val logged = scheduledEntry(
            groupUuid = archived.uuid,
            appliedAt = now.toLocalDate().atTime(8, 5),
            scheduledFor = now.toLocalDate().atTime(8, 0),
        )

        val section = buildMainTodaySection(
            groups = listOf(archived),
            entries = listOf(logged),
            now = now,
            zoneId = testZoneId,
            includeUnloggedArchivedSlots = false,
            unloggedArchivedSlotCutoff = now,
        )

        assertEquals(1, section.totalCount)
        assertEquals(1, section.doneCount)
        assertEquals(archived.name, section.rows.first().groupName)
        assertEquals(MedicationGroupColorKey.PLUM, section.rows.first().groupColorKey)
    }

    @Test
    fun buildMainTodaySection_flagsArchivedGroupRows_butNotActiveGroupRows() {
        val now = LocalDateTime.of(2026, 5, 6, 12, 0)
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(8, 0)),
        )
        val active = medicationGroup(
            uuid = UUID.fromString("11111111-1111-41ab-8cde-f0123456789a"),
            name = "Active estradiol",
            schedule = schedule,
        )
        val archived = medicationGroup(
            uuid = UUID.fromString("22222222-2222-49ab-8cde-f0123456789a"),
            name = "Archived estradiol",
            schedule = schedule,
        ).copy(
            archivedAt = testInstant(now.minusDays(1)),
            archivedAtLocal = now.minusDays(1),
        )
        val activeLog = scheduledEntry(
            groupUuid = active.uuid,
            appliedAt = now.toLocalDate().atTime(8, 5),
            scheduledFor = now.toLocalDate().atTime(8, 0),
        )
        val archivedLog = scheduledEntry(
            groupUuid = archived.uuid,
            appliedAt = now.toLocalDate().atTime(8, 5),
            scheduledFor = now.toLocalDate().atTime(8, 0),
        )

        val section = buildMainTodaySection(
            groups = listOf(active, archived),
            entries = listOf(activeLog, archivedLog),
            now = now,
            zoneId = testZoneId,
            includeUnloggedArchivedSlots = false,
            unloggedArchivedSlotCutoff = now,
        )

        assertEquals(
            true,
            section.rows.single { it.groupUuid == archived.uuid }.isFromArchivedGroup
        )
        assertEquals(false, section.rows.single { it.groupUuid == active.uuid }.isFromArchivedGroup)
    }

    @Test
    fun buildMainTodaySection_includesPastArchivedSlot_excludesFutureArchivedSlot() {
        val now = LocalDateTime.of(2026, 5, 6, 12, 0)
        val archived = medicationGroup(
            uuid = UUID.fromString("a9b8c7d6-5432-41fe-9dcb-a09876543210"),
            name = "Archived estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            ),
        ).copy(
            archivedAt = testInstant(now.toLocalDate().atTime(23, 0)),
            archivedAtLocal = now.toLocalDate().atTime(23, 0),
        )

        val section = buildMainTodaySection(
            groups = listOf(archived),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
            includeUnloggedArchivedSlots = false,
            unloggedArchivedSlotCutoff = now,
        )

        // The group is archived later today (23:00), so both 08:00 and 20:00
        // are "owned" unlogged occurrences. With includeUnloggedArchivedSlots
        // = false and the cutoff at now (12:00): the 08:00 slot is before the
        // cutoff so it still appears; the 20:00 slot is after the cutoff so it
        // is suppressed.
        assertEquals(1, section.totalCount)
        assertEquals(LocalTime.of(8, 0), section.rows.single().scheduledAt.toLocalTime())
    }

    @Test
    fun buildMainTodaySection_marks_exactlyOneHourLateSlot_overdue() {
        val group = medicationGroup(
            uuid = UUID.fromString("53f2b974-b2de-49c4-9160-c83a2219f803"),
            name = "Daily estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(21, 0))
            )
        )

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 22, 0),
            zoneId = testZoneId,
        )

        assertEquals(MainTodayDoseStatus.OVERDUE, todaySection.rows.single().status)
    }

    @Test
    fun buildMainTodaySection_keeps_quickLogSourceGroupContext_onScheduledRows() {
        val groupUuid = UUID.fromString("fa31a982-b7f5-40bf-8d87-8f87d61c0237")
        val group = medicationGroup(
            uuid = groupUuid,
            name = "Snapshot estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(21, 0))
            )
        )
        val scheduledFor = LocalDateTime.of(2026, 4, 18, 21, 0)

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 20, 0),
            zoneId = testZoneId,
        )

        val row = todaySection.rows.single()
        assertEquals(groupUuid, row.groupUuid)
        assertEquals("Snapshot estradiol", row.groupName)
        assertEquals(MedicationGroupColorKey.PLUM, row.groupColorKey)
        assertEquals(scheduledFor.minusDays(1), row.sourceGroupPreviousScheduledFor)
        assertEquals(scheduledFor.plusDays(1), row.sourceGroupNextScheduledFor)
    }

    @Test
    fun buildMainTodaySection_keeps_editSnapshotForLoggedScheduledRows() {
        val groupUuid = UUID.fromString("1b947ceb-a655-48a7-b017-fb180dc17548")
        val entryUuid = UUID.fromString("e765fdad-fd9f-4291-84a1-d43d25003b83")
        val scheduledFor = LocalDateTime.of(2026, 4, 18, 21, 0)
        val group = medicationGroup(
            uuid = groupUuid,
            name = "Snapshot estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(scheduledFor.toLocalTime())
            )
        )
        val entry = testMedicationLogEntry(
            uuid = entryUuid,
            medicine = group.medications.single().medicine,
            applicationType = group.medications.single().applicationType,
            doseInstruction = group.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupUuid,
            appliedAt = testInstant(scheduledFor.plusMinutes(5)),
            scheduledFor = scheduledFor,
        )

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = listOf(entry),
            now = LocalDateTime.of(2026, 4, 18, 22, 0),
            zoneId = testZoneId,
        )

        val row = todaySection.rows.single()
        assertEquals(MainTodayDoseStatus.DONE, row.status)
        assertEquals(listOf(entryUuid), row.fulfillingEntryUuids)
        assertEquals(listOf(entry), row.editSnapshotEntries)
        assertEquals("Snapshot estradiol", row.groupName)
        assertEquals(MedicationGroupColorKey.PLUM, row.groupColorKey)
    }

    @Test
    fun buildMainTodaySection_orders_planned_ties_by_groupCreation_andMedicationOrder() {
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(9, 0))
        )
        val olderGroupUuid = UUID.fromString("1e68415f-cf91-4aeb-aa2d-174b233a57c9")
        val newerGroupUuid = UUID.fromString("bd2715d0-a95d-4e92-aa0a-a86f23357d96")
        val olderFirstMedicationUuid = UUID.fromString("e07a7207-c38d-4e03-84b4-bc92efa39109")
        val olderSecondMedicationUuid = UUID.fromString("89ebfa97-ae2a-4819-bf33-30d3ed3fb8af")
        val newerMedicationUuid = UUID.fromString("ae02f5cb-e61d-4bfd-a17b-2634a1876d30")
        val olderGroup = medicationGroup(
            uuid = olderGroupUuid,
            name = "Older plan",
            schedule = schedule,
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = olderFirstMedicationUuid,
                    medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
                    applicationType = MedicationApplicationType.ORAL,
                ),
                testMedicationGroupMedication(
                    uuid = olderSecondMedicationUuid,
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val newerGroup = medicationGroup(
            uuid = newerGroupUuid,
            name = "Newer plan",
            schedule = schedule,
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = newerMedicationUuid,
                    medicine = testMedicine(key = MedicationKey.CYPROTERONE_ACETATE),
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-02T00:00:00Z")
        )

        val todaySection = buildMainTodaySection(
            groups = listOf(newerGroup, olderGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 7, 0),
            zoneId = testZoneId,
        )

        assertEquals(
            listOf(olderGroupUuid, olderGroupUuid, newerGroupUuid),
            todaySection.rows.map { row -> row.groupUuid }
        )
        assertEquals(
            listOf(olderFirstMedicationUuid, olderSecondMedicationUuid, newerMedicationUuid),
            todaySection.rows.map { row -> row.medication.uuid }
        )
    }

    @Test
    fun buildMainTodaySection_includes_manual_records() {
        val manualEntryUuid = UUID.fromString("0e9e45b6-e8a9-4a44-8073-fd34785df69f")
        val earlierManualEntryUuid = UUID.fromString("a4596c95-a24a-40c2-a794-31d68aec6a25")
        val manualAppliedAt = LocalDateTime.of(2026, 4, 18, 10, 15)
        val earlierManualAppliedAt = LocalDateTime.of(2026, 4, 18, 7, 45)

        val todaySection = buildMainTodaySection(
            groups = emptyList(),
            entries = listOf(
                manualEntry(
                    uuid = manualEntryUuid,
                    appliedAt = manualAppliedAt,
                    count = 2
                ),
                manualEntry(
                    uuid = earlierManualEntryUuid,
                    appliedAt = earlierManualAppliedAt
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(0, todaySection.doneCount)
        assertEquals(0, todaySection.totalCount)
        assertEquals(2, todaySection.manualCount)
        assertEquals(2, todaySection.rows.size)
        assertEquals(
            listOf(earlierManualEntryUuid, manualEntryUuid),
            todaySection.rows.map { row -> row.medication.uuid }
        )

        val row = todaySection.rows.last()
        assertEquals(MainTodayDoseStatus.DONE, row.status)
        assertEquals(manualAppliedAt, row.scheduledAt)
        assertEquals(manualAppliedAt, row.loggedAt)
        assertEquals(listOf(manualEntryUuid), row.fulfillingEntryUuids)
        assertEquals(2, row.loggedCount)
        assertEquals(2, row.medication.count)
        assertEquals(true, row.isManualRecord)
        assertNull(row.groupUuid)
        assertNull(row.groupColorKey)
    }

    @Test
    fun buildMainTodaySection_attaches_cross_zone_entry_to_scheduled_slot_not_manual() {
        // Reproduce the production-reported bug: an entry logged in another zone
        // (here Tokyo) for today's scheduled slot was rendering as a separate
        // manual row on the home screen instead of fulfilling the slot.
        val groupUuid = UUID.fromString("c1f7d35a-7322-4cdc-a8f5-30bd7f3a2e62")
        val tokyo = ZoneId.of("Asia/Tokyo")
        val deviceZone = ZoneId.of("America/Los_Angeles")
        val scheduledFor = LocalDateTime.of(2026, 4, 18, 9, 0)
        val group = medicationGroup(
            uuid = groupUuid,
            name = "Daily oral",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
        )
        val crossZoneEntry = testMedicationLogEntry(
            uuid = UUID.fromString("b2a83c9e-6d1f-4f6b-b9b3-5db5ee3b35b1"),
            medicine = group.medications.single().medicine,
            applicationType = group.medications.single().applicationType,
            doseInstruction = group.medications.single().doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = group.uuid,
            appliedAt = scheduledFor.atZone(tokyo).toInstant(),
            appliedAtTimeZoneId = "Asia/Tokyo",
            scheduledFor = scheduledFor,
        )

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = listOf(crossZoneEntry),
            now = LocalDateTime.of(2026, 4, 18, 12, 0),
            zoneId = deviceZone,
        )

        // The scheduled slot should be present and marked DONE; no manual rows.
        assertEquals(0, todaySection.manualCount)
        assertEquals(1, todaySection.totalCount)
        assertEquals(1, todaySection.doneCount)
        val row = todaySection.rows.single()
        assertEquals(false, row.isManualRecord)
        assertEquals(MainTodayDoseStatus.DONE, row.status)
        assertEquals(listOf(crossZoneEntry.uuid), row.fulfillingEntryUuids)
    }

    @Test
    fun buildMainTodaySection_orders_manual_record_after_scheduled_row_at_same_time() {
        val scheduledGroupUuid = UUID.fromString("576db5e4-a76a-4fc3-8adb-89d83d914411")
        val manualEntryUuid = UUID.fromString("82546aa9-e2d4-4db2-b376-b5d54f92ca0c")
        val sharedTime = LocalDateTime.of(2026, 4, 18, 10, 15)
        val scheduledGroup = medicationGroup(
            uuid = scheduledGroupUuid,
            name = "Scheduled estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(sharedTime.toLocalTime())
            )
        )

        val todaySection = buildMainTodaySection(
            groups = listOf(scheduledGroup),
            entries = listOf(
                manualEntry(
                    uuid = manualEntryUuid,
                    appliedAt = sharedTime
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(
            listOf(false, true),
            todaySection.rows.map { row -> row.isManualRecord }
        )
        assertEquals(scheduledGroupUuid, todaySection.rows.first().groupUuid)
        assertEquals(manualEntryUuid, todaySection.rows.last().medication.uuid)
    }

    @Test
    fun buildMainTodaySection_excludesLastNightRows_duringOvernight() {
        val previousDate = LocalDate.of(2026, 4, 18)
        val today = previousDate.plusDays(1)
        val group = medicationGroup(
            uuid = UUID.fromString("6aac3b69-faa0-4895-a465-9e25e85ef791"),
            name = "Saturday evening estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 1,
                since = previousDate,
                weeklyDaysOfWeek = setOf(previousDate.dayOfWeek),
                times = listOf(LocalTime.of(17, 0), LocalTime.of(20, 0))
            )
        )
        val beforeLastNightManualUuid = UUID.fromString("79b66034-0348-4bb4-b0e1-4c53873cbb4a")
        val lastNightManualUuid = UUID.fromString("54c3d987-a5bf-48d3-835d-ddd7578c9994")
        val todayManualUuid = UUID.fromString("52dd87f9-f07d-40e1-b87e-82dcd5da1280")

        val entries = listOf(
            manualEntry(
                uuid = beforeLastNightManualUuid,
                appliedAt = LocalDateTime.of(previousDate, LocalTime.of(17, 59))
            ),
            manualEntry(
                uuid = lastNightManualUuid,
                appliedAt = LocalDateTime.of(previousDate, LocalTime.of(21, 15))
            ),
            manualEntry(
                uuid = todayManualUuid,
                appliedAt = LocalDateTime.of(today, LocalTime.of(1, 15))
            )
        )
        val now = LocalDateTime.of(today, LocalTime.of(2, 30))

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = entries,
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(0, todaySection.doneCount)
        assertEquals(0, todaySection.totalCount)
        assertEquals(1, todaySection.manualCount)
        assertEquals(
            listOf(LocalDateTime.of(today, LocalTime.of(1, 15))),
            todaySection.rows.map { row -> row.scheduledAt }
        )

        val lastNightSection = buildMainLastNightSection(
            groups = listOf(group),
            entries = entries,
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(previousDate, lastNightSection.date)
        assertEquals(0, lastNightSection.doneCount)
        assertEquals(1, lastNightSection.totalCount)
        assertEquals(1, lastNightSection.manualCount)
        assertEquals(
            listOf(
                LocalDateTime.of(previousDate, LocalTime.of(20, 0)),
                LocalDateTime.of(previousDate, LocalTime.of(21, 15))
            ),
            lastNightSection.rows.map { row -> row.scheduledAt }
        )
        assertEquals(
            listOf(false, true),
            lastNightSection.rows.map { row -> row.isManualRecord }
        )
    }

    @Test
    fun buildMainLastNightSection_keepsPreviousEveningVisibleAtSix() {
        val previousDate = LocalDate.of(2026, 4, 18)
        val today = previousDate.plusDays(1)
        val group = medicationGroup(
            uuid = UUID.fromString("6a5adecf-79c8-467f-a9a2-0846f5577f59"),
            name = "Saturday evening estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 1,
                since = previousDate,
                weeklyDaysOfWeek = setOf(previousDate.dayOfWeek),
                times = listOf(LocalTime.of(20, 0))
            )
        )
        val entries = listOf(
            manualEntry(
                appliedAt = LocalDateTime.of(previousDate, LocalTime.of(21, 15))
            )
        )
        val now = LocalDateTime.of(today, LocalTime.of(6, 0))

        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = entries,
            now = now,
            zoneId = testZoneId,
        )
        assertEquals(emptyList<MainTodayDoseRowUiState>(), todaySection.rows)
        assertEquals(0, todaySection.totalCount)
        assertEquals(0, todaySection.manualCount)

        val lastNightSection = buildMainLastNightSection(
            groups = listOf(group),
            entries = entries,
            now = now,
            zoneId = testZoneId,
        )
        assertEquals(previousDate, lastNightSection.date)
        assertEquals(1, lastNightSection.totalCount)
        assertEquals(1, lastNightSection.manualCount)
        assertEquals(
            listOf(
                LocalDateTime.of(previousDate, LocalTime.of(20, 0)),
                LocalDateTime.of(previousDate, LocalTime.of(21, 15)),
            ),
            lastNightSection.rows.map { row -> row.scheduledAt },
        )
    }

    @Test
    fun buildMainComingUpSection_returnsTomorrowOvernightRowsDuringEveningWindow() {
        val today = LocalDate.of(2026, 4, 18)
        val tomorrow = today.plusDays(1)
        val group = medicationGroup(
            uuid = UUID.fromString("736fc5b8-3ecb-4934-a511-184f9b88d3dc"),
            name = "Overnight estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(
                    LocalTime.of(0, 30),
                    LocalTime.of(5, 30),
                    LocalTime.of(6, 0),
                    LocalTime.of(8, 0),
                )
            )
        )
        val now = LocalDateTime.of(today, LocalTime.of(23, 55))

        val comingUpSection = buildMainComingUpSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(tomorrow, comingUpSection.date)
        assertEquals(0, comingUpSection.doneCount)
        assertEquals(1, comingUpSection.totalCount)
        assertEquals(0, comingUpSection.manualCount)
        assertEquals(
            listOf(LocalDateTime.of(tomorrow, LocalTime.of(0, 30))),
            comingUpSection.rows.map { row -> row.scheduledAt }
        )
        assertEquals(
            MainTodayDoseStatus.DUE_SOON,
            comingUpSection.rows.first().status,
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(MainUpcomingSectionTitle.TOMORROW, upcomingSection.title)
        assertEquals(tomorrow, upcomingSection.anchorDate)
        assertEquals(
            listOf(
                LocalDateTime.of(tomorrow, LocalTime.of(5, 30)),
                LocalDateTime.of(tomorrow, LocalTime.of(6, 0)),
                LocalDateTime.of(tomorrow, LocalTime.of(8, 0)),
            ),
            upcomingSection.rows.map { row -> row.scheduledAt }
        )
    }

    @Test
    fun buildMainComingUpSection_showsNextMorningBeforeFourAmWhenTheDayEndsAtFour() {
        val today = LocalDate.of(2026, 4, 18)
        val tomorrow = today.plusDays(1)
        val group = medicationGroup(
            uuid = UUID.fromString("5b0f6c2e-8d0a-4a51-9c7e-2f7d3c1a9e44"),
            name = "Night owl estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(
                    LocalTime.of(0, 30),
                    LocalTime.of(5, 30),
                    LocalTime.of(13, 0),
                    LocalTime.of(20, 0),
                ),
                dayBoundary = MedicationDayBoundary.FourAm,
            )
        )
        // 02:58 on the 19th is still medication day the 18th.
        val now = LocalDateTime.of(tomorrow, LocalTime.of(2, 58))

        val comingUpSection = buildMainComingUpSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )
        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(tomorrow, comingUpSection.date)
        assertEquals(
            listOf(LocalDateTime.of(tomorrow, LocalTime.of(5, 30))),
            comingUpSection.rows.map { row -> row.scheduledAt }
        )
        assertEquals(
            listOf(
                LocalDateTime.of(tomorrow, LocalTime.of(13, 0)),
                LocalDateTime.of(tomorrow, LocalTime.of(20, 0)),
                LocalDateTime.of(tomorrow.plusDays(1), LocalTime.of(0, 30)),
            ),
            upcomingSection.rows.map { row -> row.scheduledAt }
        )

        val afterBoundary = buildMainComingUpSection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(tomorrow, LocalTime.of(4, 30)),
            zoneId = testZoneId,
        )
        assertEquals(emptyList<MainTodayDoseRowUiState>(), afterBoundary.rows)
    }

    @Test
    fun buildMainComingUpSection_isEmptyBeforeEveningWindow() {
        val today = LocalDate.of(2026, 4, 18)
        val tomorrow = today.plusDays(1)
        val group = medicationGroup(
            uuid = UUID.fromString("3e2d1de7-1e14-41f0-b9ea-df446506c67f"),
            name = "Overnight estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(0, 30), LocalTime.of(8, 0))
            )
        )
        val now = LocalDateTime.of(today, LocalTime.of(17, 59))

        val comingUpSection = buildMainComingUpSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )
        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertNull(comingUpSection.date)
        assertEquals(emptyList<MainTodayDoseRowUiState>(), comingUpSection.rows)
        assertEquals(
            listOf(
                LocalDateTime.of(tomorrow, LocalTime.of(0, 30)),
                LocalDateTime.of(tomorrow, LocalTime.of(8, 0)),
            ),
            upcomingSection.rows.map { row -> row.scheduledAt }
        )
    }

    @Test
    fun buildMainComingUpSection_isEmptyAfterMidnightWhenRowsBelongToToday() {
        val today = LocalDate.of(2026, 4, 19)
        val group = medicationGroup(
            uuid = UUID.fromString("e92c107f-f0cd-490b-8829-3120da0c3d63"),
            name = "Overnight estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(0, 30))
            )
        )
        val now = LocalDateTime.of(today, LocalTime.of(0, 30))

        val comingUpSection = buildMainComingUpSection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )
        val todaySection = buildMainTodaySection(
            groups = listOf(group),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertNull(comingUpSection.date)
        assertEquals(emptyList<MainTodayDoseRowUiState>(), comingUpSection.rows)
        assertEquals(
            listOf(LocalDateTime.of(today, LocalTime.of(0, 30))),
            todaySection.rows.map { row -> row.scheduledAt }
        )
    }

    @Test
    fun buildMainUpcomingSection_returns_tomorrow_rows_when_tomorrow_has_unfulfilled_slots() {
        val group = medicationGroup(
            uuid = UUID.fromString("1ec1b1bf-f3ff-4104-9ed5-68d5aa7e5a47"),
            name = "Daily spiro",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
            )
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
        )

        assertEquals(MainUpcomingSectionTitle.TOMORROW, upcomingSection.title)
        assertEquals(LocalDate.of(2026, 4, 19), upcomingSection.anchorDate)
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 19, 8, 0),
                LocalDateTime.of(2026, 4, 19, 20, 0)
            ),
            upcomingSection.rows.map { it.scheduledAt }
        )
        assertEquals(
            listOf(MedicationGroupColorKey.PLUM, MedicationGroupColorKey.PLUM),
            upcomingSection.rows.map { it.groupColorKey }
        )
    }

    @Test
    fun buildMainUpcomingSection_falls_back_to_future_upcoming_when_tomorrow_is_empty() {
        val group = medicationGroup(
            uuid = UUID.fromString("efea64bc-0f6d-4813-a39d-428bdce6fd6a"),
            name = "Weekly estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = setOf(LocalDate.of(2026, 4, 20).dayOfWeek),
                times = listOf(LocalTime.of(13, 30))
            )
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
        )

        assertEquals(MainUpcomingSectionTitle.UPCOMING, upcomingSection.title)
        assertEquals(LocalDate.of(2026, 4, 20), upcomingSection.anchorDate)
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 20, 13, 30)
            ),
            upcomingSection.rows.map { it.scheduledAt }
        )
    }

    @Test
    fun buildMainUpcomingSection_finds_next_schedule_beyond_two_weeks() {
        val nextScheduleDate = LocalDate.of(2026, 5, 27)
        val group = medicationGroup(
            uuid = UUID.fromString("a69109cd-ea09-491c-a30f-43658fd3d5b4"),
            name = "Sparse weekly estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 1,
                since = nextScheduleDate,
                weeklyDaysOfWeek = setOf(nextScheduleDate.dayOfWeek),
                times = listOf(LocalTime.of(8, 30))
            )
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 5, 6, 11, 0),
        )

        assertEquals(MainUpcomingSectionTitle.UPCOMING, upcomingSection.title)
        assertEquals(nextScheduleDate, upcomingSection.anchorDate)
        assertEquals(
            listOf(LocalDateTime.of(2026, 5, 27, 8, 30)),
            upcomingSection.rows.map { it.scheduledAt }
        )
    }

    @Test
    fun buildMainUpcomingSection_includes_schedule_exactly_ninety_days_out() {
        val nextScheduleDate = LocalDate.of(2026, 8, 4)
        val group = medicationGroup(
            uuid = UUID.fromString("5262749b-4962-47c0-8c6f-71fe91e84e8d"),
            name = "Three month boundary",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 1,
                since = nextScheduleDate,
                weeklyDaysOfWeek = setOf(nextScheduleDate.dayOfWeek),
                times = listOf(LocalTime.of(8, 30))
            )
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 5, 6, 11, 0),
        )

        assertEquals(nextScheduleDate, upcomingSection.anchorDate)
        assertEquals(
            listOf(LocalDateTime.of(2026, 8, 4, 8, 30)),
            upcomingSection.rows.map { it.scheduledAt }
        )
    }

    // The timeout turns a scan that never ends (a plan with no medication) into a failure.
    @Test(timeout = 10_000)
    fun buildMainUpcomingSection_finds_a_dose_months_away_past_one_already_logged() {
        // Every 120 days from Jan 1: May 1 (already logged) and Aug 29, both past the
        // old 90-day horizon. A plan with no medication beside it never ends the scan.
        val depot = medicationGroup(
            uuid = UUID.fromString("0d1f5a43-8f0c-4c55-9a0e-6f3f2c1b7a01"),
            name = "Depot",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 120,
                since = LocalDate.of(2026, 1, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0))
            )
        )
        val empty = medicationGroup(
            uuid = UUID.fromString("0d1f5a43-8f0c-4c55-9a0e-6f3f2c1b7a02"),
            name = "No medication",
            schedule = depot.schedule.copy(interval = 1),
            medications = emptyList(),
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(depot, empty),
            entries = listOf(
                scheduledEntry(
                    groupUuid = depot.uuid,
                    appliedAt = LocalDateTime.of(2026, 5, 1, 9, 0),
                    scheduledFor = LocalDateTime.of(2026, 5, 1, 9, 0),
                )
            ),
            now = LocalDateTime.of(2026, 2, 1, 11, 0),
        )

        assertEquals(MainUpcomingSectionTitle.UPCOMING, upcomingSection.title)
        assertEquals(LocalDate.of(2026, 8, 29), upcomingSection.anchorDate)
        assertEquals(
            listOf(LocalDateTime.of(2026, 8, 29, 9, 0)),
            upcomingSection.rows.map { it.scheduledAt }
        )
    }

    // A plan with no medication has no rows on any day, so on its own it must not be scanned.
    @Test(timeout = 10_000)
    fun buildMainUpcomingSection_ends_for_a_lone_plan_with_no_medication() {
        val empty = medicationGroup(
            uuid = UUID.fromString("0d1f5a43-8f0c-4c55-9a0e-6f3f2c1b7a04"),
            name = "No medication",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 1, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0))
            ),
            medications = emptyList(),
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(empty),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 2, 1, 11, 0),
        )

        assertEquals(emptyList<LocalDateTime>(), upcomingSection.rows.map { it.scheduledAt })
    }

    @Test
    fun buildMainAntiandrogenCards_names_a_next_dose_months_away() {
        val group = antiandrogenGroup(
            uuid = UUID.fromString("0d1f5a43-8f0c-4c55-9a0e-6f3f2c1b7a03"),
            times = listOf(LocalTime.of(9, 0)),
        ).let { it.copy(schedule = it.schedule.copy(interval = 120, since = LocalDate.of(2026, 1, 1))) }

        val cards = buildMainAntiandrogenCards(
            groups = listOf(group),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 1, 2, 11, 0),
            zoneId = testZoneId,
        )

        assertEquals(LocalDateTime.of(2026, 5, 1, 9, 0), cards.single().nextDoseAt)
    }

    @Test
    fun buildMainUpcomingSection_orders_future_planned_ties_by_groupCreation_andMedicationOrder() {
        val weeklyDate = LocalDate.of(2026, 4, 20)
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.WEEKLY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = setOf(weeklyDate.dayOfWeek),
            times = listOf(LocalTime.of(9, 0))
        )
        val olderGroupUuid = UUID.fromString("23ee70f4-9f60-4c86-a068-3ee679f75531")
        val newerGroupUuid = UUID.fromString("362e4541-18a0-419e-a012-16f21622d8a6")
        val olderFirstMedicationUuid = UUID.fromString("4da07ba4-ad0d-43af-8651-07f37f4dfed0")
        val olderSecondMedicationUuid = UUID.fromString("33f62c5a-f4c0-444e-86d8-d1cd4fd6cd6e")
        val newerMedicationUuid = UUID.fromString("ef2acf68-7a13-422c-882b-a0d7d56aac2f")
        val olderGroup = medicationGroup(
            uuid = olderGroupUuid,
            name = "Older weekly",
            schedule = schedule,
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = olderFirstMedicationUuid,
                    medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
                    applicationType = MedicationApplicationType.ORAL,
                ),
                testMedicationGroupMedication(
                    uuid = olderSecondMedicationUuid,
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z")
        )
        val newerGroup = medicationGroup(
            uuid = newerGroupUuid,
            name = "Newer weekly",
            schedule = schedule,
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = newerMedicationUuid,
                    medicine = testMedicine(key = MedicationKey.CYPROTERONE_ACETATE),
                    applicationType = MedicationApplicationType.ORAL,
                )
            ),
            createdAt = Instant.parse("2026-04-02T00:00:00Z")
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(newerGroup, olderGroup),
            entries = emptyList(),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
        )

        assertEquals(MainUpcomingSectionTitle.UPCOMING, upcomingSection.title)
        assertEquals(
            listOf(olderGroupUuid, olderGroupUuid, newerGroupUuid),
            upcomingSection.rows.map { row -> row.groupUuid }
        )
        assertEquals(
            listOf(olderFirstMedicationUuid, olderSecondMedicationUuid, newerMedicationUuid),
            upcomingSection.rows.map { row -> row.medication.uuid }
        )
    }

    @Test
    fun buildMainUpcomingSection_excludes_future_slots_that_are_already_fulfilled() {
        val group = medicationGroup(
            uuid = UUID.fromString("ec938925-8b3c-46dd-9912-79244a13f813"),
            name = "Daily estradiol",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0))
            )
        )

        val upcomingSection = buildMainUpcomingSection(
            groups = listOf(group),
            entries = listOf(
                scheduledEntry(
                    groupUuid = group.uuid,
                    appliedAt = LocalDateTime.of(2026, 4, 19, 8, 5),
                    scheduledFor = LocalDateTime.of(2026, 4, 19, 8, 0)
                )
            ),
            now = LocalDateTime.of(2026, 4, 18, 11, 0),
        )

        assertEquals(MainUpcomingSectionTitle.UPCOMING, upcomingSection.title)
        assertEquals(LocalDate.of(2026, 4, 20), upcomingSection.anchorDate)
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 20, 8, 0)
            ),
            upcomingSection.rows.map { it.scheduledAt }
        )
    }

    // A night-owl plan (22:00 and 02:00) next to a midnight plan (08:00 and 01:00).
    private val perPlanEvening = LocalDate.of(2026, 10, 28)
    private val nightOwlPlan = medicationGroup(
        uuid = UUID.fromString("7a0c4f6e-1b2d-4c3e-9f80-0a1b2c3d4e51"),
        name = "Night owl",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 10, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(22, 0), LocalTime.of(2, 0)),
            dayBoundary = MedicationDayBoundary.FourAm,
        ),
    )
    private val midnightPlan = medicationGroup(
        uuid = UUID.fromString("7a0c4f6e-1b2d-4c3e-9f80-0a1b2c3d4e52"),
        name = "Midnight",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 10, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(8, 0), LocalTime.of(1, 0)),
        ),
    )

    private fun perPlanSections(now: LocalDateTime, entries: List<MedicationLogEntry> = emptyList()) =
        buildMainDoseSections(
            groups = listOf(nightOwlPlan, midnightPlan),
            entries = entries,
            now = now,
            zoneId = testZoneId,
        )

    private fun List<MainTodayDoseRowUiState>.byPlan() =
        map { row -> (if (row.isManualRecord) "Manual" else row.groupName) to row.scheduledAt }

    @Test
    fun buildMainDoseSections_atTen_putsTheNightOwlsSmallHoursInTodayAndTheMidnightPlansInComingUp() {
        val sections = perPlanSections(perPlanEvening.atTime(22, 0))

        assertEquals(perPlanEvening, sections.today.date)
        assertEquals(
            listOf(
                "Midnight" to perPlanEvening.atTime(1, 0),
                "Midnight" to perPlanEvening.atTime(8, 0),
                "Night owl" to perPlanEvening.atTime(22, 0),
                "Night owl" to perPlanEvening.plusDays(1).atTime(2, 0),
            ),
            sections.today.rows.byPlan(),
        )
        assertEquals(
            listOf("Midnight" to perPlanEvening.plusDays(1).atTime(1, 0)),
            sections.comingUp.rows.byPlan(),
        )
        assertEquals(MedicationDayBoundary.Midnight, sections.comingUp.dayBoundary)
    }

    @Test
    fun buildMainDoseSections_atHalfPastMidnight_keepsTheNightOwlsEveningInTodayUnderTheCalendarDate() {
        val now = perPlanEvening.plusDays(1).atTime(0, 30)
        val manual = manualEntry(appliedAt = now.withHour(1).withMinute(0))
        val sections = perPlanSections(now, listOf(manual))

        assertEquals(now.toLocalDate(), sections.today.date)
        assertEquals(
            listOf(
                "Night owl" to perPlanEvening.atTime(22, 0),
                "Midnight" to now.toLocalDate().atTime(1, 0),
                "Manual" to now.toLocalDate().atTime(1, 0),
                "Night owl" to now.toLocalDate().atTime(2, 0),
                "Midnight" to now.toLocalDate().atTime(8, 0),
            ),
            sections.today.rows.byPlan(),
        )
        // Each row carries its own plan's ending; a manual record follows midnight.
        assertEquals(
            listOf(
                MedicationDayBoundary.FourAm,
                MedicationDayBoundary.Midnight,
                MedicationDayBoundary.Midnight,
                MedicationDayBoundary.FourAm,
                MedicationDayBoundary.Midnight,
            ),
            sections.today.rows.map { row -> row.dayBoundary },
        )
        assertEquals(1, sections.today.manualCount)
        assertTrue(sections.comingUp.rows.isEmpty())
        assertTrue(sections.lastNight.rows.isEmpty())
    }

    @Test
    fun buildMainDoseSections_atThreeFiftyNine_stillListsTheNightOwlsEveningInToday() {
        val now = perPlanEvening.plusDays(1).atTime(3, 59)
        val sections = perPlanSections(now)

        assertEquals(
            listOf(
                "Night owl" to perPlanEvening.atTime(22, 0),
                "Midnight" to now.toLocalDate().atTime(1, 0),
                "Night owl" to now.toLocalDate().atTime(2, 0),
                "Midnight" to now.toLocalDate().atTime(8, 0),
            ),
            sections.today.rows.byPlan(),
        )
    }

    @Test
    fun buildMainDoseSections_atFour_movesTheNightOwlsEveningToLastNight() {
        val now = perPlanEvening.plusDays(1).atTime(4, 0)
        val manual = manualEntry(appliedAt = now.withHour(1))
        val sections = perPlanSections(now, listOf(manual))

        assertEquals(now.toLocalDate(), sections.today.date)
        assertEquals(
            listOf(
                "Midnight" to now.toLocalDate().atTime(1, 0),
                "Manual" to now.toLocalDate().atTime(1, 0),
                "Midnight" to now.toLocalDate().atTime(8, 0),
                "Night owl" to now.toLocalDate().atTime(22, 0),
                "Night owl" to now.toLocalDate().plusDays(1).atTime(2, 0),
            ),
            sections.today.rows.byPlan(),
        )
        assertEquals(perPlanEvening, sections.lastNight.date)
        assertEquals(
            listOf(
                "Night owl" to perPlanEvening.atTime(22, 0),
                "Night owl" to now.toLocalDate().atTime(2, 0),
            ),
            sections.lastNight.rows.byPlan(),
        )
    }

    @Test
    fun buildMainDoseSections_atNoon_showsEachPlansOwnToday() {
        val now = perPlanEvening.plusDays(1).atTime(12, 0)
        val sections = perPlanSections(now)

        assertEquals(
            listOf(
                "Midnight" to now.toLocalDate().atTime(1, 0),
                "Midnight" to now.toLocalDate().atTime(8, 0),
                "Night owl" to now.toLocalDate().atTime(22, 0),
                "Night owl" to now.toLocalDate().plusDays(1).atTime(2, 0),
            ),
            sections.today.rows.byPlan(),
        )
        assertTrue(sections.lastNight.rows.isEmpty())
    }

    @Test
    fun buildMainDoseSections_comingUpBeforeFour_isTheNightOwlsMorning() {
        val earlyPlan = nightOwlPlan.copy(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(6, 0)),
                dayBoundary = MedicationDayBoundary.FourAm,
            ),
        )
        val now = perPlanEvening.plusDays(1).atTime(0, 30)
        val sections = buildMainDoseSections(
            groups = listOf(earlyPlan, midnightPlan),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(listOf("Night owl" to now.toLocalDate().atTime(6, 0)), sections.comingUp.rows.byPlan())
        assertEquals(MedicationDayBoundary.FourAm, sections.comingUp.dayBoundary)
    }

    @Test
    fun buildMainDoseSections_findsARecordsDayThroughAPlanLeftOutOfTheSchedule() {
        // The archived night-owl plan is not scheduled, but its 01:00 record still
        // belongs to the evening: at 04:30 it is last night, not today.
        val archived = nightOwlPlan.copy(
            archivedAt = Instant.parse("2026-10-25T00:00:00Z"),
            archivedAtLocal = LocalDateTime.of(2026, 10, 25, 0, 0),
        )
        val late = scheduledEntry(
            groupUuid = archived.uuid,
            appliedAt = perPlanEvening.plusDays(1).atTime(1, 0),
            scheduledFor = perPlanEvening.plusDays(1).atTime(1, 0),
        )
        val now = perPlanEvening.plusDays(1).atTime(4, 30)
        val sections = buildMainDoseSections(
            groups = listOf(midnightPlan),
            entries = listOf(late),
            now = now,
            zoneId = testZoneId,
            allGroups = listOf(midnightPlan, archived),
        )

        assertEquals(listOf(late.uuid), sections.lastNight.rows.flatMap { row -> row.fulfillingEntryUuids })
        assertTrue(sections.today.rows.none { row -> row.isManualRecord })
    }

    @Test
    fun buildMainUpcomingSection_atHalfPastMidnight_looksAheadFromEachPlansOwnDayWithoutADate() {
        val now = perPlanEvening.plusDays(1).atTime(0, 30)
        val upcoming = buildMainUpcomingSection(
            groups = listOf(nightOwlPlan, midnightPlan),
            entries = emptyList(),
            now = now,
            zoneId = testZoneId,
        )

        assertEquals(MainUpcomingSectionTitle.TOMORROW, upcoming.title)
        // Its rows fall on two different days, so the header names none.
        assertNull(upcoming.anchorDate)
        assertEquals(
            listOf(
                now.toLocalDate().atTime(22, 0) to MedicationDayBoundary.FourAm,
                now.toLocalDate().plusDays(1).atTime(1, 0) to MedicationDayBoundary.Midnight,
                now.toLocalDate().plusDays(1).atTime(2, 0) to MedicationDayBoundary.FourAm,
                now.toLocalDate().plusDays(1).atTime(8, 0) to MedicationDayBoundary.Midnight,
            ),
            upcoming.rows.map { row -> row.scheduledAt to row.dayBoundary },
        )
    }

    private fun nightOwlEveningPlan(interval: Int = 1) = medicationGroup(
        uuid = UUID.fromString("7a0c4f6e-1b2d-4c3e-9f80-0a1b2c3d4e53"),
        name = "Night owl evening",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = interval,
            since = perPlanEvening,
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(22, 0)),
            dayBoundary = MedicationDayBoundary.FourAm,
        ),
    )

    @Test
    fun buildMainUpcomingSection_nightOwlTomorrowBeforeFour_showsNoDate() {
        val plan = nightOwlEveningPlan()
        val before = buildMainUpcomingSection(
            groups = listOf(plan),
            entries = emptyList(),
            now = perPlanEvening.plusDays(1).atTime(0, 30),
            zoneId = testZoneId,
        )
        assertEquals(MainUpcomingSectionTitle.TOMORROW, before.title)
        assertNull(before.anchorDate)
        assertEquals(listOf(perPlanEvening.plusDays(1).atTime(22, 0)), before.rows.map { it.scheduledAt })

        val after = buildMainUpcomingSection(
            groups = listOf(plan),
            entries = emptyList(),
            now = perPlanEvening.plusDays(1).atTime(4, 30),
            zoneId = testZoneId,
        )
        assertEquals(MainUpcomingSectionTitle.TOMORROW, after.title)
        assertEquals(perPlanEvening.plusDays(2), after.anchorDate)
        assertEquals(listOf(perPlanEvening.plusDays(2).atTime(22, 0)), after.rows.map { it.scheduledAt })
    }

    @Test
    fun buildMainUpcomingSection_nightOwlEveryOtherDayBeforeFour_anchorsAtItsOwnDay() {
        // Doses on Oct 28 and Oct 30; at 00:30 on Oct 29 the plan is still on Oct 28.
        val upcoming = buildMainUpcomingSection(
            groups = listOf(nightOwlEveningPlan(interval = 2)),
            entries = emptyList(),
            now = perPlanEvening.plusDays(1).atTime(0, 30),
            zoneId = testZoneId,
        )

        assertEquals(MainUpcomingSectionTitle.UPCOMING, upcoming.title)
        assertEquals(perPlanEvening.plusDays(2), upcoming.anchorDate)
        assertEquals(listOf(perPlanEvening.plusDays(2).atTime(22, 0)), upcoming.rows.map { it.scheduledAt })
    }

    @Test
    fun buildMainUpcomingSection_ordersTiesAcrossEndingsLikeToday() {
        fun plan(suffix: Int, name: String, boundary: MedicationDayBoundary) = medicationGroup(
            uuid = UUID.fromString("7a0c4f6e-1b2d-4c3e-9f80-0a1b2c3d4e6$suffix"),
            name = name,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(22, 0)),
                dayBoundary = boundary,
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z").plusSeconds(suffix.toLong()),
        )
        val plans = listOf(
            plan(3, "C", MedicationDayBoundary.Midnight),
            plan(2, "B", MedicationDayBoundary.FourAm),
            plan(1, "A", MedicationDayBoundary.Midnight),
        )
        val now = perPlanEvening.atTime(12, 0)

        val today = buildMainDoseSections(groups = plans, entries = emptyList(), now = now, zoneId = testZoneId)
        val upcoming = buildMainUpcomingSection(groups = plans, entries = emptyList(), now = now, zoneId = testZoneId)

        assertEquals(listOf("A", "B", "C"), today.today.rows.map { it.groupName })
        assertEquals(listOf("A", "B", "C"), upcoming.rows.map { it.groupName })
    }

    private fun medicationGroup(
        uuid: UUID,
        name: String,
        schedule: MedicationGroupSchedule,
        medications: List<com.mkx.hrttracker.model.medication.MedicationGroupMedication> = listOf(
            testMedicationGroupMedication(
                uuid = UUID.randomUUID(),
                medicine = defaultEstradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
            )
        ),
        createdAt: Instant = Instant.parse("2026-04-01T00:00:00Z")
    ): MedicationGroup {
        return MedicationGroup(
            uuid = uuid,
            name = name,
            colorKey = MedicationGroupColorKey.PLUM,
            schedule = schedule,
            medications = medications,
            createdAt = createdAt,
            updatedAt = createdAt
        )
    }

    private fun antiandrogenGroup(
        uuid: UUID,
        times: List<LocalTime>
    ): MedicationGroup {
        return medicationGroup(
            uuid = uuid,
            name = "Daily antiandrogen",
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = times
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    uuid = UUID.randomUUID(),
                    medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE),
                    applicationType = MedicationApplicationType.ORAL,
                )
            )
        )
    }

    private fun scheduledAntiandrogenEntry(
        group: MedicationGroup,
        appliedAt: LocalDateTime,
        scheduledFor: LocalDateTime
    ): MedicationLogEntry {
        return testMedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = group.medications.single().medicine,
            applicationType = group.medications.single().applicationType,
            doseInstruction = group.medications.single().doseInstruction,
            equivalentE2Mg = null,
            sourceGroupUuid = group.uuid,
            appliedAt = testInstant(appliedAt),
            scheduledFor = scheduledFor
        )
    }

    private fun scheduledEntry(
        groupUuid: UUID,
        appliedAt: LocalDateTime,
        scheduledFor: LocalDateTime
    ): MedicationLogEntry {
        return testMedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = defaultEstradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupUuid,
            appliedAt = testInstant(appliedAt),
            scheduledFor = scheduledFor
        )
    }

    private fun manualEntry(
        uuid: UUID = UUID.randomUUID(),
        appliedAt: LocalDateTime,
        count: Int = 1
    ): MedicationLogEntry {
        return testMedicationLogEntry(
            uuid = uuid,
            medicine = defaultEstradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = null,
            appliedAt = testInstant(appliedAt),
            count = count
        )
    }

    @Test
    fun buildMainE2Chart_convertsTestosteroneDoseMarkersToAllTestosteroneDisplayUnits() {
        val trend = PkTrendResult(
            currentConcentration = 500.0,
            previousDayConcentration = 480.0,
            dailyConcentrations = listOf(450.0, 480.0, 500.0),
            concentrationUnit = PkConcentrationUnit.NG_PER_DL,
            chartConcentrations = listOf(450.0, 500.0),
            chartTimeH = listOf(0.0, 24.0),
            chartSampleIntervalHours = 24,
            doseMarkers = listOf(
                PkDoseMarker(timeH = 12.0, concentration = 500.0, isPlanned = false),
            ),
            chartWindowHours = 168,
            predictionStartTimeH = 24.0,
        )

        val ngDl = buildMainE2Chart(
            trendResult = trend,
            displayUnit = BloodUnitKey.NG_DL,
            hormone = PkHormone.TESTOSTERONE,
        )
        val nmolL = buildMainE2Chart(
            trendResult = trend,
            displayUnit = BloodUnitKey.NMOL_L,
            hormone = PkHormone.TESTOSTERONE,
        )
        val ngMl = buildMainE2Chart(
            trendResult = trend,
            displayUnit = BloodUnitKey.NG_ML,
            hormone = PkHormone.TESTOSTERONE,
        )

        assertEquals(500.0, ngDl.doseMarkers.single().concentration, 0.01)
        assertEquals(500.0, ngDl.points.last(), 0.01)
        val expectedNmolL = BloodTestCatalog.fromCanonical(
            BloodAnalyteKey.T,
            500.0,
            BloodUnitKey.NMOL_L,
        )
        assertEquals(expectedNmolL, nmolL.doseMarkers.single().concentration, 0.01)
        assertEquals(expectedNmolL, nmolL.points.last(), 0.01)
        assertEquals(5.0, ngMl.doseMarkers.single().concentration, 0.001)
        assertEquals(5.0, ngMl.points.last(), 0.001)
    }
}
