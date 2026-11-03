package com.universal.messenger.network

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** T5-F5: `GET /api/system/status` client against the frozen T1 §5.2 contract. */
class SystemStatusClientTest {
    private val requests = CopyOnWriteArrayList<io.ktor.client.request.HttpRequestData>()

    private fun fixture(): String =
        requireNotNull(javaClass.classLoader?.getResource("system-status-ok.json")).readText()

    private fun processor(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(io.ktor.client.request.HttpRequestData) -> io.ktor.client.request.HttpResponseData
    ) = StreamProcessor(
        client = createGatewayTestClient { request ->
            requests += request
            handler(request)
        },
        json = createGatewayTestJson()
    ).apply { updateGatewayBaseUrl("https://gw.example") }

    private fun ok(body: String) = processor {
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    private suspend fun failureOf(processor: StreamProcessor, now: Long = 1_000_000L): SystemStatusFailure =
        try {
            processor.fetchSystemStatus { now }
            fail("expected SystemStatusException")
            error("unreachable")
        } catch (error: SystemStatusException) {
            error.failure
        }

    private fun status(code: HttpStatusCode, vararg headers: Pair<String, String>) = processor {
        respond(
            """{"success":false}""",
            code,
            headersOf(*(listOf(HttpHeaders.ContentType to listOf("application/json")) +
                headers.map { (k, v) -> k to listOf(v) }).toTypedArray())
        )
    }

    @Test
    fun parsesT1ContractFixture() = runTest {
        val dto = ok(fixture()).fetchSystemStatus()
        val request = requests.single()
        assertEquals("https://gw.example/api/system/status", request.url.toString())
        assertEquals("application/json", request.headers[HttpHeaders.Accept])

        assertEquals("ok", dto.status)
        assertEquals("2026-11-03T10:30:00.000Z", dto.checkedAt)
        with(dto.gateway) {
            assertEquals("uuid-or-empty", gatewayId)
            assertEquals("1.2.0", version)
            assertEquals("1.0.0", packageVersion)
            assertEquals("2026-07-15", apiVersion)
            assertEquals("v26.13.0", nodeVersion)
            assertEquals("production", environment)
            assertEquals("2026-11-02T10:30:00.000Z", startedAt)
            assertEquals(86_400L, uptimeSeconds)
            assertFalse(draining)
            assertEquals("https://awwal.khanect.com", publicBaseUrl)
        }
        assertEquals(SystemStoreDto("file", true, 2), dto.store)
        assertEquals(
            SystemBridgeDto("hermes", "hermes", true, "/agents/hermes", "native-rpc", true, 38, "2026-11-03T10:29:00.000Z", false, null),
            dto.bridges[0]
        )
        assertEquals(
            SystemBridgeDto("openclaw", "openclaw", false, "/agents/openclaw", "openai-compatible", null, null, null, false, null),
            dto.bridges[1]
        )
        assertEquals(
            SystemAgentDto("hermes", "Hermes", "hermes", "connected", "bridge",
                listOf("chat", "thoughts", "tools", "commands", "sessions", "approvals")),
            dto.agents.single()
        )
        assertEquals(
            SystemStreamsDto(1, 0, 4, 18_234, SystemStreamLimitsDto(3_000, 4_000, 1_048_576, 33_554_432, 300, 120)),
            dto.streams
        )
        assertEquals(SystemWebhooksDto(true, 2, 1, 0, 1, "2026-11-03T07:30:00.000Z"), dto.webhooks)
        with(dto.plugins.single()) {
            assertEquals("secret-redaction", name)
            assertEquals("1.0.0", version)
            assertEquals(listOf("beforeAgentRequest"), hooks)
            assertEquals("loaded", status)
            assertEquals(SystemPluginStatsDto(12, 0, null), stats)
            assertEquals(1, metrics!!["redactedMessages"]!!.jsonPrimitive.int)
        }
        assertEquals(
            listOf(
                SystemRateLimitDto("api", 120, 900, "ip"),
                SystemRateLimitDto("setup", 30, 900, "ip"),
                SystemRateLimitDto("chat-stream", 60, 60, "principal")
            ),
            dto.rateLimits
        )
        assertEquals(2, dto.devices.active)
    }

    @Test
    fun ignoresUnknownFieldsAndDefaultsMissingOnes() = runTest {
        val dto = ok("""{"status":"degraded","future":{"x":1},"gateway":{"version":"2.0.0","newField":true}}""")
            .fetchSystemStatus()
        assertEquals("degraded", dto.status)
        assertEquals("2.0.0", dto.gateway.version)
        assertEquals(SystemStoreDto(), dto.store)
        assertTrue(dto.bridges.isEmpty())
        assertEquals(0, dto.devices.active)
    }

    @Test
    fun acceptsNullPluginMetricsAndPublicBaseUrl() = runTest {
        val variant = fixture()
            .replace(""""publicBaseUrl": "https://awwal.khanect.com"""", """"publicBaseUrl": null""")
            .replace(Regex(""""metrics": \{[^}]*\{[^}]*\} \}"""), """"metrics": null""")
        assertTrue(variant.contains(""""metrics": null"""))
        val dto = ok(variant).fetchSystemStatus()
        assertNull(dto.gateway.publicBaseUrl)
        assertNull(dto.plugins.single().metrics)
    }

    @Test
    fun maps404ToNotSupported() = runTest {
        assertEquals(SystemStatusFailure.NotSupported, failureOf(status(HttpStatusCode.NotFound)))
    }

    @Test
    fun maps401And403() = runTest {
        assertEquals(SystemStatusFailure.Unauthenticated, failureOf(status(HttpStatusCode.Unauthorized)))
        assertEquals(SystemStatusFailure.Forbidden, failureOf(status(HttpStatusCode.Forbidden)))
    }

    @Test
    fun maps429WithRetryAfterSeconds() = runTest {
        assertEquals(
            SystemStatusFailure.RateLimited(30),
            failureOf(status(HttpStatusCode.TooManyRequests, HttpHeaders.RetryAfter to "30"))
        )
        assertEquals(SystemStatusFailure.RateLimited(null), failureOf(status(HttpStatusCode.TooManyRequests)))
    }

    @Test
    fun maps503WithRetryAfter() = runTest {
        assertEquals(
            SystemStatusFailure.Unavailable(503, 5),
            failureOf(status(HttpStatusCode.ServiceUnavailable, HttpHeaders.RetryAfter to "5"))
        )
        assertEquals(SystemStatusFailure.Unavailable(500, null), failureOf(status(HttpStatusCode.InternalServerError)))
    }

    @Test
    fun parsesHttpDateRetryAfter() = runTest {
        // now = Tue, 03 Nov 2026 10:30:00 GMT; header 45 s later.
        val now = java.time.Instant.parse("2026-11-03T10:30:00Z").toEpochMilli()
        assertEquals(
            SystemStatusFailure.RateLimited(45),
            failureOf(status(HttpStatusCode.TooManyRequests, HttpHeaders.RetryAfter to "Tue, 03 Nov 2026 10:30:45 GMT"), now)
        )
    }

    @Test
    fun mapsMalformedJsonToInvalidResponse() = runTest {
        assertEquals(SystemStatusFailure.InvalidResponse, failureOf(ok("{not json")))
        assertEquals(SystemStatusFailure.InvalidResponse, failureOf(ok("""{"status": {"nested": true}}""")))
    }

    @Test
    fun mapsIOExceptionToOffline() = runTest {
        assertEquals(SystemStatusFailure.Offline, failureOf(processor { throw IOException("unreachable") }))
    }

    @Test
    fun rethrowsCancellation() = runTest {
        try {
            processor { throw CancellationException("cancelled") }.fetchSystemStatus()
            fail("expected cancellation")
        } catch (error: CancellationException) {
            assertEquals("cancelled", error.message)
        } catch (error: SystemStatusException) {
            fail("cancellation must not be mapped: ${error.failure}")
        }
    }
}
