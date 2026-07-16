package com.universal.messenger.network

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.core.readText
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.test.runTest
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
    fun getAgentCapabilitiesDecodesRichRuntimeCapabilities() = runTest {
        val processor = createProcessor { request ->
            assertEquals("http://10.0.2.2:3000/api/agents/hermes/capabilities", request.url.toString())
            respondJson(
                """
                {
                  "agentId":"hermes",
                  "capabilities":["chat","tools"],
                  "runtimeCapabilities":{
                    "streaming":true,
                    "commands":true,
                    "toolProgress":true,
                    "attachments":{"files":false,"images":true,"vision":true},
                    "source":"test"
                  },
                  "status":"connected",
                  "type":"hermes"
                }
                """.trimIndent()
            )
        }

        val result = processor.getAgentCapabilities("hermes")

        assertEquals("hermes", result.agentId)
        assertEquals(true, result.runtimeCapabilities.streaming)
        assertEquals(true, result.runtimeCapabilities.attachments.images)
        assertEquals(false, result.runtimeCapabilities.attachments.files)
    }

    @Test
    fun executeSlashCommandPostsStructuredPayload() = runTest {
        val processor = createProcessor { request ->
            assertEquals("http://10.0.2.2:3000/api/agents/hermes/commands/execute", request.url.toString())
            val body = request.bodyText()
            assertTrue(body.contains("\"sessionId\":\"default\""))
            assertTrue(body.contains("\"command\":\"help\""))
            assertTrue(body.contains("\"rawText\":\"/help\""))
            assertTrue(body.contains("\"topic\":\"tools\""))
            respondJson("""{"success":true,"text":"Hermes help text"}""")
        }

        val result = processor.executeSlashCommand(
            agentId = "hermes",
            sessionId = "default",
            command = "help",
            rawText = "/help",
            args = mapOf("topic" to "tools")
        )

        assertEquals("Hermes help text", result.text)
        assertEquals("output", result.type)
    }

    @Test
    fun executeSlashCommandThrowsGatewayError() = runTest {
        val processor = createProcessor {
            respondJson("""{"success":false,"error":"Unknown command"}""")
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

    private fun createProcessor(handler: suspend MockRequestHandleScope.(io.ktor.client.request.HttpRequestData) -> HttpResponseData): StreamProcessor {
        val json = createGatewayTestJson()
        return StreamProcessor(
            client = createGatewayTestClient(handler),
            json = json,
        )
    }

    private suspend fun io.ktor.client.request.HttpRequestData.bodyText(): String = when (val content = body) {
        is OutgoingContent.ByteArrayContent -> content.bytes().decodeToString()
        is OutgoingContent.ReadChannelContent -> content.readFrom().readRemaining().readText()
        else -> content.toString()
    }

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
