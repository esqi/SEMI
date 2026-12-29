package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class WidgetStockItem(
    val ingredientId: String,
    val name: String,
    val trackingMode: TrackingMode,
    val cachedTotalQty: Double,
    val baseUnit: UnitType,
    val stapleLevel: StapleLevel?,
    val isPinned: Boolean,
    val isExpiringSoon: Boolean,
    val formattedQty: String,
    val stepLabel: String,
)

@Serializable
data class WidgetLastAction(
    val householdId: String,
    val ingredientId: String,
    val ingredientName: String,
    val trackingMode: TrackingMode,
    val unit: UnitType,
    val subtractedQty: Double = 0.0,
    val previousStapleLevel: StapleLevel? = null,
    val summaryLabel: String,
)

@Serializable
data class WidgetStockSnapshot(
    val householdId: String,
    val householdName: String,
    val canEdit: Boolean,
    val items: List<WidgetStockItem>,
    val lastAction: WidgetLastAction? = null,
)

object WidgetStockSelector {
    const val MAX_WIDGET_ITEMS = 6
    private const val EPSILON = 1e-9

    /**
     * Deterministic non-negative 63-bit FNV-1a ID safe for Jetpack Glance LazyColumn
     * (Glance reserves item IDs <= -4611686018427387904L and throws IllegalArgumentException).
     */
    fun stableWidgetItemId(value: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (ch in value) {
            hash = hash xor ch.code.toLong()
            hash *= 0x100000001b3L
        }
        return hash and Long.MAX_VALUE
    }

    fun selectItems(
        ingredients: List<Ingredient>,
        pinnedIds: Set<IngredientId>,
        today: LocalDate,
        maxItems: Int = MAX_WIDGET_ITEMS,
    ): List<WidgetStockItem> {
        if (ingredients.isEmpty() || maxItems <= 0) return emptyList()
        val pinned = ingredients.filter { it.id in pinnedIds }
        val chosen = if (pinned.isNotEmpty()) {
            pinned.sortedWith(
                compareBy<Ingredient>(
                    { if (ExpiryEvaluator.isExpiringOrExpired(it.nearestExpiry, today)) 0 else 1 },
                    { it.nearestExpiry ?: LocalDate(9999, 12, 31) },
                    { it.name.lowercase() },
                ),
            )
        } else {
            ingredients.sortedWith(
                compareBy<Ingredient>(
                    { if (isInStock(it)) 0 else 1 },
                    { if (ExpiryEvaluator.isExpiringOrExpired(it.nearestExpiry, today)) 0 else 1 },
                    { it.nearestExpiry ?: LocalDate(9999, 12, 31) },
                    { it.name.lowercase() },
                ),
            )
        }

        return chosen.take(maxItems).map { ing ->
            val isPinned = ing.id in pinnedIds
            val expiring = ExpiryEvaluator.isExpiringOrExpired(ing.nearestExpiry, today)
            val safeQty = if (ing.cachedTotalQty.isFinite()) ing.cachedTotalQty.coerceAtLeast(0.0) else 0.0
            WidgetStockItem(
                ingredientId = ing.id.value,
                name = ing.name,
                trackingMode = ing.trackingMode,
                cachedTotalQty = safeQty,
                baseUnit = ing.baseUnit,
                stapleLevel = ing.stapleLevel,
                isPinned = isPinned,
                isExpiringSoon = expiring,
                formattedQty = formatStockQty(ing.trackingMode, safeQty, ing.baseUnit, ing.stapleLevel),
                stepLabel = formatStepLabel(ing.trackingMode, ing.baseUnit, ing.stapleLevel),
            )
        }
    }

    fun nextStapleStepDown(current: StapleLevel?): StapleLevel? = when (current) {
        StapleLevel.FULL -> StapleLevel.LOW
        StapleLevel.LOW -> StapleLevel.OUT
        StapleLevel.OUT -> null
        null -> StapleLevel.LOW
    }

