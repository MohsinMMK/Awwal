package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.gatewaySettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_gateway_settings"
)

data class GatewayConnectionConfig(
    val baseUrlOverride: String? = null,
    val apiKeyOverride: String? = null
)

class GatewayPreferences(
    private val context: Context
) {
    private val keystoreSecrets = KeystoreSecretStore(context)

    val connectionConfig: Flow<GatewayConnectionConfig> = context.gatewaySettingsDataStore.data.map { prefs ->
        GatewayConnectionConfig(
            baseUrlOverride = prefs[GATEWAY_BASE_URL_KEY]?.trim()?.takeIf { it.isNotEmpty() },
            apiKeyOverride = decryptStoredApiKey(prefs[GATEWAY_API_KEY_ENCRYPTED_KEY])
                ?: prefs[GATEWAY_API_KEY_KEY]?.trim()?.takeIf { it.isNotEmpty() }
        )
    }
        .distinctUntilChanged()

    val gatewayBaseUrlOverride: Flow<String?> = connectionConfig.map { it.baseUrlOverride }
    val gatewayApiKeyOverride: Flow<String?> = connectionConfig.map { it.apiKeyOverride }

    val onboardingCompleted: Flow<Boolean> = context.gatewaySettingsDataStore.data.map { prefs ->
        prefs[ONBOARDING_COMPLETED_KEY] ?: false
    }

    suspend fun setGatewayBaseUrlOverride(url: String) {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_BASE_URL_KEY] = url.trim()
            prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun setGatewayApiKeyOverride(apiKey: String) {
        val encrypted = keystoreSecrets.encrypt(apiKey.trim())
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_API_KEY_ENCRYPTED_KEY] = encrypted
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    suspend fun setGatewayCredentialsOverride(url: String, apiKey: String) {
        val encrypted = keystoreSecrets.encrypt(apiKey.trim())
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_BASE_URL_KEY] = url.trim()
            prefs[GATEWAY_API_KEY_ENCRYPTED_KEY] = encrypted
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    /** Restore an exact previously observed override state after a superseded atomic install. */
    suspend fun restoreConnectionConfig(config: GatewayConnectionConfig) {
        val encrypted = config.apiKeyOverride?.let { keystoreSecrets.encrypt(it.trim()) }
        context.gatewaySettingsDataStore.edit { prefs ->
            config.baseUrlOverride?.let { prefs[GATEWAY_BASE_URL_KEY] = it.trim() }
                ?: prefs.remove(GATEWAY_BASE_URL_KEY)
            encrypted?.let { prefs[GATEWAY_API_KEY_ENCRYPTED_KEY] = it }
                ?: prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun migrateGatewayApiKeyToEncryptedStore() {
        val prefs = context.gatewaySettingsDataStore.data.first()
        val existing = decryptStoredApiKey(prefs[GATEWAY_API_KEY_ENCRYPTED_KEY])
        if (!existing.isNullOrBlank()) {
            context.gatewaySettingsDataStore.edit { store -> store.remove(GATEWAY_API_KEY_KEY) }
            return
        }

        val legacyPlain = prefs[GATEWAY_API_KEY_KEY]?.trim()?.takeIf { it.isNotEmpty() }
        val legacyFromDeprecatedStore = readLegacyEncryptedSharedPreferences()
        val source = legacyPlain ?: legacyFromDeprecatedStore ?: return

        setGatewayApiKeyOverride(source)
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[ONBOARDING_COMPLETED_KEY] = completed
        }
    }

    suspend fun clearGatewayBaseUrlOverride() {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_BASE_URL_KEY)
            prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun clearGatewayApiKeyOverride() {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    private fun decryptStoredApiKey(payload: String?): String? =
        runCatching {
            payload?.trim()?.takeIf { it.isNotEmpty() }?.let { keystoreSecrets.decrypt(it) }
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    @Suppress("DEPRECATION")
    private fun readLegacyEncryptedSharedPreferences(): String? = runCatching {
        val masterKey = androidx.security.crypto.MasterKey.Builder(context)
            .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM)
            .build()
        val legacy = androidx.security.crypto.EncryptedSharedPreferences.create(
            context,
            LEGACY_ENCRYPTED_SECRETS_FILE,
            masterKey,
            androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        legacy.getString(LEGACY_GATEWAY_API_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun clearLegacyEncryptedSharedPreferences() {
        runCatching {
            context.deleteSharedPreferences(LEGACY_ENCRYPTED_SECRETS_FILE)
        }
    }

    companion object {
        private const val LEGACY_ENCRYPTED_SECRETS_FILE = "awwal_secure_gateway_secrets"
        private const val LEGACY_GATEWAY_API_KEY = "gateway_api_key"
        private val GATEWAY_BASE_URL_KEY = stringPreferencesKey("gateway_base_url")
        private val GATEWAY_API_KEY_KEY = stringPreferencesKey("gateway_api_key")
        private val GATEWAY_API_KEY_ENCRYPTED_KEY = stringPreferencesKey("gateway_api_key_keystore")
        private val ONBOARDING_COMPLETED_KEY = androidx.datastore.preferences.core.booleanPreferencesKey("onboarding_completed")
    }
}
