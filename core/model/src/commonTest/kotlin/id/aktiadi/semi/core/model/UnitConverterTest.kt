package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class UnitConverterTest {
    @Test
    fun convertsWithinSameFamily() {
        assertEquals(2000.0, UnitConverter.convert(2.0, UnitType.KILOGRAM, UnitType.GRAM))
        assertEquals(15.0, UnitConverter.convert(1.0, UnitType.TABLESPOON, UnitType.MILLILITER))
        assertEquals(5.0, UnitConverter.convert(1.0, UnitType.TEASPOON, UnitType.MILLILITER))
        assertEquals(240.0, UnitConverter.convert(1.0, UnitType.CUP, UnitType.MILLILITER))
        assertEquals(0.5, UnitConverter.convert(500.0, UnitType.MILLILITER, UnitType.LITER))
    }

    @Test
    fun rejectsIncompatibleFamilies() {
        assertNull(UnitConverter.convertOrNull(1.0, UnitType.PIECE, UnitType.GRAM))
        assertFailsWith<IllegalArgumentException> {
            UnitConverter.convert(1.0, UnitType.CUP, UnitType.GRAM)
        }
    }
}
