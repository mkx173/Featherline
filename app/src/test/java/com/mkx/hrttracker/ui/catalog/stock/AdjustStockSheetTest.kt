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
    fun parseAdjustStockCountAcceptsDecimalsForTablets() {
        assertEquals(1.5, requireNotNull(parseAdjustStockCount("1.5", allowDecimal = true)), 0.0)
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

    @Test
    fun adjustStockCountRefusesWhatItCannotHold() {
        assertTrue(isAdjustStockCountText("12.5", allowDecimal = true, Locale.US))
        assertTrue(isAdjustStockCountText("12.", allowDecimal = true, Locale.US))
        assertTrue(isAdjustStockCountText("", allowDecimal = true, Locale.US))
        assertFalse(isAdjustStockCountText("12 tabs", allowDecimal = true, Locale.US))
        assertFalse(isAdjustStockCountText("12.5.6", allowDecimal = true, Locale.US))
        assertFalse(isAdjustStockCountText("12.5", allowDecimal = false, Locale.US))
        // Full-width digits are read as half-width; digits that would not parse are refused.
        assertEquals(12.0, requireNotNull(parseAdjustStockCount("１２", allowDecimal = false)), 0.0)
        assertFalse(isAdjustStockCountText("١٢", allowDecimal = false, Locale.US))
    }

    @Test
    fun adjustStockCountTakesACommaOnlyWhereItIsTheDecimalMark() {
        assertFalse(isAdjustStockCountText("1,5", allowDecimal = true, Locale.US))
        assertTrue(isAdjustStockCountText("1,5", allowDecimal = true, Locale.GERMANY))
        // Never a second mark, and never in a whole-number count.
        assertFalse(isAdjustStockCountText("1.234,5", allowDecimal = true, Locale.GERMANY))
        assertFalse(isAdjustStockCountText("1,2.5", allowDecimal = true, Locale.GERMANY))
        assertFalse(isAdjustStockCountText("1,5", allowDecimal = false, Locale.GERMANY))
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
