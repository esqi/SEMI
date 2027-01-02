package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import id.aktiadi.semi.core.model.FeedbackDiagnostics

/**
 * Platform feedback capabilities: non-PII diagnostics, native email/share launch
 * (with optional compressed screenshot JPEG), and clipboard copy.
 */
data class PlatformFeedbackActions(
    val diagnostics: FeedbackDiagnostics,
    val sendEmail: (
        recipient: String,
        subject: String,
        body: String,
        screenshotJpeg: ByteArray?,
    ) -> Boolean,
    val copyToClipboard: (text: String) -> Boolean,
)

@Composable
expect fun rememberFeedbackActions(
    screen: String,
    themeMode: String,
): PlatformFeedbackActions
