package id.aktiadi.semi

import android.app.Application
import id.aktiadi.semi.core.data.firebase.FirebaseEnvironment
import id.aktiadi.semi.core.data.firebase.FirebaseInitializer
import id.aktiadi.semi.core.ui.platform.AppLockPreferences
import id.aktiadi.semi.core.ui.platform.FtuePreferences
import id.aktiadi.semi.core.ui.platform.ThemePreferences
import id.aktiadi.semi.core.ui.platform.WatchSyncBridge
import id.aktiadi.semi.core.ui.platform.WidgetStockBridge

/**
 * Thin Android bootstrap hook so `:androidApp` does not depend on `:core:data-firebase` directly.
 */
fun configureSemiAndroid(application: Application) {
    AppLockPreferences.init(application)
    FtuePreferences.init(application)
    ThemePreferences.init(application)
    WidgetStockBridge.init(application)
    WatchSyncBridge.init(application)
    FirebaseEnvironment.configure(application.applicationInfo)
    FirebaseInitializer.configureIfNeeded()
}
