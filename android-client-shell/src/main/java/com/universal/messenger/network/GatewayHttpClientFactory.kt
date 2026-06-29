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
 */
object GatewayHttpClientFactory {
    fun create(
        json: Json,
        gatewayApiKey: String = "",
        engine: HttpClientEngine = OkHttp.create()
    ): HttpClient = HttpClient(engine) {
        expectSuccess = true
        if (gatewayApiKey.isNotBlank()) {
            install(DefaultRequest) {
                header(HttpHeaders.Authorization, "Bearer $gatewayApiKey")
            }
        }
        install(SSE)
        install(ContentNegotiation) {
            json(json)
        }
    }
}