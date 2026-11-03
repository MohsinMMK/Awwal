package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.awwalComposerDraftDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_composer_drafts"
)

/** Persistence seam for composer drafts (`ChatViewModel` depends on this, tests fake it). */
interface ComposerDraftPersistence {
    /** Every persisted draft keyed by `agentId:sessionId`; emits after the first read. */
    val drafts: Flow<Map<String, String>>

    /** Replaces the whole persisted map (an empty map removes it). */
    suspend fun save(drafts: Map<String, String>)
}

class ComposerDraftStore(private val context: Context) : ComposerDraftPersistence {
    override val drafts: Flow<Map<String, String>> = context.awwalComposerDraftDataStore.data.map { prefs ->
        prefs[DRAFTS_JSON]?.let { encoded ->
            runCatching { JSON.decodeFromString(SERIALIZER, encoded) }.getOrNull()
        }.orEmpty()
    }

    override suspend fun save(drafts: Map<String, String>) {
        val bounded = drafts.entries.toList().takeLast(MAX_DRAFTS).associate { (key, value) ->
            key.take(MAX_KEY_LENGTH) to value.take(MAX_DRAFT_LENGTH)
        }
        context.awwalComposerDraftDataStore.edit { prefs ->
            if (bounded.isEmpty()) prefs.remove(DRAFTS_JSON)
            else prefs[DRAFTS_JSON] = JSON.encodeToString(SERIALIZER, bounded)
        }
    }

    companion object {
        private const val MAX_DRAFTS = 24
        private const val MAX_KEY_LENGTH = 240
        private const val MAX_DRAFT_LENGTH = 12_000
        private val DRAFTS_JSON = stringPreferencesKey("drafts_json")
        private val JSON = Json
        private val SERIALIZER = MapSerializer(String.serializer(), String.serializer())
    }
}
