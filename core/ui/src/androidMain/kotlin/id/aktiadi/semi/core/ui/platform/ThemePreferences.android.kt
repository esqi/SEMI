package id.aktiadi.semi.core.ui.platform

import android.content.Context
import android.content.SharedPreferences
import id.aktiadi.semi.core.model.ThemeMode

private const val PREFS_NAME = "semi_ui_prefs"
private const val KEY_THEME_MODE = "theme_mode"

actual object ThemePreferences {
    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
        ThemeController.refreshFromStorage()
    }

    actual fun getThemeMode(): ThemeMode =
        ThemeMode.fromStoredName(prefs?.getString(KEY_THEME_MODE, null))

    actual fun setThemeMode(mode: ThemeMode) {
        prefs?.edit()?.putString(KEY_THEME_MODE, mode.name)?.apply()
    }

    actual fun applyPlatformStyle(mode: ThemeMode) = Unit
}
