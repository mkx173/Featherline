package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection

enum class ExternalTrackerSourceApp(val storageValue: String) {
    TRANSMTF("transmtf"),
    OYAMA("oyama"),
    KIRA("kira"),
    NOMTF("nomtf"),
    TRANSMTF_COMPATIBLE("transmtf-compatible");

    companion object {
        val storageValues: Set<String> = entries.map { source -> source.storageValue }.toSet()
    }
}

data class ExternalImportProvenance(
    val sourceApp: ExternalTrackerSourceApp,
    val externalId: String,
)

data class ExternalImportPanelProvenance(
    val sourceApp: ExternalTrackerSourceApp,
    val panelKey: Long,
)

sealed interface ExternalImportCandidate {
    data class MedicationDose(
        val provenance: ExternalImportProvenance,
        val appliedAtEpochMillis: Long,
        // The zone the file gives the row; null when it gives none.
        val appliedAtTimeZoneId: String? = null,
        val category: MedicationCategory,
        val applicationType: MedicationApplicationType,
        val doseInstruction: DoseInstruction,
        val medicineIdentity: ImportedMedicineIdentity?,
        val equivalentE2Mg: Double?,
        // PATCH_ON only: hours the patch stays on (hrt.mahiro.uk's extras.patchWearH).
        val patchWearHours: Double? = null,
        // PATCH_ON only: the time of the source's removal row paired with this patch.
        val patchRemovedAtEpochMillis: Long? = null,
        // INJECTION only: null/false = IM, true = SC.
        val isSubcutaneous: Boolean? = null,
    ) : ExternalImportCandidate

    data class LabResult(
        val provenance: ExternalImportProvenance,
        val panelProvenance: ExternalImportPanelProvenance,
        val collectedAtEpochMillis: Long,
        // The zone the file gives the row; null when it gives none.
        val collectedAtTimeZoneId: String? = null,
        val analyteKey: BloodAnalyteKey,
        val unitKey: BloodUnitKey,
        val value: Double,
    ) : ExternalImportCandidate
}

data class ImportedMedicineIdentity(
    val identityKey: String,
    val displayName: String,
    val category: MedicationCategory,
    val selection: MedicineSelection,
    val preparation: MedicinePreparation,
    val applicationType: MedicationApplicationType,
    val doseInstruction: DoseInstruction,
)

data class ExternalImportParseResult(
    val sourceApp: ExternalTrackerSourceApp,
    val exportVersion: String?,
    val exportedAt: String?,
    val medicationDoses: List<ExternalImportCandidate.MedicationDose>,
    val labResults: List<ExternalImportCandidate.LabResult>,
    val warnings: List<ExternalImportWarning>,
    // Removal rows that became a patch's removal time: rows of theirs imported before as
    // "Remove patch" records are deleted.
    val pairedPatchRemovalExternalIds: Set<String> = emptySet(),
    // Every removal row, paired or not: a dose imported before under one of these ids was edited
    // into the removal in the source, and is deleted.
    val patchRemovalExternalIds: Set<String> = emptySet(),
    // Tests a lab row of the file no longer holds: results of theirs imported before are deleted.
    val droppedLabExternalIds: Set<String> = emptySet(),
)

data class ExternalImportPreview(
    val parseResult: ExternalImportParseResult,
    val sourceAppLabel: String,
    val medicationRowsToCreate: Int,
    val medicationRowsToUpdate: Int,
    val medicationRowsUnchanged: Int,
    // "Remove patch" records imported before whose removal is now a patch's removal time, and doses
    // imported before that are now a removal.
    val medicationRowsToRemove: Int = 0,
    val labRowsToCreate: Int,
    val labRowsToUpdate: Int,
    val labRowsUnchanged: Int,
    // Results imported before of tests their record no longer holds, and results added in the
    // app of an analyte the file has for their panel.
    val labRowsToRemove: Int = 0,
    val importedMedicinesToCreate: List<ImportedMedicineIdentity>,
    val importedMedicinesToReuse: List<ImportedMedicineIdentity>,
    val warnings: List<ExternalImportWarning>,
    val overlap: ExternalImportOverlap? = null,
    // New rows of a Kira file whose ids are those of records in the app.
    val rowsAlreadyInApp: Int = 0,
)

