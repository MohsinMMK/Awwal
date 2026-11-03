package com.universal.messenger.prefs

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.awwalVoiceSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_voice_settings"
)

/** Voice typing / voice mode preferences (T2-F1, T2-F2). All default to off. */
@Immutable
data class VoiceSettings(
    val voiceModeEnabled: Boolean = false,
    val autoListenAfterReply: Boolean = false,
    val autoSendDictation: Boolean = false,
    val preferOnDeviceRecognition: Boolean = false
) {
    /** Enforces the dependency chain: auto-send ⇒ auto-listen ⇒ voice mode. */
    fun normalized(): VoiceSettings {
        val listen = autoListenAfterReply && voiceModeEnabled
        return copy(
            autoListenAfterReply = listen,
            autoSendDictation = autoSendDictation && listen
        )
    }
}

/**
 * Stores [VoiceSettings] in the dedicated `awwal_voice_settings` Preferences DataStore (one
 * process-wide instance through the `preferencesDataStore` delegate). The app sets
 * `allowBackup=false`, so these are not backed up.
 */
class VoicePreferences(private val context: Context) {
    private val dataStore get() = context.applicationContext.awwalVoiceSettingsDataStore

    val settings: Flow<VoiceSettings> = dataStore.data
        .map { prefs ->
            VoiceSettings(
                voiceModeEnabled = prefs[VOICE_MODE] ?: false,
                autoListenAfterReply = prefs[AUTO_LISTEN] ?: false,
                autoSendDictation = prefs[AUTO_SEND] ?: false,
                preferOnDeviceRecognition = prefs[PREFER_ON_DEVICE] ?: false
            ).normalized()
        }
        .distinctUntilChanged()

    suspend fun update(transform: (VoiceSettings) -> VoiceSettings) {
        dataStore.edit { prefs ->
            val current = VoiceSettings(
                voiceModeEnabled = prefs[VOICE_MODE] ?: false,
                autoListenAfterReply = prefs[AUTO_LISTEN] ?: false,
                autoSendDictation = prefs[AUTO_SEND] ?: false,
                preferOnDeviceRecognition = prefs[PREFER_ON_DEVICE] ?: false
            ).normalized()
            val next = transform(current).normalized()
            prefs[VOICE_MODE] = next.voiceModeEnabled
            prefs[AUTO_LISTEN] = next.autoListenAfterReply
            prefs[AUTO_SEND] = next.autoSendDictation
            prefs[PREFER_ON_DEVICE] = next.preferOnDeviceRecognition
        }
    }

    private companion object {
        val VOICE_MODE = booleanPreferencesKey("voice_mode_enabled")
        val AUTO_LISTEN = booleanPreferencesKey("auto_listen_after_reply")
        val AUTO_SEND = booleanPreferencesKey("auto_send_dictation")
        val PREFER_ON_DEVICE = booleanPreferencesKey("prefer_on_device_recognition")
    }
}
