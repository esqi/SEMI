package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.NutritionEvaluator
import id.aktiadi.semi.core.model.NutritionIngredientInput
import id.aktiadi.semi.core.model.PackSizeCalculator
import id.aktiadi.semi.core.model.PackSuggestion
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeGroup
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeScope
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
import id.aktiadi.semi.core.model.unopenedBackupCount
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
    val canonicalIngredientId: CanonicalIngredientId? = null,
)

data class GroupedDishMatch(
    val group: RecipeGroup?,
    val dishTitle: String,
    val bestMatch: RecipeMatchResult,
    val variants: List<RecipeMatchResult>,
    val isPrivate: Boolean,
)

private fun buildCanonicalIndex(ingredientsById: Map<IngredientId, Ingredient>): Map<CanonicalIngredientId, List<Ingredient>> =
    ingredientsById.values
        .filter { it.canonicalIngredientId != null }
        .groupBy { it.canonicalIngredientId!! }

private fun resolveMatchingIngredients(
    req: id.aktiadi.semi.core.model.RecipeIngredient,
    ingredientsById: Map<IngredientId, Ingredient>,
    ingredientsByCanonical: Map<CanonicalIngredientId, List<Ingredient>>,
): List<Ingredient> {
    req.canonicalIngredientId?.let { cid ->
        val matched = ingredientsByCanonical[cid]
        if (!matched.isNullOrEmpty()) return matched
        // Strict canonical/form separation: never fall back to an unrelated household ID when canonical is set.
        return emptyList()
    }
    return ingredientsById[req.ingredientId]?.let(::listOf).orEmpty()
}

private fun deficitKeyFor(
    req: id.aktiadi.semi.core.model.RecipeIngredient,
    resolved: List<Ingredient>,
): IngredientId = when {
    resolved.isNotEmpty() -> resolved.first().id
    req.ingredientId.value.isNotBlank() -> req.ingredientId
    req.canonicalIngredientId != null -> IngredientId("canonical:${req.canonicalIngredientId!!.value}")
    else -> req.ingredientId
}

