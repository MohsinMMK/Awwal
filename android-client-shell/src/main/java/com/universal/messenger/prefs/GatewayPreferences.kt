@file:Suppress("DEPRECATION")

package com.universal.messenger.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.gatewaySettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_gateway_settings"
)

class GatewayPreferences(
    private val context: Context
) {
    private val encryptedSecrets: SharedPreferences by lazy { createEncryptedSecrets(context) }

    val gatewayBaseUrlOverride: Flow<String?> = context.gatewaySettingsDataStore.data.map { prefs ->
        prefs[GATEWAY_BASE_URL_KEY]?.trim()?.takeIf { it.isNotEmpty() }
    }

    val gatewayApiKeyOverride: Flow<String?> = context.gatewaySettingsDataStore.data.map { prefs ->
        encryptedSecrets.getString(GATEWAY_API_KEY_ENCRYPTED_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: prefs[GATEWAY_API_KEY_KEY]?.trim()?.takeIf { it.isNotEmpty() }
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
        encryptedSecrets.edit()
            .putString(GATEWAY_API_KEY_ENCRYPTED_KEY, apiKey.trim())
            .apply()
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    suspend fun migrateGatewayApiKeyToEncryptedStore() {
        val encrypted = encryptedSecrets.getString(GATEWAY_API_KEY_ENCRYPTED_KEY, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (encrypted != null) {
            context.gatewaySettingsDataStore.edit { prefs -> prefs.remove(GATEWAY_API_KEY_KEY) }
            return
        }
        val legacy = context.gatewaySettingsDataStore.data.first()[GATEWAY_API_KEY_KEY]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return
        encryptedSecrets.edit()
            .putString(GATEWAY_API_KEY_ENCRYPTED_KEY, legacy)
            .apply()
        context.gatewaySettingsDataStore.edit { prefs -> prefs.remove(GATEWAY_API_KEY_KEY) }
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
        encryptedSecrets.edit()
            .remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            .apply()
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    companion object {
        private const val ENCRYPTED_SECRETS_FILE = "awwal_secure_gateway_secrets"
        private const val GATEWAY_API_KEY_ENCRYPTED_KEY = "gateway_api_key"
        private val GATEWAY_BASE_URL_KEY = stringPreferencesKey("gateway_base_url")
        private val GATEWAY_API_KEY_KEY = stringPreferencesKey("gateway_api_key")
        private val ONBOARDING_COMPLETED_KEY = androidx.datastore.preferences.core.booleanPreferencesKey("onboarding_completed")

        // AndroidX Security Crypto 1.1.0 deprecates this API without a drop-in encrypted prefs replacement.
        // Keep encrypted migration stable here until custom Android Keystore-backed storage replaces it.
        private fun createEncryptedSecrets(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_SECRETS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
    }
}