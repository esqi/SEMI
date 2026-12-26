package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable

/**
 * Intercepts system Back presses on platforms that support it (Android).
 */
@Composable
expect fun PlatformBackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit,
)
