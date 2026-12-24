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
        assertEquals(
            listOf(
                MedicinePreparationForm.CAPSULE,
                MedicinePreparationForm.INJECTION,
                MedicinePreparationForm.GEL,
                MedicinePreparationForm.PATCH,
            ),
            forms,
        )

        val capsules = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.CAPSULE,
        ).single()
        assertEquals(MedicationKey.TESTOSTERONE_UNDECYLATE, capsules.medicationKey)
        assertEquals(
            listOf("40", "50", "100", "112.5", "150", "158", "198", "200", "237"),
            capsules.doseAssistPresets[MedicinePreparationType.CAPSULE]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MgAsMedicine>()
                .map { it.valueMg },
        )

        val injections = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.INJECTION,
        ).associateBy { it.medicationKey }
        assertEquals(
            setOf(
                MedicationKey.TESTOSTERONE_CYPIONATE,
                MedicationKey.TESTOSTERONE_ENANTHATE,
                MedicationKey.TESTOSTERONE_UNDECYLATE,
            ),
            injections.keys,
        )
        assertEquals(
            listOf("200"),
            injections.getValue(MedicationKey.TESTOSTERONE_CYPIONATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_SINGLE_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MgAsMedicine>()
                .map { it.valueMg },
        )
        assertEquals(
            listOf("10"),
            injections.getValue(MedicationKey.TESTOSTERONE_CYPIONATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_MULTI_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MultiUseVialVolumeMl>()
                .map { it.volumeMl },
        )
        assertEquals(
            listOf("50", "75", "100", "125", "250"),
            injections.getValue(MedicationKey.TESTOSTERONE_ENANTHATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_SINGLE_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MgAsMedicine>()
                .map { it.valueMg },
        )
        assertEquals(
            listOf("250", "500", "750", "1000"),
            injections.getValue(MedicationKey.TESTOSTERONE_UNDECYLATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_SINGLE_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MgAsMedicine>()
                .map { it.valueMg },
        )
        assertEquals(
            listOf("250"),
            injections.getValue(MedicationKey.TESTOSTERONE_UNDECYLATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_MULTI_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MultiUseVialConcentrationMgPerMl>()
                .map { it.mgPerMl },
        )

        assertEquals(
            listOf("100", "200", "250", "300"),
            injections.getValue(MedicationKey.TESTOSTERONE_CYPIONATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_MULTI_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MultiUseVialConcentrationMgPerMl>()
                .map { it.mgPerMl },
        )
        assertEquals(
            listOf("200", "250", "300"),
            injections.getValue(MedicationKey.TESTOSTERONE_ENANTHATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_MULTI_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MultiUseVialConcentrationMgPerMl>()
                .map { it.mgPerMl },
        )
        assertEquals(
            listOf("5", "10"),
            injections.getValue(MedicationKey.TESTOSTERONE_ENANTHATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_MULTI_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MultiUseVialVolumeMl>()
                .map { it.volumeMl },
        )
        assertEquals(
            listOf("4", "10"),
            injections.getValue(MedicationKey.TESTOSTERONE_UNDECYLATE)
                .doseAssistPresets[MedicinePreparationType.INJECTION_MULTI_USE_VIAL]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.MultiUseVialVolumeMl>()
                .map { it.volumeMl },
        )

        val gel = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.GEL,
        ).single()
        assertEquals(MedicationKey.TESTOSTERONE_GEL, gel.medicationKey)
        assertEquals(
            setOf(MedicinePreparationType.GEL_SACHET, MedicinePreparationType.GEL_CONTAINER),
            gel.doseAssistPresets.keys,
        )
        assertEquals(
            listOf("1", "1.62", "2"),
            gel.doseAssistPresets[MedicinePreparationType.GEL_SACHET]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.GelPercent>()
                .map { it.percent },
        )
        assertEquals(
            listOf("1.25", "2.5", "5"),
            gel.doseAssistPresets[MedicinePreparationType.GEL_SACHET]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.GelWeightGrams>()
                .map { it.weightGrams },
        )
        assertEquals(
            listOf("60", "75", "85.5", "88"),
            gel.doseAssistPresets[MedicinePreparationType.GEL_CONTAINER]
                .orEmpty()
                .filterIsInstance<MedicationDoseAssistPreset.GelContainerSizeGrams>()
                .map { it.weightGrams },
        )

        val patch = MedicationCatalog.entriesForForm(
            MedicationCategory.TESTOSTERONE,
            MedicinePreparationForm.PATCH,
        ).single()
        assertEquals(MedicationKey.TESTOSTERONE_PATCH, patch.medicationKey)
        val patchPresets = patch.doseAssistPresets[MedicinePreparationType.PATCH].orEmpty()
        assertTrue(patchPresets.none { it is MedicationDoseAssistPreset.PatchTotalMg })
        assertEquals(
            listOf("2500"),
            patchPresets
                .filterIsInstance<MedicationDoseAssistPreset.PatchReleaseRateMcgPerDay>()
                .map { it.valueMcgPerDay },
        )
    }

    @Test
    fun doseInstructionCalculatorMatchesT0v0Ratios() {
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

        val gelPrep = MedicinePreparation.GelSachet(concentrationPercent = 1.0, sachetWeightGrams = 2.5)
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
        assertEquals(25.0, requireNotNull(DoseInstructionCalculator.perUnitAmountMg(gel, DoseInstruction.WholeUnit)), 1e-9)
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
