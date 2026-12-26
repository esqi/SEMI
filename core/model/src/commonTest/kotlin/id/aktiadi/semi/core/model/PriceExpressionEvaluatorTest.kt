package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PriceExpressionEvaluatorTest {

    @Test
    fun hasOperatorDetectsMathSymbols() {
        assertFalse(PriceExpressionEvaluator.hasOperator("1200"))
        assertFalse(PriceExpressionEvaluator.hasOperator("12.50"))
        assertTrue(PriceExpressionEvaluator.hasOperator("398*2"))
        assertTrue(PriceExpressionEvaluator.hasOperator("500-100"))
        assertTrue(PriceExpressionEvaluator.hasOperator("200+50"))
        assertTrue(PriceExpressionEvaluator.hasOperator("1000/4"))
        assertTrue(PriceExpressionEvaluator.hasOperator("398×2"))
        assertTrue(PriceExpressionEvaluator.hasOperator("1000÷4"))
        assertTrue(PriceExpressionEvaluator.hasOperator("(200+100)*2"))
    }

    @Test
    fun evaluateToMinorHandlesBlankAndPlainNumbers() {
        assertNull(PriceExpressionEvaluator.evaluateToMinor("", CurrencySpec.JPY))
        assertNull(PriceExpressionEvaluator.evaluateToMinor("   ", CurrencySpec.USD))
        assertEquals(1200L, PriceExpressionEvaluator.evaluateToMinor("1,200", CurrencySpec.JPY))
        assertEquals(15000L, PriceExpressionEvaluator.evaluateToMinor("15.000", CurrencySpec.IDR))
        assertEquals(1250L, PriceExpressionEvaluator.evaluateToMinor("12.50", CurrencySpec.USD))
        assertEquals(1250L, PriceExpressionEvaluator.evaluateToMinor("12,50", CurrencySpec.EUR))
    }

    @Test
    fun evaluateToMinorEvaluatesArithmeticAndRounding() {
        assertEquals(796L, PriceExpressionEvaluator.evaluateToMinor("398*2", CurrencySpec.JPY))
        assertEquals(400L, PriceExpressionEvaluator.evaluateToMinor("500-100", CurrencySpec.JPY))
        assertEquals(360L, PriceExpressionEvaluator.evaluateToMinor("450*0.8", CurrencySpec.JPY))
        assertEquals(322L, PriceExpressionEvaluator.evaluateToMinor("298*1.08", CurrencySpec.JPY))
        assertEquals(700L, PriceExpressionEvaluator.evaluateToMinor("(200+150)*2", CurrencySpec.JPY))
        assertEquals(333L, PriceExpressionEvaluator.evaluateToMinor("1000/3", CurrencySpec.JPY))
        assertEquals(746L, PriceExpressionEvaluator.evaluateToMinor("398×2-50", CurrencySpec.JPY))
        assertEquals(250L, PriceExpressionEvaluator.evaluateToMinor("1000÷4", CurrencySpec.JPY))
        assertEquals(1050L, PriceExpressionEvaluator.evaluateToMinor("10.50*1", CurrencySpec.USD))
        assertEquals(333L, PriceExpressionEvaluator.evaluateToMinor("10/3", CurrencySpec.USD))
        assertEquals(1152L, PriceExpressionEvaluator.evaluateToMinor("(5.00 + 2.20) * 1.6", CurrencySpec.USD))
    }

    @Test
    fun evaluateToMinorRespectsLocaleThousandsSeparators() {
        // IDR uses '.' as thousands separator
        assertEquals(10_000L, PriceExpressionEvaluator.evaluateToMinor("15.000-5.000", CurrencySpec.IDR))
        assertEquals(2_000L, PriceExpressionEvaluator.evaluateToMinor("1.000*2", CurrencySpec.IDR))
        assertEquals(500_000L, PriceExpressionEvaluator.evaluateToMinor("1.000.000-500.000", CurrencySpec.IDR))
        // JPY & USD use ',' as thousands separator
        assertEquals(2_000L, PriceExpressionEvaluator.evaluateToMinor("1,000*2", CurrencySpec.JPY))
        assertEquals(200_000L, PriceExpressionEvaluator.evaluateToMinor("1,000*2", CurrencySpec.USD))
        // EUR uses '.' as thousands separator and ',' as decimal separator
        assertEquals(200_100L, PriceExpressionEvaluator.evaluateToMinor("1.000,50*2", CurrencySpec.EUR))
        assertEquals(1_300L, PriceExpressionEvaluator.evaluateToMinor("10,50+2,50", CurrencySpec.EUR))
    }

    @Test
    fun evaluateToMinorRejectsInvalidNegativeAndOverlyNestedExpressions() {
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("100-200", CurrencySpec.JPY)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("500/0", CurrencySpec.JPY)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("500+", CurrencySpec.JPY)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("(200+100", CurrencySpec.JPY)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("200+abc", CurrencySpec.JPY)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("1.2.3+1", CurrencySpec.USD)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("100*)", CurrencySpec.JPY)
        }
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor("1000000000000*2", CurrencySpec.JPY)
        }
        val deep = "(".repeat(40) + "1" + ")".repeat(40)
        assertFailsWith<IllegalArgumentException> {
            PriceExpressionEvaluator.evaluateToMinor(deep, CurrencySpec.JPY)
        }
    }

    @Test
    fun applyPercentAdjustmentAppliesDiscountsTaxAndHandlesOverflow() {
        assertEquals(900L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, -10))
        assertEquals(800L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, -20))
        assertEquals(700L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, -30))
        assertEquals(500L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, -50))
        assertEquals(1080L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, 8))
        assertEquals(1100L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, 10))
        assertEquals(0L, PriceExpressionEvaluator.applyPercentAdjustment(1000L, -150))
        assertEquals(Long.MAX_VALUE, PriceExpressionEvaluator.applyPercentAdjustment(Long.MAX_VALUE, 10))
    }
}
