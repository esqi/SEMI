package id.aktiadi.semi.core.ui.platform

import androidx.compose.ui.window.DialogProperties

/**
 * Full-screen non-dismissable [DialogProperties] for [id.aktiadi.semi.core.ui.components.AppLockOverlay].
 * Uses `decorFitsSystemWindows = false` on Android so the lock surface renders edge-to-edge behind
 * system bars and display cutouts.
 */
expect fun lockDialogProperties(): DialogProperties
