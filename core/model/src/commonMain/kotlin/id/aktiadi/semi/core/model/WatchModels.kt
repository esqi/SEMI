package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object WatchSyncPaths {
    const val SNAPSHOT_PATH = "/semi/watch/snapshot"
    const val COMMAND_PATH = "/semi/watch/cmd"
    const val ACK_PATH = "/semi/watch/ack"
    const val SNAPSHOT_KEY = "snapshot"
    const val TIMESTAMP_KEY = "ts"
    const val ACK_KEY = "ack"
    const val COMMAND_KEY = "cmd"
    const val SCHEMA_VERSION = 1
    const val MAX_COMMAND_BYTES = 16 * 1024
    const val MAX_ACK_BYTES = 60 * 1024
}

/**
 * Flat command type enum so Kotlin kotlinx.serialization and Swift Codable
 * decode identically without custom polymorphic discriminator glue.
 */
@Serializable
enum class WatchCommandType {
    SUBTRACT_STOCK,
    UNDO_LAST_STOCK,
    TOGGLE_SHOPPING_ITEM,
    REQUEST_REFRESH,
}

@Serializable
data class WatchCommand(
    val requestId: String,
    val type: WatchCommandType,
    val ingredientId: String? = null,
    val itemId: String? = null,
    val checked: Boolean? = null,
    val schemaVersion: Int = WatchSyncPaths.SCHEMA_VERSION,
)

@Serializable
data class WatchShoppingItem(
    val itemId: String,
    val label: String,
    val subtitle: String? = null,
    val checked: Boolean = false,
    val priority: ShoppingPriority = ShoppingPriority.MUST_HAVE,
)

@Serializable
data class WatchSyncSnapshot(
    val signedIn: Boolean = false,
    val householdId: String = "",
    val householdName: String = "",
    val canEdit: Boolean = false,
    val updatedAtEpochMillis: Long = 0L,
    val stockItems: List<WidgetStockItem> = emptyList(),
    val lastStockAction: WidgetLastAction? = null,
    val shoppingItems: List<WatchShoppingItem> = emptyList(),
    val schemaVersion: Int = WatchSyncPaths.SCHEMA_VERSION,
) {
    fun toWidgetSnapshot(): WidgetStockSnapshot = WidgetStockSnapshot(
        householdId = householdId,
        householdName = householdName,
        canEdit = canEdit,
        items = stockItems,
        lastAction = lastStockAction,
    )
}

@Serializable
data class WatchActionAck(
    val requestId: String,
    val success: Boolean,
    val message: String,
    val snapshot: WatchSyncSnapshot? = null,
)

object WatchSyncCodec {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSnapshot(snapshot: WatchSyncSnapshot): String =
        json.encodeToString(snapshot)

    fun decodeSnapshot(raw: String?): WatchSyncSnapshot? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString<WatchSyncSnapshot>(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun encodeCommand(command: WatchCommand): String =
        json.encodeToString(command)

    fun decodeCommand(raw: String?): WatchCommand? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString<WatchCommand>(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun encodeAck(ack: WatchActionAck): String =
        json.encodeToString(ack)

    fun decodeAck(raw: String?): WatchActionAck? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString<WatchActionAck>(raw)
        } catch (_: Exception) {
            null
        }
    }
}

object WatchSyncSelector {
    const val MAX_WATCH_STOCK_ITEMS = 15
    const val MAX_WATCH_SHOPPING_ITEMS = 100
    private const val EPSILON = 1e-9

    fun selectStockItems(
        ingredients: List<Ingredient>,
        pinnedIds: Set<IngredientId>,
        today: LocalDate,
    ): List<WidgetStockItem> = WidgetStockSelector.selectItems(
        ingredients = ingredients,
        pinnedIds = pinnedIds,
        today = today,
        maxItems = MAX_WATCH_STOCK_ITEMS,
    )

