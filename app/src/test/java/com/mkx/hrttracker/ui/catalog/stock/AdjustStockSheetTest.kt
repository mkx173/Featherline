package com.mkx.hrttracker.ui.catalog.stock

import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.RunwayProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AdjustStockSheetTest {

    @Test
    fun parseAdjustStockCountAcceptsDotAndCommaDecimalsForTablets() {
        assertEquals(1.5, requireNotNull(parseAdjustStockCount("1.5", allowDecimal = true)), 0.0)
        assertEquals(1.5, requireNotNull(parseAdjustStockCount("1,5", allowDecimal = true)), 0.0)
    }

    @Test
    fun parseAdjustStockCountRejectsDecimalSeparatorsWhenDecimalsAreDisabled() {
        assertNull(parseAdjustStockCount("1.5", allowDecimal = false))
        assertNull(parseAdjustStockCount("1,5", allowDecimal = false))
        assertEquals(15.0, requireNotNull(parseAdjustStockCount("15", allowDecimal = false)), 0.0)
    }

    @Test
    fun parseAdjustStockCount_acceptsZero() {
        assertEquals(0.0, requireNotNull(parseAdjustStockCount("0", allowDecimal = true)), 0.0)
        assertEquals(0.0, requireNotNull(parseAdjustStockCount("0", allowDecimal = false)), 0.0)
    }

    @Test
    fun canConfirmReceived_rejectsZeroOnlyWhileTracking() {
        assertFalse(canConfirmReceived(null, trackingEnabled = true))
        assertFalse(canConfirmReceived(0.0, trackingEnabled = true))
        assertTrue(canConfirmReceived(1.0, trackingEnabled = true))
        assertTrue(canConfirmReceived(0.0, trackingEnabled = false))
    }

    // The text after an edit whose typed or pasted characters are [typed], with the rejected ones
    // dropped.
    private fun edit(text: String, typed: IntRange, allowDecimal: Boolean = true): String {
        val dropped = rejectedAdjustStockCountChars(text, { it in typed }, allowDecimal).toSet()
        return text.filterIndexed { i, _ -> i !in dropped }
    }

    @Test
    fun adjustStockCountStripsWhatAPasteCannotHold() {
        assertEquals("12", edit("12 tabs", typed = 0..6))
        assertEquals("12", edit("12 ", typed = 0..2))
        assertEquals("12.56", edit("12.5.6", typed = 0..5))
        assertEquals("125", edit("12.5", typed = 0..3, allowDecimal = false))
    }

    @Test
    fun adjustStockCountKeepsItsOneSeparator() {
        // Typed into 12.5, before or after its separator.
        assertEquals("12.5", edit("1,2.5", typed = 1..1))
        assertEquals("12.5", edit("12.5,", typed = 4..4))
        // Typed over it (12.5) or into a count without one (125), or pasted over all of it.
        assertEquals("12,5", edit("12,5", typed = 2..2))
        assertEquals("12,5", edit("12,5", typed = 0..3))
    }

    @Test
    fun stepAdjustStockCountTextPreservesDecimalRemainderAndClampsAtZero() {
        assertEquals("2.5", stepAdjustStockCountText("1.5", delta = 1, allowDecimal = true))
        assertEquals("0.5", stepAdjustStockCountText("1.5", delta = -1, allowDecimal = true))
        assertEquals("0", stepAdjustStockCountText("0.25", delta = -1, allowDecimal = true))
    }

    @Test
    fun displayCountUsesProvidedLocaleWithoutFixedTrailingZeros() {
        assertEquals("1,5", formatAdjustStockCount(1.5, Locale.GERMANY))
        assertEquals("1", formatAdjustStockCount(1.0, Locale.GERMANY))
    }

    @Test
    fun adjustPreviewRunwayTextReturnsNullWhenRunwayCannotBeCalculated() {
        assertNull(adjustPreviewRunwayText(RunwayProjection.NoSchedule))
    }

    @Test
    fun adjustStockAfterUnitUsesInventoryPluralResourceForContainerPreparations() {
        assertEquals(
            R.plurals.stock_count_vials,
            adjustStockAfterUnitPluralRes(
                MedicinePreparation.InjectionMultiUseVial(
                    concentrationMgPerMl = 20.0,
                    vialVolumeMl = 5.0,
                ),
            ),
        )
        assertEquals(
            R.plurals.stock_count_containers,
            adjustStockAfterUnitPluralRes(
                MedicinePreparation.GelContainer(
                    concentrationPercent = 0.06,
                    containerWeightGrams = 80.0,
                ),
            ),
        )
        assertNull(adjustStockAfterUnitPluralRes(MedicinePreparation.PatchOff))
    }
}
