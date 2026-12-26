package id.aktiadi.semi.core.ui.platform

import androidx.compose.ui.window.DialogProperties

actual fun lockDialogProperties(): DialogProperties = DialogProperties(
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false,
)
