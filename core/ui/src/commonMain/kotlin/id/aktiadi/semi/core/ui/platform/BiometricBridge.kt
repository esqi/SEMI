package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable

enum class BiometricAvailability {
    AVAILABLE,
    NOT_ENROLLED,
    UNAVAILABLE,
}

sealed interface BiometricAuthResult {
    data object Success : BiometricAuthResult
    data object Cancelled : BiometricAuthResult
    data class Error(val message: String) : BiometricAuthResult
}

interface BiometricAuthenticator {
    fun availability(): BiometricAvailability
    fun authenticate(
        title: String,
        subtitle: String,
        onResult: (BiometricAuthResult) -> Unit,
    )
}

@Composable
expect fun rememberBiometricAuthenticator(): BiometricAuthenticator
