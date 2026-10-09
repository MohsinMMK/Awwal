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
    val apiKeyOverride: String? = null,
    val gatewayId: String? = null,
    val deviceId: String? = null,
    val credentialKind: GatewayCredentialKind = GatewayCredentialKind.LEGACY_OPERATOR
)

enum class GatewayCredentialKind {
    LEGACY_OPERATOR,
    DEVICE
}

class GatewayPreferences(
    private val context: Context
) {
    private val legacyKeystoreSecrets = KeystoreSecretStore(context, "awwal_gateway_api_key_v1")
    private val deviceKeystoreSecrets = KeystoreSecretStore(context, "awwal_gateway_device_token_v1")

    val connectionConfig: Flow<GatewayConnectionConfig> = context.gatewaySettingsDataStore.data.map { prefs ->
        GatewayConnectionConfig(
            baseUrlOverride = prefs[GATEWAY_BASE_URL_KEY]?.trim()?.takeIf { it.isNotEmpty() },
            apiKeyOverride = decryptStoredCredential(prefs),
            gatewayId = prefs[GATEWAY_ID_KEY]?.trim()?.takeIf { it.isNotEmpty() },
            deviceId = prefs[DEVICE_ID_KEY]?.trim()?.takeIf { it.isNotEmpty() },
            credentialKind = prefs[CREDENTIAL_KIND_KEY]
                ?.let { runCatching { GatewayCredentialKind.valueOf(it) }.getOrNull() }
                ?: GatewayCredentialKind.LEGACY_OPERATOR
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
            prefs.remove(DEVICE_TOKEN_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_ID_KEY)
            prefs.remove(DEVICE_ID_KEY)
            prefs.remove(CREDENTIAL_KIND_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun setGatewayApiKeyOverride(apiKey: String) {
        val encrypted = legacyKeystoreSecrets.encrypt(apiKey.trim())
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_API_KEY_ENCRYPTED_KEY] = encrypted
            prefs[CREDENTIAL_KIND_KEY] = GatewayCredentialKind.LEGACY_OPERATOR.name
            prefs.remove(DEVICE_TOKEN_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_ID_KEY)
            prefs.remove(DEVICE_ID_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    suspend fun setGatewayCredentialsOverride(url: String, apiKey: String) {
        val encrypted = legacyKeystoreSecrets.encrypt(apiKey.trim())
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_BASE_URL_KEY] = url.trim()
            prefs[GATEWAY_API_KEY_ENCRYPTED_KEY] = encrypted
            prefs[CREDENTIAL_KIND_KEY] = GatewayCredentialKind.LEGACY_OPERATOR.name
            prefs.remove(DEVICE_TOKEN_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_ID_KEY)
            prefs.remove(DEVICE_ID_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
    }

    suspend fun setDeviceCredentialsOverride(
        url: String,
        gatewayId: String,
        deviceId: String,
        deviceToken: String
    ) {
        require(gatewayId.isNotBlank() && deviceId.isNotBlank() && deviceToken.isNotBlank())
        val encrypted = deviceKeystoreSecrets.encrypt(deviceToken.trim())
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs[GATEWAY_BASE_URL_KEY] = url.trim()
            prefs[GATEWAY_ID_KEY] = gatewayId.trim()
            prefs[DEVICE_ID_KEY] = deviceId.trim()
            prefs[CREDENTIAL_KIND_KEY] = GatewayCredentialKind.DEVICE.name
            prefs[DEVICE_TOKEN_ENCRYPTED_KEY] = encrypted
            prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    /** Restore an exact previously observed override state after a superseded atomic install. */
    suspend fun restoreConnectionConfig(config: GatewayConnectionConfig) {
        val encrypted = config.apiKeyOverride?.let {
            when (config.credentialKind) {
                GatewayCredentialKind.DEVICE -> deviceKeystoreSecrets.encrypt(it.trim())
                GatewayCredentialKind.LEGACY_OPERATOR -> legacyKeystoreSecrets.encrypt(it.trim())
            }
        }
        context.gatewaySettingsDataStore.edit { prefs ->
            config.baseUrlOverride?.let { prefs[GATEWAY_BASE_URL_KEY] = it.trim() }
                ?: prefs.remove(GATEWAY_BASE_URL_KEY)
            prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(DEVICE_TOKEN_ENCRYPTED_KEY)
            if (encrypted != null) {
                val key = if (config.credentialKind == GatewayCredentialKind.DEVICE) {
                    DEVICE_TOKEN_ENCRYPTED_KEY
                } else {
                    GATEWAY_API_KEY_ENCRYPTED_KEY
                }
                prefs[key] = encrypted
            }
            config.gatewayId?.let { prefs[GATEWAY_ID_KEY] = it }
                ?: prefs.remove(GATEWAY_ID_KEY)
            config.deviceId?.let { prefs[DEVICE_ID_KEY] = it }
                ?: prefs.remove(DEVICE_ID_KEY)
            prefs[CREDENTIAL_KIND_KEY] = config.credentialKind.name
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun migrateGatewayApiKeyToEncryptedStore() {
        val prefs = context.gatewaySettingsDataStore.data.first()
        val existing = decryptLegacyApiKey(prefs[GATEWAY_API_KEY_ENCRYPTED_KEY])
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
            prefs.remove(DEVICE_TOKEN_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_ID_KEY)
            prefs.remove(DEVICE_ID_KEY)
            prefs.remove(CREDENTIAL_KIND_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    suspend fun clearGatewayApiKeyOverride() {
        context.gatewaySettingsDataStore.edit { prefs ->
            prefs.remove(GATEWAY_API_KEY_ENCRYPTED_KEY)
            prefs.remove(DEVICE_TOKEN_ENCRYPTED_KEY)
            prefs.remove(GATEWAY_ID_KEY)
            prefs.remove(DEVICE_ID_KEY)
            prefs.remove(CREDENTIAL_KIND_KEY)
            prefs.remove(GATEWAY_API_KEY_KEY)
        }
        clearLegacyEncryptedSharedPreferences()
    }

    private fun decryptStoredCredential(prefs: Preferences): String? {
        val kind = prefs[CREDENTIAL_KIND_KEY]
            ?.let { runCatching { GatewayCredentialKind.valueOf(it) }.getOrNull() }
            ?: GatewayCredentialKind.LEGACY_OPERATOR
        return when (kind) {
            GatewayCredentialKind.DEVICE -> decryptDeviceToken(prefs[DEVICE_TOKEN_ENCRYPTED_KEY])
            GatewayCredentialKind.LEGACY_OPERATOR -> decryptLegacyApiKey(
                prefs[GATEWAY_API_KEY_ENCRYPTED_KEY]
            ) ?: prefs[GATEWAY_API_KEY_KEY]?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun decryptLegacyApiKey(payload: String?): String? =
        runCatching {
            payload?.trim()?.takeIf { it.isNotEmpty() }?.let { legacyKeystoreSecrets.decrypt(it) }
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun decryptDeviceToken(payload: String?): String? =
        runCatching {
            payload?.trim()?.takeIf { it.isNotEmpty() }?.let { deviceKeystoreSecrets.decrypt(it) }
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
        private val DEVICE_TOKEN_ENCRYPTED_KEY = stringPreferencesKey("gateway_device_token_keystore")
        private val GATEWAY_ID_KEY = stringPreferencesKey("gateway_id")
        private val DEVICE_ID_KEY = stringPreferencesKey("gateway_device_id")
        private val CREDENTIAL_KIND_KEY = stringPreferencesKey("gateway_credential_kind")
        private val ONBOARDING_COMPLETED_KEY = androidx.datastore.preferences.core.booleanPreferencesKey("onboarding_completed")
    }
}
