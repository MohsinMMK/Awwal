package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Builds the shared Ktor client used by [StreamProcessor].
 *
 * Uses `expectSuccess = true` so non-2xx responses throw per Ktor response validation:
 * https://ktor.io/docs/client-response-validation.html
 *
 * A per-request interceptor reads the current key from [GatewayAuthProvider.apiKeyFlow]
 * so credential changes take effect immediately without rebuilding the client.
 */
object GatewayHttpClientFactory {
    fun create(
        json: Json,
        gatewayApiKey: String = "",
        authProvider: GatewayAuthProvider? = null,
        engine: HttpClientEngine = OkHttp.create()
    ): HttpClient = HttpClient(engine) {
        expectSuccess = true
        install(DefaultRequest) {
            val resolvedKey = authProvider?.apiKeyFlow?.value?.takeIf { it.isNotBlank() } ?: gatewayApiKey
            if (resolvedKey.isNotBlank()) {
                header(HttpHeaders.Authorization, "Bearer $resolvedKey")
            }
        }
        install(SSE)
        install(ContentNegotiation) {
            json(json)
        }
    }
}