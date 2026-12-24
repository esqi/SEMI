package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
