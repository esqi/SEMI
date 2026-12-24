package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CurrencySpecTest {
    @Test
    fun formatsZeroDecimalCurrencies() {
        assertEquals("Rp35.000", Money(35_000L, "IDR").format())
        assertEquals("¥1,200", Money(1_200L, "JPY").format())
        assertEquals("-Rp5.000", Money(-5_000L, "IDR").format())
    }

    @Test
    fun formatsTwoDecimalCurrencies() {
        assertEquals("$12.50", Money(1_250L, "USD").format())
        assertEquals("€1.234,05", Money(123_405L, "EUR").format())
        assertEquals("S$0.99", Money(99L, "SGD").format())
    }

    @Test
    fun formatsLongMinValueWithoutOverflow() {
        assertEquals("-Rp9.223.372.036.854.775.808", Money(Long.MIN_VALUE, "IDR").format())
    }

    @Test
    fun parsesMajorToMinorAndFormatsForInput() {
        assertNull(CurrencySpec.IDR.parseMajorToMinor("   "))
        assertEquals(500_000L, CurrencySpec.IDR.parseMajorToMinor("500.000"))
        assertEquals(500_00L, CurrencySpec.USD.parseMajorToMinor("500"))
        assertEquals(1_250L, CurrencySpec.USD.parseMajorToMinor("12.50"))
        assertEquals(123_456L, CurrencySpec.EUR.parseMajorToMinor("1.234,56"))
        assertEquals(123_400L, CurrencySpec.EUR.parseMajorToMinor("1.234"))
        assertEquals(123_400L, CurrencySpec.USD.parseMajorToMinor("1,234"))
        assertEquals(1_205L, CurrencySpec.SGD.parseMajorToMinor("12,05"))
        assertEquals("500", CurrencySpec.USD.formatMinorForInput(50_000L))
        assertEquals("12.5", CurrencySpec.USD.formatMinorForInput(1_250L))
        assertEquals("500000", CurrencySpec.IDR.formatMinorForInput(500_000L))
        assertFailsWith<IllegalArgumentException> { CurrencySpec.IDR.parseMajorToMinor("12.5") }
        assertFailsWith<IllegalArgumentException> { CurrencySpec.IDR.parseMajorToMinor("1.234,567") }
        assertFailsWith<IllegalArgumentException> { CurrencySpec.USD.parseMajorToMinor("1.2345") }
        assertFailsWith<IllegalArgumentException> { CurrencySpec.IDR.parseMajorToMinor("99999999999999999999") }
    }
}
