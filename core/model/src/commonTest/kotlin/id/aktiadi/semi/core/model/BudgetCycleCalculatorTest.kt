package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class BudgetCycleCalculatorTest {
    private val utc = TimeZone.UTC

    private fun purchaseOn(year: Int, month: Int, day: Int, totalMinor: Long, id: String = "p"): Purchase =
        Purchase(
            id = PurchaseId(id),
            storeName = "Market",
            purchasedAtEpochMillis = LocalDate(year, month, day).atStartOfDayIn(utc).toEpochMilliseconds(),
            totalMinor = totalMinor,
        )

    @Test
    fun cycleStartDayOneUsesCalendarMonth() {
        val (start, end) = BudgetCycleCalculator.currentCycleRange(LocalDate(2026, 12, 15), 1)
        assertEquals(LocalDate(2026, 12, 1), start)
        assertEquals(LocalDate(2027, 1, 1), end)
    }

    @Test
    fun midMonthCycleBeforeAndAfterAnchor() {
        val (s1, e1) = BudgetCycleCalculator.currentCycleRange(LocalDate(2026, 12, 24), 25)
        assertEquals(LocalDate(2026, 11, 25), s1)
        assertEquals(LocalDate(2026, 12, 25), e1)

        val (s2, e2) = BudgetCycleCalculator.currentCycleRange(LocalDate(2026, 12, 25), 25)
        assertEquals(LocalDate(2026, 12, 25), s2)
        assertEquals(LocalDate(2027, 1, 25), e2)
    }

    @Test
    fun clampsInvalidStartDayAndSumsOnlyCyclePurchases() {
        val (start, end) = BudgetCycleCalculator.currentCycleRange(LocalDate(2026, 2, 10), 31)
        assertEquals(LocalDate(2026, 1, 28), start)
        assertEquals(LocalDate(2026, 2, 28), end)

        val purchases = listOf(
            purchaseOn(2026, 11, 24, 5000L, "before"),
            purchaseOn(2026, 11, 25, 1200L, "in1"),
            purchaseOn(2026, 12, 24, 800L, "in2"),
            purchaseOn(2026, 12, 25, 9999L, "after"),
        )
        assertEquals(
            2000L,
            BudgetCycleCalculator.sumCycleSpendMinor(purchases, LocalDate(2026, 12, 10), 25, utc),
        )
    }

    @Test
    fun filtersOutMismatchedCurrencyPurchases() {
        val ts = LocalDate(2026, 12, 10).atStartOfDayIn(utc).toEpochMilliseconds()
        val purchases = listOf(
            Purchase(PurchaseId("jpy"), storeName = "Gyomu", purchasedAtEpochMillis = ts, totalMinor = 1500L, currencyCode = "JPY"),
            Purchase(PurchaseId("idr"), storeName = "Indo", purchasedAtEpochMillis = ts, totalMinor = 50000L, currencyCode = "IDR"),
            Purchase(PurchaseId("legacy"), storeName = "NoCurr", purchasedAtEpochMillis = ts, totalMinor = 300L, currencyCode = null),
        )
        assertEquals(
            1800L,
            BudgetCycleCalculator.sumCycleSpendMinor(purchases, LocalDate(2026, 12, 10), 1, utc, currencyCode = "JPY"),
        )
    }
}
