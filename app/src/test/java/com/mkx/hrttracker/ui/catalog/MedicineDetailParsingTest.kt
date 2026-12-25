package com.mkx.hrttracker.ui.catalog

import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.ui.medication.PatchSpecKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MedicineDetailParsingTest {

    @Test
    fun toPositiveDoubleOrThrow_acceptsDotAndCommaDecimalSeparators() {
        assertEquals(1.5, "1.5".toPositiveDoubleOrThrow(), 0.0)
        assertEquals(1.5, "1,5".toPositiveDoubleOrThrow(), 0.0)
    }

    @Test
    fun toPositiveDoubleOrThrow_rejectsNonPositiveValues() {
        assertThrows(IllegalArgumentException::class.java) {
            "0".toPositiveDoubleOrThrow()
        }
        assertThrows(IllegalArgumentException::class.java) {
            "-1,5".toPositiveDoubleOrThrow()
        }
    }

    // An import can bring a testosterone patch with only a total: the sheet must show that
    // total, not an empty release rate that blocks saving.
    @Test
    fun testosteronePatchKeepsTheSpecificationItWasLoadedWith() {
        val total = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.TotalMg(12.0))
        val totalDraft = total.toPreparationDraft(category = MedicationCategory.TESTOSTERONE)
        assertEquals(PatchSpecKind.TOTAL_MG, totalDraft.patchSpecKind)
        assertEquals("12", totalDraft.patchTotalMg)
        assertEquals(total, totalDraft.toPreparationOrNull())

        val rate = MedicinePreparation.Patch(
            MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(2500.0),
        )
        val rateDraft = rate.toPreparationDraft(category = MedicationCategory.TESTOSTERONE)
        assertEquals(PatchSpecKind.RELEASE_RATE, rateDraft.patchSpecKind)
        assertEquals("2.5", rateDraft.patchReleaseRateMcgPerDay)
        assertEquals(rate, rateDraft.toPreparationOrNull())
    }
}
