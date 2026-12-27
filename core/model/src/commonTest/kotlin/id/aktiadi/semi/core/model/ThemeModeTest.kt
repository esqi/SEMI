package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeModeTest {
    @Test
    fun resolvesDarkThemeAccordingToModeAndSystemSetting() {
        assertFalse(ThemeMode.AUTO.resolveDarkTheme(systemInDarkTheme = false))
        assertTrue(ThemeMode.AUTO.resolveDarkTheme(systemInDarkTheme = true))
        assertFalse(ThemeMode.LIGHT.resolveDarkTheme(systemInDarkTheme = false))
        assertFalse(ThemeMode.LIGHT.resolveDarkTheme(systemInDarkTheme = true))
        assertTrue(ThemeMode.DARK.resolveDarkTheme(systemInDarkTheme = false))
        assertTrue(ThemeMode.DARK.resolveDarkTheme(systemInDarkTheme = true))
    }

    @Test
    fun parsesStoredNameWithAutoFallback() {
        assertEquals(ThemeMode.AUTO, ThemeMode.fromStoredName(null))
        assertEquals(ThemeMode.AUTO, ThemeMode.fromStoredName("UNKNOWN"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStoredName("LIGHT"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStoredName("DARK"))
        assertEquals("Auto", ThemeMode.AUTO.displayLabel)
        assertEquals("Light", ThemeMode.LIGHT.displayLabel)
        assertEquals("Dark", ThemeMode.DARK.displayLabel)
    }
}
