package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class UnitPriceCalculatorTest {
    @Test
    fun normalizesMassToPerKilogram() {
        // 500 g for ¥300 -> ¥600 / kg
        assertEquals(600L, UnitPriceCalculator.computeUnitPriceMinor(300L, 500.0, UnitFamily.MASS))
        // Estimate 250 g at ¥600 / kg -> ¥150
        assertEquals(150L, UnitPriceCalculator.estimateCostMinor(250.0, 600L, UnitFamily.MASS))
    }

    @Test
    fun normalizesVolumeToPerLiter() {
        // 2 × 1 L (2000 mL) for ¥420 -> ¥210 / L
        assertEquals(210L, UnitPriceCalculator.computeUnitPriceMinor(420L, 2000.0, UnitFamily.VOLUME))
        // USD 2-decimal: 1 L for $3.50 (350 cents) -> 350 cents / L
        assertEquals(350L, UnitPriceCalculator.computeUnitPriceMinor(350L, 1000.0, UnitFamily.VOLUME))
        // Estimate 350 mL at ¥210 / L -> ¥74
        assertEquals(74L, UnitPriceCalculator.estimateCostMinor(350.0, 210L, UnitFamily.VOLUME))
    }

    @Test
    fun normalizesCountToPerPiece() {
        // 10 eggs for ¥280 -> ¥28 / pcs
        assertEquals(28L, UnitPriceCalculator.computeUnitPriceMinor(280L, 10.0, UnitFamily.COUNT))
        assertEquals(84L, UnitPriceCalculator.estimateCostMinor(3.0, 28L, UnitFamily.COUNT))
    }

    @Test
    fun guardsZeroAndNonFiniteInputs() {
        assertEquals(0L, UnitPriceCalculator.computeUnitPriceMinor(0L, 500.0, UnitFamily.MASS))
        assertEquals(0L, UnitPriceCalculator.computeUnitPriceMinor(-100L, 500.0, UnitFamily.MASS))
        assertEquals(0L, UnitPriceCalculator.computeUnitPriceMinor(300L, 0.0, UnitFamily.MASS))
        assertEquals(0L, UnitPriceCalculator.computeUnitPriceMinor(300L, Double.NaN, UnitFamily.MASS))
        assertEquals(0L, UnitPriceCalculator.computeUnitPriceMinor(300L, Double.POSITIVE_INFINITY, UnitFamily.MASS))
        assertEquals(0L, UnitPriceCalculator.estimateCostMinor(Double.NaN, 100L, UnitFamily.MASS))
    }
}
