package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IngredientMergeHelperTest {

    private fun ing(
        id: String,
        name: String,
        baseUnit: UnitType = UnitType.GRAM,
        mode: TrackingMode = TrackingMode.EXACT,
        cachedQty: Double = 0.0,
        stapleLevel: StapleLevel? = null,
        canonicalId: String? = null,
        form: IngredientForm = IngredientForm.OTHER,
    ) = Ingredient(
        id = IngredientId(id),
        name = name,
        defaultZone = StorageZone.FRIDGE,
        trackingMode = mode,
        baseUnit = baseUnit,
        canonicalIngredientId = canonicalId?.let(::CanonicalIngredientId),
        form = form,
        cachedTotalQty = cachedQty,
        stapleLevel = stapleLevel,
    )

    @Test
    fun canMerge_requiresSameUnitFamily_andDistinctIds() {
        val g = ing("a", "Flour", UnitType.GRAM)
        val kg = ing("b", "Bread Flour", UnitType.KILOGRAM)
        val ml = ing("c", "Milk", UnitType.MILLILITER)
        val pcs = ing("d", "Egg", UnitType.PIECE)
        val lvl = ing("e", "Oil", UnitType.MILLILITER, mode = TrackingMode.LEVEL, stapleLevel = StapleLevel.FULL)

        assertFalse(IngredientMergeHelper.canMerge(g, g))
        assertTrue(IngredientMergeHelper.canMerge(g, kg))
        assertFalse(IngredientMergeHelper.canMerge(g, ml))
        assertFalse(IngredientMergeHelper.canMerge(g, pcs))
        assertTrue(IngredientMergeHelper.canMerge(ml, lvl))
    }

    @Test
    fun findDuplicatePairs_detectsCanonicalExactPluralTypoSubsetAndCjk() {
        val items = listOf(
            ing("1", "Chicken Breast", canonicalId = "chicken_breast"),
            ing("2", "Dada Ayam", canonicalId = "chicken_breast"),
            ing("3", "Tomato", UnitType.PIECE),
            ing("4", "Tomatoes", UnitType.PIECE),
            ing("5", "Onions", UnitType.GRAM),
            ing("6", "Onino", UnitType.GRAM),
            ing("7", "Red Onion", UnitType.GRAM),
            ing("8", "Onion", UnitType.GRAM),
            ing("9", "Milk", UnitType.MILLILITER),
            ing("10", "Soy Sauce", UnitType.MILLILITER),
            ing("11", "醤油", UnitType.MILLILITER),
            ing("12", "濃口醤油", UnitType.MILLILITER),
            ing("13", "Salt", UnitType.GRAM),
            ing("14", "Salt", UnitType.MILLILITER), // incompatible unit family -> ignored
        )

        val pairs = IngredientMergeHelper.findDuplicatePairs(items, limit = 10)
        val idPairs = pairs.map { setOf(it.first.id.value, it.second.id.value) }

        assertTrue(setOf("1", "2") in idPairs)
        assertEquals("Same catalog ingredient", pairs.first { setOf(it.first.id.value, it.second.id.value) == setOf("1", "2") }.reason)
        assertTrue(setOf("3", "4") in idPairs)
        assertTrue(setOf("5", "6") in idPairs)
        assertTrue(setOf("7", "8") in idPairs)
        assertTrue(setOf("11", "12") in idPairs)
        assertFalse(setOf("13", "14") in idPairs)
    }

    @Test
    fun findDuplicatePairs_returnsEmptyWhenInsufficientItemsOrLimitZero() {
        assertTrue(IngredientMergeHelper.findDuplicatePairs(emptyList()).isEmpty())
        assertTrue(IngredientMergeHelper.findDuplicatePairs(listOf(ing("1", "Egg"))).isEmpty())
        assertTrue(
            IngredientMergeHelper.findDuplicatePairs(
                listOf(ing("1", "Egg"), ing("2", "Eggs")),
                limit = 0,
            ).isEmpty(),
        )
    }

    @Test
    fun mergeRecipeIngredients_deduplicatesCompatibleUnits_andMergesOptionalFlag() {
        val target = ing("t", "Yellow Onion", UnitType.GRAM, canonicalId = "onion_raw", form = IngredientForm.FRESH_WHOLE)
        val sourceId = IngredientId("s")
        val list = listOf(
            RecipeIngredient(ingredientId = IngredientId("t"), quantity = 200.0, unit = UnitType.GRAM, isOptional = true, ingredientName = "Yellow Onion"),
            RecipeIngredient(ingredientId = IngredientId("other"), quantity = 1.0, unit = UnitType.PIECE, isOptional = false, ingredientName = "Egg"),
            RecipeIngredient(ingredientId = sourceId, quantity = 0.5, unit = UnitType.KILOGRAM, isOptional = false, ingredientName = "Onion"),
        )

        val merged = IngredientMergeHelper.mergeRecipeIngredients(list, sourceId, target)
        assertEquals(2, merged.size)
        val targetEntry = merged[0]
        assertEquals(target.id, targetEntry.ingredientId)
        assertEquals(700.0, targetEntry.quantity, 1e-6)
        assertEquals(UnitType.GRAM, targetEntry.unit)
        assertFalse(targetEntry.isOptional)
        assertEquals(CanonicalIngredientId("onion_raw"), targetEntry.canonicalIngredientId)
        assertEquals(IngredientForm.FRESH_WHOLE, targetEntry.form)
    }

    @Test
    fun mergeRecipeIngredients_returnsSameListWhenSourceAbsent() {
        val target = ing("t", "Salt")
        val list = listOf(RecipeIngredient(IngredientId("x"), 5.0, UnitType.GRAM))
        assertEquals(list, IngredientMergeHelper.mergeRecipeIngredients(list, IngredientId("missing"), target))
    }

    @Test
    fun mergePurchaseLineItems_repointsSourceOnly() {
        val target = ing("t", "Olive Oil", UnitType.MILLILITER)
        val items = listOf(
            PurchaseLineItem(IngredientId("s"), 50_000L, 500.0, UnitType.MILLILITER, unitCostMinor = 100L, ingredientName = "Oil"),
            PurchaseLineItem(IngredientId("x"), 20_000L, 1.0, UnitType.PIECE, unitCostMinor = 20_000L, ingredientName = "Egg"),
        )

        val merged = IngredientMergeHelper.mergePurchaseLineItems(items, IngredientId("s"), target)
        assertEquals(IngredientId("t"), merged[0].ingredientId)
        assertEquals("Olive Oil", merged[0].ingredientName)
        assertEquals(50_000L, merged[0].totalPriceMinor)
        assertEquals(IngredientId("x"), merged[1].ingredientId)
    }

    @Test
    fun computeMergedStapleLevel_handlesLevelAndExactSources() {
        val targetExact = ing("t", "Rice", mode = TrackingMode.EXACT)
        assertNull(IngredientMergeHelper.computeMergedStapleLevel(targetExact, targetExact, 1))

        val targetLow = ing("t", "Oil", UnitType.MILLILITER, mode = TrackingMode.LEVEL, stapleLevel = StapleLevel.LOW)
        val sourceFull = ing("s", "Cooking Oil", UnitType.MILLILITER, mode = TrackingMode.LEVEL, stapleLevel = StapleLevel.FULL)
        assertEquals(StapleLevel.FULL, IngredientMergeHelper.computeMergedStapleLevel(targetLow, sourceFull, 1))

        val targetOut = ing("t", "Oil", UnitType.MILLILITER, mode = TrackingMode.LEVEL, stapleLevel = StapleLevel.OUT)
        val sourceExactWithStock = ing("s", "Oil", UnitType.MILLILITER, mode = TrackingMode.EXACT, cachedQty = 500.0)
        assertEquals(StapleLevel.FULL, IngredientMergeHelper.computeMergedStapleLevel(targetOut, sourceExactWithStock, 1))

        val sourceExactEmpty = ing("s", "Oil", UnitType.MILLILITER, mode = TrackingMode.EXACT, cachedQty = 0.0)
        assertEquals(StapleLevel.OUT, IngredientMergeHelper.computeMergedStapleLevel(targetOut, sourceExactEmpty, 0))
    }

    @Test
    fun planShoppingItemMerge_mergesPriorityUncheckedDeficitAndPackCount() {
        val target = ing("t", "Flour", UnitType.GRAM, canonicalId = "flour_all_purpose")
        val targetItem = ShoppingListItem(
            id = ShoppingItemId("item-t"),
            ingredientId = IngredientId("t"),
            label = "Flour",
            deficitQty = 500.0,
            suggestedPackCount = 1,
            unit = UnitType.GRAM,
            priority = ShoppingPriority.NICE_TO_HAVE,
            checked = true,
        )
        val sourceItem = ShoppingListItem(
            id = ShoppingItemId("item-s"),
            ingredientId = IngredientId("s"),
            label = "Tepung",
            deficitQty = 1.0,
            suggestedPackCount = 2,
            unit = UnitType.KILOGRAM,
            priority = ShoppingPriority.MUST_HAVE,
            checked = false,
        )

        val plan = assertNotNull(IngredientMergeHelper.planShoppingItemMerge(targetItem, listOf(sourceItem), target))
        assertEquals(ShoppingItemId("item-t"), plan.targetItem.id)
        assertEquals(listOf(ShoppingItemId("item-s")), plan.deleteIds)
        assertEquals(ShoppingPriority.MUST_HAVE, plan.targetItem.priority)
        assertFalse(plan.targetItem.checked)
        assertEquals(1000.0, assertNotNull(plan.targetItem.deficitQty), 1e-6)
        assertEquals(2, plan.targetItem.suggestedPackCount)
        assertEquals(CanonicalIngredientId("flour_all_purpose"), plan.targetItem.canonicalIngredientId)
    }

    @Test
    fun planShoppingItemMerge_withoutTargetItem_repointsUncheckedFirstAndDeletesExtras() {
        val target = ing("t", "Sugar", UnitType.GRAM)
        val sChecked = ShoppingListItem(
            id = ShoppingItemId("s1"),
            ingredientId = IngredientId("s"),
            label = "Sugar",
            deficitQty = 100.0,
            unit = UnitType.GRAM,
            priority = ShoppingPriority.NICE_TO_HAVE,
            checked = true,
        )
        val sUnchecked = ShoppingListItem(
            id = ShoppingItemId("s2"),
            ingredientId = IngredientId("s"),
            label = "Gula",
            deficitQty = 250.0,
            unit = UnitType.GRAM,
            priority = ShoppingPriority.NICE_TO_HAVE,
            checked = false,
        )

        val plan = assertNotNull(IngredientMergeHelper.planShoppingItemMerge(null, listOf(sChecked, sUnchecked), target))
        assertEquals(ShoppingItemId("s2"), plan.targetItem.id)
        assertEquals(listOf(ShoppingItemId("s1")), plan.deleteIds)
        assertFalse(plan.targetItem.checked)
        assertEquals(250.0, assertNotNull(plan.targetItem.deficitQty), 1e-6)
    }
}
