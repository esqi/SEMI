package id.aktiadi.semi.core.model

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

data class QuickReductionOption(
    val label: String,
    val amountBaseQty: Double,
    val isUsualPack: Boolean = false,
)

data class AdjustPresetChip(
    val label: String,
    val quantity: Quantity,
)

object StockReductionHelper {
    private const val EPS = 1e-9
    private const val DEDUPE_EPS = 1e-6

    fun quickReductionOptions(ingredient: Ingredient): List<QuickReductionOption> {
        if (ingredient.trackingMode != TrackingMode.EXACT) return emptyList()
        val totalBase = ingredient.cachedTotalQty
        if (!totalBase.isFinite() || totalBase <= EPS) return emptyList()

        val baseStep = ingredient.baseUnit.quickAdjustStepBaseQty
        val addedBaseAmounts = mutableListOf(baseStep)
        val options = mutableListOf<QuickReductionOption>()

        val packQty = ingredient.usualPackQty
        val packUnit = ingredient.usualPackUnit
        if (packQty != null && packUnit != null && packQty.isFinite() && packQty > EPS &&
            UnitConverter.areCompatible(packUnit, ingredient.baseUnit)
        ) {
            val packBase = UnitConverter.toBase(Quantity(packQty, packUnit))
            if (packBase > EPS && packBase < totalBase - EPS && addedBaseAmounts.none { abs(it - packBase) <= DEDUPE_EPS }) {
                addedBaseAmounts.add(packBase)
                options.add(
                    QuickReductionOption(
                        label = "- 1 pack (${QuantityFormatter.formatPretty(packBase, ingredient.baseUnit)})",
                        amountBaseQty = packBase,
                        isUsualPack = true,
                    ),
                )
            }
        }

        val candidates = when (ingredient.baseUnit.family) {
            UnitFamily.MASS, UnitFamily.VOLUME -> listOf(250.0, 500.0, 1000.0)
            UnitFamily.COUNT -> listOf(2.0, 5.0, 10.0)
        }
        for (step in candidates) {
            if (step < totalBase - EPS && addedBaseAmounts.none { abs(it - step) <= DEDUPE_EPS }) {
                addedBaseAmounts.add(step)
                options.add(
                    QuickReductionOption(
                        label = "- ${QuantityFormatter.formatPretty(step, ingredient.baseUnit)}",
                        amountBaseQty = step,
                    ),
                )
            }
        }
        return options
    }

    fun dialogPresetChips(
        currentStockBaseQty: Double,
        baseUnit: UnitType,
        usualPackQty: Double? = null,
        usualPackUnit: UnitType? = null,
    ): List<AdjustPresetChip> {
        if (!currentStockBaseQty.isFinite() || currentStockBaseQty <= EPS) return emptyList()

        val addedBaseAmounts = mutableListOf<Double>()
        val chips = mutableListOf<AdjustPresetChip>()

        if (usualPackQty != null && usualPackUnit != null && usualPackQty.isFinite() && usualPackQty > EPS &&
            UnitConverter.areCompatible(usualPackUnit, baseUnit)
        ) {
            val packBase = UnitConverter.toBase(Quantity(usualPackQty, usualPackUnit))
            if (packBase > EPS && packBase < currentStockBaseQty - EPS) {
                addedBaseAmounts.add(packBase)
                chips.add(AdjustPresetChip(label = "1 pack", quantity = toDisplayQuantity(packBase, baseUnit)))
            }
        }

        val stepCandidates = when (baseUnit.family) {
            UnitFamily.MASS, UnitFamily.VOLUME -> listOf(100.0, 250.0, 500.0, 1000.0)
            UnitFamily.COUNT -> listOf(1.0, 2.0, 5.0, 10.0)
        }
        var addedSteps = 0
        for (step in stepCandidates) {
            if (addedSteps >= 3) break
            if (step < currentStockBaseQty - EPS && addedBaseAmounts.none { abs(it - step) <= DEDUPE_EPS }) {
                val qty = toDisplayQuantity(step, baseUnit)
                addedBaseAmounts.add(step)
                addedSteps++
                chips.add(AdjustPresetChip(label = QuantityFormatter.formatPretty(step, baseUnit), quantity = qty))
            }
        }

        val halfBase = if (baseUnit.family == UnitFamily.COUNT) {
            floor(currentStockBaseQty / 2.0)
        } else {
            val rawHalf = currentStockBaseQty / 2.0
            val roundedHalf = round(rawHalf * 100.0) / 100.0
            if (roundedHalf > EPS) roundedHalf else rawHalf
        }
        val minHalf = if (baseUnit.family == UnitFamily.COUNT) 1.0 else EPS
        if (halfBase >= minHalf &&
            halfBase < currentStockBaseQty - EPS &&
            addedBaseAmounts.none { abs(it - halfBase) <= DEDUPE_EPS }
        ) {
            addedBaseAmounts.add(halfBase)
            chips.add(AdjustPresetChip(label = "Half", quantity = toDisplayQuantity(halfBase, baseUnit)))
        }

        chips.add(AdjustPresetChip(label = "All", quantity = toDisplayQuantity(currentStockBaseQty, baseUnit)))
        return chips
    }

    private fun toDisplayQuantity(baseAmount: Double, baseUnit: UnitType): Quantity {
        val normBase = baseUnit.baseUnit
        if (normBase.family == UnitFamily.MASS && baseAmount >= 1000.0) {
            val kg = baseAmount / 1000.0
            val roundedKg = round2(kg)
            if (abs(kg - roundedKg) <= DEDUPE_EPS) {
                return Quantity(roundedKg, UnitType.KILOGRAM)
            }
        } else if (normBase.family == UnitFamily.VOLUME && baseAmount >= 1000.0) {
            val liters = baseAmount / 1000.0
            val roundedLiters = round2(liters)
            if (abs(liters - roundedLiters) <= DEDUPE_EPS) {
                return Quantity(roundedLiters, UnitType.LITER)
            }
        }
        val roundedBase = round2(baseAmount)
        return Quantity(if (abs(baseAmount - roundedBase) <= DEDUPE_EPS) roundedBase else baseAmount, normBase)
    }

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0
}