class CalculateRecipeMatchUseCase {
    operator fun invoke(
        recipe: Recipe,
        ingredientsById: Map<IngredientId, Ingredient>,
        today: LocalDate? = null,
        servingMultiplier: Double = 1.0,
    ): RecipeMatchResult {
        val safeScale = if (servingMultiplier.isFinite() && servingMultiplier > 0.0) servingMultiplier else 1.0
        val byCanonical = buildCanonicalIndex(ingredientsById)
        val requiredBaseById = mutableMapOf<IngredientId, Double>()
        val availableByKey = mutableMapOf<IngredientId, Double>()
        val missingUnitFamilyById = mutableMapOf<IngredientId, UnitFamily>()
        val levelMissing = mutableSetOf<IngredientId>()
        val incompatible = mutableSetOf<IngredientId>()
        val deficits = mutableMapOf<IngredientId, Double>()
        val usedIngredientIds = mutableSetOf<IngredientId>()

        for (req in recipe.ingredients) {
            if (req.isOptional) continue
            val scaledQty = req.quantity * safeScale
            val resolved = resolveMatchingIngredients(req, ingredientsById, byCanonical)
            val key = deficitKeyFor(req, resolved)
            if (resolved.isEmpty()) {
                val expectedFamily = missingUnitFamilyById.getOrPut(key) { req.unit.family }
                if (req.unit.family != expectedFamily) {
                    incompatible.add(key)
                } else {
                    val add = UnitConverter.toBase(Quantity(scaledQty, req.unit))
                    requiredBaseById[key] = (requiredBaseById[key] ?: 0.0) + add
                }
                continue
            }
            resolved.forEach { usedIngredientIds.add(it.id) }
            val anyLevel = resolved.any { it.trackingMode == TrackingMode.LEVEL }
            if (anyLevel) {
                val anyAvailable = resolved.any {
                    it.trackingMode == TrackingMode.LEVEL &&
                        (it.unopenedBackupCount > 0 || it.stapleLevel == StapleLevel.FULL || it.stapleLevel == StapleLevel.LOW)
                }
                if (!anyAvailable) {
                    levelMissing.add(key)
                    val expectedFamily = missingUnitFamilyById.getOrPut(key) { req.unit.family }
                    if (req.unit.family != expectedFamily) {
                        incompatible.add(key)
                    } else {
                        val add = UnitConverter.toBase(Quantity(scaledQty, req.unit))
                        requiredBaseById[key] = (requiredBaseById[key] ?: 0.0) + add
                    }
                }
            } else {
                val primary = resolved.first()
                val requiredBase = UnitConverter.convertOrNull(scaledQty, req.unit, primary.baseUnit)
                if (requiredBase == null) {
                    incompatible.add(key)
                } else {
                    requiredBaseById[key] = (requiredBaseById[key] ?: 0.0) + requiredBase
                    val totalAvailable = resolved.sumOf { candidate ->
                        val converted = UnitConverter.convertOrNull(
                            candidate.cachedTotalQty.coerceAtLeast(0.0),
                            candidate.baseUnit,
                            primary.baseUnit,
                        )
                        converted ?: 0.0
                    }
                    availableByKey[key] = totalAvailable
                }
            }
        }

        for ((id, totalRequiredBase) in requiredBaseById) {
            val ing = ingredientsById[id]
            if (ing == null || id in levelMissing) {
                deficits[id] = totalRequiredBase
            } else {
                val availableBase = (availableByKey[id] ?: ing.cachedTotalQty).coerceAtLeast(0.0)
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
        matches.sortedWith(matchComparator())

    fun groupAndRankMatches(
        matches: List<RecipeMatchResult>,
        groupsById: Map<RecipeGroupId, RecipeGroup>,
    ): List<GroupedDishMatch> {
        val grouped = mutableMapOf<RecipeGroupId, MutableList<RecipeMatchResult>>()
        val standalones = mutableListOf<GroupedDishMatch>()
        for (match in matches) {
            val gid = match.recipe.groupId
            if (match.recipe.scope == RecipeScope.GLOBAL && gid != null) {
                grouped.getOrPut(gid) { mutableListOf() }.add(match)
            } else {
                standalones.add(
                    GroupedDishMatch(
                        group = null,
                        dishTitle = match.recipe.title,
                        bestMatch = match,
                        variants = listOf(match),
                        isPrivate = match.recipe.scope == RecipeScope.HOUSEHOLD,
                    ),
                )
            }
        }
        val dishGroups = grouped.map { (gid, variants) ->
            val ranked = rankMatches(variants)
            val group = groupsById[gid]
            GroupedDishMatch(
                group = group,
                dishTitle = group?.canonicalTitle ?: ranked.first().recipe.title,
                bestMatch = ranked.first(),
                variants = ranked,
                isPrivate = false,
            )
        }
        val cmp = matchComparator()
        return (dishGroups + standalones).sortedWith { a, b -> cmp.compare(a.bestMatch, b.bestMatch) }
    }

    private fun matchComparator(): Comparator<RecipeMatchResult> =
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
            .thenBy { it.recipe.title.lowercase() }

    fun computeDeficitEstimates(
        match: RecipeMatchResult,
        ingredientsById: Map<IngredientId, Ingredient>,
        storesById: Map<StoreId, Store> = emptyMap(),
    ): List<RecipeDeficitEstimate> {
        val byCanonical = buildCanonicalIndex(ingredientsById)
        val reqByKey = match.recipe.ingredients
            .filter { !it.isOptional }
            .associateBy { req ->
                val resolved = resolveMatchingIngredients(req, ingredientsById, byCanonical)
                deficitKeyFor(req, resolved)
            }
        return match.missingDeficits.entries.map { (ingId, missingBaseQty) ->
            val ing = ingredientsById[ingId]
            val req = reqByKey[ingId]
            val reqUnit = req?.unit
            val canonicalId = ing?.canonicalIngredientId ?: req?.canonicalIngredientId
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
            val fallbackName = req?.ingredientName?.takeIf { it.isNotBlank() } ?: "Ingredient"
            RecipeDeficitEstimate(
                ingredientId = if (ing != null) ing.id else if (ingId.value.startsWith("canonical:")) IngredientId("") else ingId,
                ingredientName = ing?.name ?: fallbackName,
                missingBaseQty = missingBaseQty,
                packSuggestion = pack,
                estimatedCostMinor = estCost,
                suggestedStoreId = storeId,
                suggestedStoreName = storeName,
                canonicalIngredientId = canonicalId,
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
        val byCanonical = buildCanonicalIndex(ingredientsById)
        val pairs = recipe.ingredients
            .filter { req ->
                !req.isOptional ||
                    (req.ingredientId.value.isNotBlank() && req.ingredientId in includedOptionalIds) ||
                    req.canonicalIngredientId?.let { IngredientId("canonical:${it.value}") in includedOptionalIds } == true
            }
            .map { req ->
                val ing = resolveMatchingIngredients(req, ingredientsById, byCanonical).firstOrNull()
                val canonicalUnit = ing?.baseUnit?.baseUnit
                val converted = if (ing != null && canonicalUnit != null) {
                    UnitConverter.convertOrNull(req.quantity * scale, req.unit, canonicalUnit)
                } else {
                    null
                }
                if (ing != null && canonicalUnit != null && converted != null) {
                    NutritionIngredientInput(converted, canonicalUnit, ing.nutritionPer100Unit)
                } else {
                    NutritionIngredientInput(0.0, req.unit.baseUnit, null)
                }
            }
        return NutritionEvaluator.calculatePerServingForUnits(pairs, safeServings)
    }
}

val domainModule = module {
    factory { CalculateRecipeMatchUseCase() }
    factory { ComputeFefoDeductionUseCase() }
    factory { ComputePriceSummaryUseCase() }
    factory { ComputeRecipeNutritionUseCase() }
    factory { ShoppingListPlannerUseCase() }
    factory { DeleteAccountUseCase(get(), get()) }
    factory {
        WidgetStockActionRunner(
            authRepository = get(),
            householdRepository = get(),
            inventoryRepository = get(),
            snapshotStore = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
    single {
        WatchActionRunner(
            authRepository = get(),
            householdRepository = get(),
            inventoryRepository = get(),
            shoppingListRepository = get(),
            purchaseRepository = get(),
            widgetSnapshotStore = get(),
            watchSnapshotStore = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
}
