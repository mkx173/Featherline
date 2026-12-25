package com.mkx.hrttracker.ui.main

import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.home.HomeCardType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.HrtMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class HomeCardModeVisibilityTest {
    @Test
    fun antiandrogenCard_showsOnlyGnrhAgonistsInMasculinizingMode() {
        assertEquals(
            listOf(MedicationCategory.GNRH_AGONIST),
            homeAntiandrogenCardCategories(HrtMode.MASCULINIZING),
        )
        assertEquals(
            listOf(MedicationCategory.ANTIANDROGEN, MedicationCategory.SERM, MedicationCategory.GNRH_AGONIST),
            homeAntiandrogenCardCategories(HrtMode.FEMINIZING),
        )

        val gnrhCard = MainAntiandrogenCardUiState(
            id = "gnrh",
            groupUuid = UUID.randomUUID(),
            groupName = "Blockers",
            groupColorKey = MedicationGroupColorKey.ROSE,
            medication = testMedicationGroupMedication(medicine = testMedicine(key = MedicationKey.SPIRONOLACTONE)),
            lastDose = null,
            lastDoseAt = null,
            isManualRow = false,
            nextDoseAt = null,
            isNextDosePastDue = false,
        )
        val sections = listOf(
            MainMedicationCategorySection(category = MedicationCategory.GNRH_AGONIST, cards = listOf(gnrhCard)),
        )
        val mascState = MainUiState(hrtMode = HrtMode.MASCULINIZING, antiandrogenGroupSections = sections)
        assertTrue(HomeCardType.ANTIANDROGEN in visibleHomeCards(HomeCardLayout(), mascState))
        assertFalse(
            HomeCardType.ANTIANDROGEN in visibleHomeCards(HomeCardLayout(), MainUiState(hrtMode = HrtMode.MASCULINIZING)),
        )
    }

    @Test
    fun homeCardNames_followTheMode() {
        assertEquals(R.string.home_card_name_t_hero, homeCardNameRes(HomeCardType.E2_HERO, HrtMode.MASCULINIZING))
        assertEquals(R.string.home_card_name_t_chart, homeCardNameRes(HomeCardType.E2_CHART, HrtMode.MASCULINIZING))
        assertEquals(
            R.string.medication_category_gnrh_agonist,
            homeCardNameRes(HomeCardType.ANTIANDROGEN, HrtMode.MASCULINIZING),
        )
        assertEquals(R.string.home_card_name_e2_hero, homeCardNameRes(HomeCardType.E2_HERO, HrtMode.FEMINIZING))
        assertEquals(R.string.home_card_name_e2_chart, homeCardNameRes(HomeCardType.E2_CHART, HrtMode.FEMINIZING))
        assertEquals(
            R.string.home_card_name_antiandrogen,
            homeCardNameRes(HomeCardType.ANTIANDROGEN, HrtMode.FEMINIZING),
        )
    }
}
