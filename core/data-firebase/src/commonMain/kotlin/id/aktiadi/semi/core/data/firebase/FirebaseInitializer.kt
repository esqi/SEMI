package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.analytics.analytics
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.crashlytics.crashlytics
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.firestore
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import kotlinx.coroutines.CancellationException

internal expect fun withInitLock(block: () -> Unit)

object FirebaseInitializer {
    const val AUTH_EMULATOR_PORT = 9099
    const val FIRESTORE_EMULATOR_PORT = 8080

    @kotlin.concurrent.Volatile
    private var initialized = false

    /** Zero-arg entrypoint so modules without GitLive Firebase on their classpath can initialize cleanly. */
    fun configureIfNeeded() {
        if (initialized) return
        configureIfNeeded(Firebase.auth, Firebase.firestore)
    }

    fun configureIfNeeded(
        auth: FirebaseAuth,
        firestore: FirebaseFirestore,
    ) {
        if (initialized) return
        withInitLock {
            if (initialized) return@withInitLock
            val isDebug = FirebaseEnvironment.isDebugBuild
            if (isDebug) {
                val host = FirebaseEnvironment.emulatorHost
                // Fail loudly on emulator misconfiguration so debug builds never silently hit live data.
                auth.useEmulator(host, AUTH_EMULATOR_PORT)
                firestore.useEmulator(host, FIRESTORE_EMULATOR_PORT)
            }
            val collectionEnabled = !isDebug
            try {
                Firebase.analytics.setAnalyticsCollectionEnabled(collectionEnabled)
            } catch (_: Exception) {
                // Best-effort telemetry setup; never block auth/firestore initialization.
            }
            try {
                Firebase.crashlytics.setCrashlyticsCollectionEnabled(collectionEnabled)
            } catch (_: Exception) {
                // Best-effort telemetry setup; never block auth/firestore initialization.
            }
            initialized = true
        }
    }
}

internal fun Throwable.toAppError(): AppError {
    val msg = message ?: this::class.simpleName ?: "Unknown error"
    return when {
        msg.contains("ERROR_INVALID_CREDENTIAL", ignoreCase = true) ||
            msg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) ||
            msg.contains("ERROR_WRONG_PASSWORD", ignoreCase = true) ||
            msg.contains("ERROR_USER_NOT_FOUND", ignoreCase = true) ->
            AppError.PermissionDenied("Incorrect email or password.")
        msg.contains("ERROR_EMAIL_ALREADY_IN_USE", ignoreCase = true) ||
            msg.contains("EMAIL_EXISTS", ignoreCase = true) ->
            AppError.Validation("An account with this email already exists.", field = "email")
        msg.contains("ERROR_WEAK_PASSWORD", ignoreCase = true) ->
            AppError.Validation("Password is too weak. Use at least 6 characters.", field = "password")
        msg.contains("ERROR_TOO_MANY_REQUESTS", ignoreCase = true) ||
            msg.contains("TOO_MANY_ATTEMPTS", ignoreCase = true) ->
            AppError.PermissionDenied("Too many attempts. Please wait a moment and try again.")
        msg.contains("ERROR_REQUIRES_RECENT_LOGIN", ignoreCase = true) ||
            msg.contains("REQUIRES_RECENT_LOGIN", ignoreCase = true) ->
            AppError.PermissionDenied("For your security, please sign out and sign back in before deleting your account.")
        msg.contains("ALREADY_EXISTS", ignoreCase = true) ->
            AppError.Validation("That item already exists.")
        msg.contains("PERMISSION_DENIED", ignoreCase = true) ||
            msg.contains("insufficient permissions", ignoreCase = true) ->
            AppError.PermissionDenied("You do not have permission to perform this action.")
        msg.contains("UNAVAILABLE", ignoreCase = true) ||
            msg.contains("offline", ignoreCase = true) ||
            msg.contains("network", ignoreCase = true) ->
            AppError.OfflineRequired("You appear to be offline. Please check your connection and try again.")
        msg.contains("NOT_FOUND", ignoreCase = true) ->
            AppError.NotFound("The requested item could not be found.")
        else -> AppError.Unknown("Something went wrong. Please try again.", this)
    }
}

internal suspend fun <T> runFirebaseCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppResult.Failure(e.toAppError())
}
