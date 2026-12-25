package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import org.koin.dsl.module

enum class RecipeMatchBucket { READY_TO_COOK, ALMOST_READY, NEED_MORE }

data class RecipeMatchResult(
    val recipe: Recipe,
    val bucket: RecipeMatchBucket,
    val missingDeficits: Map<IngredientId, Double>,
    val incompatibleIngredients: Set<IngredientId> = emptySet(),
)

class CalculateRecipeMatchUseCase {
    operator fun invoke(
        recipe: Recipe,
        ingredientsById: Map<IngredientId, Ingredient>,
    ): RecipeMatchResult {
        val requiredBaseById = mutableMapOf<IngredientId, Double>()
        val levelMissing = mutableSetOf<IngredientId>()
        val incompatible = mutableSetOf<IngredientId>()
        val deficits = mutableMapOf<IngredientId, Double>()

        for (req in recipe.ingredients) {
            if (req.isOptional) continue
            val ing = ingredientsById[req.ingredientId]
            if (ing == null) {
                val add = UnitConverter.toBase(Quantity(req.quantity, req.unit))
                requiredBaseById[req.ingredientId] = (requiredBaseById[req.ingredientId] ?: 0.0) + add
                continue
            }
            when (ing.trackingMode) {
                TrackingMode.LEVEL -> {
                    if (ing.stapleLevel == null || ing.stapleLevel == StapleLevel.OUT) {
                        levelMissing.add(req.ingredientId)
                        val add = UnitConverter.toBase(Quantity(req.quantity, req.unit))
                        requiredBaseById[req.ingredientId] = (requiredBaseById[req.ingredientId] ?: 0.0) + add
                    }
                }
                TrackingMode.EXACT -> {
                    val requiredBase = UnitConverter.convertOrNull(req.quantity, req.unit, ing.baseUnit)
                    if (requiredBase == null) {
                        incompatible.add(req.ingredientId)
                    } else {
                        requiredBaseById[req.ingredientId] =
                            (requiredBaseById[req.ingredientId] ?: 0.0) + requiredBase
                    }
                }
            }
        }

        for ((id, totalRequiredBase) in requiredBaseById) {
            val ing = ingredientsById[id]
            if (ing == null || id in levelMissing) {
                deficits[id] = totalRequiredBase
            } else {
                val availableBase = ing.cachedTotalQty.coerceAtLeast(0.0)
                val missing = totalRequiredBase - availableBase
                if (missing > 1e-9) {
                    deficits[id] = missing
                }
            }
        }

        val issueCount = deficits.size + incompatible.size
        val bucket = when {
            issueCount == 0 -> RecipeMatchBucket.READY_TO_COOK
            issueCount <= 3 -> RecipeMatchBucket.ALMOST_READY
            else -> RecipeMatchBucket.NEED_MORE
        }
        return RecipeMatchResult(
            recipe = recipe,
            bucket = bucket,
            missingDeficits = deficits,
            incompatibleIngredients = incompatible,
        )
    }
}

data class FefoDeductionStep(
    val batch: StockBatch,
    val deductQty: Double,
    val deductBaseQty: Double,
)

data class FefoDeductionPlan(
    val steps: List<FefoDeductionStep>,
    val remainingShortfallBaseQty: Double,
) {
    val needsReconciliation: Boolean get() = remainingShortfallBaseQty > 1e-9
}

class ComputeFefoDeductionUseCase {
    operator fun invoke(
        batches: List<StockBatch>,
        deductBaseQty: Double,
    ): FefoDeductionPlan {
        if (!deductBaseQty.isFinite() || deductBaseQty <= 0.0) {
            return FefoDeductionPlan(emptyList(), 0.0)
        }
        // Dated batches sort before undated batches; earliest expiry first.
        val sorted = batches
            .filter { it.remainingQty > 0.0 && it.remainingQty.isFinite() }
            .sortedWith(compareBy(nullsLast()) { it.expiryDate })
        var remainingBase = deductBaseQty
        val steps = mutableListOf<FefoDeductionStep>()
        for (batch in sorted) {
            if (remainingBase <= 1e-9) break
            val availableBase = UnitConverter.toBase(Quantity(batch.remainingQty, batch.unit))
            if (availableBase <= 0.0) continue
            val takeBase = minOf(availableBase, remainingBase)
            val takeInBatchUnit = UnitConverter.convert(takeBase, batch.unit.baseUnit, batch.unit)
            steps.add(
                FefoDeductionStep(
                    batch = batch,
                    deductQty = takeInBatchUnit,
                    deductBaseQty = takeBase,
                ),
            )
            remainingBase -= takeBase
        }
        return FefoDeductionPlan(
            steps = steps,
            remainingShortfallBaseQty = remainingBase.coerceAtLeast(0.0),
        )
    }
}

val domainModule = module {
    factory { CalculateRecipeMatchUseCase() }
    factory { ComputeFefoDeductionUseCase() }
    factory { ComputePriceSummaryUseCase() }
}
