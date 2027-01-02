package com.mkx.hrttracker.ui.main

import com.mkx.hrttracker.data.repository.HomeInputSource
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.bloodtest.HormoneCanonicalTarget
import com.mkx.hrttracker.model.bloodtest.canonicalTarget
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationDaySectionSource
import com.mkx.hrttracker.model.medication.MedicationDayTimeRange
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PlanDaySchedule
import com.mkx.hrttracker.model.medication.PlanDayScheduleEntry
import com.mkx.hrttracker.model.medication.planDayScheduleEntryComparator
import com.mkx.hrttracker.model.medication.buildMedicationDaySections
import com.mkx.hrttracker.model.medication.buildPlanDaySchedule
import com.mkx.hrttracker.model.medication.findLastEstradiolEntry
import com.mkx.hrttracker.model.medication.instantAsOf
import com.mkx.hrttracker.model.medication.isArchived
import com.mkx.hrttracker.model.medication.comingUpTimeRange
import com.mkx.hrttracker.model.medication.isComingUpVisible
import com.mkx.hrttracker.model.medication.scheduleFulfillmentAllowedOffset
import com.mkx.hrttracker.model.medication.scheduleOffsetMinutes
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.toStorageValue
import com.mkx.hrttracker.model.medication.statusOf
import com.mkx.hrttracker.model.medication.PlanTimeline
import com.mkx.hrttracker.model.medication.PlannedDose
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkTrendResult
import com.mkx.hrttracker.ui.journal.AnchorRowUiState
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.TimeZoneChangeNotice
import com.mkx.hrttracker.util.appliedAtAsLocalDateTime
import com.mkx.hrttracker.util.calibrationUnitLabel
import com.mkx.hrttracker.util.formatMainE2ConcentrationValue
import com.mkx.hrttracker.util.medicationDay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToLong

data class MainUiState(
    val homeDataReady: Boolean = false,
    /** Shows the top updating indicator; the E2 hero and chart are held until the new estimate lands. */
    val isUpdating: Boolean = false,
    /** The E2 hero and chart have an estimate to show; without one they show the skeleton. */
    val hasE2Estimate: Boolean = false,
    val homeSource: HomeInputSource? = null,
    val now: LocalDateTime = LocalDateTime.now(),
    /** The instant [now] was read at, to the second: which patches are on (the Patch card). */
    val clockNow: Instant? = null,
    val homeE2DisplayUnit: BloodUnitKey = BloodUnitKey.PG_ML,
    val hrtMode: HrtMode = HrtMode.FEMINIZING,
    val activeHormone: PkHormone = PkHormone.ESTRADIOL,
    val homeE2ChartWindowOption: HomeE2ChartWindowOption = HomeE2ChartWindowOption.SEVEN_DAYS,
    /** Valid generation-bound calibration payload currently shaping Home's E2 projection. */
    val pkCalibration: MainPkCalibrationUiState? = null,
    val hideReferenceRanges: Boolean = false,
    val stockWarnings: List<MedicineStockProjection> = emptyList(),
    val lowStockSectionExpanded: Boolean = true,
    val homeAnchor: AnchorRowUiState? = null,
    val e2Hero: MainE2HeroUiState = MainE2HeroUiState(),
    val e2Chart: MainE2ChartUiState = MainE2ChartUiState(),
    // The antiandrogen home card is a group: one sub-card per non-estradiol
    // medication category (antiandrogen, SERM, GnRH agonist) that has doses,
    // in a fixed order. Empty categories are omitted, so an empty list means the
    // whole grouped card has nothing to show. Reorder/hide treats all as one unit
    // via the single HomeCardType.ANTIANDROGEN.
    val antiandrogenGroupSections: List<MainMedicationCategorySection> = emptyList(),
    /** The Patch card's patches; it reads which are on, and their status, at [now] (see onCardAt). */
    val patchCardItems: List<MainPatchCardItem> = emptyList(),
    /** Every patch with a dose row, at least: the sheet the row opens shows whether its patch is still on. */
    val patches: List<PatchFacts> = emptyList(),
    val todaySection: MainTodaySectionUiState = MainTodaySectionUiState(
        date = now.toLocalDate()
    ),
    val lastNightSection: MainLastNightSectionUiState = MainLastNightSectionUiState(),
    val comingUpSection: MainComingUpSectionUiState = MainComingUpSectionUiState(),
    val upcomingSection: MainUpcomingSectionUiState = MainUpcomingSectionUiState(),
    val timeZoneChangeNotice: TimeZoneChangeNotice? = null,
    val homeCardLayout: HomeCardLayout = HomeCardLayout(),
) {
    val splashReady: Boolean
        get() = homeDataReady
}

// One sub-card of the grouped antiandrogen home card: a medication category and
// its per-medication rows. Header text comes from the category's labelRes.
data class MainMedicationCategorySection(
    val category: MedicationCategory,
    val cards: List<MainAntiandrogenCardUiState>,
)

/** A patch for the Patch card, with the plan it was logged from, if any. */
data class MainPatchCardItem(
    val patch: PatchFacts,
    val groupName: String? = null,
    val groupColorKey: MedicationGroupColorKey? = null,
)

data class MainTodaySectionUiState(
    val date: LocalDate,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val manualCount: Int = 0,
    val rows: List<MainTodayDoseRowUiState> = emptyList(),
)

data class MainLastNightSectionUiState(
    val date: LocalDate? = null,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val manualCount: Int = 0,
    val rows: List<MainTodayDoseRowUiState> = emptyList(),
)

data class MainComingUpSectionUiState(
    val date: LocalDate? = null,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val manualCount: Int = 0,
    val rows: List<MainTodayDoseRowUiState> = emptyList(),
    /** The day ending the section was built under: at 04:00 it holds the next morning. */
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
)

// Pure view state for the home-screen last-dose line (Q2). A null `medicine`
// means PATCH_OFF; no serialization, so a small holder beats three loose fields.
data class LastDoseDisplay(
    val medicine: com.mkx.hrttracker.model.medication.Medicine?,
    val applicationType: com.mkx.hrttracker.model.medication.MedicationApplicationType,
    val doseInstruction: com.mkx.hrttracker.model.medication.DoseInstruction,
    val count: Int = 1,
    val doseAmountDelta: Double? = null,
    val patchWearHours: Double? = null,
)

data class MainE2HeroUiState(
    val currentValue: Double = 0.0,
    val changeSinceYesterday: Double = 0.0,
    val targetMin: Double? = E2_TARGET_MIN_CANONICAL,
    val targetMax: Double? = E2_TARGET_MAX_CANONICAL,
    val unit: String = E2_UNIT_PG_ML,
    val lastDose: LastDoseDisplay? = null,
    val lastDoseAt: Instant? = null,
)

data class MainE2ChartUiState(
    val points: List<Double> = EmptyE2ChartPoints,
    val pointXHours: List<Double> = EmptyE2ChartPointXHours,
    val sampleIntervalHours: Int = EmptyE2ChartSampleIntervalHours,
    val doseMarkers: List<MainE2DoseMarkerUiState> = emptyList(),
    val windowHours: Int = EmptyE2ChartWindowHours,
    val predictionStartXHours: Double = EmptyE2ChartPredictionStartXHours,
    val chartWindowOption: HomeE2ChartWindowOption = HomeE2ChartWindowOption.SEVEN_DAYS,
    val pastDays: Long = chartWindowOption.pastDays,
)

data class MainE2DoseMarkerUiState(
    val xHours: Double,
    val concentration: Double,
    val isPlanned: Boolean = false,
)

data class MainE2ChartYAxisSpec(
    val maxY: Double,
    val tickStep: Double,
)

data class MainE2SplitChartSeries(
    val observedXHours: List<Double>,
    val observedPoints: List<Double>,
    val predictedXHours: List<Double>,
    val predictedPoints: List<Double>,
)

