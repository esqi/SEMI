package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import id.aktiadi.semi.core.domain.AppResult

@Composable
actual fun rememberGoogleSignInLauncher(
    onResult: (AppResult<String>) -> Unit,
): (() -> Unit)? = null
