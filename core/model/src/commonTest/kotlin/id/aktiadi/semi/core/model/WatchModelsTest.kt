package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchModelsTest {
    private val today = LocalDate(2026, 12, 29)

    @Test
    fun codecRoundTripsSnapshotCommandAndAck() {
        val snapshot = WatchSyncSnapshot(
            signedIn = true,
            householdId = "h1",
            householdName = "Kitchen",
            canEdit = true,
            updatedAtEpochMillis = 123456L,
            stockItems = listOf(
                WidgetStockItem(
                    ingredientId = "i1",
                    name = "Eggs",
                    trackingMode = TrackingMode.EXACT,
                    cachedTotalQty = 6.0,
                    baseUnit = UnitType.PIECE,
                    stapleLevel = null,
                    isPinned = true,
                    isExpiringSoon = false,
                    formattedQty = "6 pcs",
                    stepLabel = "−1 pcs",
                ),
            ),
            shoppingItems = listOf(
                WatchShoppingItem(
                    itemId = "s1",
                    label = "Milk",
                    subtitle = "1×1 L • Market",
                    checked = false,
                    priority = ShoppingPriority.MUST_HAVE,
                ),
            ),
        )
        val encodedSnapshot = WatchSyncCodec.encodeSnapshot(snapshot)
        assertEquals(snapshot, WatchSyncCodec.decodeSnapshot(encodedSnapshot))

        val cmd = WatchCommand(
            requestId = "req-1",
            type = WatchCommandType.TOGGLE_SHOPPING_ITEM,
            itemId = "s1",
            checked = true,
        )
        assertEquals(cmd, WatchSyncCodec.decodeCommand(WatchSyncCodec.encodeCommand(cmd)))

        val ack = WatchActionAck(
            requestId = "req-1",
            success = true,
            message = "Checked Milk",
            snapshot = snapshot,
        )
        assertEquals(ack, WatchSyncCodec.decodeAck(WatchSyncCodec.encodeAck(ack)))

        assertNull(WatchSyncCodec.decodeSnapshot("not-json"))
        assertNull(WatchSyncCodec.decodeCommand(""))
        assertNull(WatchSyncCodec.decodeAck(null))
    }

    @Test
    fun stockSelectorCapsAt15AndPrioritizesPinnedAndExpiring() {
        val ingredients = (1..20).map { idx ->
            Ingredient(
                id = IngredientId("ing-$idx"),
                name = "Item ${idx.toString().padStart(2, '0')}",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.PIECE,
                cachedTotalQty = 2.0,
                nearestExpiry = if (idx == 20) today else null,
            )
        }
        val selected = WatchSyncSelector.selectStockItems(ingredients, emptySet(), today)
        assertEquals(15, selected.size)
        assertEquals("ing-20", selected.first().ingredientId)

        val pinned = WatchSyncSelector.selectStockItems(ingredients, setOf(IngredientId("ing-18")), today)
        assertEquals(1, pinned.size)
        assertEquals("ing-18", pinned.first().ingredientId)
        assertTrue(pinned.first().isPinned)
    }

    @Test
    fun shoppingSelectorSortsUncheckedFirstThenPriorityThenLabel() {
        val store = Store(StoreId("st1"), "Fresh Mart")
        val items = listOf(
            ShoppingListItem(ShoppingItemId("1"), label = "Apple", checked = true, priority = ShoppingPriority.MUST_HAVE),
            ShoppingListItem(ShoppingItemId("2"), label = "Chips", checked = false, priority = ShoppingPriority.NICE_TO_HAVE),
            ShoppingListItem(
                ShoppingItemId("3"),
                label = "Milk",
                checked = false,
                priority = ShoppingPriority.MUST_HAVE,
                suggestedPackCount = 2,
                suggestedPackQty = 1000.0,
                unit = UnitType.MILLILITER,
                suggestedStoreId = StoreId("st1"),
            ),
            ShoppingListItem(
                ShoppingItemId("4"),
                label = "Bread",
                checked = false,
                priority = ShoppingPriority.MUST_HAVE,
                deficitQty = 1.0,
                unit = UnitType.PIECE,
                suggestedStoreName = "Bakery",
            ),
        )
        val result = WatchSyncSelector.selectShoppingItems(items, emptyList(), listOf(store))
        assertEquals(listOf("4", "3", "2", "1"), result.map { it.itemId })
        assertEquals("1 pcs • Bakery", result[0].subtitle)
        assertTrue(result[1].subtitle?.contains("Fresh Mart") == true)
        assertEquals("2×1 L • Fresh Mart", result[1].subtitle)
    }

    @Test
    fun optimisticSubtractUndoAndToggleWorkAndRespectPermissions() {
        val snapshot = WatchSyncSnapshot(
            signedIn = true,
            householdId = "h1",
            householdName = "Home",
            canEdit = true,
            stockItems = listOf(
                WidgetStockItem(
                    ingredientId = "egg",
                    name = "Eggs",
                    trackingMode = TrackingMode.EXACT,
                    cachedTotalQty = 4.0,
                    baseUnit = UnitType.PIECE,
                    stapleLevel = null,
                    isPinned = false,
                    isExpiringSoon = false,
                    formattedQty = "4 pcs",
                    stepLabel = "−1 pcs",
                ),
            ),
            shoppingItems = listOf(
                WatchShoppingItem("s1", "Butter", checked = false, priority = ShoppingPriority.MUST_HAVE),
                WatchShoppingItem("s2", "Eggs", checked = false, priority = ShoppingPriority.MUST_HAVE),
            ),
        )

        val (afterSub, subAction) = assertNotNull(WatchSyncSelector.applyOptimisticSubtract(snapshot, "egg"))
        assertEquals(3.0, afterSub.stockItems.first().cachedTotalQty)
        assertEquals("egg", subAction.ingredientId)

        val (afterUndo, _) = assertNotNull(WatchSyncSelector.applyOptimisticUndo(afterSub))
        assertEquals(4.0, afterUndo.stockItems.first().cachedTotalQty)
        assertNull(afterUndo.lastStockAction)

        val afterCheck = assertNotNull(WatchSyncSelector.applyOptimisticToggleShopping(snapshot, "s1", true))
        assertEquals(listOf("s2", "s1"), afterCheck.shoppingItems.map { it.itemId })
        assertTrue(afterCheck.shoppingItems.last().checked)

        val viewer = snapshot.copy(canEdit = false)
        assertNull(WatchSyncSelector.applyOptimisticSubtract(viewer, "egg"))
        assertNull(WatchSyncSelector.applyOptimisticUndo(afterSub.copy(canEdit = false)))
        assertNull(WatchSyncSelector.applyOptimisticToggleShopping(viewer, "s1", true))

        val signedOut = snapshot.copy(signedIn = false)
        assertNull(WatchSyncSelector.applyOptimisticSubtract(signedOut, "egg"))
        assertNull(WatchSyncSelector.applyOptimisticToggleShopping(signedOut, "s1", true))
    }

    @Test
    fun levelStapleSummaryBackupsLowCheckAndAutoOpenWorkAcrossModels() {
        val oilWithBackup = Ingredient(
            id = IngredientId("oil"),
            name = "Oil",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.LEVEL,
            baseUnit = UnitType.MILLILITER,
            cachedTotalQty = 2000.0,
            activeBatchCount = 2,
            stapleLevel = StapleLevel.LOW,
        )
        assertEquals(1, oilWithBackup.unopenedBackupCount)
        assertEquals(false, oilWithBackup.isLowOrOut())
        assertEquals(
            "Low • +1 backup (2 L)",
            formatLevelStockSummary(StapleLevel.LOW, 2000.0, UnitType.MILLILITER, 2),
        )
        assertEquals(
            "Full • +2 backups",
            formatLevelStockSummary(StapleLevel.FULL, 0.0, UnitType.MILLILITER, 3),
        )
        assertEquals(
            "Low • 500 mL",
            formatLevelStockSummary(StapleLevel.LOW, 500.0, UnitType.MILLILITER, 1),
        )
        assertEquals(
            "Unknown",
            formatLevelStockSummary(null, 0.0, UnitType.MILLILITER, 0),
        )
        assertEquals(
            "Out",
            formatLevelStockSummary(StapleLevel.OUT, 500.0, UnitType.MILLILITER, 2),
        )

        val oilNoBackup = oilWithBackup.copy(activeBatchCount = 1)
        assertEquals(0, oilNoBackup.unopenedBackupCount)
        assertTrue(oilNoBackup.isLowOrOut())

        val selected = WidgetStockSelector.selectItems(listOf(oilWithBackup), emptySet(), today)
        val item = selected.single()
        assertEquals("Low • +1 backup (2 L)", item.formattedQty)
        assertEquals("Open next", item.stepLabel)
        assertEquals(2, item.activeBatchCount)

        val widgetSnap = WidgetStockSnapshot("h1", "Home", true, listOf(item))
        val (opened, openAction) = assertNotNull(WidgetStockSelector.applyOptimisticSubtract(widgetSnap, "oil"))
        assertEquals(StapleLevel.FULL, opened.items.single().stapleLevel)
        assertEquals(1, opened.items.single().activeBatchCount)
        assertEquals("Oil → Opened last backup", openAction.summaryLabel)

        val (undone, _) = assertNotNull(WidgetStockSelector.applyOptimisticUndo(opened))
        assertEquals(StapleLevel.LOW, undone.items.single().stapleLevel)
        assertEquals(2, undone.items.single().activeBatchCount)
        assertEquals(2000.0, undone.items.single().cachedTotalQty)

        // Last container reaching Out clears count and qty.
        val lastItem = item.copy(activeBatchCount = 1, cachedTotalQty = 500.0)
        val (outSnap, outAction) = assertNotNull(
            WidgetStockSelector.applyOptimisticSubtract(WidgetStockSnapshot("h1", "Home", true, listOf(lastItem)), "oil"),
        )
        assertEquals(StapleLevel.OUT, outSnap.items.single().stapleLevel)
        assertEquals(0, outSnap.items.single().activeBatchCount)
        assertEquals(0.0, outSnap.items.single().cachedTotalQty)
        assertEquals("Out", outSnap.items.single().formattedQty)
        assertEquals("Oil → Out", outAction.summaryLabel)

        // FULL -> LOW preserves activeBatchCount and cachedTotalQty; 3->2 decrements backups cleanly.
        val threeFull = item.copy(stapleLevel = StapleLevel.FULL, activeBatchCount = 3, cachedTotalQty = 0.0)
        val (lowThree, _) = assertNotNull(
            WidgetStockSelector.applyOptimisticSubtract(WidgetStockSnapshot("h1", "Home", true, listOf(threeFull)), "oil"),
        )
        assertEquals(StapleLevel.LOW, lowThree.items.single().stapleLevel)
        assertEquals(3, lowThree.items.single().activeBatchCount)
        assertEquals("Low • +2 backups", lowThree.items.single().formattedQty)

        val (openedTwo, openedTwoAction) = assertNotNull(WidgetStockSelector.applyOptimisticSubtract(lowThree, "oil"))
        assertEquals(StapleLevel.FULL, openedTwo.items.single().stapleLevel)
        assertEquals(2, openedTwo.items.single().activeBatchCount)
        assertEquals("Full • +1 backup", openedTwo.items.single().formattedQty)
        assertEquals("Oil → Opened backup (1 left)", openedTwoAction.summaryLabel)
    }
}
