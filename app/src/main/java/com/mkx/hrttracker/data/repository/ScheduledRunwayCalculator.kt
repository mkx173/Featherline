package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSignature
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.toStorageValue
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.medication.statusOf
import com.mkx.hrttracker.model.medication.DoseRecordIndex
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

object ScheduledRunwayCalculator {
    internal const val HORIZON_DAYS = 365L

    fun computeScheduledRunway(
        medicine: Medicine,
        activeGroups: List<MedicationGroup>,
        logEntries: List<MedicationLogEntry>,
        now: Instant,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): RunwayProjection {
        if (!medicine.stock.trackingEnabled) return RunwayProjection.NoSchedule

        val nowLocal = now.atZone(zoneId).toLocalDateTime()
        val today = nowLocal.toLocalDate()
        val doses = enumerateUnfulfilledOccurrencesForMedicine(
            medicine = medicine,
            activeGroups = activeGroups,
            logEntries = logEntries,
            nowLocal = nowLocal,
            horizonEnd = today.plusDays(HORIZON_DAYS),
            zoneId = zoneId,
        )
        if (doses.isEmpty()) return RunwayProjection.NoSchedule

        var stock = initialSimulatedStock(medicine)
        var lastFulfillable: LocalDate? = null
        for (dose in doses) {
            val next = stock.applyDose(dose.perDose)
            if (next == null) {
                val last = lastFulfillable
                    ?: return RunwayProjection.Days(days = 0, lastFulfillable = today)
                return RunwayProjection.Days(
                    days = ChronoUnit.DAYS.between(today, last).toInt().coerceAtLeast(0),
                    lastFulfillable = last,
                )
            }
            stock = next
            lastFulfillable = dose.scheduledFor.toLocalDate()
        }

        return RunwayProjection.BeyondHorizon
    }

