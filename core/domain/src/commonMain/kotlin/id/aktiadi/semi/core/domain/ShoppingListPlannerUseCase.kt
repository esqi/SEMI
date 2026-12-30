package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PackSizeCalculator
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.displayLabel
import id.aktiadi.semi.core.model.unopenedBackupCount

data class ResolvedShoppingItem(
    val item: ShoppingListItem,
    val resolvedEstCostMinor: Long?,
    val resolvedStoreId: StoreId?,
    val resolvedStoreName: String?,
    val resolvedCategory: String = IngredientCategory.OTHER.displayLabel,
)

data class BasketSummary(
    val checkedCount: Int,
    val totalCount: Int,
    val checkedEstimatedMinor: Long,
    val allEstimatedMinor: Long,
    val checkedUnpricedCount: Int,
    val allUnpricedCount: Int,
    val budgetCapMinor: Long?,
    val overBudgetMinor: Long,
)

class ShoppingListPlannerUseCase {

    fun resolveItems(
        items: List<ShoppingListItem>,
        ingredientsById: Map<IngredientId, Ingredient>,
        storesById: Map<StoreId, Store>,
        priceMode: PriceMode,
    ): List<ResolvedShoppingItem> = items.map { item ->
        val ing = item.ingredientId?.let { ingredientsById[it] }
        val packQty = item.suggestedPackQty
        val packUnit = item.unit
        val packCount = item.suggestedPackCount ?: 1

        val dynamicCost = if (ing != null && packQty != null && packUnit != null &&
            UnitConverter.areCompatible(packUnit, ing.baseUnit)
        ) {
            val unitPrice = when (priceMode) {
                PriceMode.LOWEST -> ing.bestKnownUnitPriceMinor ?: ing.latestUnitPriceMinor
                PriceMode.RECENT -> ing.latestUnitPriceMinor ?: ing.bestKnownUnitPriceMinor
            }
            unitPrice?.let { price ->
                val totalBase = UnitConverter.toBase(Quantity(packQty * packCount, packUnit))
                UnitPriceCalculator.estimateCostMinor(totalBase, price, ing.baseUnit.family)
            }
        } else {
            null
        }

        val resolvedStoreId = when {
            priceMode == PriceMode.LOWEST && ing?.bestKnownStoreId != null -> ing.bestKnownStoreId
            else -> item.suggestedStoreId ?: ing?.bestKnownStoreId
        }
        val resolvedStoreName = resolvedStoreId?.let { storesById[it]?.name }
            ?: if (resolvedStoreId == item.suggestedStoreId || resolvedStoreId == null) {
                item.suggestedStoreName?.takeIf { it.isNotBlank() }
            } else {
                null
            }

        ResolvedShoppingItem(
            item = item,
            resolvedEstCostMinor = dynamicCost ?: item.estCostMinor,
            resolvedStoreId = resolvedStoreId,
            resolvedStoreName = resolvedStoreName,
            resolvedCategory = ing?.category?.displayLabel
                ?: item.category?.takeIf { it.isNotBlank() }
                ?: IngredientCategory.OTHER.displayLabel,
        )
    }

    fun evaluateBasket(
        resolvedItems: List<ResolvedShoppingItem>,
        budgetCapMinor: Long?,
    ): BasketSummary {
        var checkedCount = 0
        var checkedEst = 0L
        var allEst = 0L
        var checkedUnpriced = 0
        var allUnpriced = 0

        for (entry in resolvedItems) {
            val price = entry.resolvedEstCostMinor
            if (price != null) {
                allEst = saturatingAdd(allEst, price)
            } else {
                allUnpriced++
            }
            if (entry.item.checked) {
                checkedCount++
                if (price != null) {
                    checkedEst = saturatingAdd(checkedEst, price)
                } else {
                    checkedUnpriced++
                }
            }
        }
        val overBudget = if (budgetCapMinor != null && checkedEst > budgetCapMinor) {
            checkedEst - budgetCapMinor
        } else {
            0L
        }
        return BasketSummary(
            checkedCount = checkedCount,
            totalCount = resolvedItems.size,
            checkedEstimatedMinor = checkedEst,
            allEstimatedMinor = allEst,
            checkedUnpricedCount = checkedUnpriced,
            allUnpricedCount = allUnpriced,
            budgetCapMinor = budgetCapMinor,
            overBudgetMinor = overBudget,
        )
    }

