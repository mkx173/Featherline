package com.mkx.hrttracker.model.medication

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

data class MedicationLogEntry(
    val uuid: UUID,
    val medicine: Medicine?,
    val category: MedicationCategory,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
    val equivalentE2Mg: Double?,
    val sourceGroupUuid: UUID?,
    val appliedAt: Instant,
    val appliedAtTimeZoneId: String = ZoneId.systemDefault().id,
    val scheduledFor: LocalDateTime? = null,
    val count: Int = 1,
    val scheduleTimeUuid: UUID? = null,
    val doseAmountDelta: Double? = null,
    // Hours a PATCH_ON is planned to stay on; null = until it is removed.
    val patchWearHours: Double? = null,
    val importSourceApp: String? = null,
    val importExternalId: String? = null,
    // PATCH_ON only: when the patch was taken off by hand. It ends then, in place of its wear
    // time and whatever PATCH_OFF is recorded (see patchEnd).
    val patchRemovedAt: Instant? = null,
    // INJECTION only: null/false = intramuscular, true = subcutaneous.
    val isSubcutaneous: Boolean? = null,
    // An imported PATCH_ON only: whether its end is the file's or was set in the app; null = not known.
    val patchEndImported: Boolean? = null,
) {
    init {
        require(count > 0) { "Medication log count must be at least 1." }
        require(medicine != null || applicationType == MedicationApplicationType.PATCH_OFF) {
            "Only a PATCH_OFF log may omit its medicine."
        }
        require(applicationType.isCompatibleWith(medicine?.preparation?.type)) {
            "applicationType=$applicationType is not compatible with preparation=${medicine?.preparation?.type}"
        }
        require(doseInstruction.isCompatibleWith(medicine?.preparation?.type)) {
            "doseInstruction=${doseInstruction.kind} is not compatible with preparation=${medicine?.preparation?.type}"
        }
        requireValidPatchWearHours(applicationType, patchWearHours)
        require(isValidPatchRemoval(applicationType, appliedAt, patchRemovedAt)) {
            "patchRemovedAt=$patchRemovedAt is not valid for applicationType=$applicationType at $appliedAt"
        }
    }

    val medicineUuid: UUID?
        get() = medicine?.uuid
}

/** Hours a patch may be planned to stay on: a positive, finite value on a PATCH_ON only. */
fun isValidPatchWearHours(applicationType: MedicationApplicationType, patchWearHours: Double?): Boolean =
    patchWearHours == null ||
        (applicationType == MedicationApplicationType.PATCH_ON && patchWearHours.isFinite() && patchWearHours > 0.0)

internal fun requireValidPatchWearHours(applicationType: MedicationApplicationType, patchWearHours: Double?) {
    require(isValidPatchWearHours(applicationType, patchWearHours)) {
        "patchWearHours=$patchWearHours is not valid for applicationType=$applicationType"
    }
}

/** A patch's own removal time: on a PATCH_ON only, no earlier than it went on. */
fun isValidPatchRemoval(
    applicationType: MedicationApplicationType,
    appliedAt: Instant,
    patchRemovedAt: Instant?,
): Boolean = patchRemovedAt == null ||
    (applicationType == MedicationApplicationType.PATCH_ON && !patchRemovedAt.isBefore(appliedAt))
