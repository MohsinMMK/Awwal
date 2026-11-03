package com.universal.messenger.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T5-F4: appearance DataStore defaults, round trip and forward compatibility. */
class AppearancePreferencesTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun defaultsRoundTripAndUnknownEnum() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tmpFolder.newFile("appearance.preferences_pb") }
        )
        val prefs = AppearancePreferences(dataStore)
        assertEquals(AppearanceSettings(ThemeMode.System, dynamicColor = false), prefs.settings.first())

        prefs.setThemeMode(ThemeMode.Dark)
        prefs.setDynamicColor(true)
        assertEquals(AppearanceSettings(ThemeMode.Dark, dynamicColor = true), prefs.settings.first())

        prefs.setThemeMode(ThemeMode.Light)
        assertEquals(ThemeMode.Light, prefs.settings.first().themeMode)

        // A value written by a future version falls back to System.
        dataStore.edit { it[AppearancePreferences.THEME_MODE] = "HighContrast" }
        assertEquals(ThemeMode.System, prefs.settings.first().themeMode)
        assertEquals(true, prefs.settings.first().dynamicColor)
    }
}
