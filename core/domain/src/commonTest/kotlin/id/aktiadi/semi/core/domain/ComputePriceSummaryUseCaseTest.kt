package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.PriceHistoryId
import id.aktiadi.semi.core.model.StoreId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ComputePriceSummaryUseCaseTest {
    private val useCase = ComputePriceSummaryUseCase()

    @Test
    fun emptyHistoryReturnsEmptySummary() {
        val summary = useCase(emptyList())
        assertNull(summary.bestKnownStoreId)
        assertNull(summary.bestKnownUnitPriceMinor)
        assertNull(summary.latestUnitPriceMinor)
        assertNull(summary.lastPurchasedAtEpochMillis)
    }

    @Test
    fun computesBestAndLatestWithStorePreferenceTieBreak() {
        val ing = IngredientId("milk")
        val entries = listOf(
            PriceHistoryEntry(PriceHistoryId("1"), ing, storeId = null, unitPriceMinor = 180L, purchasedAtEpochMillis = 1000L),
            PriceHistoryEntry(PriceHistoryId("2"), ing, storeId = StoreId("gyomu"), unitPriceMinor = 180L, purchasedAtEpochMillis = 900L),
            PriceHistoryEntry(PriceHistoryId("3"), ing, storeId = StoreId("aeon"), unitPriceMinor = 220L, purchasedAtEpochMillis = 2000L),
        )
        val summary = useCase(entries)
        assertEquals(StoreId("gyomu"), summary.bestKnownStoreId)
        assertEquals(180L, summary.bestKnownUnitPriceMinor)
        assertEquals(220L, summary.latestUnitPriceMinor)
        assertEquals(2000L, summary.lastPurchasedAtEpochMillis)
    }

    @Test
    fun recomputesAfterCheapestEntryRemoved() {
        val ing = IngredientId("milk")
        val remaining = listOf(
            PriceHistoryEntry(PriceHistoryId("3"), ing, storeId = StoreId("aeon"), unitPriceMinor = 220L, purchasedAtEpochMillis = 2000L),
        )
        val summary = useCase(remaining)
        assertEquals(StoreId("aeon"), summary.bestKnownStoreId)
        assertEquals(220L, summary.bestKnownUnitPriceMinor)
        assertEquals(220L, summary.latestUnitPriceMinor)
    }

    @Test
    fun ignoresZeroPriceForBestWhenPositivePricesExist() {
        val ing = IngredientId("milk")
        val withFree = listOf(
            PriceHistoryEntry(PriceHistoryId("free"), ing, storeId = StoreId("gift"), unitPriceMinor = 0L, purchasedAtEpochMillis = 3000L),
            PriceHistoryEntry(PriceHistoryId("paid"), ing, storeId = StoreId("gyomu"), unitPriceMinor = 190L, purchasedAtEpochMillis = 2000L),
        )
        val summary = useCase(withFree)
        assertEquals(StoreId("gyomu"), summary.bestKnownStoreId)
        assertEquals(190L, summary.bestKnownUnitPriceMinor)
        assertEquals(0L, summary.latestUnitPriceMinor)

        val onlyFree = listOf(
            PriceHistoryEntry(PriceHistoryId("free"), ing, storeId = StoreId("gift"), unitPriceMinor = 0L, purchasedAtEpochMillis = 3000L),
        )
        assertEquals(0L, useCase(onlyFree).bestKnownUnitPriceMinor)
    }
}
