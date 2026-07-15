package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/**
 * Builds the shared Ktor client used by [StreamProcessor].
 *
 * Uses `expectSuccess = true` so non-2xx responses throw per Ktor response validation:
 * https://ktor.io/docs/client-response-validation.html
 *
 * A per-request interceptor reads origin-bound credentials from [GatewayAuthProvider.authorizationFlow]
 * so credential changes take effect immediately without rebuilding the client.
 */
object GatewayHttpClientFactory {
    private const val STREAM_IDLE_TIMEOUT_SECONDS = 45L

    fun create(
        json: Json,
        gatewayApiKey: String = "",
        gatewayBaseUrl: String = "",
        authProvider: GatewayAuthProvider? = null,
        engine: HttpClientEngine = OkHttp.create()
    ): HttpClient {
        val client = HttpClient(engine) {
            expectSuccess = true
            install(HttpSend)
            install(SSE)
            install(ContentNegotiation) {
                json(json)
            }
        }
        val staticOrigin = GatewayUrlPolicy.normalizeBaseUrl(gatewayBaseUrl)
        client.plugin(HttpSend).intercept { request ->
            val requestUrl = request.url.build()
            val requestOrigin = GatewayUrlPolicy.origin(
                requestUrl.protocol.name,
                requestUrl.host,
                requestUrl.port
            )?.value
            val resolvedKey = authProvider?.authorizationFor(requestUrl)
                ?: gatewayApiKey.trim().takeIf {
                    it.isNotBlank() && staticOrigin != null && staticOrigin == requestOrigin
                }
            request.headers.remove(HttpHeaders.Authorization)
            if (!resolvedKey.isNullOrBlank()) {
                request.header(HttpHeaders.Authorization, "Bearer $resolvedKey")
            }
            execute(request)
        }
        return client
    }

    fun createStreaming(
        json: Json,
        gatewayApiKey: String = "",
        gatewayBaseUrl: String = "",
        authProvider: GatewayAuthProvider? = null
    ): HttpClient = create(
        json = json,
        gatewayApiKey = gatewayApiKey,
        gatewayBaseUrl = gatewayBaseUrl,
        authProvider = authProvider,
        engine = OkHttp.create {
            config {
                readTimeout(STREAM_IDLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
        }
    )
}
