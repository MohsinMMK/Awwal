package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// One DataStore instance per file per process (DataStore guide): a top-level delegate.
private val Context.awwalAgentPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_agent_preferences"
)

/** T5-F3: phone-local agent preferences for one gateway configuration. */
data class AgentPreferences(
    /** agentId → local display name (alias). Never sent to the gateway. */
    val aliases: Map<String, String> = emptyMap(),
    val defaultAgentId: String? = null
)

/**
 * T5-F3: local agent aliases and the default agent, keyed per gateway configuration so a different
 * gateway never shows another gateway's names. Construct once per process (ChatViewModelFactory).
 */
class AgentPreferencesStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.awwalAgentPreferencesDataStore)

    fun observe(gatewayConfigId: String): Flow<AgentPreferences> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            val prefix = "$gatewayConfigId$SEPARATOR"
            AgentPreferences(
                aliases = decode(prefs[ALIASES_JSON])
                    .filterKeys { it.startsWith(prefix) }
                    .mapKeys { (key, _) -> key.removePrefix(prefix) },
                defaultAgentId = decode(prefs[DEFAULT_AGENTS_JSON])[gatewayConfigId]
            )
        }
        .distinctUntilChanged()

    /** Null or blank (after sanitizing) clears the alias. Invalid agent ids are ignored. */
    suspend fun setAlias(gatewayConfigId: String, agentId: String, alias: String?) {
        if (!isValidAgentId(agentId)) return
        val sanitized = alias?.let(::sanitizeAlias)
        val key = aliasKey(gatewayConfigId, agentId)
        dataStore.edit { prefs ->
            val current = LinkedHashMap(decode(prefs[ALIASES_JSON]))
            current.remove(key)
            if (sanitized != null) current[key] = sanitized
            while (current.size > MAX_ALIASES) current.remove(current.keys.first())
            prefs.write(ALIASES_JSON, current)
        }
    }

    suspend fun setDefaultAgent(gatewayConfigId: String, agentId: String?) {
        if (agentId != null && !isValidAgentId(agentId)) return
        dataStore.edit { prefs ->
            val current = LinkedHashMap(decode(prefs[DEFAULT_AGENTS_JSON]))
            current.remove(gatewayConfigId)
            if (agentId != null) current[gatewayConfigId] = agentId
            while (current.size > MAX_DEFAULTS) current.remove(current.keys.first())
            prefs.write(DEFAULT_AGENTS_JSON, current)
        }
    }

    /** Drops the alias and, when it matches, the default agent (after a successful gateway delete). */
    suspend fun removeAgent(gatewayConfigId: String, agentId: String) {
        if (!isValidAgentId(agentId)) return
        dataStore.edit { prefs ->
            val aliases = LinkedHashMap(decode(prefs[ALIASES_JSON]))
            aliases.remove(aliasKey(gatewayConfigId, agentId))
            prefs.write(ALIASES_JSON, aliases)
            val defaults = LinkedHashMap(decode(prefs[DEFAULT_AGENTS_JSON]))
            if (defaults[gatewayConfigId] == agentId) defaults.remove(gatewayConfigId)
            prefs.write(DEFAULT_AGENTS_JSON, defaults)
        }
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(
        key: Preferences.Key<String>,
        value: Map<String, String>
    ) {
        if (value.isEmpty()) remove(key) else this[key] = JSON.encodeToString(SERIALIZER, value)
    }

    companion object {
        const val MAX_ALIAS_LENGTH = 40
        internal const val MAX_ALIASES = 64
        internal const val MAX_DEFAULTS = 16
        private const val SEPARATOR = '\u001F'
        private val ALIASES_JSON = stringPreferencesKey("aliases_json")
        private val DEFAULT_AGENTS_JSON = stringPreferencesKey("default_agents_json")
        private val JSON = Json
        private val SERIALIZER = MapSerializer(String.serializer(), String.serializer())
        private val AGENT_ID = Regex("^[A-Za-z0-9._:-]{1,128}$")

        fun isValidAgentId(agentId: String): Boolean = AGENT_ID.matches(agentId)

        private fun aliasKey(gatewayConfigId: String, agentId: String) = "$gatewayConfigId$SEPARATOR$agentId"

        private fun decode(encoded: String?): Map<String, String> = encoded?.let {
            runCatching { JSON.decodeFromString(SERIALIZER, it) }.getOrNull()
        }.orEmpty()

        private fun isBidiControl(codePoint: Int): Boolean =
            codePoint in 0x202A..0x202E || codePoint in 0x2066..0x2069

        /**
         * Trims, collapses whitespace runs to one space, drops ISO control characters and the bidi
         * embedding/override/isolate characters (U+202A–U+202E, U+2066–U+2069) that enable name
         * spoofing, keeps at most [MAX_ALIAS_LENGTH] code points, and returns null when empty.
         */
        fun sanitizeAlias(raw: String): String? {
            val filtered = StringBuilder()
            var index = 0
            while (index < raw.length) {
                val codePoint = raw.codePointAt(index)
                index += Character.charCount(codePoint)
                when {
                    Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) -> filtered.append(' ')
                    Character.isISOControl(codePoint) || isBidiControl(codePoint) -> Unit
                    else -> filtered.appendCodePoint(codePoint)
                }
            }
            val collapsed = filtered.toString().replace(Regex(" {2,}"), " ").trim()
            if (collapsed.isEmpty()) return null
            val limit = collapsed.offsetByCodePoints(0, minOf(MAX_ALIAS_LENGTH, collapsed.codePointCount(0, collapsed.length)))
            return collapsed.substring(0, limit).trim().ifEmpty { null }
        }
    }
}
