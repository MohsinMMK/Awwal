package com.universal.messenger.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayHttpClientFactoryTest {
    @Test
    fun createEnablesKtorExpectSuccessValidation() = runTest {
        val client = GatewayHttpClientFactory.create(
            json = Json { ignoreUnknownKeys = true },
            engine = MockEngine {
                respond("", HttpStatusCode.BadGateway)
            }
        )

        val result = runCatching { client.get("http://127.0.0.1:3000/health") }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ServerResponseException)
        assertEquals(502, (result.exceptionOrNull() as ServerResponseException).response.status.value)
    }

    @Test
    fun createAddsGatewayAuthorizationHeaderWhenApiKeyProvided() = runTest {
        var capturedAuth: String? = null
        val client = GatewayHttpClientFactory.create(
            json = Json { ignoreUnknownKeys = true },
            gatewayApiKey = "staging-test-key",
            engine = MockEngine { request ->
                capturedAuth = request.headers[HttpHeaders.Authorization]
                respond("{}", HttpStatusCode.OK)
            }
        )

        client.get("http://127.0.0.1:3000/api/agents")

        assertEquals("Bearer staging-test-key", capturedAuth)
    }
}