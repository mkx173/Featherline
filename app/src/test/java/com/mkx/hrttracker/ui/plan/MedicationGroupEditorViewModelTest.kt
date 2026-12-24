package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.ui.medication.DoseInstructionDraftUiState
import com.mkx.hrttracker.ui.medication.defaultMedicineDraft
import org.junit.Assert.assertEquals
import org.junit.Test

class MedicationGroupEditorViewModelTest {
    @Test
    fun resolvedApplicationType_usesDoseDraftPreparationForNullMedicinePatchOff() {
        val medication = MedicationGroupMedicationEditorUiState(
            resolvedMedicine = null,
            medicineDraft = defaultMedicineDraft(
                applicationType = MedicationApplicationType.PATCH_OFF,
            ),
            doseInstructionDraft = DoseInstructionDraftUiState(
                applicationType = MedicationApplicationType.PATCH_OFF,
                preparationType = MedicinePreparationType.PATCH_OFF,
            ),
        )

        assertEquals(
            MedicationApplicationType.PATCH_OFF,
            medication.resolvedApplicationType(),
        )
    }

    @Test
    fun gelSachetItem_toEditorUiStatePreservesCountAboveOne() {
        val prep = com.mkx.hrttracker.model.medication.MedicinePreparation.GelSachet(
            concentrationPercent = 1.0,
            sachetWeightGrams = 2.5,
        )
        val medicine = com.mkx.hrttracker.model.medication.Medicine(
            uuid = java.util.UUID.fromString("00000000-0000-4000-8000-00000000e101"),
            selection = com.mkx.hrttracker.model.medication.MedicineSelection.Catalog(
                com.mkx.hrttracker.model.medication.MedicationKey.TESTOSTERONE_GEL,
            ),
            category = com.mkx.hrttracker.model.medication.MedicationCategory.TESTOSTERONE,
            preparation = prep,
            displayName = null,
            identityKey = com.mkx.hrttracker.model.medication.MedicineIdentityKey.catalog(
                com.mkx.hrttracker.model.medication.MedicationKey.TESTOSTERONE_GEL,
                prep,
            ),
            createdAt = java.time.Instant.EPOCH,
            updatedAt = java.time.Instant.EPOCH,
            archivedAt = null,
            stock = com.mkx.hrttracker.model.medication.MedicineStock(),
        )
        val item = MedicationGroupMedicationItemUiState(
            resolvedMedicine = medicine,
            doseInstructionDraft = DoseInstructionDraftUiState(
                applicationType = MedicationApplicationType.GEL,
                preparationType = MedicinePreparationType.GEL_SACHET,
            ),
            applicationType = MedicationApplicationType.GEL,
            doseInstruction = com.mkx.hrttracker.model.medication.DoseInstruction.WholeUnit,
            count = 3,
        )

        val editor = item.toEditorUiState()
        assertEquals("3", editor.countText)
        assertEquals(3, editor.count)
    }

    @Test
    fun toEditedDraft_detectsChangesOnlyInSubcutaneousOrFastedFlags() {
        val baseItem = MedicationGroupMedicationItemUiState(
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = com.mkx.hrttracker.model.medication.DoseInstruction.VolumeMl(0.5),
            count = 1,
            isSubcutaneous = false,
            isOralFasted = null,
        )
        val baseState = MedicationGroupEditorUiState(medications = listOf(baseItem))
        val scChangedState = MedicationGroupEditorUiState(
            medications = listOf(baseItem.copy(isSubcutaneous = true)),
        )
        val fastedChangedState = MedicationGroupEditorUiState(
            medications = listOf(baseItem.copy(isOralFasted = true)),
        )

        org.junit.Assert.assertNotEquals(baseState.toEditedDraft(), scChangedState.toEditedDraft())
        org.junit.Assert.assertNotEquals(baseState.toEditedDraft(), fastedChangedState.toEditedDraft())
    }
}
