package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class TestosteroneCatalogAndDoseTest {
    @Test
    fun testosteroneCatalogCoversAllApprovedRoutesAndPresets() {
        val forms = MedicationCatalog.preparationFormsFor(MedicationCategory.TESTOSTERONE)
        assertTrue(MedicinePreparationForm.INJECTION in forms)
        assertTrue(MedicinePreparationForm.GEL in forms)
        assertTrue(MedicinePreparationForm.PATCH in forms)
        assertTrue(MedicinePreparationForm.CAPSULE in forms)

        val injections = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.INJECTION,
        )
        assertEquals(
            setOf(
                MedicationKey.TESTOSTERONE_CYPIONATE,
                MedicationKey.TESTOSTERONE_ENANTHATE,
                MedicationKey.TESTOSTERONE_UNDECYLATE,
            ),
            injections.mapNotNull { it.medicationKey }.toSet(),
        )

        val gel = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.GEL,
        ).single()
        assertEquals(MedicationKey.TESTOSTERONE_GEL, gel.medicationKey)
        assertEquals(
            listOf("10", "12.5", "20.25", "23", "30"),
            gel.doseAssistPresets[MedicinePreparationType.GEL_ACTUATION]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.GelMgPerActuation>()
                .map { it.valueMg },
        )

        val capsules = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.CAPSULE,
        ).single()
        assertEquals(MedicationKey.TESTOSTERONE_UNDECYLATE, capsules.medicationKey)
        assertEquals(
            listOf("40", "112.5", "158", "198", "225", "237"),
            capsules.doseAssistPresets[MedicinePreparationType.CAPSULE]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MgAsMedicine>()
                .map { it.valueMg },
        )

        val patch = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.PATCH,
        ).single()
        assertEquals(MedicationKey.TESTOSTERONE_PATCH, patch.medicationKey)
    }

    @Test
    fun doseInstructionCalculatorMatchesT0v0RatiosAndGelActuation() {
        val now = Instant.parse("2026-12-24T00:00:00Z")
        val tc = Medicine(
            uuid = UUID.randomUUID(),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_CYPIONATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = MedicinePreparation.InjectionMultiUseVial(200.0, 10.0),
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(
                MedicationKey.TESTOSTERONE_CYPIONATE,
                MedicinePreparation.InjectionMultiUseVial(200.0, 10.0),
            ),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        assertEquals(
            100.0 * 0.6990135963743002,
            requireNotNull(DoseInstructionCalculator.perUnitEquivalentE2Mg(tc, DoseInstruction.VolumeMl(0.5))),
            1e-12,
        )

        val gelPrep = MedicinePreparation.GelActuation(20.25)
        val gel = Medicine(
            uuid = UUID.randomUUID(),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_GEL),
            category = MedicationCategory.TESTOSTERONE,
            preparation = gelPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_GEL, gelPrep),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        assertEquals(20.25, requireNotNull(DoseInstructionCalculator.perUnitAmountMg(gel, DoseInstruction.WholeUnit)), 0.0)
        assertEquals(20.25, requireNotNull(DoseInstructionCalculator.perUnitEquivalentE2Mg(gel, DoseInstruction.WholeUnit)), 0.0)
        assertTrue(MedicationApplicationType.GEL.supportsMedicationCountEditor(MedicinePreparationType.GEL_ACTUATION))
        assertTrue(DoseInstruction.WholeUnit.isCompatibleWith(MedicinePreparationType.GEL_ACTUATION))
        assertTrue(MedicationApplicationType.GEL.isCompatibleWith(MedicinePreparationType.GEL_ACTUATION))
        assertNotNull(MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_GEL, gelPrep))

        val patchOffT = Medicine(
            uuid = UUID.randomUUID(),
            selection = MedicineSelection.PatchOff,
            category = MedicationCategory.TESTOSTERONE,
            preparation = MedicinePreparation.PatchOff,
            displayName = null,
            identityKey = MedicineIdentityKey.patchOff(),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        assertNull(DoseInstructionCalculator.perUnitEquivalentE2Mg(patchOffT, DoseInstruction.Noop))
        assertEquals(0.7199880176739311, requireNotNull(DoseInstructionCalculator.e2EquivalenceRatio(MedicationKey.TESTOSTERONE_ENANTHATE)), 1e-15)
        assertEquals(0.6315305452156778, requireNotNull(DoseInstructionCalculator.e2EquivalenceRatio(MedicationKey.TESTOSTERONE_UNDECYLATE)), 1e-15)
        assertNull(DoseInstructionCalculator.e2EquivalenceRatio(MedicationKey.TESTOSTERONE_PATCH))
    }
}