    /**
     * Picks the minimal subset of checked NICE_TO_HAVE items (highest cost first)
     * to uncheck so the checked basket fits within [budgetCapMinor].
     */
    fun computeFitToBudgetDeferrals(
        resolvedItems: List<ResolvedShoppingItem>,
        budgetCapMinor: Long?,
    ): List<ResolvedShoppingItem> {
        if (budgetCapMinor == null) return emptyList()
        var currentCheckedTotal = resolvedItems
            .filter { it.item.checked }
            .fold(0L) { acc, entry -> saturatingAdd(acc, entry.resolvedEstCostMinor ?: 0L) }
        if (currentCheckedTotal <= budgetCapMinor) return emptyList()

        val candidates = resolvedItems
            .filter { it.item.checked && it.item.priority == ShoppingPriority.NICE_TO_HAVE && (it.resolvedEstCostMinor ?: 0L) > 0L }
            .sortedWith(
                compareByDescending<ResolvedShoppingItem> { it.resolvedEstCostMinor ?: 0L }
                    .thenBy { it.item.label.lowercase() },
            )
        val deferrals = mutableListOf<ResolvedShoppingItem>()
        for (candidate in candidates) {
            if (currentCheckedTotal <= budgetCapMinor) break
            deferrals.add(candidate)
            if (currentCheckedTotal != Long.MAX_VALUE) {
                currentCheckedTotal -= candidate.resolvedEstCostMinor ?: 0L
            }
        }
        return deferrals
    }

    fun buildLowStockUpserts(
        ingredients: List<Ingredient>,
        existingItems: List<ShoppingListItem>,
        storesById: Map<StoreId, Store>,
        priceMode: PriceMode,
    ): List<ShoppingListItem> {
        val existingByIng = existingItems
            .filter { it.ingredientId != null }
            .associateBy { it.ingredientId!! }
        val result = mutableListOf<ShoppingListItem>()

        for (ing in ingredients) {
            val existing = existingByIng[ing.id]
            val deficitBase: Double? = when (ing.trackingMode) {
                TrackingMode.EXACT -> {
                    val threshold = ing.lowStockThreshold
                    if (threshold != null && ing.cachedTotalQty <= threshold) {
                        val gap = threshold - ing.cachedTotalQty
                        if (gap > 1e-9) gap else defaultPackBaseQty(ing)
                    } else {
                        null
                    }
                }
                TrackingMode.LEVEL -> {
                    if (ing.unopenedBackupCount == 0 &&
                        (ing.stapleLevel == StapleLevel.LOW || ing.stapleLevel == StapleLevel.OUT)
                    ) {
                        defaultPackBaseQty(ing)
                    } else {
                        null
                    }
                }
            }
            if (deficitBase == null || deficitBase <= 0.0) continue

            val pack = PackSizeCalculator.suggest(deficitBase, ing.usualPackQty, ing.usualPackUnit, ing.baseUnit)
            val unitPrice = when (priceMode) {
                PriceMode.LOWEST -> ing.bestKnownUnitPriceMinor ?: ing.latestUnitPriceMinor
                PriceMode.RECENT -> ing.latestUnitPriceMinor ?: ing.bestKnownUnitPriceMinor
            }
            val estCost = unitPrice?.let { price ->
                UnitPriceCalculator.estimateCostMinor(
                    baseQty = pack?.totalPurchaseBaseQty ?: deficitBase,
                    unitPriceMinor = price,
                    family = ing.baseUnit.family,
                )
            }
            val storeId = ing.bestKnownStoreId
            val storeName = storeId?.let { storesById[it]?.name }

            result.add(
                ShoppingListItem(
                    id = existing?.id ?: ShoppingItemId(""),
                    ingredientId = ing.id,
                    canonicalIngredientId = ing.canonicalIngredientId ?: existing?.canonicalIngredientId,
                    label = ing.name,
                    deficitQty = deficitBase,
                    suggestedPackCount = pack?.packCount ?: 1,
                    suggestedPackQty = pack?.packQty ?: deficitBase,
                    unit = pack?.packUnit ?: ing.baseUnit,
                    estCostMinor = estCost,
                    suggestedStoreId = storeId,
                    suggestedStoreName = storeName,
                    priority = existing?.priority ?: ShoppingPriority.MUST_HAVE,
                    checked = existing?.checked ?: false,
                    category = ing.category.displayLabel,
                ),
            )
        }
        return result
    }

