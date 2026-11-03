package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// One DataStore instance per file per process (DataStore guide): a top-level delegate.
private val Context.awwalSystemSurfacesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_system_surfaces"
)

/** T4-F3: system-surface preferences (home-screen widget). */
class SystemSurfacePreferences(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.awwalSystemSurfacesDataStore)

    /** Message previews on the home-screen widget; on by default (Settings → Chat). */
    val showWidgetPreviews: Flow<Boolean> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it[SHOW_WIDGET_PREVIEWS] ?: true }
        .distinctUntilChanged()

    suspend fun setShowWidgetPreviews(show: Boolean) {
        dataStore.edit { it[SHOW_WIDGET_PREVIEWS] = show }
    }

    companion object {
        val SHOW_WIDGET_PREVIEWS = booleanPreferencesKey("show_widget_previews")
    }
}
