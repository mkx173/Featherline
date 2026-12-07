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
 * Hours from the days typed in the wear-time field ("3.5" or "3,5"); null when they are not a wear
 * time: blank, not a number, not positive, or too many to count in hours.
 */
fun patchWearHoursFromDaysText(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()
        ?.times(24.0)
        ?.takeIf { hours -> hours.isFinite() && hours > 0.0 }

/**
 * The wear-time field as a sheet holds it: the days as typed. Filled in from stored hours
 * ([of]), it saves those hours themselves while the text still reads as filled in, because the
 * field shows two decimals of a value that may have more.
 */
data class PatchWearDraft(val daysText: String = "", val filledFrom: Double? = null) {
    /** Hours to save: null for until removed, and for text Save refuses (see [isValid]). */
    val hours: Double?
        get() = filledFrom?.takeIf { patchWearDaysText(it) == daysText } ?: patchWearHoursFromDaysText(daysText)

    /** Blank (until removed) or a wear time; anything else was typed wrong. */
    val isValid: Boolean
        get() = daysText.isBlank() || hours != null

    fun typed(text: String): PatchWearDraft = copy(daysText = text)

    companion object {
        fun of(hours: Double?): PatchWearDraft = PatchWearDraft(hours?.let(::patchWearDaysText).orEmpty(), hours)
    }
}

/** [hours] as days for the field: "3.5", "7", "3.33". */
fun patchWearDaysText(hours: Double): String =
    java.math.BigDecimal.valueOf(hours / 24.0)
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