data class MainAntiandrogenCardUiState(
    val id: String,
    val groupUuid: UUID,
    val groupName: String,
    val groupColorKey: MedicationGroupColorKey,
    val medication: MedicationGroupMedication,
    val lastDose: LastDoseDisplay? = null,
    val lastDoseAt: Instant? = null,
    // True when this is a trailing manual (ad-hoc) row rather than a plan row.
    val isManualRow: Boolean = false,
    val nextDoseAt: LocalDateTime? = null,
    val isNextDosePastDue: Boolean = false,
    /** The plan's day ending, for the next dose's day label. */
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
) {
    /**
     * The dose the card describes: the next one, beside its time, as the last one can be from
     * before a change to the plan. With none ahead, as on a manual row, the last one taken.
     */
    val shownDose: LastDoseDisplay
        get() = lastDose?.takeIf { nextDoseAt == null } ?: medication.toDoseDisplay()
}

internal fun MedicationGroupMedication.toDoseDisplay() = LastDoseDisplay(
    medicine = medicine,
    applicationType = applicationType,
    doseInstruction = doseInstruction,
    count = count,
    patchWearHours = patchWearHours,
)

data class MainTodayDoseRowUiState(
    val groupUuid: UUID?,
    val groupName: String,
    val groupColorKey: MedicationGroupColorKey?,
    val scheduleTimeUuid: UUID?,
    val scheduledAt: LocalDateTime,
    val medication: MedicationGroupMedication,
    val status: MainTodayDoseStatus,
    // Actual administered-amount delta of the fulfilling/manual log, so done
    // rows render the actual dose rather than the planned one.
    val doseAmountDelta: Double? = null,
    // A patch's wear time: the fulfilling or manual record's once logged, else the plan item's.
    val patchWearHours: Double? = null,
    val loggedAt: LocalDateTime? = null,
    val outsideScheduleWindowLoggedAt: LocalDateTime? = null,
    /** Real minutes from the slot to its log, or to now while unlogged: the trailing "late" text. */
    val scheduleOffsetMinutes: Long = 0L,
    val fulfillingEntryUuids: List<UUID> = emptyList(),
    val outsideScheduleWindowEntryUuids: List<UUID> = emptyList(),
    val loggedCount: Int = 0,
    val isManualRecord: Boolean = false,
    val isFromArchivedGroup: Boolean = false,
    val groupCreatedAt: Instant = Instant.EPOCH,
    val medicationSortOrder: Int = 0,
    val sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    val sourceGroupNextScheduledFor: LocalDateTime? = null,
    val editSnapshotEntries: List<MedicationLogEntry> = emptyList(),
    /** The row's own plan's day ending, for its moon and day label; midnight for a manual record. */
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
)

enum class MainTodayDoseStatus {
    DONE,
    DUE_SOON,
    UPCOMING,
    OVERDUE,
}

data class MainUpcomingSectionUiState(
    val title: MainUpcomingSectionTitle = MainUpcomingSectionTitle.TOMORROW,
    val anchorDate: LocalDate? = null,
    val rows: List<MainUpcomingDoseRowUiState> = emptyList(),
)

enum class MainUpcomingSectionTitle {
    TOMORROW,
    UPCOMING,
}

data class MainUpcomingDoseRowUiState(
    val groupUuid: UUID,
    val groupName: String,
    val groupColorKey: MedicationGroupColorKey,
    val scheduleTimeUuid: UUID?,
    val scheduledAt: LocalDateTime,
    val medication: MedicationGroupMedication,
    /** The row's own plan's day ending, for its moon and day label. */
    val dayBoundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
)

data class MainQuickLogDoseRequest(
    val groupUuid: UUID,
    val scheduleTimeUuid: UUID?,
    val scheduledAt: LocalDateTime,
    // medicine is null for a PATCH_OFF quick-log (see the PATCH_OFF rule).
    val medicine: com.mkx.hrttracker.model.medication.Medicine?,
    val applicationType: com.mkx.hrttracker.model.medication.MedicationApplicationType,
    val doseInstruction: com.mkx.hrttracker.model.medication.DoseInstruction,
    val medicationCount: Int,
    // The plan item's wear time, which the record copies.
    val patchWearHours: Double?,
    // The plan item's SC/IM injection route, carried so a Save before the plan loads keeps SC.
    val isSubcutaneous: Boolean? = null,
    val sourceGroupName: String,
    val sourceGroupColorKey: MedicationGroupColorKey?,
    val sourceGroupIsArchived: Boolean,
    val sourceGroupPreviousScheduledFor: LocalDateTime?,
    val sourceGroupNextScheduledFor: LocalDateTime?,
)

data class MainEditEntryRequest(
    val entryUuids: Set<UUID>,
    val snapshotEntries: List<MedicationLogEntry> = emptyList(),
    /** The "Remove patch" record that ends the one patch in [snapshotEntries], if any. */
    val patchRemoval: MedicationLogEntry? = null,
    val sourceGroupName: String? = null,
    val sourceGroupColorKey: MedicationGroupColorKey? = null,
    val sourceGroupIsArchived: Boolean = false,
    val sourceGroupPreviousScheduledFor: LocalDateTime? = null,
    val sourceGroupNextScheduledFor: LocalDateTime? = null,
)

internal fun buildMainE2Hero(
    entries: List<MedicationLogEntry>,
    trendResult: PkTrendResult? = null,
    displayUnit: BloodUnitKey = BloodTestCatalog.canonicalUnitFor(BloodAnalyteKey.E2),
    zoneId: ZoneId = ZoneId.systemDefault(),
    // `entries` includes the schedule window, which can carry a dose the user
    // pre-logged for later today. Such a dose has not been taken yet, so exclude
    // anything after `now` from the "last dose" the hero reports. The cutoff is
    // minute-aware: the home clock ticks per minute, so a dose logged within the
    // currently displayed minute still counts rather than hiding until the next
    // tick. When `now` is null no upper bound is applied (used by previews/tests).
    now: LocalDateTime? = null,
    /** The clock's instant: which pass of a fall-back hour [now] is on. */
    clockNow: Instant? = null,
    hormone: PkHormone = PkHormone.ESTRADIOL,
    hrtMode: HrtMode = when (hormone) {
        PkHormone.ESTRADIOL -> HrtMode.FEMINIZING
        PkHormone.TESTOSTERONE -> HrtMode.MASCULINIZING
    },
): MainE2HeroUiState {
    val lastDoseCutoff = now?.let {
        mainHomeLatestDoseCutoff(now = it, zoneId = zoneId, clockNow = clockNow ?: it.atZone(zoneId).toInstant())
    }
    val boundedEntries = if (lastDoseCutoff == null) {
        entries
    } else {
        entries.filter { entry -> lastDoseCutoff.contains(entry.appliedAt) }
    }
    val lastHormoneEntry = when (hormone) {
        PkHormone.ESTRADIOL -> findLastEstradiolEntry(entries = boundedEntries)
        PkHormone.TESTOSTERONE -> boundedEntries
            .filter { entry ->
                entry.category == MedicationCategory.TESTOSTERONE &&
                    entry.applicationType != MedicationApplicationType.PATCH_OFF
            }
            .maxWithOrNull(compareBy({ it.appliedAt }, { it.uuid.toString() }))
    }
    val analyteKey = when (hormone) {
        PkHormone.ESTRADIOL -> BloodAnalyteKey.E2
        PkHormone.TESTOSTERONE -> BloodAnalyteKey.T
    }
    val concentrationUnit = trendResult?.concentrationUnit ?: when (hormone) {
        PkHormone.ESTRADIOL -> PkConcentrationUnit.PG_PER_ML
        PkHormone.TESTOSTERONE -> PkConcentrationUnit.NG_PER_DL
    }
    val target = canonicalTarget(analyteKey = analyteKey, hrtMode = hrtMode)
    val targetMin = when (target) {
        is HormoneCanonicalTarget.Range -> BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = target.low,
            unit = displayUnit,
        )

        is HormoneCanonicalTarget.UpperBound,
        null,
        -> null
    }
    val targetMax = when (target) {
        is HormoneCanonicalTarget.Range -> BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = target.high,
            unit = displayUnit,
        )

        is HormoneCanonicalTarget.UpperBound -> BloodTestCatalog.fromCanonical(
            analyteKey = analyteKey,
            canonicalValue = target.high,
            unit = displayUnit,
        )

        null -> null
    }

    val canonicalCurrentValue = trendResult
        ?.currentConcentration
        ?.let { concentration ->
            mainE2ConcentrationToCanonical(
                value = concentration,
                sourceUnit = concentrationUnit,
                analyteKey = analyteKey,
            )
        }
    return MainE2HeroUiState(
        currentValue = canonicalCurrentValue
            ?.let { canonical ->
                BloodTestCatalog.fromCanonical(
                    analyteKey = analyteKey,
                    canonicalValue = canonical,
                    unit = displayUnit,
                )
            }
            ?: 0.0,
        changeSinceYesterday = trendResult
            ?.changeSincePreviousDay
            ?.let { concentration ->
                mainE2ConcentrationInDisplayUnit(
                    value = concentration,
                    sourceUnit = concentrationUnit,
                    displayUnit = displayUnit,
                    hormone = hormone,
                )
            }
            ?: 0.0,
        targetMin = targetMin,
        targetMax = targetMax,
        unit = mainE2DisplayUnitLabel(displayUnit),
        lastDose = lastHormoneEntry?.toLastDoseDisplay(),
        lastDoseAt = lastHormoneEntry?.appliedAt,
    )
}

