package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

enum class ExpiryState { EXPIRED, EXPIRING_SOON, FRESH, NO_EXPIRY }

data class ExpiryAssessment(
    val state: ExpiryState,
    val daysUntilExpiry: Int?,
    val label: String,
    val badgeStatus: FreshnessStatus?,
)

object ExpiryEvaluator {
    const val EXPIRING_SOON_DAYS = 3

    fun evaluate(expiryDate: LocalDate?, today: LocalDate): ExpiryAssessment {
        if (expiryDate == null) {
            return ExpiryAssessment(
                state = ExpiryState.NO_EXPIRY,
                daysUntilExpiry = null,
                label = "",
                badgeStatus = null,
            )
        }
        val days = today.daysUntil(expiryDate)
        return when {
            days < 0 -> ExpiryAssessment(
                state = ExpiryState.EXPIRED,
                daysUntilExpiry = days,
                label = "Expired ${-days}d ago",
                badgeStatus = FreshnessStatus.PAST_SAFE_WINDOW,
            )
            days == 0 -> ExpiryAssessment(
                state = ExpiryState.EXPIRING_SOON,
                daysUntilExpiry = 0,
                label = "Expires today",
                badgeStatus = FreshnessStatus.EAT_TODAY,
            )
            days <= EXPIRING_SOON_DAYS -> ExpiryAssessment(
                state = ExpiryState.EXPIRING_SOON,
                daysUntilExpiry = days,
                label = "Expires in ${days}d",
                badgeStatus = FreshnessStatus.EAT_TODAY,
            )
            else -> ExpiryAssessment(
                state = ExpiryState.FRESH,
                daysUntilExpiry = days,
                label = "Expires in ${days}d",
                badgeStatus = FreshnessStatus.SAFE,
            )
        }
    }

    fun isExpiringOrExpired(expiryDate: LocalDate?, today: LocalDate): Boolean {
        val state = evaluate(expiryDate, today).state
        return state == ExpiryState.EXPIRED || state == ExpiryState.EXPIRING_SOON
    }
}

@OptIn(ExperimentalTime::class)
fun todayLocalDate(timeZone: TimeZone = TimeZone.currentSystemDefault()): LocalDate =
    Clock.System.now().toLocalDateTime(timeZone).date
