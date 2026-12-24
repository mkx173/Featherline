package com.mkx.hrttracker.model.medication

// The longest wear time the picker offers, and what its switch turns on with before one is picked:
// twice a week.
const val PATCH_WEAR_MAX_HOURS: Int = 240
const val PATCH_WEAR_DEFAULT_HOURS: Double = 84.0

/** The item of [group] matching this dose's signature, if any. */
fun MedicationGroup.matchingMedicationFor(
    medicineUuid: java.util.UUID?,
    applicationType: MedicationApplicationType,
    doseInstruction: DoseInstruction,
): MedicationGroupMedication? {
    val signature = MedicationSignature.fromValues(medicineUuid, applicationType, doseInstruction)
    return medications
        .firstOrNull { medication -> MedicationSignature.fromGroupMedication(medication) == signature }
}

/** The wear time of [group]'s item that a record of this dose is logged for, if any. */
fun MedicationGroup.patchWearHoursFor(
    medicineUuid: java.util.UUID?,
    applicationType: MedicationApplicationType,
    doseInstruction: DoseInstruction,
): Double? = matchingMedicationFor(medicineUuid, applicationType, doseInstruction)?.patchWearHours

/**
 * A patch's wear time as a sheet holds it: the switch, and the time picked, kept while the switch
 * is off so turning it back on brings that time back.
 */
data class PatchWearDraft(val isOn: Boolean = false, val pickedHours: Double = PATCH_WEAR_DEFAULT_HOURS) {
    /** Hours to save: null for until removed. */
    val hours: Double?
        get() = pickedHours.takeIf { isOn }

    fun switched(on: Boolean): PatchWearDraft = copy(isOn = on)

    fun picked(hours: Double): PatchWearDraft = PatchWearDraft(isOn = true, pickedHours = hours)

    companion object {
        fun of(hours: Double?): PatchWearDraft = PatchWearDraft(hours != null, hours ?: PATCH_WEAR_DEFAULT_HOURS)
    }
}

/**
 * [hours] as whole days and hours, rounded to the hour. A stored time off the picker's range (an
 * import, a time typed before the picker) shows as it is; [patchWearPickerDaysAndHours] fits it.
 */
fun patchWearDaysAndHours(hours: Double): Pair<Int, Int> {
    val total = Math.round(hours).coerceAtLeast(0L)
    return (total / 24).toInt() to (total % 24).toInt()
}

/** The picker's wheels for [hours]: at least an hour, at most [PATCH_WEAR_MAX_HOURS]. */
fun patchWearPickerDaysAndHours(hours: Double): Pair<Int, Int> =
    patchWearDaysAndHours(hours.coerceIn(1.0, PATCH_WEAR_MAX_HOURS.toDouble()))
