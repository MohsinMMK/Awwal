package com.universal.messenger.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wire tests: the real OkHttp-backed streaming client from [GatewayHttpClientFactory] against the
 * JDK's built-in HTTP server on 127.0.0.1 (MockEngine does not advertise `SSECapability`).
 */
class ResumableSseWireTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val streamId = "str_AAAAAAAAAAAAAAAAAAAAAA"

    private data class RecordedRequest(
        val method: String,
        val accept: String?,
        val lastEventId: String?,
        val body: String
    )

    private fun serve(handler: (index: Int, exchange: HttpExchange) -> Unit) {
        val counter = AtomicInteger()
        server.createContext("/api/chat/stream") { exchange ->
            requests += RecordedRequest(
                method = exchange.requestMethod,
                accept = exchange.requestHeaders.getFirst("Accept"),
                lastEventId = exchange.requestHeaders.getFirst("Last-Event-ID"),
                body = exchange.requestBody.readBytes().decodeToString()
            )
            handler(counter.getAndIncrement(), exchange)
        }
        server.start()
    }

    private fun processor(): StreamProcessor {
        val client = GatewayHttpClientFactory.createStreaming(json)
        return StreamProcessor(
            client = client,
            streamClient = client,
            json = json,
            gatewayUrl = "http://127.0.0.1:${server.address.port}/api/chat/stream"
        )
    }

    private fun HttpExchange.sendEvents(vararg chunks: String) {
        responseHeaders.add("Content-Type", "text/event-stream")
        responseHeaders.add("Awwal-Stream-Id", streamId)
        sendResponseHeaders(200, 0)
        responseBody.use { out -> chunks.forEach { out.write(it.toByteArray()); out.flush() } }
    }

    private fun HttpExchange.sendStatus(status: Int, headers: Map<String, String> = emptyMap(), body: String? = null) {
        headers.forEach { (k, v) -> responseHeaders.add(k, v) }
        if (body == null) {
            sendResponseHeaders(status, -1)
            close()
        } else {
            val bytes = body.toByteArray()
            responseHeaders.add("Content-Type", "application/json")
            sendResponseHeaders(status, bytes.size.toLong())
            responseBody.use { it.write(bytes) }
        }
    }

    @After
    fun tearDown() = server.stop(0)

    @Test
    fun droppedStreamResumesWithLastEventIdAndAnIdenticalBody() = runBlocking {
        serve { index, exchange ->
            if (index == 0) {
                exchange.sendEvents(
                    "retry: 1000\n\n",
                    "id: $streamId:1\ndata: {\"type\":\"TEXT_FRAME\",\"timestamp\":\"\",\"payload\":{\"text\":\"Hello\"}}\n\n"
                )
            } else {
                exchange.sendStatus(204, mapOf("Awwal-Resume-Status" to "complete"))
            }
        }
        val events = withTimeout(5_000) {
            processor().streamAgentEventsResumable(
                prompt = "hi",
                clientRequestId = "hermes_default_6f1c2e7a"
            ).toList()
        }
        val frames = events.filterIsInstance<GatewayStreamEvent.Frame>()
        assertEquals(listOf("Hello"), frames.map { it.frame.payload["text"]!!.jsonPrimitive.content })
        assertEquals(2, requests.size)
        val (first, resume) = requests
        assertEquals("POST", resume.method)
        // The SSE plugin adds text/event-stream; ContentNegotiation also lists application/json.
        assertTrue("Accept: ${resume.accept}", resume.accept.orEmpty().split(',').map { it.trim() }.contains("text/event-stream"))
        assertEquals(null, first.lastEventId)
        assertEquals("$streamId:1", resume.lastEventId)
        assertEquals("resume body is byte-identical", first.body, resume.body)
        assertTrue(first.body.contains("\"clientRequestId\":\"hermes_default_6f1c2e7a\""))
    }

    @Test
    fun rateLimitedOpenIsClassifiedWithRetryAfter() = runBlocking {
        serve { _, exchange ->
            exchange.sendStatus(
                429,
                mapOf("Retry-After" to "1"),
                """{"success":false,"code":"RATE_LIMITED","policy":"chat-stream","retryAfterSeconds":1}"""
            )
        }
        val client = GatewayHttpClientFactory.createStreaming(json)
        val connector = KtorSseConnector(client, "http://127.0.0.1:${server.address.port}/api/chat/stream") {
            applyChatStreamRequest(json, "hermes", "default", "hi", "hermes_default_6f1c2e7a")
        }
        val end = withTimeout(5_000) {
            connector.connect(null, object : SseConnectionSink {
                override fun onOpen(status: Int, streamId: String?, resumeStatus: String?, rateLimitFieldValues: List<String>) = Unit
                override suspend fun onEvent(event: io.ktor.sse.ServerSentEvent) = Unit
            })
        }
        end as SseConnectionEnd.Failed
        assertEquals(429, end.status)
        assertEquals(1_000L, end.retryAfterMillis)
        assertEquals("RATE_LIMITED", end.code)
        // Pins which exception Ktor raises for a non-2xx SSE open with expectSuccess = true.
        println("429 SSE open raised ${end.cause::class.qualifiedName} caused by ${end.cause.cause?.let { it::class.qualifiedName }}")
        val failure = GatewayHttpFailure.from(end.cause)
        assertEquals(GatewayHttpFailure.RateLimited(1_000L, "chat-stream", null), failure)
        assertEquals(1, requests.size)
    }

    @Test
    fun noContentOnTheFirstRequestCompletesWithoutFrames() = runBlocking {
        serve { _, exchange -> exchange.sendStatus(204, mapOf("Awwal-Resume-Status" to "complete")) }
        val events = withTimeout(5_000) {
            processor().streamAgentEventsResumable(prompt = "hi", clientRequestId = "hermes_default_6f1c2e7a").toList()
        }
        assertTrue(events.none { it is GatewayStreamEvent.Frame })
        assertEquals(1, requests.size)
    }
}
