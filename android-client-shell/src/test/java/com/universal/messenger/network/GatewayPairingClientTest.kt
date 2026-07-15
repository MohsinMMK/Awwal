package com.universal.messenger.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayPairingClientTest {
    private val gatewayId = "2d97df59-2054-4bc9-9f79-d6d08a397d88"
    private val deviceId = "b48471f4-572a-4dc0-b23f-35c7841be943"
    private val token = "awd_$deviceId.abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG"

    @Test
    fun exchangesGrantAndVerifiesCredentialAgainstExactGatewayOrigin() = runTest {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            paths += request.url.encodedPath
            when (request.url.encodedPath) {
                "/.well-known/awwal-gateway" -> respondJson(
                    """{"gatewayId":"$gatewayId","pairing":true,"localRecovery":true}"""
                )
                "/api/setup/exchange" -> respondJson(
                    """{"gatewayId":"$gatewayId","gatewayUrl":"https://agent.example.com","deviceId":"$deviceId","deviceToken":"$token","scopes":["gateway:read"]}""",
                    HttpStatusCode.Created
                )
                "/api/setup/discover" -> {
                    assertEquals("Bearer $token", request.headers[HttpHeaders.Authorization])
                    respondJson("""{"gatewayUrl":"https://agent.example.com","agents":[]}""")
                }
                else -> error("Unexpected request: ${request.url}")
            }
        }
        val client = GatewayPairingClient(engine = engine)

        val identity = client.identity("https://agent.example.com")
        val bundle = client.exchange("https://agent.example.com", "signed-grant", "Pixel")

        assertEquals(gatewayId, identity.gatewayId)
        assertTrue(client.verify(bundle))
        assertEquals(
            listOf(
                "/.well-known/awwal-gateway",
                "/api/setup/exchange",
                "/.well-known/awwal-gateway",
                "/api/setup/discover"
            ),
            paths
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCredentialResponseThatChangesOrigin() = runTest {
        val engine = MockEngine {
            respondJson(
                """{"gatewayId":"$gatewayId","gatewayUrl":"https://attacker.example","deviceId":"$deviceId","deviceToken":"$token"}""",
                HttpStatusCode.Created
            )
        }
        GatewayPairingClient(engine = engine).exchange(
            "https://agent.example.com",
            "signed-grant",
            "Pixel"
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK
    ) = respond(
        content = body,
        status = status,
        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    )
}
