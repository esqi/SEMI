package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class QuantityFormatterTest {

    @Test
    fun formatsPrettyMassVolumeAndCount() {
        assertEquals("1.5 kg", QuantityFormatter.formatPretty(1500.0, UnitType.GRAM))
        assertEquals("1 kg", QuantityFormatter.formatPretty(1.0, UnitType.KILOGRAM))
        assertEquals("250 g", QuantityFormatter.formatPretty(250.0, UnitType.GRAM))
        assertEquals("1 L", QuantityFormatter.formatPretty(1000.0, UnitType.MILLILITER))
        assertEquals("1.25 L", QuantityFormatter.formatPretty(1250.0, UnitType.MILLILITER))
        assertEquals("350 mL", QuantityFormatter.formatPretty(350.0, UnitType.MILLILITER))
        assertEquals("3 pcs", QuantityFormatter.formatPretty(3.0, UnitType.PIECE))
        assertEquals("0 g", QuantityFormatter.formatPretty(0.0, UnitType.GRAM))
        assertEquals("0 mL", QuantityFormatter.formatPretty(Double.NaN, UnitType.MILLILITER))
    }

    @Test
    fun compactNumberTrimsTrailingZeros() {
        assertEquals("2", QuantityFormatter.formatCompactNumber(2.0))
        assertEquals("2.5", QuantityFormatter.formatCompactNumber(2.5))
        assertEquals("2.05", QuantityFormatter.formatCompactNumber(2.05))
        assertEquals("0", QuantityFormatter.formatCompactNumber(-0.001))
        assertEquals("-1.5", QuantityFormatter.formatCompactNumber(-1.5))
    }

    @Test
    fun quickAdjustStepsMatchUnitFamilies() {
        assertEquals(100.0, UnitType.GRAM.quickAdjustStepBaseQty)
        assertEquals(100.0, UnitType.KILOGRAM.quickAdjustStepBaseQty)
        assertEquals(100.0, UnitType.MILLILITER.quickAdjustStepBaseQty)
        assertEquals(100.0, UnitType.LITER.quickAdjustStepBaseQty)
        assertEquals(1.0, UnitType.PIECE.quickAdjustStepBaseQty)
    }
}
