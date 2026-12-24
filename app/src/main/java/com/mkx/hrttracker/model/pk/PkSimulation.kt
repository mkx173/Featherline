package com.mkx.hrttracker.model.pk

import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionCalculator
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.uuid.toKotlinUuid

val PkProjectionResult.windowStart: Instant
    get() = Instant.ofEpochMilli(windowStartEpochMillis)

val PkProjectionResult.windowEnd: Instant
    get() = Instant.ofEpochMilli(windowEndEpochMillis)

fun PkProjectionResult.toMainEstradiolTrend(
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    option: HomeE2ChartWindowOption = HomeE2ChartWindowOption.SEVEN_DAYS,
): PkTrendResult? {
    val chartWindowStart = now
        .toLocalDate()
        .atStartOfDay()
        .minusDays(option.pastDays)
        .atZone(zoneId)
        .toInstant()
    return toMainEstradiolTrend(
        chartWindowStartEpochMillis = chartWindowStart.toEpochMilli(),
        nowEpochMillis = now.atZone(zoneId).toInstant().toEpochMilli(),
        option = option,
    )
}

object PkMedicationSimulation {
    /** App-wide fallback when Current Weight is unset; calibration uses it too. */
    const val DefaultBodyWeightKg: Double = PkSimulationPlanner.DefaultBodyWeightKg

    /** Current Weight as the PK math reads it: unset or invalid is [DefaultBodyWeightKg]. */
    internal fun resolvedBodyWeightKg(bodyWeightKg: Double?): Double =
        PkSimulationPlanner.resolvedBodyWeightKg(bodyWeightKg)

    internal const val hoursPerDay: Double = PkSimulationPlanner.hoursPerDay
    internal const val mainChartWindowDays: Long = PkSimulationPlanner.mainChartWindowDays
    internal const val mainChartPastDays: Long = PkSimulationPlanner.mainChartPastDays
    internal const val mainChartSampleIntervalHours: Int = PkSimulationPlanner.mainChartSampleIntervalHours
    internal const val mainChartWindowHours: Long = PkSimulationPlanner.mainChartWindowHours

    fun simulateMainEstradiolTrend(
        entries: List<MedicationLogEntry>,
        bodyWeightKg: Double?,
        now: LocalDateTime,
        zoneId: ZoneId = ZoneId.systemDefault(),
        plannedEntries: List<MedicationLogEntry> = emptyList(),
        option: HomeE2ChartWindowOption = HomeE2ChartWindowOption.SEVEN_DAYS,
        personalParams: PkPersonalParams = PkPersonalParams.population(),
    ): PkTrendResult? {
        val nowInstant = now.atZone(zoneId).toInstant()
        val startInstant = now
            .toLocalDate()
            .atStartOfDay()
            .minusDays(option.pastDays)
            .atZone(zoneId)
            .toInstant()
        val predictionStartTimeH = Duration.between(startInstant, nowInstant)
            .toMillis() / 3_600_000.0
        val events = buildEstradiolPkDoseEvents(
            anchor = startInstant,
            realEntries = entries,
            plannedEntries = plannedEntries,
        )
        return PkSimulationPlanner.simulateMainTrend(
            events = events,
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = bodyWeightKg,
            predictionStartTimeH = predictionStartTimeH,
            option = option,
            personalParams = personalParams,
        )
    }

    // Returned `windowStart` and `windowEnd` MUST equal
    // `windowDate.atStartOfDay().minusDays(mainChartPastDays)` and
    // `windowDate.plusDays(futureDays).atStartOfDay()` (in `zoneId`).
    // `PkProjectionResult.toMainEstradiolTrend` recomputes those bounds
    // independently and slices the chart only out of a projection that covers
    // it (a held estimate relies on that across midnight) — so changing this
    // rounding silently blanks Home's chart.
    fun simulateMainEstradiolProjection(
        entries: List<MedicationLogEntry>,
        bodyWeightKg: Double?,
        windowDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
        plannedEntries: List<MedicationLogEntry> = emptyList(),
        option: HomeE2ChartWindowOption = HomeE2ChartWindowOption.SEVEN_DAYS,
        futureDays: Long = option.projectionFutureDays(),
        personalParams: PkPersonalParams = PkPersonalParams.population(),
    ): PkProjectionResult {
        val windowStart = windowDate
            .atStartOfDay()
            .minusDays(option.pastDays)
            .atZone(zoneId)
            .toInstant()
        val windowEnd = windowDate
            .plusDays(futureDays)
            .atStartOfDay()
            .atZone(zoneId)
            .toInstant()
        val events = buildEstradiolPkDoseEvents(
            anchor = windowStart,
            realEntries = entries,
            plannedEntries = plannedEntries,
        )
        return PkSimulationPlanner.simulateMainProjection(
            events = events,
            hormone = PkHormone.ESTRADIOL,
            bodyWeightKg = bodyWeightKg,
            windowStartEpochMillis = windowStart.toEpochMilli(),
            windowEndEpochMillis = windowEnd.toEpochMilli(),
            option = option,
            personalParams = personalParams,
        )
    }
}

private data class PkDoseAmounts(val doseMg: Double, val releaseRateMcgPerDay: Double?)

