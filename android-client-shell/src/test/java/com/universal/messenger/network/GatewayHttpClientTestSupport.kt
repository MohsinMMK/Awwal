package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

internal fun createGatewayTestClient(
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
): HttpClient =
    HttpClient(MockEngine(handler)) {
        expectSuccess = true
        install(SSE)
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

internal fun createGatewayTestJson(): Json =
    Json { ignoreUnknownKeys = true }