internal fun buildMainE2Chart(
    trendResult: PkTrendResult? = null,
    displayUnit: BloodUnitKey = BloodTestCatalog.canonicalUnitFor(BloodAnalyteKey.E2),
    chartWindowOption: HomeE2ChartWindowOption = HomeE2ChartWindowOption.SEVEN_DAYS,
    hormone: PkHormone = PkHormone.ESTRADIOL,
): MainE2ChartUiState {
    val chartConcentrations = trendResult
        ?.chartConcentrations
        ?.takeIf { concentrations -> concentrations.isNotEmpty() }
    val chartTimeH = trendResult
        ?.chartTimeH
        ?.takeIf { timeH -> chartConcentrations != null && timeH.size == chartConcentrations.size }

    return MainE2ChartUiState(
        points = chartConcentrations
            ?.map { concentration ->
                mainE2ConcentrationInDisplayUnit(
                    value = concentration,
                    sourceUnit = trendResult.concentrationUnit,
                    displayUnit = displayUnit,
                    hormone = hormone,
                )
            }
            ?: EmptyE2ChartPoints,
        pointXHours = chartTimeH
            ?.map { timeH -> timeH.toVicoXHour() }
            ?: EmptyE2ChartPointXHours,
        sampleIntervalHours = if (chartConcentrations != null) {
            trendResult.chartSampleIntervalHours.coerceAtLeast(1)
        } else {
            EmptyE2ChartSampleIntervalHours
        },
        doseMarkers = trendResult
            ?.doseMarkers
            ?.map { marker ->
                MainE2DoseMarkerUiState(
                    xHours = marker.timeH.toVicoXHour(),
                    concentration = mainE2ConcentrationInDisplayUnit(
                        value = marker.concentration,
                        sourceUnit = trendResult.concentrationUnit,
                        displayUnit = displayUnit,
                        hormone = hormone,
                    ),
                    isPlanned = marker.isPlanned,
                )
            }
            ?: emptyList(),
        windowHours = trendResult?.chartWindowHours ?: EmptyE2ChartWindowHours,
        predictionStartXHours = trendResult
            ?.predictionStartTimeH
            ?.toVicoXHour()
            ?: EmptyE2ChartPredictionStartXHours,
        chartWindowOption = chartWindowOption,
        pastDays = chartWindowOption.pastDays,
    )
}

internal fun mainE2ChartWindowStart(
    now: LocalDateTime,
    pastDays: Long = MainE2ChartPastDays,
): LocalDateTime {
    return now.toLocalDate()
        .atStartOfDay()
        .minusDays(pastDays)
}

// One noon tick per day across the chart window. Used by the 7-day chart's
// fixed-density bottom axis (the 30-day chart uses the adaptive placer
// below).
internal fun mainE2ChartNoonTickHours(
    now: LocalDateTime,
    windowHours: Int,
    pastDays: Long = MainE2ChartPastDays,
): List<Double> {
    val resolvedWindowHours = windowHours.coerceAtLeast(1)
    val windowStart = mainE2ChartWindowStart(now, pastDays)
    val windowEnd = windowStart.plusHours(resolvedWindowHours.toLong())
    val endDate = windowEnd.toLocalDate()
    val tickHours = mutableListOf<Double>()
    var date = windowStart.toLocalDate()

    while (!date.isAfter(endDate)) {
        val noon = LocalDateTime.of(date, LocalTime.NOON)
        if (noon.isAfter(windowStart) && noon.isBefore(windowEnd)) {
            val hoursFromWindowStart = Duration.between(windowStart, noon).toMillis() / 3_600_000.0
            if (hoursFromWindowStart in 0.0..resolvedWindowHours.toDouble()) {
                tickHours += hoursFromWindowStart.toVicoXHour()
            }
        }
        date = date.plusDays(1L)
    }

    return tickHours.distinct()
}

// The 30-day axis labels days at noon on nested grids: every six days
// unzoomed — five labels, centred in the window — then every three, then
// daily, all through the same anchor day, so zooming only adds or removes
// labels between the ones on screen; none moves or changes date.
internal const val MainE2ChartAxisBaseStepDays = 6

// Noon xHours (relative to the midnight window start) of the days every
// `stepDays` through the anchor: the day that puts the first of the five
// unzoomed labels as many days from the window's first day as the last is
// from its last day, or a day nearer if uneven.
internal fun mainE2ChartAxisGridHours(windowHours: Int, stepDays: Int): List<Double> {
    val windowDays = windowHours / 24
    val anchorDay = (windowDays - 1 - MainE2ChartAxisBaseStepDays * 4) / 2
    return (Math.floorMod(anchorDay, stepDays) until windowDays step stepDays)
        .map { day -> day * 24 + 12.0 }
}

internal fun splitMainE2ChartSeries(
    xHours: List<Double>,
    points: List<Double>,
    observedEndXHours: Double,
    predictedStartXHours: Double,
): MainE2SplitChartSeries {
    val paired = xHours
        .zip(points)
        .filter { (x, y) -> x.isFinite() && y.isFinite() }
        .distinctBy { (x, _) -> x }
        .sortedBy { (x, _) -> x }
    if (paired.isEmpty()) {
        return MainE2SplitChartSeries(
            observedXHours = emptyList(),
            observedPoints = emptyList(),
            predictedXHours = emptyList(),
            predictedPoints = emptyList(),
        )
    }

    val observedEnd = observedEndXHours.toVicoXHour()
    val predictedStart = predictedStartXHours.toVicoXHour()

    val observedEndPoint = paired.exactOrInterpolatedPointAt(observedEnd)
    val observed = buildList {
        addAll(paired.filter { it.first <= observedEnd })
        if (observedEndPoint != null && none { it.first == observedEnd }) {
            add(observedEndPoint)
        }
    }.sortedBy { it.first }

    val predictedStartPoint = paired.exactOrInterpolatedPointAt(predictedStart)
    val predicted = buildList {
        if (predictedStartPoint != null) {
            add(predictedStartPoint)
        }
        addAll(paired.filter { it.first > predictedStart })
    }.distinctBy { it.first }.sortedBy { it.first }

    return MainE2SplitChartSeries(
        observedXHours = observed.map { it.first },
        observedPoints = observed.map { it.second },
        predictedXHours = predicted.map { it.first },
        predictedPoints = predicted.map { it.second },
    )
}

