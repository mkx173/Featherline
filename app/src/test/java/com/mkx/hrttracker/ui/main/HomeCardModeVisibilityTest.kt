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
    fun visibleHomeCards_hidesAntiandrogenInMasculinizingMode() {
        val aaCard = MainAntiandrogenCardUiState(
            id = "aa",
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
            MainMedicationCategorySection(
                category = MedicationCategory.ANTIANDROGEN,
                cards = listOf(aaCard),
            ),
        )
        val layout = HomeCardLayout()
        val mascState = MainUiState(hrtMode = HrtMode.MASCULINIZING, antiandrogenGroupSections = sections)
        val femState = MainUiState(hrtMode = HrtMode.FEMINIZING, antiandrogenGroupSections = sections)

        assertFalse(HomeCardType.ANTIANDROGEN in visibleHomeCards(layout, mascState))
        assertTrue(HomeCardType.ANTIANDROGEN in visibleHomeCards(layout, femState))
    }

    @Test
    fun homeCardLayoutDialogHelpers_hideAntiandrogenPreserveOnConfirmAndUseTestosteroneLabels() {
        val original = HomeCardLayout(
            order = listOf(
                HomeCardType.LOW_STOCK,
                HomeCardType.E2_HERO,
                HomeCardType.E2_CHART,
                HomeCardType.ANTIANDROGEN,
                HomeCardType.PATCH,
                HomeCardType.TIMELINE,
            ),
            hidden = setOf(HomeCardType.ANTIANDROGEN),
        )

        val visibleMasc = visibleDialogCardOrder(original, HrtMode.MASCULINIZING)
        assertFalse(HomeCardType.ANTIANDROGEN in visibleMasc)

        val (mergedOrder, mergedHidden) = mergeDialogCardLayout(
            original = original,
            visibleOrder = visibleMasc.reversed(),
            visibleHidden = setOf(HomeCardType.TIMELINE),
            hrtMode = HrtMode.MASCULINIZING,
        )
        assertTrue(HomeCardType.ANTIANDROGEN in mergedOrder)
        assertTrue(HomeCardType.ANTIANDROGEN in mergedHidden)
        assertTrue(HomeCardType.TIMELINE in mergedHidden)

        assertEquals(R.string.home_card_name_t_hero, homeCardNameRes(HomeCardType.E2_HERO, HrtMode.MASCULINIZING))
        assertEquals(R.string.home_card_name_t_chart, homeCardNameRes(HomeCardType.E2_CHART, HrtMode.MASCULINIZING))
        assertEquals(R.string.home_card_name_e2_hero, homeCardNameRes(HomeCardType.E2_HERO, HrtMode.FEMINIZING))
        assertEquals(R.string.home_card_name_e2_chart, homeCardNameRes(HomeCardType.E2_CHART, HrtMode.FEMINIZING))
    }
}
