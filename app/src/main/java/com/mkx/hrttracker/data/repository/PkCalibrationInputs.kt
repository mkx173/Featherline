package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.pk.E2CalibrationMetadata
import com.mkx.hrttracker.model.pk.PkCalibrationConfig
import com.mkx.hrttracker.model.pk.PkCalibrationInput
import com.mkx.hrttracker.model.pk.PkCalibrationLab
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkMedicationSimulation
import com.mkx.hrttracker.model.pk.buildHormonePkDoseEvent
import com.mkx.hrttracker.model.pk.medicationCategory
import java.time.Duration
import java.time.Instant

/**
 * Doses older than this before the earliest lab cannot shape any lab, so the
 * fit (and the dose reads feeding it) start here. Every estimate reads the
 * same horizon before its window: 180 d covers steady state for every route.
 */
val PK_CALIBRATION_DOSE_LOOKBACK: Duration = Duration.ofDays(180L)

/** [PK_CALIBRATION_DOSE_LOOKBACK] for estradiol; testosterone's reaches back far enough for injected undecanoate. */
fun calibrationDoseLookback(hormone: PkHormone): Duration = when (hormone) {
    PkHormone.ESTRADIOL -> PK_CALIBRATION_DOSE_LOOKBACK
    PkHormone.TESTOSTERONE -> TESTOSTERONE_PK_DOSE_LOOKBACK
}

/**
 * Start of the dose window the fit needs; null without labs, where no window
 * matters: the solve then only tells no dose history from no labs.
 */
fun calibrationDoseWindowStartEpochMillis(
    labs: List<PkCalibrationLab>,
    hormone: PkHormone = PkHormone.ESTRADIOL,
): Long? =
    labs.minOfOrNull { it.collectedAtEpochMillis }?.minus(calibrationDoseLookback(hormone).toMillis())

/**
 * The one calibration input recipe: the rebuild worker's run solves from it,
 * and its fitId tells when the published fit can stand in for the solve. A dose
 * entry that cannot become a PK event is skipped, the same way the Home
 * projection skips it, instead of turning calibration off.
 *
 * A lab collected after [nowEpochMillis] is left out: the doses due before
 * it aren't logged yet, so the fit would read it as high and scale every
 * estimate up. Only its id stays, so its row can say why; the fit's identity
 * moves once the clock reaches it.
 */
fun buildPkCalibrationInput(
    labs: List<PkCalibrationLab>,
    entries: List<MedicationLogEntry>,
    weightKg: Double?,
    metadata: List<E2CalibrationMetadata>,
    nowEpochMillis: Long,
    /** The hormone [labs] measure; only its doses are read from [entries]. */
    hormone: PkHormone = PkHormone.ESTRADIOL,
): PkCalibrationInput {
    val (collected, future) = labs.partition { lab -> lab.collectedAtEpochMillis <= nowEpochMillis }
    val windowStart = calibrationDoseWindowStartEpochMillis(collected, hormone) ?: Long.MIN_VALUE
    // A "Remove patch" record ends either hormone's patch, as the dose reads return it.
    val allHormoneEntries = entries.filter { entry ->
        entry.category == hormone.medicationCategory() ||
            entry.applicationType == MedicationApplicationType.PATCH_OFF
    }
    // Every dose older than the window: the window reaches back to the latest
    // one, so the state reads as labs below the modeled signal, not as no dose
    // logged. The worker's run reads the window plus the latest dose, so it
    // always has this entry. A patch from before the window ends at its start
    // at the latest: no dose from before the window is read once one is logged
    // inside it, so none may deliver into it while it is the only one.
    val latestDoseEpochMillis = allHormoneEntries
        .filter { entry -> entry.applicationType != MedicationApplicationType.PATCH_OFF }
        .maxOfOrNull { entry -> entry.appliedAt.toEpochMilli() }
    val entriesStart = minOf(windowStart, latestDoseEpochMillis ?: windowStart)
    val hormoneEntries = allHormoneEntries
        .filter { it.appliedAt.toEpochMilli() >= entriesStart }
        .map { entry -> entry.endedBy(windowStart) }
    // With no lab and no dose there is nothing to place, so any origin is the
    // same fit; a fixed one keeps the input, and the stored fit, off the clock.
    val origin = (collected.map { it.collectedAtEpochMillis } +
            hormoneEntries.map { it.appliedAt.toEpochMilli() })
        .minOrNull() ?: 0L
    val anchor = Instant.ofEpochMilli(origin)
    val doseEvents = hormoneEntries.mapNotNull { entry ->
        entry.buildHormonePkDoseEvent(hormone, anchor)
    }
    return PkCalibrationInput(
        labs = collected,
        doseEvents = doseEvents,
        originEpochMillis = origin,
        // Same resolution as the Home projection: an unset Current Weight
        // falls back to the app-wide default.
        weightKg = PkMedicationSimulation.resolvedBodyWeightKg(weightKg),
        metadata = metadata,
        config = PkCalibrationConfig.forHormone(hormone),
        futureLabIds = future.mapTo(HashSet()) { lab -> lab.resultId },
        hormone = hormone,
    )
}

/** A patch put on before [epochMillis] whose own end is later, or that has none: ended then. */
private fun MedicationLogEntry.endedBy(epochMillis: Long): MedicationLogEntry {
    if (applicationType != MedicationApplicationType.PATCH_ON || appliedAt.toEpochMilli() >= epochMillis) return this
    val ownEnd = patchRemovedAt
        ?: patchWearHours?.let { hours -> appliedAt.plusMillis((hours * 3_600_000.0).toLong()) }
    return if (ownEnd != null && ownEnd.toEpochMilli() <= epochMillis) this
    else copy(patchRemovedAt = Instant.ofEpochMilli(epochMillis))
}
