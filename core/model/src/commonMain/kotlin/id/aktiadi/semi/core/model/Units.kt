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
