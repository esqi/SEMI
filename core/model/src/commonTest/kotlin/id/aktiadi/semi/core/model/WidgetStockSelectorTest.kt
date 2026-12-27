package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetStockSelectorTest {
    private val today = LocalDate(2026, 12, 27)

    private fun exact(
        id: String,
        name: String,
        qty: Double,
        unit: UnitType = UnitType.PIECE,
        expiry: LocalDate? = null,
    ) = Ingredient(
        id = IngredientId(id),
        name = name,
        defaultZone = StorageZone.FRIDGE,
        trackingMode = TrackingMode.EXACT,
        baseUnit = unit,
        cachedTotalQty = qty,
        nearestExpiry = expiry,
    )

    private fun level(
        id: String,
        name: String,
        staple: StapleLevel,
    ) = Ingredient(
        id = IngredientId(id),
        name = name,
        defaultZone = StorageZone.PANTRY,
        trackingMode = TrackingMode.LEVEL,
        baseUnit = UnitType.MILLILITER,
        stapleLevel = staple,
    )

    @Test
    fun selectsPinnedItemsFirstAndExcludesUnpinnedWhenPinsExist() {
        val ingredients = listOf(
            exact("i1", "Eggs", 6.0, expiry = LocalDate(2026, 12, 28)),
            exact("i2", "Milk", 1000.0, UnitType.MILLILITER, expiry = LocalDate(2026, 12, 30)),
            level("i3", "Soy Sauce", StapleLevel.FULL),
        )
        val selected = WidgetStockSelector.selectItems(
            ingredients = ingredients,
            pinnedIds = setOf(IngredientId("i2"), IngredientId("i3")),
            today = today,
        )
        assertEquals(listOf("i2", "i3"), selected.map { it.ingredientId })
        assertTrue(selected.all { it.isPinned })
        assertTrue(selected.first().isExpiringSoon)
        assertEquals("→ Low", selected.last().stepLabel)
    }

    @Test
    fun fallsBackToInStockAndExpiringFirstCappedAtMaxItems() {
        val ingredients = (1..8).map { idx ->
            exact(
                id = "i$idx",
                name = "Item $idx",
                qty = if (idx == 1) 0.0 else 5.0,
                expiry = if (idx == 8) LocalDate(2026, 12, 28) else null,
            )
        }
        val selected = WidgetStockSelector.selectItems(ingredients, emptySet(), today)
        assertEquals(WidgetStockSelector.MAX_WIDGET_ITEMS, selected.size)
        assertEquals("i8", selected.first().ingredientId)
        assertTrue(selected.none { it.ingredientId == "i1" })
        assertTrue(selected.none { it.isPinned })
    }

    @Test
    fun nextStapleStepDownFollowsExpectedOrder() {
        assertEquals(StapleLevel.LOW, WidgetStockSelector.nextStapleStepDown(StapleLevel.FULL))
        assertEquals(StapleLevel.OUT, WidgetStockSelector.nextStapleStepDown(StapleLevel.LOW))
        assertNull(WidgetStockSelector.nextStapleStepDown(StapleLevel.OUT))
        assertEquals(StapleLevel.LOW, WidgetStockSelector.nextStapleStepDown(null))
    }

    @Test
    fun optimisticSubtractAndUndoWorkForExactAndLevelItems() {
        val items = WidgetStockSelector.selectItems(
            ingredients = listOf(
                exact("egg", "Eggs", 1.0, UnitType.PIECE),
                level("oil", "Oil", StapleLevel.FULL),
                level("salt", "Salt", StapleLevel.OUT),
            ),
            pinnedIds = emptySet(),
            today = today,
        )
        val viewerSnapshot = WidgetStockSnapshot("h1", "Kitchen", canEdit = false, items = items)
        assertNull(WidgetStockSelector.applyOptimisticSubtract(viewerSnapshot, "egg"))

        val snapshot = viewerSnapshot.copy(canEdit = true)
        assertNull(WidgetStockSelector.applyOptimisticSubtract(snapshot, "salt"))
        assertNull(WidgetStockSelector.applyOptimisticSubtract(snapshot, "missing"))

        // Subtract EXACT item (clamped to 0) then undo
        val (afterEgg, eggAction) = assertNotNull(WidgetStockSelector.applyOptimisticSubtract(snapshot, "egg"))
        assertEquals(0.0, afterEgg.items.first { it.ingredientId == "egg" }.cachedTotalQty)
        assertEquals("Eggs −1 pcs", eggAction.summaryLabel)
        val (afterEggUndo, undoneEgg) = assertNotNull(WidgetStockSelector.applyOptimisticUndo(afterEgg))
        assertEquals(eggAction, undoneEgg)
        assertEquals(1.0, afterEggUndo.items.first { it.ingredientId == "egg" }.cachedTotalQty)
        assertNull(afterEggUndo.lastAction)

        // Step down LEVEL FULL -> LOW -> OUT then undo OUT -> LOW
        val (afterOil1, _) = assertNotNull(WidgetStockSelector.applyOptimisticSubtract(snapshot, "oil"))
        assertEquals(StapleLevel.LOW, afterOil1.items.first { it.ingredientId == "oil" }.stapleLevel)
        assertEquals("→ Out", afterOil1.items.first { it.ingredientId == "oil" }.stepLabel)
        val (afterOil2, _) = assertNotNull(WidgetStockSelector.applyOptimisticSubtract(afterOil1, "oil"))
        assertEquals(StapleLevel.OUT, afterOil2.items.first { it.ingredientId == "oil" }.stapleLevel)
        assertEquals("Out", afterOil2.items.first { it.ingredientId == "oil" }.stepLabel)
        val (afterOilUndo, _) = assertNotNull(WidgetStockSelector.applyOptimisticUndo(afterOil2))
        assertEquals(StapleLevel.LOW, afterOilUndo.items.first { it.ingredientId == "oil" }.stapleLevel)

        // JSON round-trip
        val json = Json.encodeToString(afterOil1)
        val decoded = Json.decodeFromString<WidgetStockSnapshot>(json)
        assertEquals(afterOil1, decoded)
    }

    @Test
    fun partialSubtractRecordsActualDeltaAndBlocksZeroOrCrossHouseholdUndo() {
        val items = WidgetStockSelector.selectItems(
            ingredients = listOf(
                exact("rice", "Rice", 50.0, UnitType.GRAM),
                exact("empty", "Empty Salt", 0.0, UnitType.GRAM),
            ),
            pinnedIds = emptySet(),
            today = today,
        )
        val snapshot = WidgetStockSnapshot("h1", "Kitchen", canEdit = true, items = items)
        assertNull(WidgetStockSelector.applyOptimisticSubtract(snapshot, "empty"))

        // Step for GRAM is 100 g, but only 50 g remain -> actual delta is 50 g, undo restores 50 g
        val (afterSub, action) = assertNotNull(WidgetStockSelector.applyOptimisticSubtract(snapshot, "rice"))
        assertEquals(50.0, action.subtractedQty)
        assertEquals(0.0, afterSub.items.first { it.ingredientId == "rice" }.cachedTotalQty)
        assertEquals("Rice −50 g", action.summaryLabel)
        assertNull(WidgetStockSelector.applyOptimisticSubtract(afterSub, "rice"))

        val (afterUndo, _) = assertNotNull(WidgetStockSelector.applyOptimisticUndo(afterSub))
        assertEquals(50.0, afterUndo.items.first { it.ingredientId == "rice" }.cachedTotalQty)

        // Cross-household lastAction cannot be undone on a different household
        val otherHousehold = afterSub.copy(householdId = "h2")
        assertNull(WidgetStockSelector.applyOptimisticUndo(otherHousehold))
    }

    @Test
    fun stableWidgetItemIdIsAlwaysNonNegativeAndDeterministic() {
        val samples = buildList {
            add("")
            add("牛乳")
            add("卵・バター")
            for (i in 0 until 1000) add("ing_$i")
        }
        val ids = samples.map { key ->
            val first = WidgetStockSelector.stableWidgetItemId(key)
            val second = WidgetStockSelector.stableWidgetItemId(key)
            assertEquals(first, second, "ID must be deterministic for '$key'")
            assertTrue(first >= 0L, "ID must be non-negative for '$key' (got $first)")
            assertTrue(first > -4611686018427387904L, "ID must stay outside Glance reserved range")
            first
        }
        assertEquals(samples.size, ids.toSet().size, "Sample IDs should be distinct")
    }
}