internal fun mainE2ChartYAxisSpec(
    points: List<Double>,
    doseMarkers: List<MainE2DoseMarkerUiState> = emptyList(),
    /** Upper band edge, so the 95% envelope is inside the axis, not clipped at the top tick. */
    bandUpper: List<Float> = emptyList(),
): MainE2ChartYAxisSpec {
    val rawMax = (
            points.asSequence() +
                    doseMarkers.asSequence().map { marker -> marker.concentration } +
                    bandUpper.asSequence().map(Float::toDouble)
            )
        .filter { value -> value.isFinite() && value > 0.0 }
        .maxOrNull()
        ?: 0.0
    // Headroom for Catmull-Rom overshoot between sample points; otherwise a
    // sample flush with the top tick clips the rendered curve and minimap.
    val maxValue = (rawMax * MainE2YAxisHeadroomMultiplier).coerceAtLeast(2.0)
    val candidates = MainE2YAxisTickSteps.filter { candidate ->
        ceil(maxValue / candidate) <= MainE2YAxisMaxTickIntervals
    }
    val step = if (candidates.isEmpty()) {
        fallbackMainE2YAxisStep(maxValue)
    } else {
        // Among ties on maxY, prefer the largest step so tick labels stay clean
        // (e.g., 0/25/50/75/100 over 0/20/40/60/80/100), but keep enough
        // intervals that the axis doesn't collapse to 0/100.
        val smallestMaxY = candidates.minOf { ceil(maxValue / it) * it }
        val tied = candidates.filter { ceil(maxValue / it) * it == smallestMaxY }
        tied.filter { ceil(maxValue / it) >= MainE2YAxisMinPreferredTickIntervals }
            .maxOrNull()
            ?: tied.min()
    }
    val maxY = ceil(maxValue / step)
        .coerceAtLeast(1.0) * step

    return MainE2ChartYAxisSpec(
        maxY = maxY,
        tickStep = step,
    )
}

internal fun buildMainAntiandrogenCards(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    category: MedicationCategory = MedicationCategory.ANTIANDROGEN,
    /** The clock's instant: which pass of a fall-back hour [now] is on. */
    clockNow: Instant = now.atZone(zoneId).toInstant(),
): List<MainAntiandrogenCardUiState> {
    val nowInstant = now.instantAsOf(clockNow, zoneId)
    // `entries` includes the schedule window, which can carry a dose the user
    // pre-logged for later today. Such a dose has not been taken yet, so exclude
    // anything after `now` from the last dose a card reports (mirrors the E2
    // hero's findLastEstradiolEntry bound).
    val lastDoseCutoff = mainHomeLatestDoseCutoff(now = now, zoneId = zoneId, clockNow = clockNow)
    val antiandrogenEntriesAtOrBeforeNow = entries.filter { entry ->
        entry.category == category &&
                lastDoseCutoff.contains(entry.appliedAt)
    }
    return groups.sortedBy { it.createdAt }.flatMap { group ->
        val timeline = group.timeline
        // A row for each medication the plan asks for now, or from a pending change; and for one
        // a change dropped, while a dose of it from before is still due.
        val dueFrom = now.toLocalDate().minusDays(MainAntiandrogenDueLookbackDays).atStartOfDay()
        val fromNowOn = timeline.revisionsFrom(now)
        val revisions = fromNowOn + timeline.revisionsFrom(dueFrom).dropLast(fromNowOn.size).asReversed()
        revisions.flatMap { revision -> revision.medications }
            .filter { medication -> medication.category == category }
            .map { medication -> medication.medicine?.medicationNameKey().orEmpty() }
            .distinct()
            .flatMap { nameKey ->
                fun isOfTheName(medication: MedicationGroupMedication) =
                    medication.category == category && medication.medicine?.medicationNameKey().orEmpty() == nameKey

                val medicationsByRevision = revisions.map { revision -> revision.medications.filter(::isOfTheName) }
                val medicationsForName = medicationsByRevision.first { it.isNotEmpty() }
                val latestManual = antiandrogenEntriesAtOrBeforeNow
                    .asSequence()
                    .filter { entry -> entry.matchesManualAntiandrogenName(nameKey) }
                    .maxByOrNull { entry -> entry.appliedAt }
                val latestGroupLinkedForName = antiandrogenEntriesAtOrBeforeNow
                    .asSequence()
                    .filter { entry -> entry.matchesGroupLinkedAntiandrogenName(group, nameKey) }
                    .maxByOrNull { entry -> entry.appliedAt }
                val onlySignature = medicationsForName.map(MedicationSignature::fromGroupMedication).distinct().singleOrNull()
                // A dose type that, whenever the plan had it, was its only one of this name became
                // the only one it has now: one row. Every other has a row of its own, so each dose
                // type of each revision is in exactly one row.
                val signaturesByRevision = medicationsByRevision
                    .map { medications -> medications.map(MedicationSignature::fromGroupMedication).distinct() }
                val replacedSignatures = if (onlySignature == null) emptySet() else {
                    signaturesByRevision.flatten().toSet() - signaturesByRevision.filter { it.size > 1 }.flatten().toSet() - onlySignature
                }
                val rowSignatures = signaturesByRevision.flatten().distinct() - replacedSignatures
                // What a dose with [medications] has for the row of [signature]; null for nothing.
                fun signatureFor(signature: MedicationSignature, medications: List<MedicationGroupMedication>): MedicationSignature? {
                    val asked = medications.filter(::isOfTheName).mapTo(mutableSetOf(), MedicationSignature::fromGroupMedication)
                    return signature.takeIf { it in asked }
                        ?: asked.singleOrNull()?.takeIf { signature == onlySignature && it in replacedSignatures }
                }
                val dueByRow = rowSignatures
                    .associateWith { signature ->
                        timeline.nextMainAntiandrogenDueSlot(
                            from = dueFrom,
                            signatureOf = { medications -> signatureFor(signature, medications) },
                            entries = entries,
                            now = now,
                            nowInstant = nowInstant,
                            zoneId = zoneId,
                        )
                    }
                    .filter { (signature, nextDose) ->
                        nextDose != null || fromNowOn.any { revision -> signatureFor(signature, revision.medications) != null }
                    }
                // A record is in the row of what was taken; of a type with no row any more, in the
                // only one the plan has now, so the last dose stays through a change.
                fun rowOf(entry: MedicationLogEntry): MedicationSignature? {
                    val taken = MedicationSignature.fromLogEntry(entry)
                    return taken.takeIf { it in dueByRow } ?: onlySignature?.takeIf {
                        timeline.asksForAny { medication ->
                            isOfTheName(medication) && MedicationSignature.fromGroupMedication(medication) == taken
                        }
                    }
                }
                val planRows = dueByRow
                    .map { (signature, nextDose) ->
                        // The due dose's own amount, which can be from before or after a change.
                        val medication = (listOfNotNull(nextDose?.dose?.medications) + medicationsByRevision)
                            .firstNotNullOf { medications ->
                                signatureFor(signature, medications)?.let { asked ->
                                    medications.filter { MedicationSignature.fromGroupMedication(it) == asked }
                                }
                            }
                            .let { equal -> equal.first().copy(count = equal.sumOf { it.count }) }
                        val lastMatchingEntry = antiandrogenEntriesAtOrBeforeNow
                            .asSequence()
                            .filter { entry -> entry.sourceGroupUuid == group.uuid && rowOf(entry) == signature }
                            .maxByOrNull { entry -> entry.appliedAt }

                        MainAntiandrogenCardUiState(
                            id = "${group.uuid}:${signature.toStorageValue()}",
                            groupUuid = group.uuid,
                            groupName = group.name,
                            groupColorKey = group.colorKey,
                            medication = medication,
                            lastDose = lastMatchingEntry?.toLastDoseDisplay(),
                            lastDoseAt = lastMatchingEntry?.appliedAt,
                            isManualRow = false,
                            nextDoseAt = nextDose?.dose?.scheduledFor,
                            isNextDosePastDue = nextDose?.isPastDue == true,
                            dayBoundary = nextDose?.let { due -> group.dayBoundaryAt(due.dose.scheduledFor) } ?: group.schedule.dayBoundary,
                        )
                    }
                if (
                    planRows.isEmpty() ||
                    latestManual == null ||
                    latestGroupLinkedForName?.appliedAt?.isAfter(latestManual.appliedAt) == true
                ) {
                    planRows
                } else {
                    planRows + MainAntiandrogenCardUiState(
                        id = "${group.uuid}:$nameKey:manual",
                        groupUuid = group.uuid,
                        groupName = group.name,
                        groupColorKey = group.colorKey,
                        medication = medicationsForName.first(),
                        lastDose = latestManual.toLastDoseDisplay(),
                        lastDoseAt = latestManual.appliedAt,
                        isManualRow = true,
                        nextDoseAt = null,
                        isNextDosePastDue = false,
                    )
                }
            }
    }
}