    internal fun enumerateUnfulfilledOccurrencesForMedicine(
        medicine: Medicine,
        activeGroups: List<MedicationGroup>,
        logEntries: List<MedicationLogEntry>,
        nowLocal: LocalDateTime,
        horizonEnd: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<MedicineDoseOccurrence> {
        if (!medicine.stock.trackingEnabled) return emptyList()

        val doses = mutableListOf<MedicineDoseOccurrence>()
        val recordIndex = DoseRecordIndex(logEntries)
        for (group in activeGroups) {
            val timeline = group.timeline
            if (!timeline.asksForAny { medication -> medication.medicineUuid == medicine.uuid }) continue

            // From the start of today: a scheduled dose is owed for the whole
            // day it falls on, so today's doses keep counting as demand
            // even after their time of day passes. Dropping them at the exact
            // `now` instant made runway jump up the moment a slot went by
            // unlogged; a date boundary keeps it stable through the day.
            val plannedDoses = timeline.dosesBetween(
                from = nowLocal.toLocalDate().atStartOfDay(),
                until = horizonEnd.plusDays(1).atStartOfDay(),
            )
            // A plan's doses share their medications, so each list is read once.
            var medications: List<MedicationGroupMedication>? = null
            var required = emptyMap<MedicationSignature, DoseRequirement>()
            for (plannedDose in plannedDoses) {
                if (plannedDose.medications !== medications) {
                    medications = plannedDose.medications
                    required = requiredDosesBySignature(medicine = medicine, medications = medications)
                }
                if (required.isEmpty()) continue
                // A late record's stock is already deducted, so it covers its slot's
                // demand even though it doesn't count as on time.
                val missingCounts = timeline.statusOf(plannedDose, recordIndex.near(plannedDose), zoneId).missing

                required.forEach { (signature, requirement) ->
                    val remaining = missingCounts[signature] ?: 0
                    if (remaining > 0) {
                        doses += MedicineDoseOccurrence(
                            scheduledFor = plannedDose.scheduledFor,
                            groupCreatedAt = group.createdAt,
                            groupUuid = group.uuid,
                            scheduleTimeUuid = plannedDose.scheduleTimeUuid,
                            signatureKey = signature.toStorageValue(),
                            perDose = requirement.perAdministration * remaining.toDouble(),
                        )
                    }
                }
            }
        }

        return doses.sortedWith(
            compareBy<MedicineDoseOccurrence> { dose -> dose.scheduledFor }
                .thenBy { dose -> dose.groupCreatedAt }
                .thenBy { dose -> dose.groupUuid.toString() }
                .thenBy { dose -> dose.scheduleTimeUuid.toString() }
                .thenBy { dose -> dose.signatureKey }
        )
    }

    /** The largest dose the plans ask for from the start of [nowLocal]'s day on, pending changes' too. */
    internal fun maxPerAdministration(
        medicine: Medicine,
        activeGroups: List<MedicationGroup>,
        nowLocal: LocalDateTime,
    ): Double {
        return activeGroups
            .asSequence()
            .flatMap { group -> group.timeline.revisionsFrom(nowLocal.toLocalDate().atStartOfDay()) }
            .flatMap { revision ->
                requiredDosesBySignature(medicine = medicine, medications = revision.medications)
                    .asSequence()
                    .map { (_, requirement) ->
                        requirement.perAdministration * requirement.requiredCount.toDouble()
                    }
            }
            .maxOrNull()
            ?: 0.0
    }

    private fun requiredDosesBySignature(
        medicine: Medicine,
        medications: List<MedicationGroupMedication>,
    ): Map<MedicationSignature, DoseRequirement> {
        return medications
            .asSequence()
            .filter { slot -> slot.medicineUuid == medicine.uuid }
            .mapNotNull { slot ->
                val perAdministration = resolvePerAdministrationMagnitude(
                    preparation = medicine.preparation,
                    doseInstruction = slot.doseInstruction,
                ) ?: return@mapNotNull null
                MedicationSignature.fromGroupMedication(slot) to DoseRequirement(
                    requiredCount = slot.count,
                    perAdministration = perAdministration,
                )
            }
            .groupBy({ (signature, _) -> signature }, { (_, requirement) -> requirement })
            .mapValues { (_, requirements) ->
                DoseRequirement(
                    requiredCount = requirements.sumOf { requirement -> requirement.requiredCount },
                    perAdministration = requirements.first().perAdministration,
                )
            }
    }

    private data class DoseRequirement(
        val requiredCount: Int,
        val perAdministration: Double,
    )
}

internal data class MedicineDoseOccurrence(
    val scheduledFor: LocalDateTime,
    val groupCreatedAt: Instant,
    val groupUuid: UUID,
    val scheduleTimeUuid: UUID?,
    val signatureKey: String,
    val perDose: Double,
)

internal fun initialSimulatedStock(medicine: Medicine): SimulatedStock {
    if (!medicine.stock.trackingEnabled) {
        return SimulatedStock(
            open = 0.0,
            sealed = 0.0,
            containerCapacity = 0.0,
            isContainer = false
        )
    }

    val units = medicine.stock.unitsRemaining ?: 0.0
    return when (medicine.preparation.type) {
        MedicinePreparationType.INJECTION_MULTI_USE_VIAL,
        MedicinePreparationType.GEL_CONTAINER -> SimulatedStock(
            open = medicine.stock.openContainerAmount ?: 0.0,
            sealed = units,
            containerCapacity = medicine.preparation.containerCapacity(),
            isContainer = true,
        )

        else -> SimulatedStock(
            open = units,
            sealed = 0.0,
            containerCapacity = 0.0,
            isContainer = false,
        )
    }
}

internal fun resolvePerAdministrationMagnitude(
    preparation: MedicinePreparation,
    doseInstruction: DoseInstruction,
): Double? {
    return when (doseInstruction) {
        is DoseInstruction.TabletFraction -> {
            if (preparation is MedicinePreparation.Pill) {
                doseInstruction.numerator.toDouble() / doseInstruction.denominator.toDouble()
            } else {
                null
            }
        }

        DoseInstruction.WholeUnit -> when (preparation) {
            is MedicinePreparation.Capsule,
            is MedicinePreparation.InjectionSingleUseVial,
            is MedicinePreparation.GelSachet,
            is MedicinePreparation.Patch -> 1.0

            else -> null
        }

        is DoseInstruction.VolumeMl -> {
            if (preparation is MedicinePreparation.InjectionMultiUseVial) doseInstruction.valueMl else null
        }

        is DoseInstruction.WeightGrams -> {
            if (preparation is MedicinePreparation.GelContainer) doseInstruction.valueGrams else null
        }

        DoseInstruction.Noop -> null
    }
}

private fun MedicinePreparation.containerCapacity(): Double {
    return when (this) {
        is MedicinePreparation.InjectionMultiUseVial -> vialVolumeMl
        is MedicinePreparation.GelContainer -> containerWeightGrams
        else -> 0.0
    }
}
