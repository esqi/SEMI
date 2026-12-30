package id.aktiadi.semi.core.model

import kotlin.math.floor
import kotlin.math.round

enum class PurchaseTaxMode {
    NONE,
    PERCENTAGE,
    FIXED_AMOUNT,
}

data class TaxAllocationLineInput(
    val basePriceMinor: Long,
    val isTaxExempt: Boolean = false,
)

data class TaxAllocationLineResult(
    val basePriceMinor: Long,
    val taxMinor: Long,
    val finalPriceMinor: Long,
    val isTaxExempt: Boolean,
)

data class PurchaseTaxAllocation(
    val subtotalMinor: Long,
    val taxableSubtotalMinor: Long,
    val totalTaxMinor: Long,
    val grandTotalMinor: Long,
    val lines: List<TaxAllocationLineResult>,
    val hasUnallocatedTax: Boolean = false,
)

/**
 * Pure calculator that allocates a purchase-wide tax (percentage or fixed receipt amount)
 * proportionally across taxable line items using largest-remainder (Hamilton) rounding so
 * the allocated item totals always sum exactly to `subtotalMinor + totalTaxMinor`.
 */
object PurchaseTaxCalculator {
    const val MAX_TAX_RATE_PERCENT: Double = 100.0
    private const val RATE_SCALE: Long = 1_000_000L
    private const val HALF_RATE_SCALE: Long = 500_000L
    private const val PERCENT_TO_SCALE: Double = 10_000.0

    val QUICK_PERCENT_RATES: List<Int> = listOf(8, 10, 11)