    fun buildRecipeDeficitUpserts(
        estimates: List<RecipeDeficitEstimate>,
        ingredientsById: Map<IngredientId, Ingredient>,
        existingItems: List<ShoppingListItem>,
        priceMode: PriceMode,
    ): List<ShoppingListItem> {
        val existingByIng = existingItems
            .filter { it.ingredientId?.value?.isNotBlank() == true }
            .associateBy { it.ingredientId!! }
        val existingByCanonical = existingItems
            .filter { it.canonicalIngredientId != null }
            .associateBy { it.canonicalIngredientId!! }

        return estimates.map { est ->
            val ing = if (est.ingredientId.value.isNotBlank()) ingredientsById[est.ingredientId] else null
            val existing = (if (est.ingredientId.value.isNotBlank()) existingByIng[est.ingredientId] else null)
                ?: est.canonicalIngredientId?.let { existingByCanonical[it] }
            val canonicalId = ing?.canonicalIngredientId ?: est.canonicalIngredientId ?: existing?.canonicalIngredientId
            val baseUnit = when {
                ing != null && ing.trackingMode != TrackingMode.LEVEL -> ing.baseUnit
                est.packSuggestion != null -> est.packSuggestion.packUnit.baseUnit
                ing != null -> ing.baseUnit
                else -> UnitType.GRAM
            }
            val existingUnit = existing?.unit
            val existingCompatible = existing != null &&
                (existingUnit == null || existingUnit.family == baseUnit.family)
            val mergedDeficit = if (existingCompatible) {
                maxOf(existing.deficitQty ?: 0.0, est.missingBaseQty)
            } else {
                est.missingBaseQty
            }
            val ingMatchesFamily = ing != null && ing.baseUnit.family == baseUnit.family
            val pack = PackSizeCalculator.suggest(
                deficitBaseQty = mergedDeficit,
                usualPackQty = if (ingMatchesFamily) ing.usualPackQty else null,
                usualPackUnit = if (ingMatchesFamily) ing.usualPackUnit else null,
                fallbackBaseUnit = baseUnit,
            )
            val unitPrice = if (ingMatchesFamily) {
                when (priceMode) {
                    PriceMode.LOWEST -> ing.bestKnownUnitPriceMinor ?: ing.latestUnitPriceMinor
                    PriceMode.RECENT -> ing.latestUnitPriceMinor ?: ing.bestKnownUnitPriceMinor
                }
            } else {
                null
            }
            val estCost = unitPrice?.let { price ->
                UnitPriceCalculator.estimateCostMinor(
                    baseQty = pack?.totalPurchaseBaseQty ?: mergedDeficit,
                    unitPriceMinor = price,
                    family = baseUnit.family,
                )
            } ?: est.estimatedCostMinor

            val resolvedIngId = when {
                est.ingredientId.value.isNotBlank() -> est.ingredientId
                else -> existing?.ingredientId
            }
            val resolvedCategoryLabel = ing?.category?.displayLabel
                ?: canonicalId?.let { CanonicalIngredientCatalog.findById(it)?.category?.displayLabel }
                ?: existing?.category
                ?: IngredientCategory.OTHER.displayLabel

            ShoppingListItem(
                id = existing?.id ?: ShoppingItemId(""),
                ingredientId = resolvedIngId,
                canonicalIngredientId = canonicalId,
                label = est.ingredientName,
                deficitQty = mergedDeficit,
                suggestedPackCount = pack?.packCount ?: est.packSuggestion?.packCount ?: 1,
                suggestedPackQty = pack?.packQty ?: est.packSuggestion?.packQty ?: mergedDeficit,
                unit = pack?.packUnit ?: est.packSuggestion?.packUnit ?: baseUnit,
                estCostMinor = estCost,
                suggestedStoreId = est.suggestedStoreId ?: existing?.suggestedStoreId,
                suggestedStoreName = est.suggestedStoreName ?: existing?.suggestedStoreName,
                priority = existing?.priority ?: ShoppingPriority.MUST_HAVE,
                checked = existing?.checked ?: false,
                category = resolvedCategoryLabel,
            )
        }
    }

    private fun defaultPackBaseQty(ing: Ingredient): Double {
        val qty = ing.usualPackQty ?: return 1.0
        val unit = ing.usualPackUnit ?: ing.baseUnit
        if (!qty.isFinite() || qty <= 0.0 || !UnitConverter.areCompatible(unit, ing.baseUnit)) return 1.0
        return UnitConverter.toBase(Quantity(qty, unit))
    }

    private fun saturatingAdd(a: Long, b: Long): Long =
        if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
}