private data class MainHomeLatestDoseCutoff(
    val instant: Instant,
    val inclusive: Boolean,
) {
    fun contains(appliedAt: Instant): Boolean {
        return if (inclusive) {
            !appliedAt.isAfter(instant)
        } else {
            appliedAt.isBefore(instant)
        }
    }
}

private fun mainHomeLatestDoseCutoff(
    now: LocalDateTime,
    zoneId: ZoneId,
    /** Which pass of a fall-back hour [now] is on: the first would put the cutoff an hour early. */
    clockNow: Instant,
): MainHomeLatestDoseCutoff {
    val minuteNow = now.truncatedTo(ChronoUnit.MINUTES)
    val nowInstant = now.instantAsOf(clockNow, zoneId)
    return if (now == minuteNow) {
        // The home clock is minute-granular. When Room emits a dose logged at
        // 09:00:05 while the UI still says 09:00, treat it as part of the
        // current displayed minute instead of hiding it until the next tick.
        MainHomeLatestDoseCutoff(
            instant = nowInstant.plus(Duration.ofMinutes(1)),
            inclusive = false,
        )
    } else {
        MainHomeLatestDoseCutoff(
            instant = nowInstant,
            inclusive = true,
        )
    }
}

internal fun buildMainTodaySection(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
): MainTodaySectionUiState {
    val sections = buildMedicationDaySections(
        source = MedicationDaySectionSource(
            groups = groups,
            entries = entries,
            includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
            unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
        ),
        now = now,
        zoneId = zoneId,
        clockNow = now.atZone(zoneId).toInstant(),
    )
    val entriesByUuid = entries.associateBy { it.uuid }
    return mainTodaySectionUiState(
        date = sections.today,
        daySchedule = sections.todaySchedule,
        groups = groups,
        entriesByUuid = entriesByUuid,
        now = now.atZone(zoneId).toInstant(),
        zoneId = zoneId,
    )
}

private fun mainTodaySectionUiState(
    date: LocalDate,
    daySchedule: PlanDaySchedule,
    groups: List<MedicationGroup>,
    entriesByUuid: Map<UUID, MedicationLogEntry>,
    now: Instant,
    zoneId: ZoneId,
): MainTodaySectionUiState {
    val todayRows = buildMainTodayRows(
        daySchedule = daySchedule,
        groups = groups,
        entriesByUuid = entriesByUuid,
        now = now,
        zoneId = zoneId,
    )
    val rows = (todayRows.scheduledRows + todayRows.manualRows)
        .sortedWith(mainTodayDoseRowComparator)

    return MainTodaySectionUiState(
        date = date,
        doneCount = todayRows.scheduledRows.count { it.status == MainTodayDoseStatus.DONE },
        totalCount = todayRows.scheduledRows.size,
        manualCount = todayRows.manualRows.size,
        rows = rows
    )
}

internal fun buildMainLastNightSection(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
): MainLastNightSectionUiState {
    val sections = buildMedicationDaySections(
        source = MedicationDaySectionSource(
            groups = groups,
            entries = entries,
            includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
            unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
        ),
        now = now,
        zoneId = zoneId,
        clockNow = now.atZone(zoneId).toInstant(),
    )
    return mainLastNightSectionUiState(
        schedule = sections.lastNight,
        groups = groups,
        entriesByUuid = entries.associateBy { it.uuid },
        now = now.atZone(zoneId).toInstant(),
        zoneId = zoneId,
    )
}

private fun mainLastNightSectionUiState(
    schedule: PlanDaySchedule?,
    groups: List<MedicationGroup>,
    entriesByUuid: Map<UUID, MedicationLogEntry>,
    now: Instant,
    zoneId: ZoneId,
): MainLastNightSectionUiState {
    if (schedule == null) {
        return MainLastNightSectionUiState()
    }
    val lastNightRows = buildMainTodayRows(
        daySchedule = schedule,
        groups = groups,
        entriesByUuid = entriesByUuid,
        now = now,
        zoneId = zoneId,
    )
    val rows = (lastNightRows.scheduledRows + lastNightRows.manualRows)
        .sortedWith(mainTodayDoseRowComparator)

    return MainLastNightSectionUiState(
        date = schedule.date,
        doneCount = lastNightRows.scheduledRows.count { it.status == MainTodayDoseStatus.DONE },
        totalCount = lastNightRows.scheduledRows.size,
        manualCount = lastNightRows.manualRows.size,
        rows = rows
    )
}

internal fun buildMainComingUpSection(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
): MainComingUpSectionUiState {
    val sections = buildMedicationDaySections(
        source = MedicationDaySectionSource(
            groups = groups,
            entries = entries,
            includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
            unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
        ),
        now = now,
        zoneId = zoneId,
        clockNow = now.atZone(zoneId).toInstant(),
    )
    return mainComingUpSectionUiState(
        schedule = sections.comingUp,
        dayBoundary = sections.comingUpDayBoundary,
        groups = groups,
        entriesByUuid = entries.associateBy { it.uuid },
        now = now.atZone(zoneId).toInstant(),
        zoneId = zoneId,
    )
}

private fun mainComingUpSectionUiState(
    schedule: PlanDaySchedule?,
    dayBoundary: MedicationDayBoundary,
    groups: List<MedicationGroup>,
    entriesByUuid: Map<UUID, MedicationLogEntry>,
    now: Instant,
    zoneId: ZoneId,
): MainComingUpSectionUiState {
    if (schedule == null) {
        return MainComingUpSectionUiState()
    }
    val comingUpRows = buildMainTodayRows(
        daySchedule = schedule,
        groups = groups,
        entriesByUuid = entriesByUuid,
        now = now,
        zoneId = zoneId,
    )
    val rows = (comingUpRows.scheduledRows + comingUpRows.manualRows)
        .sortedWith(mainTodayDoseRowComparator)

    return MainComingUpSectionUiState(
        date = schedule.date,
        doneCount = comingUpRows.scheduledRows.count { it.status == MainTodayDoseStatus.DONE },
        totalCount = comingUpRows.scheduledRows.size,
        manualCount = comingUpRows.manualRows.size,
        rows = rows,
        dayBoundary = dayBoundary,
    )
}

internal data class MainDoseSectionsUiState(
    val today: MainTodaySectionUiState,
    val lastNight: MainLastNightSectionUiState,
    val comingUp: MainComingUpSectionUiState,
)

/**
 * Builds all three Home dose sections from one shared section pass. [allGroups]
 * holds every plan, archived ones too, so each record finds its plan's day ending
 * even when [groups] leaves its plan out.
 */
internal fun buildMainDoseSections(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeUnloggedArchivedSlots: Boolean = true,
    unloggedArchivedSlotCutoff: LocalDateTime? = null,
    allGroups: List<MedicationGroup> = groups,
    /** The clock's instant: which pass of a fall-back hour [now] is on. */
    clockNow: Instant = Instant.now(),
): MainDoseSectionsUiState {
    val sections = buildMedicationDaySections(
        source = MedicationDaySectionSource(
            groups = groups,
            entries = entries,
            includeUnloggedArchivedSlots = includeUnloggedArchivedSlots,
            unloggedArchivedSlotCutoff = unloggedArchivedSlotCutoff,
            allGroups = allGroups,
        ),
        now = now,
        zoneId = zoneId,
        clockNow = clockNow,
    )
    val entriesByUuid = entries.associateBy { it.uuid }
    val nowInstant = now.instantAsOf(clockNow, zoneId)
    return MainDoseSectionsUiState(
        today = mainTodaySectionUiState(
            date = sections.today,
            daySchedule = sections.todaySchedule,
            groups = groups,
            entriesByUuid = entriesByUuid,
            now = nowInstant,
            zoneId = zoneId,
        ),
        lastNight = mainLastNightSectionUiState(
            schedule = sections.lastNight,
            groups = groups,
            entriesByUuid = entriesByUuid,
            now = nowInstant,
            zoneId = zoneId,
        ),
        comingUp = mainComingUpSectionUiState(
            schedule = sections.comingUp,
            dayBoundary = sections.comingUpDayBoundary,
            groups = groups,
            entriesByUuid = entriesByUuid,
            now = nowInstant,
            zoneId = zoneId,
        ),
    )
}

