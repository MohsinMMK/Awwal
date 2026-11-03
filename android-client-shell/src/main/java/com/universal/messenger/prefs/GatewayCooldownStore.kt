package com.universal.messenger.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.awwalGatewayCooldownDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "awwal_gateway_cooldown"
)

/**
 * A server-requested send pause for one gateway credential (429 `Retry-After`, 503
 * `Retry-After`, or an exhausted `RateLimit` quota). Wall-clock based so it survives process death.
 */
@Serializable
data class GatewayCooldown(
    val untilEpochMillis: Long,
    val reason: Reason,
    val policy: String? = null,
    val startedAtEpochMillis: Long = 0L
) {
    enum class Reason { RATE_LIMITED, UNAVAILABLE, QUOTA_EXHAUSTED }

    fun remainingMillis(nowMillis: Long): Long = (untilEpochMillis - nowMillis).coerceAtLeast(0L)
}

/** Storage seam shared by the ViewModel coordinator and `AgentRetryWorker`; no secrets stored. */
interface GatewayCooldownSource {
    fun observe(gatewayConfigId: String): Flow<GatewayCooldown?>
    suspend fun current(gatewayConfigId: String, nowMillis: Long): GatewayCooldown?
    suspend fun record(gatewayConfigId: String, cooldown: GatewayCooldown)
    suspend fun clear(gatewayConfigId: String)
}

/**
 * Per-gateway cooldowns in the dedicated `awwal_gateway_cooldown` Preferences DataStore (one
 * process-wide instance through the `preferencesDataStore` delegate, like [CloudSessionStore]).
 */
class GatewayCooldownStore(
    private val context: Context,
    private val nowMillis: () -> Long = System::currentTimeMillis
) : GatewayCooldownSource {
    private val dataStore get() = context.applicationContext.awwalGatewayCooldownDataStore

    override fun observe(gatewayConfigId: String): Flow<GatewayCooldown?> {
        val key = keyFor(gatewayConfigId)
        return dataStore.data
            .map { prefs -> decode(prefs[key])?.takeIf { it.untilEpochMillis > nowMillis() } }
            .distinctUntilChanged()
    }

    override suspend fun current(gatewayConfigId: String, nowMillis: Long): GatewayCooldown? =
        decode(dataStore.data.first()[keyFor(gatewayConfigId)])?.takeIf { it.untilEpochMillis > nowMillis }

    override suspend fun record(gatewayConfigId: String, cooldown: GatewayCooldown) {
        val key = keyFor(gatewayConfigId)
        dataStore.edit { prefs ->
            val existing = decode(prefs[key])
            val next = if (existing != null && existing.untilEpochMillis >= cooldown.untilEpochMillis) {
                existing
            } else {
                cooldown
            }
            prefs[key] = json.encodeToString(GatewayCooldown.serializer(), next)
            prune(prefs)
        }
    }

    override suspend fun clear(gatewayConfigId: String) {
        dataStore.edit { it.remove(keyFor(gatewayConfigId)) }
    }

    private fun prune(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        val cutoff = nowMillis() - PRUNE_AFTER_MILLIS
        prefs.asMap().keys
            .filter { it.name.startsWith(KEY_PREFIX) }
            .forEach { key ->
                @Suppress("UNCHECKED_CAST")
                val entry = decode(prefs[key as Preferences.Key<String>])
                if (entry == null || entry.untilEpochMillis < cutoff) prefs.remove(key)
            }
    }

    companion object {
        private const val KEY_PREFIX = "cooldown_"
        internal const val PRUNE_AFTER_MILLIS = 60 * 60 * 1000L
        private val json = Json { ignoreUnknownKeys = true }

        internal fun keyFor(gatewayConfigId: String): Preferences.Key<String> {
            val digest = MessageDigest.getInstance("SHA-256").digest(gatewayConfigId.toByteArray())
            val hex = digest.joinToString("") { "%02x".format(it) }
            return stringPreferencesKey(KEY_PREFIX + hex.take(16))
        }

        private fun decode(raw: String?): GatewayCooldown? = raw?.let {
            runCatching { json.decodeFromString(GatewayCooldown.serializer(), it) }.getOrNull()
        }
    }
}

/** In-memory fallback for unit tests and contexts without DataStore. */
class InMemoryGatewayCooldownSource(
    private val nowMillis: () -> Long = System::currentTimeMillis
) : GatewayCooldownSource {
    private val entries = kotlinx.coroutines.flow.MutableStateFlow<Map<String, GatewayCooldown>>(emptyMap())

    override fun observe(gatewayConfigId: String): Flow<GatewayCooldown?> =
        entries.map { it[gatewayConfigId]?.takeIf { c -> c.untilEpochMillis > nowMillis() } }.distinctUntilChanged()

    override suspend fun current(gatewayConfigId: String, nowMillis: Long): GatewayCooldown? =
        entries.value[gatewayConfigId]?.takeIf { it.untilEpochMillis > nowMillis }

    override suspend fun record(gatewayConfigId: String, cooldown: GatewayCooldown) {
        entries.value = entries.value.toMutableMap().apply {
            val existing = this[gatewayConfigId]
            if (existing == null || existing.untilEpochMillis < cooldown.untilEpochMillis) {
                this[gatewayConfigId] = cooldown
            }
        }
    }

    override suspend fun clear(gatewayConfigId: String) {
        entries.value = entries.value - gatewayConfigId
    }
}
