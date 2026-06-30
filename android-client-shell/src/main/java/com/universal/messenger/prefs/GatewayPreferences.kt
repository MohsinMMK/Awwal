package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.gatewaySettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_gateway_settings"
)

class GatewayPreferences(
    private val context: Context
) {
    val gatewayBaseUrlOverride: Flow<String?> = context.gatewaySettingsDataStore.data.map { prefs ->
        prefs[GATEWAY_BASE_URL_KEY]?.trim()?.takeIf { it.isNotEmpty() }
    }

    val gatewayApiKeyOverride: Flow<String?> = context.gatewaySettingsDataStore.data.map { prefs ->
        prefs[GATEWAY_API_KEY_KEY]?.trim()?.takeIf { it.isNotEmpty() }
    }

    val onboardingCompleted: Flow<Boolean> = context.gatewaySettingsDataStore.data.map { prefs ->
        prefs[ONBOARDING_COMPLETED_KEY] ?: false
    }

    suspend fun setGatewayBaseUrlOverride(url: String) {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_BASE_URL_KEY] = url.trim()
        }
    }

    suspend fun setGatewayApiKeyOverride(apiKey: String) {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_API_KEY_KEY] = apiKey.trim()
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[ONBOARDING_COMPLETED_KEY] = completed
        }
    }

    suspend fun clearGatewayBaseUrlOverride() {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_BASE_URL_KEY)
        }
    }

    suspend fun clearGatewayApiKeyOverride() {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    companion object {
        private val GATEWAY_BASE_URL_KEY = stringPreferencesKey("gateway_base_url")
        private val GATEWAY_API_KEY_KEY = stringPreferencesKey("gateway_api_key")
        private val ONBOARDING_COMPLETED_KEY = androidx.datastore.preferences.core.booleanPreferencesKey("onboarding_completed")
    }
}