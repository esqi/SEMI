package id.aktiadi.semi.wear

import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.WatchActionAck
import id.aktiadi.semi.core.model.WatchShoppingItem
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import id.aktiadi.semi.core.model.WidgetStockItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WearStateReducerTest {
    private fun sampleSnapshot(canEdit: Boolean = true) = WatchSyncSnapshot(
        signedIn = true,
        householdId = "h1",
        householdName = "Kitchen",
        canEdit = canEdit,
        updatedAtEpochMillis = 100L,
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
            WatchShoppingItem("s1", "Milk", "1×1 L • Market", checked = false, ShoppingPriority.MUST_HAVE),
            WatchShoppingItem("s2", "Bread", null, checked = true, ShoppingPriority.MUST_HAVE),
        ),
    )

    @Test
    fun hideCheckedFiltersCompletedItemsAndTracksUncheckedCount() {
        val state = WearUiState(snapshot = sampleSnapshot())
        assertEquals(1, state.uncheckedCount)
        assertEquals(2, state.visibleShoppingItems.size)

        val hidden = WearStateReducer.toggleHideChecked(state)
        assertTrue(hidden.hideChecked)
        assertEquals(listOf("s1"), hidden.visibleShoppingItems.map { it.itemId })
    }

    @Test
    fun optimisticSubtractUndoAndFailureRollbackWork() {
        val initial = WearUiState(snapshot = sampleSnapshot())
        val (afterSub, rollback) = WearStateReducer.applyOptimisticSubtract(initial, "egg")
        assertNotNull(rollback)
        assertTrue(afterSub.isSyncing)
        assertEquals(3.0, afterSub.snapshot?.stockItems?.first()?.cachedTotalQty)

        val failed = WearStateReducer.applyFailure(afterSub, "Offline", rollback)
        assertFalse(failed.isSyncing)
        assertTrue(failed.isError)
        assertEquals(4.0, failed.snapshot?.stockItems?.first()?.cachedTotalQty)

        val (afterSub2, _) = WearStateReducer.applyOptimisticSubtract(initial, "egg")
        val (afterUndo, undoRollback) = WearStateReducer.applyOptimisticUndo(afterSub2)
        assertNotNull(undoRollback)
        assertEquals(4.0, afterUndo.snapshot?.stockItems?.first()?.cachedTotalQty)

        val acked = WearStateReducer.applyAck(
            afterUndo,
            WatchActionAck("r1", success = true, message = "Undid"),
            undoRollback,
        )
        assertFalse(acked.isSyncing)
        assertFalse(acked.isError)
        assertEquals("Undid", acked.statusMessage)
    }

    @Test
    fun optimisticShoppingToggleReordersAndViewerIsBlocked() {
        val initial = WearUiState(snapshot = sampleSnapshot())
        val (afterToggle, rollback) = WearStateReducer.applyOptimisticToggleShopping(initial, "s1", true)
        assertNotNull(rollback)
        assertEquals(0, afterToggle.uncheckedCount)
        assertTrue(afterToggle.snapshot?.shoppingItems?.first { it.itemId == "s1" }?.checked == true)

        val viewer = WearUiState(snapshot = sampleSnapshot(canEdit = false))
        val (_, viewerRollback) = WearStateReducer.applyOptimisticToggleShopping(viewer, "s1", true)
        assertEquals(null, viewerRollback)
    }

    @Test
    fun levelItemWithBackupsAutoOpensOptimisticallyAndUndoes() {
        val snap = WatchSyncSnapshot(
            signedIn = true,
            householdId = "h1",
            householdName = "Kitchen",
            canEdit = true,
            updatedAtEpochMillis = 100L,
            stockItems = listOf(
                WidgetStockItem(
                    ingredientId = "oil",
                    name = "Oil",
                    trackingMode = TrackingMode.LEVEL,
                    cachedTotalQty = 2000.0,
                    baseUnit = UnitType.MILLILITER,
                    stapleLevel = StapleLevel.LOW,
                    isPinned = false,
                    isExpiringSoon = false,
                    formattedQty = "Low • +1 backup (2 L)",
                    stepLabel = "Open next",
                    activeBatchCount = 2,
                ),
            ),
        )
        val (afterSub, rollback) = WearStateReducer.applyOptimisticSubtract(WearUiState(snapshot = snap), "oil")
        assertNotNull(rollback)
        val item = afterSub.snapshot!!.stockItems.single()
        assertEquals(StapleLevel.FULL, item.stapleLevel)
        assertEquals(1, item.activeBatchCount)
        assertEquals("Full • 1 L", item.formattedQty)

        val (afterUndo, undoRollback) = WearStateReducer.applyOptimisticUndo(afterSub)
        assertNotNull(undoRollback)
        val reverted = afterUndo.snapshot!!.stockItems.single()
        assertEquals(StapleLevel.LOW, reverted.stapleLevel)
        assertEquals(2, reverted.activeBatchCount)
        assertEquals("Low • +1 backup (2 L)", reverted.formattedQty)
    }
}
