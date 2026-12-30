package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PackSuggestion
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShoppingListPlannerUseCaseTest {

    private val planner = ShoppingListPlannerUseCase()

    private val storeCheap = Store(StoreId("s1"), "Gyomu Super")
    private val storeRecent = Store(StoreId("s2"), "Aeon")
    private val storesById = mapOf(storeCheap.id to storeCheap, storeRecent.id to storeRecent)

    private val milk = Ingredient(
        id = IngredientId("milk"),
        name = "Milk",
        defaultZone = StorageZone.FRIDGE,
        trackingMode = TrackingMode.EXACT,
        baseUnit = UnitType.MILLILITER,
        cachedTotalQty = 200.0,
        lowStockThreshold = 500.0,
        usualPackQty = 1.0,
        usualPackUnit = UnitType.LITER,
        bestKnownUnitPriceMinor = 200L, // per 1L
        latestUnitPriceMinor = 280L,    // per 1L
        bestKnownStoreId = storeCheap.id,
    )

    private val salt = Ingredient(
        id = IngredientId("salt"),
        name = "Salt",
        defaultZone = StorageZone.PANTRY,
        trackingMode = TrackingMode.LEVEL,
        baseUnit = UnitType.GRAM,
        stapleLevel = StapleLevel.LOW,
    )

    private val stockedRice = Ingredient(
        id = IngredientId("rice"),
        name = "Rice",
        defaultZone = StorageZone.PANTRY,
        trackingMode = TrackingMode.EXACT,
        baseUnit = UnitType.GRAM,
        cachedTotalQty = 2000.0,
        lowStockThreshold = 500.0,
    )

    @Test
    fun resolveItemsSwitchesBetweenLowestAndRecentPricing() {
        val item = ShoppingListItem(
            id = ShoppingItemId("i1"),
            ingredientId = milk.id,
            label = "Milk",
            suggestedPackCount = 2,
            suggestedPackQty = 1.0,
            unit = UnitType.LITER,
            suggestedStoreId = storeRecent.id,
            suggestedStoreName = storeRecent.name,
        )
        val lowest = planner.resolveItems(listOf(item), mapOf(milk.id to milk), storesById, PriceMode.LOWEST).single()
        assertEquals(400L, lowest.resolvedEstCostMinor)
        assertEquals("Gyomu Super", lowest.resolvedStoreName)

        val recent = planner.resolveItems(listOf(item), mapOf(milk.id to milk), storesById, PriceMode.RECENT).single()
        assertEquals(560L, recent.resolvedEstCostMinor)
        assertEquals("Aeon", recent.resolvedStoreName)
    }

    @Test
    fun evaluateBasketTracksPartialUnpricedWarningAndOverBudget() {
        val resolved = listOf(
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("1"), label = "Milk", checked = true),
                resolvedEstCostMinor = 400L,
                resolvedStoreId = null,
                resolvedStoreName = null,
            ),
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("2"), label = "Truffle Oil", checked = true),
                resolvedEstCostMinor = null,
                resolvedStoreId = null,
                resolvedStoreName = null,
            ),
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("3"), label = "Bread", checked = false),
                resolvedEstCostMinor = 300L,
                resolvedStoreId = null,
                resolvedStoreName = null,
            ),
        )
        val summary = planner.evaluateBasket(resolved, budgetCapMinor = 350L)
        assertEquals(2, summary.checkedCount)
        assertEquals(3, summary.totalCount)
        assertEquals(400L, summary.checkedEstimatedMinor)
        assertEquals(700L, summary.allEstimatedMinor)
        assertEquals(1, summary.checkedUnpricedCount)
        assertEquals(1, summary.allUnpricedCount)
        assertEquals(50L, summary.overBudgetMinor)
    }

    @Test
    fun fitToBudgetDefersNiceToHaveItemsHighestCostFirst() {
        val items = listOf(
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("m1"), label = "Rice", priority = ShoppingPriority.MUST_HAVE, checked = true),
                resolvedEstCostMinor = 500L, null, null,
            ),
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("n1"), label = "Chips", priority = ShoppingPriority.NICE_TO_HAVE, checked = true),
                resolvedEstCostMinor = 150L, null, null,
            ),
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("n2"), label = "Cake", priority = ShoppingPriority.NICE_TO_HAVE, checked = true),
                resolvedEstCostMinor = 400L, null, null,
            ),
            ResolvedShoppingItem(
                ShoppingListItem(ShoppingItemId("n3"), label = "Soda", priority = ShoppingPriority.NICE_TO_HAVE, checked = false),
                resolvedEstCostMinor = 900L, null, null,
            ),
        )
        // Total checked = 1050, cap = 700 -> need to drop >= 350 -> dropping Cake (400) leaves 650 <= 700.
        val deferrals = planner.computeFitToBudgetDeferrals(items, budgetCapMinor = 700L)
        assertEquals(listOf(ShoppingItemId("n2")), deferrals.map { it.item.id })
    }

    @Test
    fun buildLowStockUpsertsMergesExistingItemAndSkipsWellStocked() {
        val existingMilk = ShoppingListItem(
            id = ShoppingItemId("existing-milk"),
            ingredientId = milk.id,
            label = "Milk",
            priority = ShoppingPriority.NICE_TO_HAVE,
            checked = true,
        )
        val upserts = planner.buildLowStockUpserts(
            ingredients = listOf(milk, salt, stockedRice),
            existingItems = listOf(existingMilk),
            storesById = storesById,
            priceMode = PriceMode.LOWEST,
        )
        assertEquals(2, upserts.size)
        val milkUpsert = upserts.first { it.ingredientId == milk.id }
        assertEquals(ShoppingItemId("existing-milk"), milkUpsert.id)
        assertEquals(ShoppingPriority.NICE_TO_HAVE, milkUpsert.priority)
        assertTrue(milkUpsert.checked)
        assertEquals(300.0, milkUpsert.deficitQty!!, absoluteTolerance = 1e-9)
        assertEquals(1, milkUpsert.suggestedPackCount)
        assertEquals(1.0, milkUpsert.suggestedPackQty)
        assertEquals(UnitType.LITER, milkUpsert.unit)
        assertEquals(200L, milkUpsert.estCostMinor)
        assertEquals("Other", milkUpsert.category)

        val dairyMilk = milk.copy(
            category = id.aktiadi.semi.core.model.IngredientCategory.DAIRY_EGGS,
            canonicalIngredientId = id.aktiadi.semi.core.model.CanonicalIngredientId("milk__liquid"),
        )
        val dairyUpserts = planner.buildLowStockUpserts(
            ingredients = listOf(dairyMilk),
            existingItems = emptyList(),
            storesById = storesById,
            priceMode = PriceMode.LOWEST,
        )
        assertEquals("Dairy & Eggs", dairyUpserts.single().category)
        assertEquals(id.aktiadi.semi.core.model.CanonicalIngredientId("milk__liquid"), dairyUpserts.single().canonicalIngredientId)
        val resolvedDairy = planner.resolveItems(
            items = dairyUpserts,
            ingredientsById = mapOf(dairyMilk.id to dairyMilk),
            storesById = storesById,
            priceMode = PriceMode.LOWEST,
        )
        assertEquals("Dairy & Eggs", resolvedDairy.single().resolvedCategory)

        val saltUpsert = upserts.first { it.ingredientId == salt.id }
        assertEquals(ShoppingItemId(""), saltUpsert.id)
        assertNull(saltUpsert.estCostMinor)
    }

    @Test
    fun buildRecipeDeficitUpsertsRoundsPackSizeAndMergesMaxDeficit() {
        val existing = ShoppingListItem(
            id = ShoppingItemId("e1"),
            ingredientId = milk.id,
            label = "Milk",
            deficitQty = 350.0,
            priority = ShoppingPriority.MUST_HAVE,
            checked = false,
        )
        val est = RecipeDeficitEstimate(
            ingredientId = milk.id,
            ingredientName = "Milk",
            missingBaseQty = 1250.0,
            packSuggestion = PackSuggestion(
                deficitBaseQty = 1250.0,
                packCount = 2,
                packQty = 1.0,
                packUnit = UnitType.LITER,
                totalPurchaseBaseQty = 2000.0,
            ),
            estimatedCostMinor = 400L,
            suggestedStoreId = storeCheap.id,
            suggestedStoreName = storeCheap.name,
        )
        val upserts = planner.buildRecipeDeficitUpserts(
            estimates = listOf(est),
            ingredientsById = mapOf(milk.id to milk),
            existingItems = listOf(existing),
            priceMode = PriceMode.RECENT,
        )
        val single = upserts.single()
        assertEquals(ShoppingItemId("e1"), single.id)
        assertEquals(1250.0, single.deficitQty!!, absoluteTolerance = 1e-9)
        assertEquals(2, single.suggestedPackCount)
        assertEquals(1.0, single.suggestedPackQty)
        assertEquals(560L, single.estCostMinor) // RECENT price: 280 * 2
    }

    @Test
    fun levelOutAndZeroCapAndUnitFamilyMismatchAreHandledSafely() {
        val outStaple = salt.copy(
            id = IngredientId("pepper"),
            name = "Pepper",
            stapleLevel = StapleLevel.OUT,
            bestKnownUnitPriceMinor = 999L, // must NOT be applied to an incompatible VOLUME estimate
            baseUnit = UnitType.GRAM,
        )
        val upserts = planner.buildLowStockUpserts(
            ingredients = listOf(outStaple),
            existingItems = emptyList(),
            storesById = storesById,
            priceMode = PriceMode.LOWEST,
        )
        assertEquals(1, upserts.size)
        assertEquals("Pepper", upserts.single().label)

        // LEVEL item at LOW with unopened backup containers must NOT be added as low-stock.
        val lowWithBackup = outStaple.copy(
            id = IngredientId("oil-backup"),
            name = "Oil",
            stapleLevel = StapleLevel.LOW,
            activeBatchCount = 2,
        )
        val backupUpserts = planner.buildLowStockUpserts(
            ingredients = listOf(lowWithBackup),
            existingItems = emptyList(),
            storesById = storesById,
            priceMode = PriceMode.LOWEST,
        )
        assertEquals(0, backupUpserts.size)

        // If a stale doc is explicitly marked OUT, unopenedBackupCount is 0 so shopping list still flags it.
        val staleOutUpserts = planner.buildLowStockUpserts(
            ingredients = listOf(lowWithBackup.copy(id = IngredientId("oil-out-backup"), stapleLevel = StapleLevel.OUT)),
            existingItems = emptyList(),
            storesById = storesById,
            priceMode = PriceMode.LOWEST,
        )
        assertEquals(1, staleOutUpserts.size)

        // UnitFamily mismatch: existing item is GRAM, estimate is MILLILITER (while ing.baseUnit is GRAM)
        // -> must not merge deficit or reuse incompatible price
        val mismatchExisting = ShoppingListItem(
            id = ShoppingItemId("ex-1"),
            ingredientId = outStaple.id,
            label = "Pepper",
            deficitQty = 5000.0,
            unit = UnitType.GRAM,
        )
        val mismatchEst = RecipeDeficitEstimate(
            ingredientId = outStaple.id,
            ingredientName = "Pepper",
            missingBaseQty = 200.0,
            packSuggestion = PackSuggestion(
                deficitBaseQty = 200.0,
                packCount = 1,
                packQty = 200.0,
                packUnit = UnitType.MILLILITER,
                totalPurchaseBaseQty = 200.0,
            ),
            estimatedCostMinor = 150L,
            suggestedStoreId = null,
            suggestedStoreName = null,
        )
        val merged = planner.buildRecipeDeficitUpserts(
            estimates = listOf(mismatchEst),
            ingredientsById = mapOf(outStaple.id to outStaple),
            existingItems = listOf(mismatchExisting),
            priceMode = PriceMode.LOWEST,
        ).single()
        assertEquals(200.0, merged.deficitQty!!, absoluteTolerance = 1e-9)
        assertEquals(UnitType.MILLILITER, merged.unit)
        assertEquals(150L, merged.estCostMinor)

        // budgetCapMinor == 0L flags any positive checked item as over budget and defers nice-to-have
        val zeroCapItem = ResolvedShoppingItem(
            ShoppingListItem(ShoppingItemId("z1"), label = "Gum", priority = ShoppingPriority.NICE_TO_HAVE, checked = true),
            resolvedEstCostMinor = 100L, null, null,
        )
        val summary = planner.evaluateBasket(listOf(zeroCapItem), budgetCapMinor = 0L)
        assertEquals(100L, summary.overBudgetMinor)
        assertEquals(listOf(ShoppingItemId("z1")), planner.computeFitToBudgetDeferrals(listOf(zeroCapItem), 0L).map { it.item.id })
    }
}
