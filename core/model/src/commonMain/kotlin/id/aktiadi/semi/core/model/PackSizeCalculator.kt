package id.aktiadi.semi.core.model

import kotlin.math.ceil

data class PackSuggestion(
    val deficitBaseQty: Double,
    val packCount: Int,
    val packQty: Double,
    val packUnit: UnitType,
    val totalPurchaseBaseQty: Double,
)

object PackSizeCalculator {
    private const val EPSILON = 1e-9

    /**
     * Rounds a positive finite missing deficit up (`ceil`) to the nearest purchasable pack count.
     * Example: deficit 350 mL with usualPackQty = 1 L -> 1 × 1 L (1000 mL total).
     * Returns null when [deficitBaseQty] is non-finite or <= 0.
     */
    fun suggest(
        deficitBaseQty: Double,
        usualPackQty: Double?,
        usualPackUnit: UnitType?,
        fallbackBaseUnit: UnitType,
    ): PackSuggestion? {
        if (!deficitBaseQty.isFinite() || deficitBaseQty <= 0.0) return null
        val normalizedBase = fallbackBaseUnit.baseUnit
        if (usualPackQty == null || usualPackUnit == null || !usualPackQty.isFinite() || usualPackQty <= 0.0 ||
            !UnitConverter.areCompatible(usualPackUnit, normalizedBase)
        ) {
            return PackSuggestion(
                deficitBaseQty = deficitBaseQty,
                packCount = 1,
                packQty = deficitBaseQty,
                packUnit = normalizedBase,
                totalPurchaseBaseQty = deficitBaseQty,
            )
        }
        val packBaseQty = UnitConverter.toBase(Quantity(usualPackQty, usualPackUnit))
        val ratio = (deficitBaseQty / packBaseQty) - EPSILON
        val count = ceil(ratio.coerceAtLeast(EPSILON)).toInt().coerceAtLeast(1)
        return PackSuggestion(
            deficitBaseQty = deficitBaseQty,
            packCount = count,
            packQty = usualPackQty,
            packUnit = usualPackUnit,
            totalPurchaseBaseQty = count * packBaseQty,
        )
    }
}
