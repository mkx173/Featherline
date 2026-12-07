package com.mkx.hrttracker.model.medication

// The wear times offered as chips: every other day, twice a week, once a week.
val PATCH_WEAR_SUGGESTED_HOURS: List<Double> = listOf(48.0, 84.0, 168.0)

/** The wear time of [group]'s item that a record of this dose is logged for, if any. */
fun MedicationGroup.patchWearHoursFor(
    medicineUuid: java.util.UUID?,
    applicationType: MedicationApplicationType,
    doseInstruction: DoseInstruction,
): Double? {
    val signature = MedicationSignature.fromValues(medicineUuid, applicationType, doseInstruction)
    return medications
        .firstOrNull { medication -> MedicationSignature.fromGroupMedication(medication) == signature }
        ?.patchWearHours
}

/**
 * Hours from the days typed in the wear-time field ("3.5" or "3,5"). Blank, or not a positive
 * number, is no wear time: the patch stays on until a removal.
 */
fun patchWearHoursFromDaysText(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()
        ?.takeIf { days -> days.isFinite() && days > 0.0 }
        ?.times(24.0)

/** [hours] as days for the field: "3.5", "7", "3.33". */
fun patchWearDaysText(hours: Double): String =
    java.math.BigDecimal.valueOf(hours / 24.0)
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
