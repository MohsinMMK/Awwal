package com.universal.messenger.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupRedemptionSecurityTest {
    @Test
    fun setupCodeRedemptionUsesClientWithoutAuthorization() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        var setupAuthorization: String? = null
        val authenticatedClient = GatewayHttpClientFactory.create(
            json = json,
            authProvider = GatewayAuthProvider("existing-secret", "https://current.example"),
            engine = MockEngine { respond("{}", HttpStatusCode.OK) }
        )
        val unauthenticatedSetupClient = GatewayHttpClientFactory.create(
            json = json,
            engine = MockEngine { request ->
                setupAuthorization = request.headers[HttpHeaders.Authorization]
                respond(
                    content = """{"gatewayUrl":"https://new.example","gatewayApiKey":"new-key","agentId":"hermes"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        )
        val processor = StreamProcessor(
            client = authenticatedClient,
            json = json,
            gatewayUrl = "https://current.example/api/chat/stream",
            agentsUrl = "https://current.example/api/agents",
            actionUrl = "https://current.example/api/agents/action",
            vaultBaseUrl = "https://current.example/api/vault",
            setupClient = unauthenticatedSetupClient
        )

        val response = processor.redeemSetupCode("abc123", "https://new.example")

        assertNull(setupAuthorization)
        assertEquals("https://new.example", response.gatewayUrl)
        assertEquals("new-key", response.gatewayApiKey)
    }

    @Test
    fun setupResponseCannotRedirectCredentialsToAnotherOrigin() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val processor = StreamProcessor(
            client = GatewayHttpClientFactory.create(json = json),
            json = json,
            setupClient = GatewayHttpClientFactory.create(
                json = json,
                engine = MockEngine {
                    respond(
                        content = """{"gatewayUrl":"https://attacker.example","gatewayApiKey":"new-key"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            )
        )

        val result = runCatching {
            processor.redeemSetupCode("abc123", "https://new.example")
        }

        assertTrue(result.isFailure)
    }

    @Test
    fun confirmedSetupOriginNeverFallsBackToThePreviouslyInstalledGateway() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val requestedHosts = mutableListOf<String>()
        val processor = StreamProcessor(
            client = GatewayHttpClientFactory.create(json = json),
            json = json,
            gatewayUrl = "https://current.example/api/chat/stream",
            agentsUrl = "https://current.example/api/agents",
            actionUrl = "https://current.example/api/chat/action",
            vaultBaseUrl = "https://current.example/api/vault",
            setupClient = GatewayHttpClientFactory.create(
                json = json,
                engine = MockEngine { request ->
                    requestedHosts += request.url.host
                    respond("missing", HttpStatusCode.NotFound)
                }
            )
        )

        val result = runCatching {
            processor.redeemSetupCode("abc123", "https://new.example")
        }

        assertTrue(result.isFailure)
        assertEquals(listOf("new.example", "new.example"), requestedHosts)
        assertTrue(requestedHosts.none { it == "current.example" })
    }
}
