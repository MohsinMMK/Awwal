package com.universal.messenger.conversations

import android.content.Context
import com.universal.messenger.BuildConfig
import com.universal.messenger.network.GatewayConnectionIdentity
import com.universal.messenger.network.GatewayUrlPolicy
import com.universal.messenger.prefs.GatewayConnectionConfig
import com.universal.messenger.prefs.GatewayPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** The gateway configuration background surfaces act on (T4 0.1). */
data class ActiveGateway(
    val normalizedBaseUrl: String,
    val configId: String,
    /** The API key / device credential for [normalizedBaseUrl]; never logged or shown. */
    val apiKey: String
)

/**
 * Computes the active `(normalizedBaseUrl, gatewayConfigId)` exactly as `AgentRetryWorker` did
 * (logic extracted from its former `currentGatewayConfig()`), so the worker, notification
 * receiver, widget and shortcut publisher all agree with the ViewModel's installed identity.
 */
class ActiveGatewayResolver(
    private val connectionConfig: Flow<GatewayConnectionConfig>,
    private val defaultBaseUrl: String = BuildConfig.AWWAL_GATEWAY_URL,
    private val defaultApiKey: String = BuildConfig.AWWAL_GATEWAY_API_KEY
) {
    suspend fun current(): ActiveGateway? = resolve(connectionConfig.first())

    fun observe(): Flow<ActiveGateway?> = connectionConfig.map(::resolve).distinctUntilChanged()

    internal fun resolve(config: GatewayConnectionConfig): ActiveGateway? {
        val baseUrl = config.baseUrlOverride ?: defaultBaseUrl
        val apiKey = when {
            config.apiKeyOverride != null -> config.apiKeyOverride
            config.baseUrlOverride == null -> defaultApiKey
            else -> ""
        }
        val normalizedBaseUrl = GatewayUrlPolicy.normalizeBaseUrl(baseUrl) ?: return null
        val configId = config.gatewayId?.let(GatewayConnectionIdentity::id)
            ?: GatewayConnectionIdentity.legacyId(normalizedBaseUrl, apiKey)
        return ActiveGateway(normalizedBaseUrl, configId, apiKey)
    }

    companion object {
        /**
         * [GatewayPreferences] opens the Android Keystore, so it is created lazily on first
         * collection (widget/receiver cold starts and Robolectric tests stay cheap).
         */
        fun from(context: Context): ActiveGatewayResolver {
            val appContext = context.applicationContext
            return ActiveGatewayResolver(flow { emitAll(GatewayPreferences(appContext).connectionConfig) })
        }
    }
}
