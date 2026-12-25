package id.aktiadi.semi.core.model

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

object BudgetCycleCalculator {
    const val MIN_START_DAY = 1
    const val MAX_START_DAY = 28

    /**
     * Returns `[startInclusive, endExclusive)` for the budget cycle containing [today].
     * [cycleStartDay] is clamped into `1..28` to avoid short-month edge cases.
     */
    fun currentCycleRange(today: LocalDate, cycleStartDay: Int): Pair<LocalDate, LocalDate> {
        val safeDay = cycleStartDay.coerceIn(MIN_START_DAY, MAX_START_DAY)
        val anchorThisMonth = LocalDate(today.year, today.month, safeDay)
        return if (today.day >= safeDay) {
            anchorThisMonth to anchorThisMonth.plus(1, DateTimeUnit.MONTH)
        } else {
            anchorThisMonth.minus(1, DateTimeUnit.MONTH) to anchorThisMonth
        }
    }

    @OptIn(ExperimentalTime::class)
    fun sumCycleSpendMinor(
        purchases: List<Purchase>,
        today: LocalDate,
        cycleStartDay: Int,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        currencyCode: String? = null,
    ): Long {
        val (startInclusive, endExclusive) = currentCycleRange(today, cycleStartDay)
        val normalizedCurrency = currencyCode?.trim()?.uppercase()
        var total = 0L
        for (purchase in purchases) {
            val pCurrency = purchase.currencyCode?.trim()?.uppercase()
            if (normalizedCurrency != null && pCurrency != null && pCurrency != normalizedCurrency) continue
            val purchaseDate = Instant.fromEpochMilliseconds(purchase.purchasedAtEpochMillis)
                .toLocalDateTime(timeZone)
                .date
            if (purchaseDate >= startInclusive && purchaseDate < endExclusive && purchase.totalMinor > 0L) {
                total = saturatingAdd(total, purchase.totalMinor)
            }
        }
        return total
    }

    private fun saturatingAdd(a: Long, b: Long): Long =
        if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
}
