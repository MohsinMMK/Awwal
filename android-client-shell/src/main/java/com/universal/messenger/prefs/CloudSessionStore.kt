package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.first

private val Context.awwalCloudDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_cloud_session"
)

data class StoredCloudSession(
    val accessToken: String,
    val refreshToken: String,
    val refreshExpiresAt: Long,
    val accountId: String,
    val email: String,
    val displayName: String,
    val accessExpiresAt: Long = 0L
)

class CloudSessionStore(private val context: Context) {
    private val accessSecrets = KeystoreSecretStore(context, "awwal_cloud_access_token_v1")
    private val refreshSecrets = KeystoreSecretStore(context, "awwal_cloud_refresh_token_v1")

    suspend fun read(): StoredCloudSession? {
        val prefs = context.awwalCloudDataStore.data.first()
        val access = decrypt(accessSecrets, prefs[ACCESS_TOKEN]) ?: return null
        val refresh = decrypt(refreshSecrets, prefs[REFRESH_TOKEN]) ?: return null
        val expiresAt = prefs[REFRESH_EXPIRES_AT] ?: return null
        if (expiresAt <= System.currentTimeMillis()) {
            clear()
            return null
        }
        return StoredCloudSession(
            accessToken = access,
            refreshToken = refresh,
            refreshExpiresAt = expiresAt,
            accountId = prefs[ACCOUNT_ID].orEmpty(),
            email = prefs[ACCOUNT_EMAIL].orEmpty(),
            displayName = prefs[ACCOUNT_NAME].orEmpty(),
            accessExpiresAt = prefs[ACCESS_EXPIRES_AT] ?: 0L
        )
    }

    suspend fun save(session: StoredCloudSession) {
        val access = accessSecrets.encrypt(session.accessToken)
        val refresh = refreshSecrets.encrypt(session.refreshToken)
        context.awwalCloudDataStore.edit { prefs ->
            prefs[ACCESS_TOKEN] = access
            prefs[REFRESH_TOKEN] = refresh
            prefs[REFRESH_EXPIRES_AT] = session.refreshExpiresAt
            prefs[ACCESS_EXPIRES_AT] = session.accessExpiresAt
            prefs[ACCOUNT_ID] = session.accountId
            prefs[ACCOUNT_EMAIL] = session.email
            prefs[ACCOUNT_NAME] = session.displayName
        }
    }

    suspend fun deviceId(): String {
        val existing = context.awwalCloudDataStore.data.first()[DEVICE_ID]
            ?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
        if (existing != null) return existing
        val created = UUID.randomUUID().toString()
        context.awwalCloudDataStore.edit { it[DEVICE_ID] = created }
        return created
    }

    suspend fun savePendingEmailState(state: String) {
        context.awwalCloudDataStore.edit { prefs -> prefs[PENDING_EMAIL_STATE] = state }
    }

    suspend fun readPendingEmailState(): String? =
        context.awwalCloudDataStore.data.first()[PENDING_EMAIL_STATE]
            ?.takeIf { it.isNotBlank() }

    suspend fun clearPendingEmailState() {
        context.awwalCloudDataStore.edit { prefs -> prefs.remove(PENDING_EMAIL_STATE) }
    }

    suspend fun clear() {
        context.awwalCloudDataStore.edit { prefs ->
            val deviceId = prefs[DEVICE_ID]
            prefs.clear()
            if (deviceId != null) prefs[DEVICE_ID] = deviceId
        }
    }

    private fun decrypt(store: KeystoreSecretStore, payload: String?): String? = runCatching {
        payload?.takeIf { it.isNotBlank() }?.let(store::decrypt)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private companion object {
        val ACCESS_EXPIRES_AT = longPreferencesKey("cloud_access_expires_at")
        val ACCESS_TOKEN = stringPreferencesKey("cloud_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("cloud_refresh_token")
        val REFRESH_EXPIRES_AT = longPreferencesKey("cloud_refresh_expires_at")
        val ACCOUNT_ID = stringPreferencesKey("cloud_account_id")
        val ACCOUNT_EMAIL = stringPreferencesKey("cloud_account_email")
        val ACCOUNT_NAME = stringPreferencesKey("cloud_account_name")
        val DEVICE_ID = stringPreferencesKey("awwal_device_id")
        val PENDING_EMAIL_STATE = stringPreferencesKey("pending_email_state")
    }
}