    fun applyOptimisticSubtract(
        snapshot: WidgetStockSnapshot,
        ingredientId: String,
    ): Pair<WidgetStockSnapshot, WidgetLastAction>? {
        if (!snapshot.canEdit) return null
        val index = snapshot.items.indexOfFirst { it.ingredientId == ingredientId }
        if (index < 0) return null
        val target = snapshot.items[index]

        val (updatedItem, action) = when (target.trackingMode) {
            TrackingMode.EXACT -> {
                if (target.cachedTotalQty <= EPSILON) return null
                val step = target.baseUnit.quickAdjustStepBaseQty
                val nextQty = (target.cachedTotalQty - step).coerceAtLeast(0.0)
                val actualSubtracted = target.cachedTotalQty - nextQty
                if (actualSubtracted <= EPSILON) return null
                val nextItem = target.copy(
                    cachedTotalQty = nextQty,
                    formattedQty = formatStockQty(target.trackingMode, nextQty, target.baseUnit, null),
                )
                val stepText = QuantityFormatter.formatCompactNumber(actualSubtracted) + " " + target.baseUnit.label
                nextItem to WidgetLastAction(
                    householdId = snapshot.householdId,
                    ingredientId = target.ingredientId,
                    ingredientName = target.name,
                    trackingMode = TrackingMode.EXACT,
                    unit = target.baseUnit,
                    subtractedQty = actualSubtracted,
                    summaryLabel = "${target.name} −$stepText",
                )
            }
            TrackingMode.LEVEL -> {
                val nextLevel = nextStapleStepDown(target.stapleLevel) ?: return null
                val nextItem = target.copy(
                    stapleLevel = nextLevel,
                    formattedQty = formatStockQty(target.trackingMode, 0.0, target.baseUnit, nextLevel),
                    stepLabel = formatStepLabel(target.trackingMode, target.baseUnit, nextLevel),
                )
                nextItem to WidgetLastAction(
                    householdId = snapshot.householdId,
                    ingredientId = target.ingredientId,
                    ingredientName = target.name,
                    trackingMode = TrackingMode.LEVEL,
                    unit = target.baseUnit,
                    previousStapleLevel = target.stapleLevel ?: StapleLevel.FULL,
                    summaryLabel = "${target.name} → ${levelLabel(nextLevel)}",
                )
            }
        }

        val updatedItems = snapshot.items.toMutableList().apply { this[index] = updatedItem }
        return snapshot.copy(items = updatedItems, lastAction = action) to action
    }

    fun applyOptimisticUndo(snapshot: WidgetStockSnapshot): Pair<WidgetStockSnapshot, WidgetLastAction>? {
        if (!snapshot.canEdit) return null
        val action = snapshot.lastAction ?: return null
        if (action.householdId != snapshot.householdId) return null

        val index = snapshot.items.indexOfFirst { it.ingredientId == action.ingredientId }
        val updatedItems = if (index >= 0) {
            val target = snapshot.items[index]
            val reverted = when (action.trackingMode) {
                TrackingMode.EXACT -> {
                    val restoredQty = (target.cachedTotalQty + action.subtractedQty).coerceAtLeast(0.0)
                    target.copy(
                        cachedTotalQty = restoredQty,
                        formattedQty = formatStockQty(target.trackingMode, restoredQty, target.baseUnit, null),
                    )
                }
                TrackingMode.LEVEL -> {
                    val prev = action.previousStapleLevel ?: StapleLevel.FULL
                    target.copy(
                        stapleLevel = prev,
                        formattedQty = formatStockQty(target.trackingMode, 0.0, target.baseUnit, prev),
                        stepLabel = formatStepLabel(target.trackingMode, target.baseUnit, prev),
                    )
                }
            }
            snapshot.items.toMutableList().apply { this[index] = reverted }
        } else {
            snapshot.items
        }
        return snapshot.copy(items = updatedItems, lastAction = null) to action
    }

    fun formatStockQty(
        trackingMode: TrackingMode,
        qty: Double,
        baseUnit: UnitType,
        stapleLevel: StapleLevel?,
    ): String = when (trackingMode) {
        TrackingMode.EXACT -> QuantityFormatter.formatPretty(qty.coerceAtLeast(0.0), baseUnit)
        TrackingMode.LEVEL -> levelLabel(stapleLevel)
    }

    fun formatStepLabel(
        trackingMode: TrackingMode,
        baseUnit: UnitType,
        stapleLevel: StapleLevel?,
    ): String = when (trackingMode) {
        TrackingMode.EXACT -> "−${QuantityFormatter.formatCompactNumber(baseUnit.quickAdjustStepBaseQty)} ${baseUnit.label}"
        TrackingMode.LEVEL -> when (nextStapleStepDown(stapleLevel)) {
            StapleLevel.LOW -> "→ Low"
            StapleLevel.OUT -> "→ Out"
            StapleLevel.FULL -> "→ Full"
            null -> "Out"
        }
    }

    private fun isInStock(ingredient: Ingredient): Boolean = when (ingredient.trackingMode) {
        TrackingMode.EXACT -> ingredient.cachedTotalQty > EPSILON
        TrackingMode.LEVEL -> ingredient.stapleLevel != null && ingredient.stapleLevel != StapleLevel.OUT
    }

    private fun levelLabel(level: StapleLevel?): String = when (level) {
        StapleLevel.FULL -> "Full"
        StapleLevel.LOW -> "Low"
        StapleLevel.OUT -> "Out"
        null -> "Unknown"
    }
}
