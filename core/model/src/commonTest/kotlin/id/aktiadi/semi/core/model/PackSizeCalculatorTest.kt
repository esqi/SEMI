package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PackSizeCalculatorTest {
    @Test
    fun roundsDeficitUpToNextWholePack() {
        val result = PackSizeCalculator.suggest(
            deficitBaseQty = 350.0,
            usualPackQty = 1.0,
            usualPackUnit = UnitType.LITER,
            fallbackBaseUnit = UnitType.MILLILITER,
        )
        assertNotNull(result)
        assertEquals(1, result.packCount)
        assertEquals(1000.0, result.totalPurchaseBaseQty)
        assertEquals(350.0, result.deficitBaseQty)
    }

    @Test
    fun roundsMultiplePacksUp() {
        val result = PackSizeCalculator.suggest(
            deficitBaseQty = 1200.0,
            usualPackQty = 1.0,
            usualPackUnit = UnitType.LITER,
            fallbackBaseUnit = UnitType.MILLILITER,
        )
        assertNotNull(result)
        assertEquals(2, result.packCount)
        assertEquals(2000.0, result.totalPurchaseBaseQty)
    }

    @Test
    fun avoidsFloatingPointDriftOnExactMultiple() {
        val result = PackSizeCalculator.suggest(
            deficitBaseQty = 0.30000000000000004 * 1000.0,
            usualPackQty = 100.0,
            usualPackUnit = UnitType.GRAM,
            fallbackBaseUnit = UnitType.GRAM,
        )
        assertNotNull(result)
        assertEquals(3, result.packCount)
    }

    @Test
    fun normalizesFallbackUnitToBaseUnit() {
        val result = PackSizeCalculator.suggest(
            deficitBaseQty = 350.0,
            usualPackQty = null,
            usualPackUnit = null,
            fallbackBaseUnit = UnitType.KILOGRAM,
        )
        assertNotNull(result)
        assertEquals(1, result.packCount)
        assertEquals(350.0, result.packQty)
        assertEquals(UnitType.GRAM, result.packUnit)
    }

    @Test
    fun returnsNullForNonPositiveOrNonFiniteDeficit() {
        assertNull(PackSizeCalculator.suggest(0.0, 1.0, UnitType.LITER, UnitType.MILLILITER))
        assertNull(PackSizeCalculator.suggest(Double.NaN, 1.0, UnitType.LITER, UnitType.MILLILITER))
        assertNull(PackSizeCalculator.suggest(Double.POSITIVE_INFINITY, 1.0, UnitType.LITER, UnitType.MILLILITER))
    }
}
