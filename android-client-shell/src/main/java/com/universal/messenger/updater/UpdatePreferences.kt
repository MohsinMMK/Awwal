package com.universal.messenger.updater

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.awwalUpdateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_update_state"
)

data class StoredUpdateState(
    val installationId: String,
    val lastCheckedAt: Long,
    val phase: UpdatePhase,
    val payloadJson: String?,
    val required: Boolean,
    val downloadId: Long?,
    val downloadPath: String?,
    val progressPercent: Int?,
    val error: String?
)

class UpdatePreferences(private val context: Context) {
    val state: Flow<StoredUpdateState> = context.awwalUpdateDataStore.data.map(::toState)

    suspend fun installationId(): String {
        val current = context.awwalUpdateDataStore.data.first()[INSTALLATION_ID]
            ?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
        if (current != null) return current
        val created = UUID.randomUUID().toString()
        context.awwalUpdateDataStore.edit { it[INSTALLATION_ID] = created }
        return created
    }

    suspend fun blocksNewRuns(installedVersionCode: Int): Boolean {
        val stored = state.first()
        if (!stored.required || stored.phase == UpdatePhase.COMPLETED) return false
        val targetVersion = stored.payloadJson?.let { encoded ->
            runCatching { JSON.decodeFromString<UpdateFeedPayload>(encoded).versionCode }.getOrNull()
        } ?: return false
        return installedVersionCode < targetVersion
    }

    suspend fun recordCheck(timestamp: Long) {
        context.awwalUpdateDataStore.edit { it[LAST_CHECKED_AT] = timestamp }
    }

    suspend fun saveAvailable(payload: UpdateFeedPayload, required: Boolean, timestamp: Long) {
        context.awwalUpdateDataStore.edit { prefs ->
            prefs[PAYLOAD_JSON] = JSON.encodeToString(payload)
            prefs[REQUIRED] = if (required) 1 else 0
            prefs[PHASE] = UpdatePhase.AVAILABLE.name
            prefs[LAST_CHECKED_AT] = timestamp
            prefs.remove(ERROR)
        }
    }

    suspend fun savePhase(phase: UpdatePhase, error: String? = null, progress: Int? = null) {
        context.awwalUpdateDataStore.edit { prefs ->
            prefs[PHASE] = phase.name
            if (error == null) prefs.remove(ERROR) else prefs[ERROR] = error.take(240)
            if (progress == null) prefs.remove(PROGRESS) else prefs[PROGRESS] = progress.coerceIn(0, 100)
        }
    }

    suspend fun saveDownload(downloadId: Long, path: String) {
        context.awwalUpdateDataStore.edit { prefs ->
            prefs[DOWNLOAD_ID] = downloadId
            prefs[DOWNLOAD_PATH] = path
            prefs[PHASE] = UpdatePhase.DOWNLOADING.name
            prefs[PROGRESS] = 0
            prefs.remove(ERROR)
        }
    }

    suspend fun clearDownload() {
        context.awwalUpdateDataStore.edit { prefs ->
            prefs.remove(DOWNLOAD_ID)
            prefs.remove(DOWNLOAD_PATH)
            prefs.remove(PROGRESS)
        }
    }

    suspend fun clearAvailable(timestamp: Long = System.currentTimeMillis()) {
        context.awwalUpdateDataStore.edit { prefs ->
            val installationId = prefs[INSTALLATION_ID]
            prefs.clear()
            if (installationId != null) prefs[INSTALLATION_ID] = installationId
            prefs[LAST_CHECKED_AT] = timestamp
            prefs[PHASE] = UpdatePhase.UP_TO_DATE.name
        }
    }

    private fun toState(prefs: Preferences): StoredUpdateState = StoredUpdateState(
        installationId = prefs[INSTALLATION_ID].orEmpty(),
        lastCheckedAt = prefs[LAST_CHECKED_AT] ?: 0L,
        phase = prefs[PHASE]?.let { runCatching { UpdatePhase.valueOf(it) }.getOrNull() }
            ?: UpdatePhase.IDLE,
        payloadJson = prefs[PAYLOAD_JSON],
        required = prefs[REQUIRED] == 1,
        downloadId = prefs[DOWNLOAD_ID],
        downloadPath = prefs[DOWNLOAD_PATH],
        progressPercent = prefs[PROGRESS],
        error = prefs[ERROR]
    )

    companion object {
        val JSON = Json { ignoreUnknownKeys = false }
        private val INSTALLATION_ID = stringPreferencesKey("installation_id")
        private val LAST_CHECKED_AT = longPreferencesKey("last_checked_at")
        private val PHASE = stringPreferencesKey("phase")
        private val PAYLOAD_JSON = stringPreferencesKey("payload_json")
        private val REQUIRED = intPreferencesKey("required")
        private val DOWNLOAD_ID = longPreferencesKey("download_id")
        private val DOWNLOAD_PATH = stringPreferencesKey("download_path")
        private val PROGRESS = intPreferencesKey("progress")
        private val ERROR = stringPreferencesKey("error")
    }
}

class UpdateInstallStatusStore(context: Context) {
    private val prefs = context.getSharedPreferences("awwal_update_install_status", Context.MODE_PRIVATE)

    fun write(status: String, message: String? = null, confirmationUri: String? = null) {
        prefs.edit()
            .putString("status", status)
            .putString("message", message?.take(240))
            .putString("confirmation_uri", confirmationUri)
            .apply()
    }

    fun consume(): InstallStatus? {
        val status = prefs.getString("status", null) ?: return null
        val result = InstallStatus(
            status = status,
            message = prefs.getString("message", null),
            confirmationUri = prefs.getString("confirmation_uri", null)
        )
        prefs.edit().clear().apply()
        return result
    }
}

data class InstallStatus(val status: String, val message: String?, val confirmationUri: String?)
