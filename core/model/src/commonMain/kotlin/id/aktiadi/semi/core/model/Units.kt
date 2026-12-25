package id.aktiadi.semi.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class UnitFamily { MASS, VOLUME, COUNT }

@Serializable
enum class UnitType(
    val label: String,
    val family: UnitFamily,
    val toBaseFactor: Double,
) {
    // Mass (base: g)
    GRAM(label = "g", family = UnitFamily.MASS, toBaseFactor = 1.0),
    KILOGRAM(label = "kg", family = UnitFamily.MASS, toBaseFactor = 1000.0),

    // Volume (base: mL)
    MILLILITER(label = "mL", family = UnitFamily.VOLUME, toBaseFactor = 1.0),
    LITER(label = "L", family = UnitFamily.VOLUME, toBaseFactor = 1000.0),
    TEASPOON(label = "tsp", family = UnitFamily.VOLUME, toBaseFactor = 5.0),
    TABLESPOON(label = "tbsp", family = UnitFamily.VOLUME, toBaseFactor = 15.0),
    CUP(label = "cup", family = UnitFamily.VOLUME, toBaseFactor = 240.0),

    // Count (base: pcs)
    PIECE(label = "pcs", family = UnitFamily.COUNT, toBaseFactor = 1.0);

    val baseUnit: UnitType
        get() = when (family) {
            UnitFamily.MASS -> GRAM
            UnitFamily.VOLUME -> MILLILITER
            UnitFamily.COUNT -> PIECE
        }

    /** Smart unit-aware quick +/- adjustment step in base units (100 g / 100 mL / 1 pcs). */
    val quickAdjustStepBaseQty: Double
        get() = when (family) {
            UnitFamily.MASS -> 100.0
            UnitFamily.VOLUME -> 100.0
            UnitFamily.COUNT -> 1.0
        }

    /** Normalized reference unit for unit-price storage & display (1 kg / 1 L / 1 pcs). */
    val pricingReferenceUnit: UnitType
        get() = when (family) {
            UnitFamily.MASS -> KILOGRAM
            UnitFamily.VOLUME -> LITER
            UnitFamily.COUNT -> PIECE
        }
}

@Serializable
data class Quantity(
    val amount: Double,
    val unit: UnitType,
)

object UnitConverter {
    fun areCompatible(a: UnitType, b: UnitType): Boolean = a.family == b.family

    fun toBase(quantity: Quantity): Double = quantity.amount * quantity.unit.toBaseFactor

    fun convert(amount: Double, from: UnitType, to: UnitType): Double {
        require(areCompatible(from, to)) {
            "Incompatible unit families: ${from.name} (${from.family}) vs ${to.name} (${to.family})"
        }
        val base = amount * from.toBaseFactor
        return base / to.toBaseFactor
    }

    fun convertOrNull(amount: Double, from: UnitType, to: UnitType): Double? =
        if (areCompatible(from, to)) convert(amount, from, to) else null
}

/** KMP-safe auto-pretty quantity formatting (e.g. 1500 g -> "1.5 kg", 1000 mL -> "1 L"). */
object QuantityFormatter {
    fun formatPretty(qty: Double, unit: UnitType): String {
        val safeQty = if (qty.isFinite()) qty else 0.0
        val baseQty = safeQty * unit.toBaseFactor
        val absBase = kotlin.math.abs(baseQty)
        val (displayVal, displayUnit) = when {
            unit.family == UnitFamily.MASS && absBase >= 1000.0 -> (baseQty / 1000.0) to UnitType.KILOGRAM
            unit.family == UnitFamily.VOLUME && absBase >= 1000.0 -> (baseQty / 1000.0) to UnitType.LITER
            else -> baseQty to unit.baseUnit
        }
        return "${formatCompactNumber(displayVal)} ${displayUnit.label}"
    }

    fun formatCompactNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        val roundedHundredths = kotlin.math.round(value * 100.0).toLong()
        val negative = roundedHundredths < 0L
        val mag = if (negative) roundedHundredths.toULong().let { 0UL - it } else roundedHundredths.toULong()
        val whole = mag / 100UL
        val frac = (mag % 100UL).toInt()
        val sign = if (negative && mag != 0UL) "-" else ""
        if (frac == 0) return "$sign$whole"
        val fracStr = when {
            frac % 10 == 0 -> (frac / 10).toString()
            frac < 10 -> "0$frac"
            else -> frac.toString()
        }
        return "$sign$whole.$fracStr"
    }
}

/**
 * Computes normalized unit prices per reference unit (1 kg, 1 L, or 1 pcs) so zero-decimal
 * currencies (e.g. JPY, IDR, KRW) never lose precision by rounding down to 0 per g or mL.
 */
object UnitPriceCalculator {
    fun referenceUnitFor(family: UnitFamily): UnitType = when (family) {
        UnitFamily.MASS -> UnitType.KILOGRAM
        UnitFamily.VOLUME -> UnitType.LITER
        UnitFamily.COUNT -> UnitType.PIECE
    }

    fun computeUnitPriceMinor(
        totalPriceMinor: Long,
        totalBaseQty: Double,
        family: UnitFamily,
    ): Long {
        if (totalPriceMinor <= 0L || !totalBaseQty.isFinite() || totalBaseQty <= 0.0) return 0L
        val refFactor = referenceUnitFor(family).toBaseFactor
        val refQty = totalBaseQty / refFactor
        if (!refQty.isFinite() || refQty <= 0.0) return 0L
        val perRef = totalPriceMinor.toDouble() / refQty
        if (!perRef.isFinite()) return 0L
        return kotlin.math.round(perRef).toLong().coerceAtLeast(0L)
    }

    fun estimateCostMinor(
        baseQty: Double,
        unitPriceMinor: Long,
        family: UnitFamily,
    ): Long {
        if (unitPriceMinor <= 0L || !baseQty.isFinite() || baseQty <= 0.0) return 0L
        val refFactor = referenceUnitFor(family).toBaseFactor
        val cost = (baseQty / refFactor) * unitPriceMinor.toDouble()
        if (!cost.isFinite()) return 0L
        return kotlin.math.round(cost).toLong().coerceAtLeast(0L)
    }
}
