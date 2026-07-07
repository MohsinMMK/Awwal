package com.universal.messenger.network

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamProcessorActionVaultTest {
    @Test
    fun sendUiActionUsesConfiguredActionUrl() = runTest {
        val endpoints = StreamProcessor.gatewayEndpoints("https://gateway.test")
        var requestedUrl = ""
        val json = createGatewayTestJson()
        val processor = StreamProcessor(
            client = createGatewayTestClient { request ->
                requestedUrl = request.url.toString()
                respond(
                    content = """{"success":true,"text":"Booked"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            },
            json = json,
            actionUrl = endpoints.actionUrl
        )

        val result = processor.sendUiAction(
            agentId = "hermes",
            sessionId = "default",
            action = "book_flight",
            payload = mapOf("airline" to "Delta")
        )

        assertEquals("https://gateway.test/api/chat/action", requestedUrl)
        assertEquals("Booked", result.text)
        assertEquals(null, result.updatedUi)
    }

    @Test
    fun listPairingTokensUsesConfiguredVaultBaseUrl() = runTest {
        val endpoints = StreamProcessor.gatewayEndpoints("https://gateway.test")
        var requestedUrl = ""
        val json = createGatewayTestJson()
        val processor = StreamProcessor(
            client = createGatewayTestClient { request ->
                requestedUrl = request.url.toString()
                respond(
                    content = """{"tokens":[]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            },
            json = json,
            vaultBaseUrl = endpoints.vaultBaseUrl
        )

        val tokens = processor.listPairingTokens()

        assertEquals("https://gateway.test/api/vault/pairing-tokens", requestedUrl)
        assertTrue(tokens.isEmpty())
    }

    @Test
    fun sendUiActionFallsBackToLoopbackWhenEmulatorHostFails() = runTest {
        val requestedUrls = mutableListOf<String>()
        val json = createGatewayTestJson()
        val processor = StreamProcessor(
            client = createGatewayTestClient { request ->
                requestedUrls += request.url.toString()
                if (request.url.host == "10.0.2.2") {
                    respond("", HttpStatusCode.BadGateway)
                } else {
                    respond(
                        content = """{"success":true,"text":"Confirmed"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            },
            json = json,
            actionUrl = "http://10.0.2.2:3000/api/chat/action"
        )

        val result = processor.sendUiAction(
            agentId = "hermes",
            sessionId = "default",
            action = "book_flight",
            payload = emptyMap()
        )

        assertEquals("Confirmed", result.text)
        assertEquals(
            listOf(
                "http://10.0.2.2:3000/api/chat/action",
                "http://127.0.0.1:3000/api/chat/action"
            ),
            requestedUrls
        )
    }

    @Test
    fun sendUiActionPreservesUpdatedUi() = runTest {
        val endpoints = StreamProcessor.gatewayEndpoints("https://gateway.test")
        val json = createGatewayTestJson()
        val processor = StreamProcessor(
            client = createGatewayTestClient {
                respond(
                    content = """{"success":true,"text":"Updated","updatedUi":{"id":"approval-card","type":"status"}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            },
            json = json,
            actionUrl = endpoints.actionUrl
        )

        val result = processor.sendUiAction(
            agentId = "hermes",
            sessionId = "default",
            action = "approve",
            payload = emptyMap()
        )

        assertEquals("Updated", result.text)
        assertEquals("approval-card", result.updatedUi?.get("id")?.toString()?.trim('"'))
    }

    @Test
    fun listAgentCommandsFallsBackToLoopbackWhenEmulatorHostFails() = runTest {
        val requestedUrls = mutableListOf<String>()
        val json = createGatewayTestJson()
        val processor = StreamProcessor(
            client = createGatewayTestClient { request ->
                requestedUrls += request.url.toString()
                if (request.url.host == "10.0.2.2") {
                    respond("", HttpStatusCode.BadGateway)
                } else {
                    respond(
                        content = """
                        {
                          "agentId": "hermes",
                          "commands": [
                            {"name": "help", "description": "Show help", "args": [], "scope": ["chat"]}
                          ]
                        }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            },
            json = json,
            agentsUrl = "http://10.0.2.2:3000/api/agents"
        )

        val commands = processor.listAgentCommands("hermes")

        assertEquals("help", commands.single().name)
        assertEquals(
            listOf(
                "http://10.0.2.2:3000/api/agents/hermes/commands",
                "http://127.0.0.1:3000/api/agents/hermes/commands"
            ),
            requestedUrls
        )
    }
}