internal fun formatMainE2TrendDeltaValue(
    changeSinceYesterday: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): String {
    val absoluteValueLabel = formatMainE2ConcentrationValue(abs(changeSinceYesterday), displayUnit, hormone)
    val sign = if (isMainE2TrendDeltaDisplayZero(changeSinceYesterday, displayUnit, hormone) ||
        changeSinceYesterday >= 0.0
    ) {
        "+"
    } else {
        "-"
    }
    return "$sign$absoluteValueLabel"
}

internal fun isMainE2TrendDeltaDisplayZero(
    changeSinceYesterday: Double,
    displayUnit: BloodUnitKey,
    hormone: PkHormone,
): Boolean {
    return formatMainE2ConcentrationValue(abs(changeSinceYesterday), displayUnit, hormone) ==
            formatMainE2ConcentrationValue(0.0, displayUnit, hormone)
}

private fun mainE2DisplayUnitLabel(displayUnit: BloodUnitKey): String {
    return calibrationUnitLabel(displayUnit)
}

private fun mainE2ConcentrationInDisplayUnit(
    value: Double,
    sourceUnit: PkConcentrationUnit,
    displayUnit: BloodUnitKey,
    hormone: PkHormone = PkHormone.ESTRADIOL,
): Double {
    val analyteKey = when (hormone) {
        PkHormone.ESTRADIOL -> BloodAnalyteKey.E2
        PkHormone.TESTOSTERONE -> BloodAnalyteKey.T
    }
    val canonicalValue = mainE2ConcentrationToCanonical(
        value = value,
        sourceUnit = sourceUnit,
        analyteKey = analyteKey,
    )
    return BloodTestCatalog.fromCanonical(
        analyteKey = analyteKey,
        canonicalValue = canonicalValue,
        unit = displayUnit,
    )
}

private fun mainE2ConcentrationToCanonical(
    value: Double,
    sourceUnit: PkConcentrationUnit,
    analyteKey: BloodAnalyteKey = BloodAnalyteKey.E2,
): Double {
    if (analyteKey == BloodAnalyteKey.T) {
        return when (sourceUnit) {
            PkConcentrationUnit.NG_PER_DL -> value
            PkConcentrationUnit.NMOL_PER_L -> BloodTestCatalog.toCanonical(
                analyteKey = BloodAnalyteKey.T,
                value = value,
                unit = BloodUnitKey.NMOL_L,
            )
            PkConcentrationUnit.NG_PER_ML -> BloodTestCatalog.toCanonical(
                analyteKey = BloodAnalyteKey.T,
                value = value,
                unit = BloodUnitKey.NG_ML,
            )
            PkConcentrationUnit.PG_PER_ML -> value / 10.0
            PkConcentrationUnit.PMOL_PER_L -> BloodTestCatalog.toCanonical(
                analyteKey = BloodAnalyteKey.T,
                value = value / 1_000.0,
                unit = BloodUnitKey.NMOL_L,
            )
        }
    }
    return when (sourceUnit) {
        PkConcentrationUnit.PG_PER_ML -> value
        PkConcentrationUnit.PMOL_PER_L -> BloodTestCatalog.toCanonical(
            analyteKey = BloodAnalyteKey.E2,
            value = value,
            unit = BloodUnitKey.PMOL_L,
        )

        PkConcentrationUnit.NG_PER_DL -> BloodTestCatalog.toCanonical(
            analyteKey = BloodAnalyteKey.E2,
            value = value,
            unit = BloodUnitKey.NG_DL,
        )

        PkConcentrationUnit.NG_PER_ML -> value * 1_000.0
        PkConcentrationUnit.NMOL_PER_L -> BloodTestCatalog.toCanonical(
            analyteKey = BloodAnalyteKey.E2,
            value = value * 1_000.0,
            unit = BloodUnitKey.PMOL_L,
        )
    }
}

private data class MainTodayRowsForDate(
    val scheduledRows: List<MainTodayDoseRowUiState> = emptyList(),
    val manualRows: List<MainTodayDoseRowUiState> = emptyList(),
)

private fun buildMainTodayRows(
    daySchedule: PlanDaySchedule,
    groups: List<MedicationGroup>,
    entriesByUuid: Map<UUID, MedicationLogEntry>,
    /** Now as an instant: the late offset counts real minutes, as the status does. */
    now: Instant,
    zoneId: ZoneId,
): MainTodayRowsForDate {
    val groupsByUuid = groups.associateBy { group -> group.uuid }
    val archivedGroupUuids = groups.filter(MedicationGroup::isArchived)
        .mapTo(mutableSetOf()) { group -> group.uuid }

    val scheduledRows = daySchedule.scheduledEntries.map { scheduledEntry ->
        val scheduledAt = scheduledEntry.scheduledFor
        val group = groupsByUuid[scheduledEntry.groupUuid]
        val fulfillingEntries = scheduledEntry.fulfillingEntryUuids
            .mapNotNull { entriesByUuid[it] }
            .sortedBy { it.appliedAt }
        val outsideScheduleWindowEntries = scheduledEntry.outsideScheduleWindowEntryUuids
            .mapNotNull { entriesByUuid[it] }
            .sortedBy { it.appliedAt }
        val editSnapshotEntries = (fulfillingEntries + outsideScheduleWindowEntries)
            .distinctBy(MedicationLogEntry::uuid)
        val lastFulfillingEntry = fulfillingEntries.lastOrNull()

        MainTodayDoseRowUiState(
            groupUuid = scheduledEntry.groupUuid,
            groupName = scheduledEntry.groupName,
            groupColorKey = scheduledEntry.groupColorKey,
            scheduleTimeUuid = scheduledEntry.scheduleTimeUuid,
            scheduledAt = scheduledAt,
            sourceGroupPreviousScheduledFor = group?.timeline?.previousDoseAt(scheduledAt, zoneId),
            sourceGroupNextScheduledFor = group?.timeline?.nextDoseAt(scheduledAt),
            medication = scheduledEntry.medication,
            status = when {
                scheduledEntry.isFulfilled -> MainTodayDoseStatus.DONE
                scheduledEntry.isDueSoon -> MainTodayDoseStatus.DUE_SOON
                scheduledEntry.isPastDue -> MainTodayDoseStatus.OVERDUE
                else -> MainTodayDoseStatus.UPCOMING
            },
            scheduleOffsetMinutes = (lastFulfillingEntry ?: outsideScheduleWindowEntries.lastOrNull())
                ?.let { entry -> scheduleOffsetMinutes(scheduledAt, entry, zoneId) }
                ?: scheduleOffsetMinutes(scheduledAt, now, zoneId),
            doseAmountDelta = lastFulfillingEntry?.doseAmountDelta,
            patchWearHours = scheduledEntry.patchWearHours,
            loggedAt = lastFulfillingEntry?.let { appliedAtAsLocalDateTime(it, zoneId) },
            outsideScheduleWindowLoggedAt = scheduledEntry.outsideScheduleWindowLoggedAt,
            fulfillingEntryUuids = fulfillingEntries.map { it.uuid },
            outsideScheduleWindowEntryUuids = scheduledEntry.outsideScheduleWindowEntryUuids,
            loggedCount = scheduledEntry.loggedCount,
            isFromArchivedGroup = scheduledEntry.groupUuid in archivedGroupUuids,
            groupCreatedAt = scheduledEntry.groupCreatedAt,
            medicationSortOrder = scheduledEntry.medicationSortOrder,
            editSnapshotEntries = editSnapshotEntries,
            dayBoundary = scheduledEntry.dayBoundary,
        )
    }
    val manualRows = daySchedule.unplannedEntries.map { entry ->
        val appliedAt = appliedAtAsLocalDateTime(entry, zoneId)

        MainTodayDoseRowUiState(
            groupUuid = null,
            groupName = "",
            groupColorKey = null,
            scheduleTimeUuid = null,
            scheduledAt = appliedAt,
            medication = MedicationGroupMedication(
                uuid = entry.uuid,
                medicine = entry.medicine,
                applicationType = entry.applicationType,
                doseInstruction = entry.doseInstruction,
                count = entry.count
            ),
            status = MainTodayDoseStatus.DONE,
            doseAmountDelta = entry.doseAmountDelta,
            patchWearHours = entry.patchWearHours,
            loggedAt = appliedAt,
            fulfillingEntryUuids = listOf(entry.uuid),
            loggedCount = entry.count,
            isManualRecord = true,
            isFromArchivedGroup = entry.sourceGroupUuid != null &&
                    entry.sourceGroupUuid in archivedGroupUuids,
            editSnapshotEntries = listOf(entry),
        )
    }

    return MainTodayRowsForDate(
        scheduledRows = scheduledRows,
        manualRows = manualRows,
    )
}

