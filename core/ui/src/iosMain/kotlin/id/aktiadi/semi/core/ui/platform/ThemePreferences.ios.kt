package id.aktiadi.semi.core.ui.platform

import id.aktiadi.semi.core.model.ThemeMode
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private const val KEY_THEME_MODE = "semi_theme_mode"

actual object ThemePreferences {
    actual fun getThemeMode(): ThemeMode =
        ThemeMode.fromStoredName(NSUserDefaults.standardUserDefaults.stringForKey(KEY_THEME_MODE))

    actual fun setThemeMode(mode: ThemeMode) {
        NSUserDefaults.standardUserDefaults.setObject(mode.name, forKey = KEY_THEME_MODE)
    }

    actual fun applyPlatformStyle(mode: ThemeMode) {
        val style = when (mode) {
            ThemeMode.AUTO -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            ThemeMode.LIGHT -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            ThemeMode.DARK -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        dispatch_async(dispatch_get_main_queue()) {
            UIApplication.sharedApplication.connectedScenes.forEach { scene ->
                val windowScene = scene as? UIWindowScene ?: return@forEach
                windowScene.windows.forEach { windowObj ->
                    (windowObj as? UIWindow)?.overrideUserInterfaceStyle = style
                }
            }
        }
    }
}
