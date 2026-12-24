package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.auth.auth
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

    fun configureIfNeeded(
        auth: FirebaseAuth = Firebase.auth,
        firestore: FirebaseFirestore = Firebase.firestore,
    ) {
        if (initialized) return
        withInitLock {
            if (initialized) return@withInitLock
            if (FirebaseEnvironment.isDebugBuild) {
                val host = FirebaseEnvironment.emulatorHost
                // Fail loudly on emulator misconfiguration so debug builds never silently hit live data.
                auth.useEmulator(host, AUTH_EMULATOR_PORT)
                firestore.useEmulator(host, FIRESTORE_EMULATOR_PORT)
            }
            initialized = true
        }
    }
}

internal fun Throwable.toAppError(): AppError {
    val msg = message ?: this::class.simpleName ?: "Unknown error"
    return when {
        msg.contains("PERMISSION_DENIED", ignoreCase = true) -> AppError.PermissionDenied(msg)
        msg.contains("UNAVAILABLE", ignoreCase = true) ||
            msg.contains("network", ignoreCase = true) -> AppError.OfflineRequired(msg)
        msg.contains("NOT_FOUND", ignoreCase = true) -> AppError.NotFound(msg)
        else -> AppError.Unknown(msg, this)
    }
}

internal suspend fun <T> runFirebaseCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppResult.Failure(e.toAppError())
}