private val mainTodayDoseRowComparator =
    compareBy<MainTodayDoseRowUiState> { row -> row.scheduledAt }
        .thenBy { row -> if (row.isManualRecord) 1 else 0 }
        .thenBy { row -> row.groupCreatedAt }
        .thenBy { row -> row.medicationSortOrder }

internal fun buildMainUpcomingSection(
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
): MainUpcomingSectionUiState {
    // Each plan under every day ending it has from now on: with the clock set back, a change of it is still ahead.
    val groupsByBoundary = MedicationDayBoundary.entries.associateWith { boundary ->
        groups.filter { group -> group.timeline.revisionsFrom(now).any { revision -> revision.dayBoundary == boundary } }
    }.filterValues { groupsWithBoundary -> groupsWithBoundary.isNotEmpty() }
    // Rows on each plan's own medication day [dateFor] gives its ending (null skips the
    // plan), in Today's order. Only scheduled rows are read, so the other plans'
    // records, placed here at midnight, never show.
    fun rowsOn(dateFor: (MedicationDayBoundary) -> LocalDate?): List<MainUpcomingDoseRowUiState> =
        groupsByBoundary
            .flatMap { (boundary, groupsWithBoundary) ->
                val date = dateFor(boundary) ?: return@flatMap emptyList()
                val shouldExcludeComingUpRows = boundary.isComingUpVisible(now) &&
                    date == medicationDay(now, boundary).plusDays(1)
                mainPreviewEntriesForDate(
                    date = date,
                    groups = groupsWithBoundary,
                    entries = entries,
                    zoneId = zoneId,
                ).filterNot { entry ->
                    // Only what this ending puts on the date: a plan can have the other one before or after.
                    entry.dayBoundary != boundary || shouldExcludeComingUpRows &&
                        entry.scheduledFor.toLocalDate() == date &&
                        MedicationDayTimeRange.of(entry.scheduledFor.toLocalTime()) == boundary.comingUpTimeRange
                }
            }
            .sortedWith(planDayScheduleEntryComparator)
            .map(PlanDayScheduleEntry::toMainUpcomingDoseRow)

    // Each plan's own tomorrow: between 00:00 and 04:00 a night-owl plan's is the calendar today.
    val tomorrowRows = rowsOn { boundary -> medicationDay(now, boundary).plusDays(1) }
    if (tomorrowRows.isNotEmpty()) {
        val calendarTomorrow = now.toLocalDate().plusDays(1)
        // The date only when every row falls on it; otherwise the header reads just Tomorrow.
        val isDated = tomorrowRows.all { row -> medicationDay(row.scheduledAt, row.dayBoundary) == calendarTomorrow }
        val hasEarlierBoundaryTomorrow = groupsByBoundary.keys.any { boundary ->
            medicationDay(now, boundary).plusDays(1) != calendarTomorrow
        }
        return MainUpcomingSectionUiState(
            title = MainUpcomingSectionTitle.TOMORROW,
            anchorDate = calendarTomorrow.takeIf { isDated },
            // Under a date, every plan's doses on it: before 04:00 a night-owl plan with none on its
            // own tomorrow can have one there.
            rows = if (isDated && hasEarlierBoundaryTomorrow) rowsOn { calendarTomorrow } else tomorrowRows
        )
    }

    // The first medication day on or after [from] that some plan doses on, with no horizon, as
    // reminders: a dose months away still shows. A plan with a medication misses every slot past
    // its last record, so the scan below ends after the dosing days already logged ahead.
    val dosingGroups = groups.filter { group -> group.medications.isNotEmpty() }
    // Never before [from], so the scan always goes on: a night owl's small hours of that date are the day before's.
    fun nextDosingDate(from: LocalDate): LocalDate? = dosingGroups.mapNotNull { group ->
        group.timeline.dosesFrom(from.atStartOfDay()).firstOrNull { dose -> !dose.medicationDay.isBefore(from) }?.medicationDay
    }.minOrNull()

    // A date after every plan's own tomorrow, so the rows and the header name the same day.
    val firstUpcomingDate = groupsByBoundary.keys.minOfOrNull { boundary ->
        medicationDay(now, boundary).plusDays(2)
    }
    var date = firstUpcomingDate?.let(::nextDosingDate)
    while (date != null) {
        val upcomingDate = date
        val upcomingRows = rowsOn { boundary ->
            upcomingDate.takeUnless { upcomingDate.isBefore(medicationDay(now, boundary).plusDays(2)) }
        }
        if (upcomingRows.isNotEmpty()) {
            return MainUpcomingSectionUiState(
                title = MainUpcomingSectionTitle.UPCOMING,
                anchorDate = upcomingDate,
                rows = upcomingRows
            )
        }
        date = nextDosingDate(upcomingDate.plusDays(1))
    }

    return MainUpcomingSectionUiState(
        title = MainUpcomingSectionTitle.UPCOMING,
        anchorDate = null,
        rows = emptyList()
    )
}

private fun mainPreviewEntriesForDate(
    date: LocalDate,
    groups: List<MedicationGroup>,
    entries: List<MedicationLogEntry>,
    zoneId: ZoneId,
): List<PlanDayScheduleEntry> {
    val groupsByUuid = groups.associateBy(MedicationGroup::uuid)
    return buildPlanDaySchedule(
        date = date,
        groups = groups,
        entries = entries,
        now = date.atStartOfDay(),
        zoneId = zoneId,
        // Only scheduled rows are read, and a plan's rows only look at its own records,
        // which this lookup always finds; other plans' records only feed unplannedEntries.
        groupsByUuid = groupsByUuid,
    ).scheduledEntries
        .filter { row ->
            // A record logged early or late still takes the dose off the list, as on the Plan
            // screen's upcoming list and in reminders.
            row.isMissing
        }
}

private fun PlanDayScheduleEntry.toMainUpcomingDoseRow(): MainUpcomingDoseRowUiState =
    MainUpcomingDoseRowUiState(
        groupUuid = groupUuid,
        groupName = groupName,
        groupColorKey = groupColorKey,
        scheduleTimeUuid = scheduleTimeUuid,
        scheduledAt = scheduledFor,
        medication = medication,
        dayBoundary = dayBoundary,
    )

private fun MedicationLogEntry.matchesManualAntiandrogenName(nameKey: String): Boolean {
    return sourceGroupUuid == null && matchesAntiandrogenName(nameKey)
}