private fun pkDoseAmounts(
    medicine: Medicine?,
    doseInstruction: DoseInstruction,
    route: PkRoute,
    snapshotEquivalentE2Mg: Double?,
    count: Int,
): PkDoseAmounts {
    val multiplier = count.coerceAtLeast(1)
    // PATCH_OFF carries the PatchOff singleton medicine; the simulator still
    // routes patch removals on applicationType alone (handled by the
    // PATCH_REMOVE branch below). Legacy log rows from before the singleton
    // existed pass medicine == null here; both paths fall through cleanly.
    val patchSpec = (medicine?.preparation as? MedicinePreparation.Patch)?.specification
    val perUnitDoseMg = when (route) {
        PkRoute.PATCH_REMOVE -> 0.0
        PkRoute.PATCH_APPLY -> when (patchSpec) {
            is MedicinePreparation.PatchSpecification.TotalMg -> patchSpec.valueMg
            is MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay -> 0.0
            null -> 0.0
        }
        // Non-patch routes: prefer the log snapshot; re-derive for planned entries.
        else -> snapshotEquivalentE2Mg
            ?: medicine?.let {
                DoseInstructionCalculator.perUnitEquivalentE2Mg(
                    it,
                    doseInstruction,
                )
            }
            ?: 0.0
    }
    val releaseRateMcgPerDay =
        (patchSpec as? MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay)
            ?.takeIf { route == PkRoute.PATCH_APPLY }
            ?.valueMcgPerDay
            ?.times(multiplier)
    return PkDoseAmounts(
        doseMg = perUnitDoseMg * multiplier,
        releaseRateMcgPerDay = releaseRateMcgPerDay,
    )
}

/** Shared medication-entry conversion used by population and calibration paths. */
internal fun buildEstradiolPkDoseEvents(
    anchor: Instant,
    realEntries: List<MedicationLogEntry>,
    plannedEntries: List<MedicationLogEntry>,
): List<PkDoseEvent> {
    val realEvents = realEntries.asSequence()
        .mapNotNull { entry ->
            entry.buildEstradiolPkDoseEvent(
                anchor = anchor,
                isPlanned = false,
            )
        }
    val plannedEvents = plannedEntries.asSequence()
        .mapNotNull { entry ->
            entry.buildEstradiolPkDoseEvent(
                anchor = anchor,
                isPlanned = true,
            )
        }
    return (realEvents + plannedEvents).toList()
}

internal fun MedicationLogEntry.buildEstradiolPkDoseEvent(
    anchor: Instant,
    isPlanned: Boolean = false,
): PkDoseEvent? {
    if (category != MedicationCategory.ESTRADIOL) {
        return null
    }
    val route = applicationType.toPkRoute()
    // PATCH_OFF now carries the singleton PatchOff medicine, but its selection
    // is PatchOff (not Catalog), so toEstradiolPkCompound returns null. The
    // simulator only needs *some* compound for the PATCH_REMOVE route and the
    // only patch today is estradiol, so we fall back to E2. Legacy log rows
    // with medicine == null follow the same path.
    val compound = medicine?.toEstradiolPkCompound()
        ?: if (route == PkRoute.PATCH_REMOVE) PkCompound.E2 else return null
    val amounts = pkDoseAmounts(
        medicine = medicine,
        doseInstruction = doseInstruction,
        route = route,
        snapshotEquivalentE2Mg = equivalentE2Mg,
        count = count,
    )
    return PkDoseEvent(
        id = uuid.toKotlinUuid(),
        sourceGroupUuid = sourceGroupUuid?.toKotlinUuid(),
        hormone = PkHormone.ESTRADIOL,
        route = route,
        timeH = Duration.between(anchor, appliedAt).toMillis() / 3_600_000.0,
        doseMg = amounts.doseMg,
        compound = compound,
        releaseRateMcgPerDay = amounts.releaseRateMcgPerDay,
        areaCm2 = DefaultGelAreaCm2,
        plannedWearH = patchWearHours,
        patchRemovedAtH = patchRemovedAt?.let { removedAt ->
            Duration.between(anchor, removedAt).toMillis() / 3_600_000.0
        },
        isPlanned = isPlanned,
    )
}

private fun MedicationApplicationType.toPkRoute(): PkRoute {
    return when (this) {
        MedicationApplicationType.ORAL -> PkRoute.ORAL
        MedicationApplicationType.SUBLINGUAL -> PkRoute.SUBLINGUAL
        MedicationApplicationType.INJECTION -> PkRoute.INJECTION
        MedicationApplicationType.GEL -> PkRoute.GEL
        MedicationApplicationType.PATCH_ON -> PkRoute.PATCH_APPLY
        MedicationApplicationType.PATCH_OFF -> PkRoute.PATCH_REMOVE
    }
}

private fun Medicine.toEstradiolPkCompound(): PkCompound? {
    return when (val currentPreparation = preparation) {
        is MedicinePreparation.ImportedInjection -> currentPreparation.ester.toEstradiolPkCompound()
        is MedicinePreparation.ImportedGel -> PkCompound.E2
        else -> (selection as? MedicineSelection.Catalog)
            ?.medicationKey
            ?.toEstradiolPkCompound()
    }
}

private fun MedicationKey.toEstradiolPkCompound(): PkCompound? {
    return when (this) {
        MedicationKey.ESTRADIOL -> PkCompound.E2
        MedicationKey.ESTRADIOL_VALERATE -> PkCompound.EV
        MedicationKey.ESTRADIOL_BENZOATE -> PkCompound.EB
        MedicationKey.ESTRADIOL_CYPIONATE -> PkCompound.EC
        MedicationKey.ESTRADIOL_ENANTHATE -> PkCompound.EN
        MedicationKey.ESTRADIOL_UNDECYLATE -> PkCompound.EU
        MedicationKey.ESTRADIOL_GEL -> PkCompound.E2
        MedicationKey.ESTRADIOL_PATCH -> PkCompound.E2
        else -> null
    }
}

// Carried on every gel event but not applied. Jarvinen 1997 gives F = gelFMax * (1 - 0.31 *
// ln(area / 750)) over 200-1,600 cm2 if a per-product area is ever wired (0.1% sachets ~200 cm2,
// 0.06% pump ~750 cm2).
private const val DefaultGelAreaCm2 = 750.0
