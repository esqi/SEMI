package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.analytics.FirebaseAnalytics
import dev.gitlive.firebase.analytics.FirebaseAnalyticsEvents
import dev.gitlive.firebase.analytics.FirebaseAnalyticsParam
import dev.gitlive.firebase.crashlytics.FirebaseCrashlytics
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.ErrorReporter
import kotlinx.coroutines.CancellationException

internal object TelemetrySanitizer {
    const val MAX_NAME_LENGTH = 40
    const val MAX_PARAM_VALUE_LENGTH = 100
    const val MAX_USER_PROPERTY_NAME_LENGTH = 24
    const val MAX_USER_PROPERTY_VALUE_LENGTH = 36
    const val MAX_PARAMS = 25
    const val MAX_LOG_LENGTH = 500

    private val RESERVED_PREFIXES = listOf("firebase_", "google_", "ga_")

    fun sanitizeKey(raw: String, maxLength: Int = MAX_NAME_LENGTH): String {
        val cleaned = buildString {
            for (ch in raw.lowercase()) {
                when {
                    ch in 'a'..'z' || ch in '0'..'9' || ch == '_' -> append(ch)
                    ch == '-' || ch == ' ' || ch == '.' -> append('_')
                }
            }
        }.trim('_')
        val alphaPrefixed = when {
            cleaned.isEmpty() -> "e_unnamed"
            cleaned.first() in 'a'..'z' -> cleaned
            else -> "e_$cleaned"
        }
        val safe = if (RESERVED_PREFIXES.any { alphaPrefixed.startsWith(it) }) {
            "app_$alphaPrefixed"
        } else {
            alphaPrefixed
        }
        return safe.take(maxLength)
    }

    fun sanitizeParams(params: Map<String, Any>): Map<String, Any> {
        val result = linkedMapOf<String, Any>()
        for ((key, value) in params) {
            if (result.size >= MAX_PARAMS) break
            val sanitizedKey = sanitizeKey(key)
            val sanitizedValue: Any = when (value) {
                is String -> value.take(MAX_PARAM_VALUE_LENGTH)
                is Int -> value.toLong()
                is Long -> value
                is Double -> if (value.isFinite()) value else continue
                is Float -> if (value.isFinite()) value.toDouble() else continue
                is Boolean -> value.toString()
                else -> value.toString().take(MAX_PARAM_VALUE_LENGTH)
            }
            result[sanitizedKey] = sanitizedValue
        }
        return result
    }

    fun sanitizeStringMap(context: Map<String, String>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for ((key, value) in context) {
            if (result.size >= MAX_PARAMS) break
            result[sanitizeKey(key)] = value.take(MAX_PARAM_VALUE_LENGTH)
        }
        return result
    }
}

class FirebaseAnalyticsTracker(
    private val analytics: FirebaseAnalytics,
    private val isEnabled: () -> Boolean = { !FirebaseEnvironment.isDebugBuild },
) : AnalyticsTracker {

    override fun logEvent(name: String, params: Map<String, Any>) {
        if (!isEnabled()) return
        runTelemetrySafely {
            val eventName = TelemetrySanitizer.sanitizeKey(name)
            val sanitizedParams = TelemetrySanitizer.sanitizeParams(params)
            analytics.logEvent(eventName, sanitizedParams.ifEmpty { null })
        }
    }

    override fun logScreenView(screenName: String) {
        if (!isEnabled()) return
        runTelemetrySafely {
            val sanitized = TelemetrySanitizer.sanitizeKey(screenName)
            analytics.logEvent(
                FirebaseAnalyticsEvents.SCREEN_VIEW,
                mapOf(
                    FirebaseAnalyticsParam.SCREEN_NAME to sanitized,
                    FirebaseAnalyticsParam.SCREEN_CLASS to sanitized,
                ),
            )
        }
    }

    override fun setUserId(userId: String?) {
        if (!isEnabled()) return
        runTelemetrySafely {
            analytics.setUserId(userId?.take(TelemetrySanitizer.MAX_PARAM_VALUE_LENGTH))
        }
    }

    /** Note: GitLive 3.0.0 requires non-null String, so `null` writes `""`. */
    override fun setUserProperty(name: String, value: String?) {
        if (!isEnabled()) return
        runTelemetrySafely {
            analytics.setUserProperty(
                TelemetrySanitizer.sanitizeKey(name, TelemetrySanitizer.MAX_USER_PROPERTY_NAME_LENGTH),
                value.orEmpty().take(TelemetrySanitizer.MAX_USER_PROPERTY_VALUE_LENGTH),
            )
        }
    }
}

class FirebaseErrorReporter(
    private val crashlytics: FirebaseCrashlytics,
    private val isEnabled: () -> Boolean = { !FirebaseEnvironment.isDebugBuild },
) : ErrorReporter {

    override fun setUserId(userId: String?) {
        if (!isEnabled()) return
        runTelemetrySafely {
            crashlytics.setUserId(userId.orEmpty().take(TelemetrySanitizer.MAX_PARAM_VALUE_LENGTH))
        }
    }

    override fun setCustomKey(key: String, value: String) {
        if (!isEnabled()) return
        runTelemetrySafely {
            crashlytics.setCustomKey(
                TelemetrySanitizer.sanitizeKey(key),
                value.take(TelemetrySanitizer.MAX_PARAM_VALUE_LENGTH),
            )
        }
    }

    override fun log(message: String) {
        if (!isEnabled()) return
        runTelemetrySafely {
            crashlytics.log(message.take(TelemetrySanitizer.MAX_LOG_LENGTH))
        }
    }

    override fun recordNonFatal(throwable: Throwable, context: Map<String, String>) {
        if (!isEnabled()) return
        runTelemetrySafely {
            val sanitizedContext = TelemetrySanitizer.sanitizeStringMap(context)
            if (sanitizedContext.isEmpty()) {
                crashlytics.recordException(throwable)
            } else {
                // Scope keys to this exception rather than polluting global session keys.
                crashlytics.recordException(throwable, sanitizedContext)
            }
        }
    }
}

private inline fun runTelemetrySafely(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Telemetry must never crash or disrupt user flows.
    }
}
