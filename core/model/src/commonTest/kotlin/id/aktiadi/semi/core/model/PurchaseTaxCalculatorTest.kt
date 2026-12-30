package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PurchaseTaxCalculatorTest {

    @Test
    fun allocateNonePreservesPricesAndZeroTax() {
        val lines = listOf(
            TaxAllocationLineInput(198L),
            TaxAllocationLineInput(258L, isTaxExempt = true),
            TaxAllocationLineInput(0L),
        )
        val result = PurchaseTaxCalculator.allocateNone(lines)

        assertEquals(456L, result.subtotalMinor)
        assertEquals(198L, result.taxableSubtotalMinor)
        assertEquals(0L, result.totalTaxMinor)
        assertEquals(456L, result.grandTotalMinor)
        assertFalse(result.hasUnallocatedTax)
        assertEquals(listOf(198L, 258L, 0L), result.lines.map { it.finalPriceMinor })
        assertEquals(listOf(0L, 0L, 0L), result.lines.map { it.taxMinor })
    }

    @Test
    fun allocateByPercentMatchesJapaneseReceiptExampleWithLargestRemainder() {
        // Subtotal = 614, 8% = 49.12 -> 49
        // Exact shares: 198*49/614 = 15.801..., 258*49/614 = 20.589..., 158*49/614 = 12.609...
        // Floors: 15, 20, 12 (sum 47, remainder 2) -> +1 to 198 (0.801) and 158 (0.609) -> 16, 20, 13
        val lines = listOf(
            TaxAllocationLineInput(198L),
            TaxAllocationLineInput(258L),
            TaxAllocationLineInput(158L),
        )
        val result = PurchaseTaxCalculator.allocateByPercent(lines, 8.0)

        assertEquals(614L, result.subtotalMinor)
        assertEquals(614L, result.taxableSubtotalMinor)
        assertEquals(49L, result.totalTaxMinor)
        assertEquals(663L, result.grandTotalMinor)
        assertEquals(listOf(16L, 20L, 13L), result.lines.map { it.taxMinor })
        assertEquals(listOf(214L, 278L, 171L), result.lines.map { it.finalPriceMinor })
        assertEquals(result.grandTotalMinor, result.lines.sumOf { it.finalPriceMinor })
    }

    @Test
    fun allocateByPercentSupportsFractionalAndZeroRates() {
        val lines = listOf(
            TaxAllocationLineInput(10_000L), // $100.00
            TaxAllocationLineInput(5_000L),  // $50.00
        )
        val result = PurchaseTaxCalculator.allocateByPercent(lines, 8.25)
        // 15_000 * 0.0825 = 1237.5 -> rounds half up to 1238
        assertEquals(1238L, result.totalTaxMinor)
        assertEquals(16_238L, result.grandTotalMinor)
        assertEquals(1238L, result.lines.sumOf { it.taxMinor })

        val zero = PurchaseTaxCalculator.allocateByPercent(lines, 0.0)
        assertEquals(0L, zero.totalTaxMinor)
        assertEquals(15_000L, zero.grandTotalMinor)

        val tiny = PurchaseTaxCalculator.allocateByPercent(lines, 0.00001)
        assertEquals(0L, tiny.totalTaxMinor)
    }

    @Test
    fun allocateByPercentSkipsExemptAndZeroPriceLines() {
        val lines = listOf(
            TaxAllocationLineInput(1000L, isTaxExempt = false),
            TaxAllocationLineInput(500L, isTaxExempt = true),
            TaxAllocationLineInput(0L, isTaxExempt = false),
        )
        val result = PurchaseTaxCalculator.allocateByPercent(lines, 10.0)

        assertEquals(1500L, result.subtotalMinor)
        assertEquals(1000L, result.taxableSubtotalMinor)
        assertEquals(100L, result.totalTaxMinor)
        assertEquals(1600L, result.grandTotalMinor)
        assertEquals(listOf(100L, 0L, 0L), result.lines.map { it.taxMinor })
        assertEquals(listOf(1100L, 500L, 0L), result.lines.map { it.finalPriceMinor })
        assertFalse(result.hasUnallocatedTax)
    }

    @Test
    fun allocateByPercentWhenAllItemsExemptReturnsZeroTaxWithoutUnallocatedFlag() {
        val lines = listOf(
            TaxAllocationLineInput(1000L, isTaxExempt = true),
            TaxAllocationLineInput(0L, isTaxExempt = false),
        )
        val result = PurchaseTaxCalculator.allocateByPercent(lines, 10.0)

        assertEquals(0L, result.totalTaxMinor)
        assertEquals(1000L, result.grandTotalMinor)
        assertFalse(result.hasUnallocatedTax)
    }

    @Test
    fun allocateByFixedAmountHandlesEqualSplitTieBreakAndMixedPrices() {
        val equalLines = listOf(
            TaxAllocationLineInput(100L),
            TaxAllocationLineInput(100L),
            TaxAllocationLineInput(100L),
        )
        val equalResult = PurchaseTaxCalculator.allocateByFixedAmount(equalLines, 5L)
        assertEquals(5L, equalResult.totalTaxMinor)
        assertEquals(listOf(2L, 2L, 1L), equalResult.lines.map { it.taxMinor })
        assertEquals(305L, equalResult.lines.sumOf { it.finalPriceMinor })

        val tieByBase = listOf(
            TaxAllocationLineInput(100L),
            TaxAllocationLineInput(300L),
        )
        // Tax = 2 on subtotal 400 -> 0.5 and 1.5 -> same fractional remainder (0.5), larger base wins (+1 to 300)
        val tieResult = PurchaseTaxCalculator.allocateByFixedAmount(tieByBase, 2L)
        assertEquals(listOf(0L, 2L), tieResult.lines.map { it.taxMinor })
        assertEquals(402L, tieResult.grandTotalMinor)

        val zeroTax = PurchaseTaxCalculator.allocateByFixedAmount(equalLines, 0L)
        assertEquals(0L, zeroTax.totalTaxMinor)
        assertFalse(zeroTax.hasUnallocatedTax)
    }

    @Test
    fun allocateByFixedAmountWithNoTaxableItemsSetsUnallocatedFlag() {
        val lines = listOf(
            TaxAllocationLineInput(500L, isTaxExempt = true),
            TaxAllocationLineInput(0L, isTaxExempt = false),
        )
        val result = PurchaseTaxCalculator.allocateByFixedAmount(lines, 50L)

        assertTrue(result.hasUnallocatedTax)
        assertEquals(0L, result.totalTaxMinor)
        assertEquals(500L, result.grandTotalMinor)
    }

    @Test
    fun parseTaxRatePercentSupportsValidInputsAndRejectsInvalidOnes() {
        assertNull(PurchaseTaxCalculator.parseTaxRatePercent(""))
        assertNull(PurchaseTaxCalculator.parseTaxRatePercent("   "))
        assertEquals(8.0, PurchaseTaxCalculator.parseTaxRatePercent("8"))
        assertEquals(8.25, PurchaseTaxCalculator.parseTaxRatePercent("8.25%"))
        assertEquals(11.5, PurchaseTaxCalculator.parseTaxRatePercent(" 11,5 % "))
        assertEquals(0.0, PurchaseTaxCalculator.parseTaxRatePercent("0"))
        assertEquals(100.0, PurchaseTaxCalculator.parseTaxRatePercent("100"))

        assertFailsWith<IllegalArgumentException> { PurchaseTaxCalculator.parseTaxRatePercent("-1") }
        assertFailsWith<IllegalArgumentException> { PurchaseTaxCalculator.parseTaxRatePercent("100.1") }
        assertFailsWith<IllegalArgumentException> { PurchaseTaxCalculator.parseTaxRatePercent("abc") }
        assertFailsWith<IllegalArgumentException> { PurchaseTaxCalculator.parseTaxRatePercent("NaN") }
        assertFailsWith<IllegalArgumentException> { PurchaseTaxCalculator.parseTaxRatePercent("Infinity") }
        assertFailsWith<IllegalArgumentException> { PurchaseTaxCalculator.parseTaxRatePercent("-Infinity") }
        assertNull(PurchaseTaxCalculator.parseTaxRatePercent("%"))
    }

    @Test
    fun validationAndLargeValueOverflowFallbackStaySafe() {
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByPercent(listOf(TaxAllocationLineInput(100L)), -5.0)
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByPercent(listOf(TaxAllocationLineInput(100L)), 101.0)
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByPercent(listOf(TaxAllocationLineInput(100L)), Double.NaN)
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByPercent(listOf(TaxAllocationLineInput(100L)), Double.POSITIVE_INFINITY)
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByFixedAmount(listOf(TaxAllocationLineInput(100L)), -1L)
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateNone(listOf(TaxAllocationLineInput(-10L)))
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateNone(listOf(TaxAllocationLineInput(Long.MAX_VALUE - 5L), TaxAllocationLineInput(10L)))
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByFixedAmount(
                listOf(TaxAllocationLineInput(Long.MAX_VALUE - 5L)),
                10L,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            PurchaseTaxCalculator.allocateByPercent(
                listOf(TaxAllocationLineInput(Long.MAX_VALUE - 100L)),
                10.0,
            )
        }

        val emptyPercent = PurchaseTaxCalculator.allocateByPercent(emptyList(), 8.0)
        assertEquals(0L, emptyPercent.totalTaxMinor)
        assertFalse(emptyPercent.hasUnallocatedTax)

        val emptyFixed = PurchaseTaxCalculator.allocateByFixedAmount(emptyList(), 50L)
        assertTrue(emptyFixed.hasUnallocatedTax)

        // Force overflow fallback in both percent calculation and tax*base multiplication.
        val big = 1_000_000_000_000_000L // 1e15
        val lines = listOf(
            TaxAllocationLineInput(big),
            TaxAllocationLineInput(big * 2L),
        )
        val res = PurchaseTaxCalculator.allocateByPercent(lines, 10.0)
        assertEquals(3_000_000_000_000_000L, res.subtotalMinor)
        assertEquals(300_000_000_000_000L, res.totalTaxMinor)
        assertEquals(res.grandTotalMinor, res.lines.sumOf { it.finalPriceMinor })
        assertEquals(res.totalTaxMinor, res.lines.sumOf { it.taxMinor })

        // Mixed exact/double comparator + uneven large values with non-zero remainder.
        val mixedLines = listOf(
            TaxAllocationLineInput(10L),
            TaxAllocationLineInput(big + 1L),
            TaxAllocationLineInput(big + 2L),
        )
        val mixedRes = PurchaseTaxCalculator.allocateByPercent(mixedLines, 8.0)
        assertEquals(mixedRes.grandTotalMinor, mixedRes.lines.sumOf { it.finalPriceMinor })
        assertEquals(mixedRes.totalTaxMinor, mixedRes.lines.sumOf { it.taxMinor })
    }
}
