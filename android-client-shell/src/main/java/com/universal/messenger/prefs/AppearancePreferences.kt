package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** T5-F4: in-app theme choice. "System default" is the recommended default (dark theme guide). */
enum class ThemeMode { System, Light, Dark }

/** T5-F4: appearance preferences. Dynamic color is opt-in so the Awwal brand palette is the default. */
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false
)

// One DataStore instance per file per process (DataStore guide): a top-level delegate.
private val Context.awwalAppearanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_appearance"
)

class AppearancePreferences(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.awwalAppearanceDataStore)

    val settings: Flow<AppearanceSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            AppearanceSettings(
                themeMode = prefs[THEME_MODE]?.let { stored ->
                    ThemeMode.entries.firstOrNull { it.name == stored }
                } ?: ThemeMode.System,
                dynamicColor = prefs[DYNAMIC_COLOR] ?: false
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[DYNAMIC_COLOR] = enabled }
    }

    companion object {
        internal val THEME_MODE = stringPreferencesKey("theme_mode")
        internal val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    }
}