    fun selectShoppingItems(
        items: List<ShoppingListItem>,
        ingredients: List<Ingredient> = emptyList(),
        stores: List<Store> = emptyList(),
    ): List<WatchShoppingItem> {
        if (items.isEmpty()) return emptyList()
        val ingredientsById = ingredients.associateBy { it.id }
        val storesById = stores.associateBy { it.id }

        val mapped = items.map { item ->
            val label = item.label.trim().ifBlank {
                item.ingredientId?.let { ingredientsById[it]?.name } ?: "Item"
            }
            val storeName = item.suggestedStoreName?.trim()?.takeIf { it.isNotBlank() }
                ?: item.suggestedStoreId?.let { storesById[it]?.name?.trim() }?.takeIf { it.isNotBlank() }
            val qtyText = formatShoppingQty(item)
            val subtitle = listOfNotNull(qtyText, storeName).joinToString(" • ").ifBlank { null }
            WatchShoppingItem(
                itemId = item.id.value,
                label = label,
                subtitle = subtitle,
                checked = item.checked,
                priority = item.priority,
            )
        }
        return sortShoppingItems(mapped).take(MAX_WATCH_SHOPPING_ITEMS)
    }

    fun sortShoppingItems(items: List<WatchShoppingItem>): List<WatchShoppingItem> =
        items.sortedWith(
            compareBy<WatchShoppingItem>(
                { if (it.checked) 1 else 0 },
                { if (it.priority == ShoppingPriority.MUST_HAVE) 0 else 1 },
                { it.label.lowercase() },
                { it.itemId },
            ),
        )

    fun applyOptimisticSubtract(
        snapshot: WatchSyncSnapshot,
        ingredientId: String,
    ): Pair<WatchSyncSnapshot, WidgetLastAction>? {
        if (!snapshot.signedIn || !snapshot.canEdit) return null
        val (nextWidget, action) = WidgetStockSelector.applyOptimisticSubtract(
            snapshot = snapshot.toWidgetSnapshot(),
            ingredientId = ingredientId,
        ) ?: return null
        return snapshot.copy(
            stockItems = nextWidget.items,
            lastStockAction = nextWidget.lastAction,
        ) to action
    }

    fun applyOptimisticUndo(snapshot: WatchSyncSnapshot): Pair<WatchSyncSnapshot, WidgetLastAction>? {
        if (!snapshot.signedIn || !snapshot.canEdit) return null
        val (nextWidget, action) = WidgetStockSelector.applyOptimisticUndo(
            snapshot = snapshot.toWidgetSnapshot(),
        ) ?: return null
        return snapshot.copy(
            stockItems = nextWidget.items,
            lastStockAction = nextWidget.lastAction,
        ) to action
    }

    fun applyOptimisticToggleShopping(
        snapshot: WatchSyncSnapshot,
        itemId: String,
        checked: Boolean,
    ): WatchSyncSnapshot? {
        if (!snapshot.signedIn || !snapshot.canEdit) return null
        val index = snapshot.shoppingItems.indexOfFirst { it.itemId == itemId }
        if (index < 0) return null
        val updated = snapshot.shoppingItems.toMutableList().apply {
            this[index] = this[index].copy(checked = checked)
        }
        return snapshot.copy(shoppingItems = sortShoppingItems(updated))
    }

    fun buildSnapshot(
        household: Household,
        canEdit: Boolean,
        ingredients: List<Ingredient>,
        pinnedIds: Set<IngredientId>,
        shoppingItems: List<ShoppingListItem>,
        stores: List<Store>,
        previousSnapshot: WatchSyncSnapshot?,
        today: LocalDate,
        updatedAtEpochMillis: Long,
    ): WatchSyncSnapshot = WatchSyncSnapshot(
        signedIn = true,
        householdId = household.id.value,
        householdName = household.name,
        canEdit = canEdit,
        updatedAtEpochMillis = updatedAtEpochMillis,
        stockItems = selectStockItems(ingredients, pinnedIds, today),
        lastStockAction = previousSnapshot?.lastStockAction?.takeIf { it.householdId == household.id.value },
        shoppingItems = selectShoppingItems(shoppingItems, ingredients, stores),
    )

    private fun formatShoppingQty(item: ShoppingListItem): String? {
        val packCount = item.suggestedPackCount?.takeIf { it > 0 }
        val packQty = item.suggestedPackQty?.takeIf { it > EPSILON }
        val unit = item.unit
        if (packCount != null && packQty != null && unit != null) {
            return "${packCount}×${QuantityFormatter.formatPretty(packQty, unit)}"
        }
        val deficit = item.deficitQty?.takeIf { it > EPSILON }
        if (deficit != null && unit != null) {
            return QuantityFormatter.formatPretty(deficit, unit)
        }
        if (packCount != null) {
            return "$packCount×"
        }
        return null
    }
}
