package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.NutritionEvaluator
import id.aktiadi.semi.core.model.PackSizeCalculator
import id.aktiadi.semi.core.model.PackSuggestion
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.ServingNutritionEstimate
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitFamily
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.UnitType
import kotlinx.datetime.LocalDate
import org.koin.dsl.module

enum class RecipeMatchBucket { READY_TO_COOK, ALMOST_READY, NEED_MORE }

data class RecipeMatchResult(
    val recipe: Recipe,
    val bucket: RecipeMatchBucket,
    val missingDeficits: Map<IngredientId, Double>,
    val incompatibleIngredients: Set<IngredientId> = emptySet(),
    val usesExpiringSoonCount: Int = 0,
    val earliestExpiringDate: LocalDate? = null,
) {
    /** Distinct count of missing or unit-incompatible required ingredients (avoids double-counting). */
    val issueCount: Int get() = (missingDeficits.keys + incompatibleIngredients).size
}

data class RecipeDeficitEstimate(
    val ingredientId: IngredientId,
    val ingredientName: String,
    val missingBaseQty: Double,
    val packSuggestion: PackSuggestion?,
    val estimatedCostMinor: Long?,
    val suggestedStoreId: StoreId?,
    val suggestedStoreName: String?,
)

class CalculateRecipeMatchUseCase {
    operator fun invoke(
        recipe: Recipe,
        ingredientsById: Map<IngredientId, Ingredient>,
        today: LocalDate? = null,
        servingMultiplier: Double = 1.0,
    ): RecipeMatchResult {
        val safeScale = if (servingMultiplier.isFinite() && servingMultiplier > 0.0) servingMultiplier else 1.0
        val requiredBaseById = mutableMapOf<IngredientId, Double>()
        val missingUnitFamilyById = mutableMapOf<IngredientId, UnitFamily>()
        val levelMissing = mutableSetOf<IngredientId>()
        val incompatible = mutableSetOf<IngredientId>()
        val deficits = mutableMapOf<IngredientId, Double>()
        val usedIngredientIds = mutableSetOf<IngredientId>()

        for (req in recipe.ingredients) {
            if (req.isOptional) continue
            val scaledQty = req.quantity * safeScale
            val ing = ingredientsById[req.ingredientId]
            if (ing == null) {
                val expectedFamily = missingUnitFamilyById.getOrPut(req.ingredientId) { req.unit.family }
                if (req.unit.family != expectedFamily) {
                    incompatible.add(req.ingredientId)
                } else {
                    val add = UnitConverter.toBase(Quantity(scaledQty, req.unit))
                    requiredBaseById[req.ingredientId] = (requiredBaseById[req.ingredientId] ?: 0.0) + add
                }
                continue
            }
            usedIngredientIds.add(req.ingredientId)
            when (ing.trackingMode) {
                TrackingMode.LEVEL -> {
                    if (ing.stapleLevel == null || ing.stapleLevel == StapleLevel.OUT) {
                        levelMissing.add(req.ingredientId)
                        val expectedFamily = missingUnitFamilyById.getOrPut(req.ingredientId) { req.unit.family }
                        if (req.unit.family != expectedFamily) {
                            incompatible.add(req.ingredientId)
                        } else {
                            val add = UnitConverter.toBase(Quantity(scaledQty, req.unit))
                            requiredBaseById[req.ingredientId] = (requiredBaseById[req.ingredientId] ?: 0.0) + add
                        }
                    }
                }
                TrackingMode.EXACT -> {
                    val requiredBase = UnitConverter.convertOrNull(scaledQty, req.unit, ing.baseUnit)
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

        var expiringCount = 0
        var earliestExpiry: LocalDate? = null
        if (today != null) {
            for (ingId in usedIngredientIds) {
                if (ingId in deficits || ingId in incompatible) continue
                val expiry = ingredientsById[ingId]?.nearestExpiry ?: continue
                if (ExpiryEvaluator.isExpiringOrExpired(expiry, today)) {
                    expiringCount++
                    if (earliestExpiry == null || expiry < earliestExpiry) {
                        earliestExpiry = expiry
                    }
                }
            }
        }

        val issueCount = (deficits.keys + incompatible).size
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
            usesExpiringSoonCount = expiringCount,
            earliestExpiringDate = earliestExpiry,
        )
    }

    fun rankMatches(matches: List<RecipeMatchResult>): List<RecipeMatchResult> =
        matches.sortedWith(
            compareBy<RecipeMatchResult> {
                when (it.bucket) {
                    RecipeMatchBucket.READY_TO_COOK -> 0
                    RecipeMatchBucket.ALMOST_READY -> 1
                    RecipeMatchBucket.NEED_MORE -> 2
                }
            }
                .thenBy {
                    if (it.bucket == RecipeMatchBucket.READY_TO_COOK) {
                        -it.usesExpiringSoonCount
                    } else {
                        it.issueCount
                    }
                }
                .thenBy(nullsLast()) { it.earliestExpiringDate }
                .thenByDescending { it.usesExpiringSoonCount }
                .thenBy { it.recipe.title.lowercase() },
        )

    fun computeDeficitEstimates(
        match: RecipeMatchResult,
        ingredientsById: Map<IngredientId, Ingredient>,
        storesById: Map<StoreId, Store> = emptyMap(),
    ): List<RecipeDeficitEstimate> {
        val nameFromRecipe = match.recipe.ingredients
            .filter { it.ingredientName.isNotBlank() }
            .associate { it.ingredientId to it.ingredientName }
        return match.missingDeficits.entries.map { (ingId, missingBaseQty) ->
            val ing = ingredientsById[ingId]
            val reqUnit = match.recipe.ingredients.firstOrNull { !it.isOptional && it.ingredientId == ingId }?.unit
            val baseUnit = if (ing != null && ing.trackingMode == TrackingMode.EXACT) {
                ing.baseUnit
            } else {
                reqUnit?.baseUnit ?: ing?.baseUnit ?: UnitType.GRAM
            }
            val priceFamilyMatches = ing == null || ing.baseUnit.family == baseUnit.family
            val pack = PackSizeCalculator.suggest(
                deficitBaseQty = missingBaseQty,
                usualPackQty = if (priceFamilyMatches) ing?.usualPackQty else null,
                usualPackUnit = if (priceFamilyMatches) ing?.usualPackUnit else null,
                fallbackBaseUnit = baseUnit,
            )
            val unitPrice = if (priceFamilyMatches) ing?.bestKnownUnitPriceMinor ?: ing?.latestUnitPriceMinor else null
            val estCost = unitPrice?.let { price ->
                UnitPriceCalculator.estimateCostMinor(
                    baseQty = pack?.totalPurchaseBaseQty ?: missingBaseQty,
                    unitPriceMinor = price,
                    family = baseUnit.family,
                )
            }
            val storeId = if (priceFamilyMatches) ing?.bestKnownStoreId else null
            val storeName = storeId?.let { storesById[it]?.name }
            RecipeDeficitEstimate(
                ingredientId = ingId,
                ingredientName = ing?.name ?: nameFromRecipe[ingId] ?: "Ingredient",
                missingBaseQty = missingBaseQty,
                packSuggestion = pack,
                estimatedCostMinor = estCost,
                suggestedStoreId = storeId,
                suggestedStoreName = storeName,
            )
        }.sortedBy { it.ingredientName.lowercase() }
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

class ComputeRecipeNutritionUseCase {
    operator fun invoke(
        recipe: Recipe,
        ingredientsById: Map<IngredientId, Ingredient>,
        servings: Int = recipe.servings,
        includedOptionalIds: Set<IngredientId> = emptySet(),
    ): ServingNutritionEstimate {
        val baseServings = recipe.servings.coerceAtLeast(1)
        val safeServings = servings.coerceAtLeast(1)
        val scale = safeServings.toDouble() / baseServings.toDouble()
        val pairs = recipe.ingredients
            .filter { !it.isOptional || it.ingredientId in includedOptionalIds }
            .map { req ->
                val ing = ingredientsById[req.ingredientId]
                val converted = ing?.let { UnitConverter.convertOrNull(req.quantity * scale, req.unit, it.baseUnit) }
                if (ing != null && converted != null) {
                    converted to ing.nutritionPer100Unit
                } else {
                    0.0 to null
                }
            }
        return NutritionEvaluator.calculatePerServing(pairs, safeServings)
    }
}

val domainModule = module {
    factory { CalculateRecipeMatchUseCase() }
    factory { ComputeFefoDeductionUseCase() }
    factory { ComputePriceSummaryUseCase() }
    factory { ComputeRecipeNutritionUseCase() }
    factory { ShoppingListPlannerUseCase() }
    factory { DeleteAccountUseCase(get(), get()) }
}
