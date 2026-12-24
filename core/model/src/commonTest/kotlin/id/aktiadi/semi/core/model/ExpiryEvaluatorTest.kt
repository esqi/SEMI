package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExpiryEvaluatorTest {

    private val today = LocalDate(2026, 12, 25)

    @Test
    fun classifiesExpiredSoonFreshAndMissing() {
        val expired = ExpiryEvaluator.evaluate(LocalDate(2026, 12, 23), today)
        assertEquals(ExpiryState.EXPIRED, expired.state)
        assertEquals("Expired 2d ago", expired.label)
        assertEquals(FreshnessStatus.PAST_SAFE_WINDOW, expired.badgeStatus)
        assertTrue(ExpiryEvaluator.isExpiringOrExpired(LocalDate(2026, 12, 23), today))

        val dueToday = ExpiryEvaluator.evaluate(today, today)
        assertEquals(ExpiryState.EXPIRING_SOON, dueToday.state)
        assertEquals("Expires today", dueToday.label)
        assertEquals(FreshnessStatus.EAT_TODAY, dueToday.badgeStatus)
        assertTrue(ExpiryEvaluator.isExpiringOrExpired(today, today))

        val inThreeDays = ExpiryEvaluator.evaluate(LocalDate(2026, 12, 28), today)
        assertEquals(ExpiryState.EXPIRING_SOON, inThreeDays.state)
        assertEquals("Expires in 3d", inThreeDays.label)
        assertEquals(FreshnessStatus.EAT_TODAY, inThreeDays.badgeStatus)
        assertTrue(ExpiryEvaluator.isExpiringOrExpired(LocalDate(2026, 12, 28), today))

        val fresh = ExpiryEvaluator.evaluate(LocalDate(2026, 12, 29), today)
        assertEquals(ExpiryState.FRESH, fresh.state)
        assertEquals("Expires in 4d", fresh.label)
        assertEquals(FreshnessStatus.SAFE, fresh.badgeStatus)
        assertFalse(ExpiryEvaluator.isExpiringOrExpired(LocalDate(2026, 12, 29), today))

        val none = ExpiryEvaluator.evaluate(null, today)
        assertEquals(ExpiryState.NO_EXPIRY, none.state)
        assertNull(none.badgeStatus)
        assertFalse(ExpiryEvaluator.isExpiringOrExpired(null, today))
    }
}
