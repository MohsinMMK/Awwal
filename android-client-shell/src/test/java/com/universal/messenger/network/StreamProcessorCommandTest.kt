package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamProcessorCommandTest {
    @Test
    fun listAgentCommandsDecodesGatewayCommands() = runTest {
        val processor = createProcessor { request ->
            assertEquals("http://10.0.2.2:3000/api/agents/hermes/commands", request.url.toString())
            respondJson(
                """
                {
                  "agentId": "hermes",
                  "commands": [
                    {
                      "name": "help",
                      "description": "Show help",
                      "args": [],
                      "scope": ["chat"]
                    }
                  ]
                }
                """.trimIndent()
            )
        }

        val commands = processor.listAgentCommands("hermes")

        assertEquals(1, commands.size)
        assertEquals("help", commands.single().name)
        assertEquals("Show help", commands.single().description)
    }

    @Test
    fun executeSlashCommandPostsStructuredPayload() = runTest {
        val processor = createProcessor { request ->
            assertEquals("http://10.0.2.2:3000/api/agents/hermes/commands/execute", request.url.toString())
            respondJson("""{"success":true,"text":"Hermes help text"}""")
        }

        val result = processor.executeSlashCommand(
            agentId = "hermes",
            sessionId = "default",
            command = "help",
            rawText = "/help"
        )

        assertEquals("Hermes help text", result)
    }

    @Test
    fun executeSlashCommandThrowsGatewayError() = runTest {
        val processor = createProcessor {
            respondJson("""{"success":false,"error":"Unknown command"}""", HttpStatusCode.BadRequest)
        }

        val result = runCatching {
            processor.executeSlashCommand(
                agentId = "hermes",
                sessionId = "default",
                command = "missing",
                rawText = "/missing"
            )
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Unknown command") == true)
    }

    private fun createProcessor(handler: suspend MockRequestHandleScope.(io.ktor.client.request.HttpRequestData) -> HttpResponseData): StreamProcessor =
        StreamProcessor(
            client = HttpClient(MockEngine(handler)) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
            },
            json = Json { ignoreUnknownKeys = true },
            useMockStream = true
        )

    private fun MockRequestHandleScope.respondJson(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK
    ): HttpResponseData =
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
}
