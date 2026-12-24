package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable

/**
 * Returns a platform action that opens the native share sheet for plain text.
 */
@Composable
expect fun rememberShareTextAction(): (text: String) -> Unit
