package id.aktiadi.semi.core.domain

/**
 * Privacy-safe analytics contract. Callers must never pass PII (emails, passwords,
 * display names, invite codes, or household names) in event names or parameters.
 */
interface AnalyticsTracker {
    fun logEvent(name: String, params: Map<String, Any> = emptyMap())
    fun logScreenView(screenName: String)
    fun setUserId(userId: String?)
    /** Note: under GitLive Firebase 3.0.0, passing `null` writes an empty string (`""`). */
    fun setUserProperty(name: String, value: String?)
}

/**
 * Privacy-safe crash and non-fatal error reporting contract.
 * Attach only opaque identifiers (e.g., UID, HouseholdId) and coarse context keys.
 */
interface ErrorReporter {
    fun setUserId(userId: String?)
    fun setCustomKey(key: String, value: String)
    fun log(message: String)
    fun recordNonFatal(throwable: Throwable, context: Map<String, String> = emptyMap())
}

object NoOpAnalyticsTracker : AnalyticsTracker {
    override fun logEvent(name: String, params: Map<String, Any>) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun setUserId(userId: String?) = Unit
    override fun setUserProperty(name: String, value: String?) = Unit
}

object NoOpErrorReporter : ErrorReporter {
    override fun setUserId(userId: String?) = Unit
    override fun setCustomKey(key: String, value: String) = Unit
    override fun log(message: String) = Unit
    override fun recordNonFatal(throwable: Throwable, context: Map<String, String>) = Unit
}

/** Stable, R8-safe analytics error category string. */
fun AppError.analyticsType(): String = when (this) {
    is AppError.Validation -> "validation"
    is AppError.PermissionDenied -> "permission_denied"
    is AppError.OfflineRequired -> "offline_required"
    is AppError.NotFound -> "not_found"
    is AppError.Unknown -> "unknown"
}

/**
 * Reports only unexpected [AppError.Unknown] failures that carry an underlying cause,
 * avoiding noisy Crashlytics issues for expected validation, permission, or offline errors.
 */
fun ErrorReporter.reportIfUnexpected(error: AppError, operation: String) {
    if (error is AppError.Unknown) {
        val cause = error.cause ?: return
        recordNonFatal(cause, mapOf("operation" to operation))
    }
}
