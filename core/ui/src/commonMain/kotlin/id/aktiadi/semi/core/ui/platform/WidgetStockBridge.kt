package id.aktiadi.semi.core.ui.platform

import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import kotlinx.coroutines.flow.StateFlow

expect object WidgetStockBridge : WidgetSnapshotStore {
    override val pinnedVersion: StateFlow<Long>
    val snapshotFlow: StateFlow<WidgetStockSnapshot?>
    override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId>
    override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId>
    override fun loadSnapshot(): WidgetStockSnapshot?
    fun loadSnapshotJson(): String?
    override fun saveSnapshot(snapshot: WidgetStockSnapshot?)
    override fun clearOnSignOut()
}