    fun parseTaxRatePercent(raw: String): Double? {
        val cleaned = raw.trim().removeSuffix("%").trim().replace(',', '.')
        if (cleaned.isEmpty()) return null
        val parsed = cleaned.toDoubleOrNull()
        if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > MAX_TAX_RATE_PERCENT) {
            throw IllegalArgumentException("Tax rate must be between 0% and 100%.")
        }
        return parsed
    }

    fun allocateNone(lines: List<TaxAllocationLineInput>): PurchaseTaxAllocation {
        val (subtotal, taxableSubtotal) = validateAndSum(lines)
        return PurchaseTaxAllocation(
            subtotalMinor = subtotal,
            taxableSubtotalMinor = taxableSubtotal,
            totalTaxMinor = 0L,
            grandTotalMinor = subtotal,
            lines = lines.map { line ->
                TaxAllocationLineResult(
                    basePriceMinor = line.basePriceMinor,
                    taxMinor = 0L,
                    finalPriceMinor = line.basePriceMinor,
                    isTaxExempt = line.isTaxExempt,
                )
            },
        )
    }

    fun allocateByPercent(
        lines: List<TaxAllocationLineInput>,
        ratePercent: Double,
    ): PurchaseTaxAllocation {
        if (!ratePercent.isFinite() || ratePercent < 0.0 || ratePercent > MAX_TAX_RATE_PERCENT) {
            throw IllegalArgumentException("Tax rate must be between 0% and 100%.")
        }
        val (subtotal, taxableSubtotal) = validateAndSum(lines)
        if (ratePercent == 0.0 || taxableSubtotal == 0L) {
            return allocateNone(lines)
        }
        val scaledRate = round(ratePercent * PERCENT_TO_SCALE).toLong()
        if (scaledRate <= 0L) {
            return allocateNone(lines)
        }
        val totalTax = if (taxableSubtotal <= (Long.MAX_VALUE - HALF_RATE_SCALE) / scaledRate) {
            (taxableSubtotal * scaledRate + HALF_RATE_SCALE) / RATE_SCALE
        } else {
            val q = taxableSubtotal / RATE_SCALE
            val r = taxableSubtotal % RATE_SCALE
            val carry = (r * scaledRate + HALF_RATE_SCALE) / RATE_SCALE
            val maxAllowed = Long.MAX_VALUE - subtotal
            if (carry > maxAllowed || q > (maxAllowed - carry) / scaledRate) {
                throw IllegalArgumentException("Total with tax is too large.")
            }
            q * scaledRate + carry
        }
        return distributeTax(lines, subtotal, taxableSubtotal, totalTax)
    }

    fun allocateByFixedAmount(
        lines: List<TaxAllocationLineInput>,
        fixedTaxMinor: Long,
    ): PurchaseTaxAllocation {
        if (fixedTaxMinor < 0L) {
            throw IllegalArgumentException("Tax amount cannot be negative.")
        }
        val (subtotal, taxableSubtotal) = validateAndSum(lines)
        if (fixedTaxMinor > Long.MAX_VALUE - subtotal) {
            throw IllegalArgumentException("Total with tax is too large.")
        }
        if (fixedTaxMinor == 0L) {
            return allocateNone(lines)
        }
        if (taxableSubtotal == 0L) {
            return allocateNone(lines).copy(hasUnallocatedTax = true)
        }
        return distributeTax(lines, subtotal, taxableSubtotal, fixedTaxMinor)
    }

    private fun validateAndSum(lines: List<TaxAllocationLineInput>): Pair<Long, Long> {
        var subtotal = 0L
        var taxableSubtotal = 0L
        for (line in lines) {
            if (line.basePriceMinor < 0L) {
                throw IllegalArgumentException("Line price cannot be negative.")
            }
            if (subtotal > Long.MAX_VALUE - line.basePriceMinor) {
                throw IllegalArgumentException("Subtotal is too large.")
            }
            subtotal += line.basePriceMinor
            if (!line.isTaxExempt && line.basePriceMinor > 0L) {
                taxableSubtotal += line.basePriceMinor
            }
        }
        return subtotal to taxableSubtotal
    }

    private data class AllocationShare(
        val index: Int,
        val basePriceMinor: Long,
        val floorShare: Long,
        val remNumerator: Long,
        val remDouble: Double,
        val exactIntMath: Boolean,
    )

    private fun distributeTax(
        lines: List<TaxAllocationLineInput>,
        subtotal: Long,
        taxableSubtotal: Long,
        totalTax: Long,
    ): PurchaseTaxAllocation {
        val shares = ArrayList<AllocationShare>()
        var floorSum = 0L
        for ((index, line) in lines.withIndex()) {
            if (line.isTaxExempt || line.basePriceMinor == 0L) continue
            val base = line.basePriceMinor
            val share = if (totalTax <= Long.MAX_VALUE / base) {
                val product = totalTax * base
                AllocationShare(
                    index = index,
                    basePriceMinor = base,
                    floorShare = product / taxableSubtotal,
                    remNumerator = product % taxableSubtotal,
                    remDouble = 0.0,
                    exactIntMath = true,
                )
            } else {
                val exact = totalTax.toDouble() * (base.toDouble() / taxableSubtotal.toDouble())
                val floored = floor(exact).toLong().coerceIn(0L, totalTax - floorSum)
                AllocationShare(
                    index = index,
                    basePriceMinor = base,
                    floorShare = floored,
                    remNumerator = 0L,
                    remDouble = exact - floored.toDouble(),
                    exactIntMath = false,
                )
            }
            floorSum += share.floorShare
            shares.add(share)
        }

        val allocated = LongArray(lines.size)
        for (share in shares) {
            allocated[share.index] = share.floorShare
        }

        val remainingUnits = totalTax - floorSum
        if (remainingUnits > 0L && shares.isNotEmpty()) {
            val allExact = shares.all { it.exactIntMath }
            val ranked = shares.sortedWith { a, b ->
                val remCmp = if (allExact) {
                    b.remNumerator.compareTo(a.remNumerator)
                } else {
                    val aFrac = if (a.exactIntMath) a.remNumerator.toDouble() / taxableSubtotal.toDouble() else a.remDouble
                    val bFrac = if (b.exactIntMath) b.remNumerator.toDouble() / taxableSubtotal.toDouble() else b.remDouble
                    bFrac.compareTo(aFrac)
                }
                if (remCmp != 0) {
                    remCmp
                } else {
                    val baseCmp = b.basePriceMinor.compareTo(a.basePriceMinor)
                    if (baseCmp != 0) baseCmp else a.index.compareTo(b.index)
                }
            }
            val baseAdd = remainingUnits / ranked.size
            if (baseAdd > 0L) {
                for (target in ranked) {
                    allocated[target.index] += baseAdd
                }
            }
            val tail = (remainingUnits % ranked.size).toInt()
            for (i in 0 until tail) {
                allocated[ranked[i].index] += 1L
            }
        }

        val results = lines.mapIndexed { index, line ->
            val tax = allocated[index]
            TaxAllocationLineResult(
                basePriceMinor = line.basePriceMinor,
                taxMinor = tax,
                finalPriceMinor = line.basePriceMinor + tax,
                isTaxExempt = line.isTaxExempt,
            )
        }

        return PurchaseTaxAllocation(
            subtotalMinor = subtotal,
            taxableSubtotalMinor = taxableSubtotal,
            totalTaxMinor = totalTax,
            grandTotalMinor = subtotal + totalTax,
            lines = results,
            hasUnallocatedTax = false,
        )
    }
}
