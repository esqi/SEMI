package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.StoreId

data class IngredientPriceSummary(
    val bestKnownStoreId: StoreId? = null,
    val bestKnownUnitPriceMinor: Long? = null,
    val latestUnitPriceMinor: Long? = null,
    val lastPurchasedAtEpochMillis: Long? = null,
)

class ComputePriceSummaryUseCase {
    /**
     * Aggregates an ingredient's [PriceHistoryEntry] list into denormalized best/latest fields.
     * - `latest`: max by `(purchasedAtEpochMillis, id.value)`.
     * - `best`: min by `unitPriceMinor`, preferring non-null `storeId`, then most recent purchase.
     */
    operator fun invoke(entries: List<PriceHistoryEntry>): IngredientPriceSummary {
        if (entries.isEmpty()) return IngredientPriceSummary()
        val valid = entries.filter { it.unitPriceMinor >= 0L }
        if (valid.isEmpty()) return IngredientPriceSummary()

        val latest = valid.maxWith(
            compareBy<PriceHistoryEntry> { it.purchasedAtEpochMillis }
                .thenBy { it.id.value },
        )
        // Prefer paid entries (> 0) for bestKnown so accidental/free 0 entries don't mask real store prices.
        val bestPool = valid.filter { it.unitPriceMinor > 0L }.ifEmpty { valid }
        val best = bestPool.minWith(
            compareBy<PriceHistoryEntry> { it.unitPriceMinor }
                .thenBy { if (it.storeId != null) 0 else 1 }
                .thenByDescending { it.purchasedAtEpochMillis }
                .thenByDescending { it.id.value },
        )
        return IngredientPriceSummary(
            bestKnownStoreId = best.storeId,
            bestKnownUnitPriceMinor = best.unitPriceMinor,
            latestUnitPriceMinor = latest.unitPriceMinor,
            lastPurchasedAtEpochMillis = latest.purchasedAtEpochMillis,
        )
    }
}
