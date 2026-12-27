package id.aktiadi.semi.core.ui.platform

import id.aktiadi.semi.core.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

expect object ThemePreferences {
    fun getThemeMode(): ThemeMode
    fun setThemeMode(mode: ThemeMode)
    fun applyPlatformStyle(mode: ThemeMode)
}

object ThemeController {
    private val _themeMode = MutableStateFlow(ThemePreferences.getThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun refreshFromStorage() {
        val stored = ThemePreferences.getThemeMode()
        _themeMode.value = stored
        ThemePreferences.applyPlatformStyle(stored)
    }

    fun setThemeMode(mode: ThemeMode) {
        ThemePreferences.setThemeMode(mode)
        _themeMode.value = mode
        ThemePreferences.applyPlatformStyle(mode)
    }
}