private fun MedicationLogEntry.matchesGroupLinkedAntiandrogenName(
    group: MedicationGroup,
    nameKey: String,
): Boolean {
    return sourceGroupUuid == group.uuid && matchesAntiandrogenName(nameKey)
}

private fun MedicationLogEntry.matchesAntiandrogenName(nameKey: String): Boolean {
    val logNameKey = medicine?.medicationNameKey()
    return logNameKey != null && logNameKey == nameKey
}

// Name-level identity of a medicine, independent of its preparation. Catalog
// medicines key on the catalog entry; custom medicines on their normalized name.
private fun Medicine.medicationNameKey(): String {
    return when (val selection = selection) {
        is MedicineSelection.Catalog -> "C|${selection.medicationKey.name}"
        is MedicineSelection.Custom -> "X|${selection.normalizedMedicationName}"
        MedicineSelection.PatchOff -> "P|PATCH_OFF"
    }
}

private fun MedicationLogEntry.toLastDoseDisplay(): LastDoseDisplay {
    return LastDoseDisplay(
        medicine = medicine,
        applicationType = applicationType,
        doseInstruction = doseInstruction,
        count = count,
        doseAmountDelta = doseAmountDelta,
        patchWearHours = patchWearHours,
    )
}

private data class MainAntiandrogenDueSlot(
    val dose: PlannedDose,
    val isPastDue: Boolean,
)

private fun PlanTimeline.nextMainAntiandrogenDueSlot(
    from: LocalDateTime,
    /** What a dose with these medications has for the row; null for nothing. */
    signatureOf: (List<MedicationGroupMedication>) -> MedicationSignature?,
    entries: List<MedicationLogEntry>,
    now: LocalDateTime,
    nowInstant: Instant,
    zoneId: ZoneId,
): MainAntiandrogenDueSlot? {
    // No horizon, as reminders. Only the doses with something for the row, so the first one past
    // the last record ends the scan, or the change that dropped it does.
    return dosesAskingFor(from) { medications -> signatureOf(medications) != null }
        .firstNotNullOfOrNull { dose ->
            val scheduledAt = dose.scheduledFor
            // A dose taken early or late, outside its window, is taken: Home doesn't
            // ask for it again, as reminders don't.
            val isTaken = signatureOf(dose.medications) !in statusOf(dose, entries, zoneId).missing
            if (isTaken) {
                return@firstNotNullOfOrNull null
            }

            // Between instants, as the dose rows' status.
            val scheduledInstant = scheduledAt.atZone(zoneId).toInstant()
            if (nowInstant.isBefore(scheduledInstant.plus(MainAntiandrogenDisplayGracePeriod))) {
                MainAntiandrogenDueSlot(
                    dose = dose,
                    isPastDue = false,
                )
            } else {
                val pastDueWindow = scheduleFulfillmentAllowedOffset(
                    scheduledFor = scheduledAt,
                    adjacentScheduledFor = nextDoseAt(scheduledAt),
                    zoneId = zoneId,
                )
                if (!nowInstant.isAfter(scheduledInstant.plus(pastDueWindow))) {
                    MainAntiandrogenDueSlot(
                        dose = dose,
                        isPastDue = true,
                    )
                } else {
                    null
                }
            }
        }
}

private fun Double.toVicoXHour(): Double {
    return (this * VicoXPrecisionScale).roundToLong() / VicoXPrecisionScale
}

private const val E2_TARGET_MIN_CANONICAL = 100.0
private const val E2_TARGET_MAX_CANONICAL = 200.0
private const val E2_UNIT_PG_ML = "pg/mL"
private const val MainAntiandrogenDueLookbackDays = 2L
private val MainAntiandrogenDisplayGracePeriod = Duration.ofHours(1)
private const val VicoXPrecisionScale = 10_000.0
internal const val MainE2ChartPastDays = 3L
private const val MainE2YAxisMaxTickIntervals = 5
private const val MainE2YAxisMinPreferredTickIntervals = 3
private const val MainE2YAxisHeadroomMultiplier = 1.05
private const val EmptyE2ChartSampleIntervalHours = 24
private const val EmptyE2ChartWindowHours = 7 * 24
private const val EmptyE2ChartPredictionStartXHours = 3 * 24.0
private val MainE2YAxisTickSteps = listOf(
    1.0,
    2.0,
    5.0,
    10.0,
    15.0,
    20.0,
    25.0,
    50.0,
    100.0,
    150.0,
    200.0,
    250.0,
    500.0,
    1000.0,
    1500.0,
    2000.0,
    2500.0,
    5000.0
)
private val EmptyE2ChartPoints = List(7) { 0.0 }
private val EmptyE2ChartPointXHours = List(7) { index ->
    index * EmptyE2ChartWindowHours.toDouble() / (EmptyE2ChartPoints.size - 1)
}

private fun fallbackMainE2YAxisStep(maxValue: Double): Double {
    var step = MainE2YAxisTickSteps.last()
    while (ceil(maxValue / step) > MainE2YAxisMaxTickIntervals) {
        step *= 2.0
    }
    return step
}

private fun List<Pair<Double, Double>>.exactOrInterpolatedPointAt(
    x: Double,
): Pair<Double, Double>? {
    firstOrNull { (candidateX, _) -> candidateX == x }?.let { return it }
    val previous = lastOrNull { (candidateX, _) -> candidateX < x }
    val next = firstOrNull { (candidateX, _) -> candidateX > x }

    return when {
        previous != null && next != null -> {
            val (x0, y0) = previous
            val (x1, y1) = next
            val ratio = (x - x0) / (x1 - x0)
            x to (y0 + (y1 - y0) * ratio)
        }

        previous != null && x == previous.first -> previous
        next != null && x == next.first -> next
        else -> null
    }
}

// ── Widget dose row deep link ──────────────────────────────────────────────────

sealed interface DoseRowHighlightKey {
    data class Scheduled(
        val groupUuid: UUID,
        val scheduleTimeUuid: UUID?,
        val scheduledAt: LocalDateTime,
        val medicationUuid: UUID?,
    ) : DoseRowHighlightKey

    data class Manual(
        val entryUuid: UUID,
    ) : DoseRowHighlightKey

    /** A patch's row on the Patch card: where its removal reminder's tap lands. */
    data class Patch(
        val recordUuid: UUID,
    ) : DoseRowHighlightKey
}

data class DoseRowHighlightRequest(
    val keys: List<DoseRowHighlightKey>,
) {
    init {
        require(keys.isNotEmpty()) { "DoseRowHighlightRequest requires at least one key." }
    }
}

internal fun DoseRowHighlightKey.matches(row: MainTodayDoseRowUiState): Boolean =
    when (this) {
        is DoseRowHighlightKey.Scheduled ->
            row.groupUuid == groupUuid &&
                    row.scheduleTimeUuid == scheduleTimeUuid &&
                    row.scheduledAt == scheduledAt &&
                    (medicationUuid == null || row.medication.uuid == medicationUuid)

        is DoseRowHighlightKey.Manual ->
            row.isManualRecord && entryUuid in row.fulfillingEntryUuids

        is DoseRowHighlightKey.Patch -> false
    }

/** Whether the request names the patch [recordUuid]'s row on the Patch card. */
internal fun DoseRowHighlightRequest.matchesPatch(recordUuid: UUID): Boolean =
    keys.any { key -> key is DoseRowHighlightKey.Patch && key.recordUuid == recordUuid }

internal fun DoseRowHighlightKey.matches(row: MainUpcomingDoseRowUiState): Boolean =
    this is DoseRowHighlightKey.Scheduled &&
            row.groupUuid == groupUuid &&
            row.scheduleTimeUuid == scheduleTimeUuid &&
            row.scheduledAt == scheduledAt &&
            (medicationUuid == null || row.medication.uuid == medicationUuid)

internal fun DoseRowHighlightRequest.matches(row: MainTodayDoseRowUiState): Boolean =
    keys.any { key -> key.matches(row) }

internal fun DoseRowHighlightRequest.matches(row: MainUpcomingDoseRowUiState): Boolean =
    keys.any { key -> key.matches(row) }
