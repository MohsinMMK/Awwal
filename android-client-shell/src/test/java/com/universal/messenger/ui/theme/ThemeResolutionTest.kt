package com.universal.messenger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.universal.messenger.prefs.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** T5-F4: pure theme resolution, mirroring the official dynamic-color selection order. */
class ThemeResolutionTest {
    @Test
    fun resolveDarkThemeTruthTable() {
        assertFalse(resolveDarkTheme(ThemeMode.System, systemDark = false))
        assertTrue(resolveDarkTheme(ThemeMode.System, systemDark = true))
        assertFalse(resolveDarkTheme(ThemeMode.Light, systemDark = false))
        assertFalse(resolveDarkTheme(ThemeMode.Light, systemDark = true))
        assertTrue(resolveDarkTheme(ThemeMode.Dark, systemDark = false))
        assertTrue(resolveDarkTheme(ThemeMode.Dark, systemDark = true))
    }

    @Test
    fun applicationNightModeValues() {
        // UiModeManager.MODE_NIGHT_AUTO / NO / YES.
        assertEquals(0, applicationNightModeFor(ThemeMode.System))
        assertEquals(1, applicationNightModeFor(ThemeMode.Light))
        assertEquals(2, applicationNightModeFor(ThemeMode.Dark))
    }

    @Test
    fun supportsDynamicColorFromAndroid12() {
        assertFalse(supportsDynamicColor(30))
        assertTrue(supportsDynamicColor(31))
        assertTrue(supportsDynamicColor(36))
    }

    private val never: () -> ColorScheme = { fail("dynamic scheme must not be requested"); error("unreachable") }

    @Test
    fun brandSchemesWhenDynamicOff() {
        assertSame(LightColorScheme, selectColorScheme(false, false, 36, never, never))
        assertSame(DarkColorScheme, selectColorScheme(true, false, 36, never, never))
    }

    @Test
    fun brandSchemesWhenDynamicOnBelowAndroid12() {
        assertSame(LightColorScheme, selectColorScheme(false, true, 30, never, never))
        assertSame(DarkColorScheme, selectColorScheme(true, true, 30, never, never))
    }

    @Test
    fun dynamicSchemesOnAndroid12AndLater() {
        val dynamicLight = lightColorScheme(primary = Color(0xFF00FF00))
        val dynamicDark = lightColorScheme(primary = Color(0xFF0000FF))
        for (sdk in listOf(31, 36)) {
            assertSame(dynamicLight, selectColorScheme(false, true, sdk, { dynamicLight }, never))
            assertSame(dynamicDark, selectColorScheme(true, true, sdk, never, { dynamicDark }))
        }
    }
}
