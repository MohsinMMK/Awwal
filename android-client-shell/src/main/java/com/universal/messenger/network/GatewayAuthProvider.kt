package com.universal.messenger.network

import io.ktor.http.Url
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Mutable gateway bearer token shared by the Ktor client and [ChatViewModel].
 *
 * Backed by one [StateFlow] so origin and credential changes are atomic. The Ktor
 * client reads the pair on each request and withholds the key from every other origin.
 */
data class GatewayAuthorization(
    val baseUrl: String = "",
    val apiKey: String = ""
)

class GatewayAuthProvider(
    initialApiKey: String = "",
    initialGatewayBaseUrl: String = ""
) {
    private val _authorization = MutableStateFlow(
        GatewayAuthorization(
            baseUrl = GatewayUrlPolicy.normalizeBaseUrl(initialGatewayBaseUrl).orEmpty(),
            apiKey = initialApiKey.trim()
        )
    )
    val authorizationFlow: StateFlow<GatewayAuthorization> = _authorization.asStateFlow()

    /** Current API key (thread-safe read). */
    val apiKey: String get() = _authorization.value.apiKey
    val gatewayBaseUrl: String get() = _authorization.value.baseUrl

    /** Atomically replace origin and key. */
    fun setCredentials(baseUrl: String, key: String) {
        val normalized = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
            ?: throw IllegalArgumentException("Gateway must use HTTPS (or an approved local development host).")
        _authorization.value = GatewayAuthorization(normalized, key.trim())
    }

    /** Return a bearer only when the request origin exactly matches the configured gateway. */
    fun authorizationFor(url: Url): String? {
        val configured = _authorization.value
        if (configured.apiKey.isBlank() || configured.baseUrl.isBlank()) return null
        val requestOrigin = GatewayUrlPolicy.origin(url.protocol.name, url.host, url.port)?.value
        return configured.apiKey.takeIf { requestOrigin == configured.baseUrl }
    }
}