/**
 * New rows of the file whose ids were already imported from [sourceAppLabel]. Kira HRT Tracker and
 * Oyama Tracker read each other's files and keep the ids, so one record can come in from both.
 */
data class ExternalImportOverlap(
    val sourceAppLabel: String,
    val rows: Int,
)

data class ExternalImportCommitResult(
    val sourceAppLabel: String,
    val medicationRowsCreated: Int,
    val medicationRowsUpdated: Int,
    val medicationRowsUnchanged: Int,
    val medicationRowsRemoved: Int = 0,
    val labRowsCreated: Int,
    val labRowsUpdated: Int,
    val labRowsUnchanged: Int,
    val labRowsRemoved: Int = 0,
    val importedMedicinesCreated: Int,
    val importedMedicinesReused: Int,
    val warnings: List<ExternalImportWarning>,
)

data class ExternalImportWarning(
    val reason: ExternalImportWarningReason,
    val externalId: String?,
    val rowIndex: Int?,
    val message: String,
    val messageKey: ExternalImportWarningMessageKey? = null,
)

enum class ExternalImportWarningReason {
    MISSING_EXTERNAL_ID,
    DUPLICATE_EXTERNAL_ID,
    MALFORMED_ROW,
    UNSUPPORTED_COMPOUND,
    UNSUPPORTED_CATEGORY,
    UNSUPPORTED_ROUTE,
    AMBIGUOUS_LAB_UNIT,
    UNSUPPORTED_LAB_TEST,
    SOURCE_FALLBACK,
    GEL_APPLICATION_SITE_IGNORED,
}

enum class ExternalImportWarningMessageKey {
    SOURCE_FALLBACK,
    MEDICATION_NON_OBJECT_ROW,
    MEDICATION_MISSING_ID,
    MEDICATION_DUPLICATE_ID,
    MEDICATION_INVALID_TIME,
    MEDICATION_UNSUPPORTED_ROUTE,
    MEDICATION_INVALID_DOSE,
    UNSUPPORTED_ANTIANDROGEN,
    ESTROGEN_UNSUPPORTED_COMPOUND,
    UNSUPPORTED_MEDICATION,
    TESTOSTERONE_MEDICATION_ROW,
    NOMTF_RECORD_ONLY_UNSUPPORTED,
    NOMTF_CATEGORY_UNSUPPORTED,
    ANTIANDROGEN_UNSUPPORTED_ROUTE,
    ANTIANDROGEN_INVALID_DOSE,
    ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
    ESTROGEN_INVALID_DOSE,
    PATCH_REMOVAL_UNPAIRED,
    LAB_NON_OBJECT_ROW,
    LAB_MISSING_ID,
    LAB_DUPLICATE_ID,
    LAB_MALFORMED,
    LAB_AMBIGUOUS_ANALYTE_UNIT,
    LAB_UNSUPPORTED_TEST,
    GEL_APPLICATION_SITE_IGNORED,
}

class ExternalImportFatalException(message: String) : IllegalArgumentException(message)

/**
 * A warning represents a skipped row unless it is the informational source-fallback
 * notice. Classify on [ExternalImportWarning.reason] (always set), never messageKey
 * (nullable), so the count badge and the dialog list can never disagree.
 */
internal fun ExternalImportWarning.isSkip(): Boolean =
    reason != ExternalImportWarningReason.SOURCE_FALLBACK &&
        reason != ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED

internal fun List<ExternalImportWarning>.skippedRows(): List<ExternalImportWarning> =
    filter { it.isSkip() }
