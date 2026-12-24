package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import id.aktiadi.semi.core.domain.AppResult

/**
 * Returns a launcher callback that initiates Google Sign-In and invokes [onResult]
 * with the Google ID token, or `null` when Google Sign-In is unavailable on the
 * current platform or build configuration (e.g., iOS without native SDK or CI placeholder).
 */
@Composable
expect fun rememberGoogleSignInLauncher(
    onResult: (AppResult<String>) -> Unit,
): (() -> Unit)?
