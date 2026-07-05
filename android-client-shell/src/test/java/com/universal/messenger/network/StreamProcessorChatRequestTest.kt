package com.universal.messenger.network

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamProcessorChatRequestTest {
    @Test
    fun createChatRequestPostsToGatewayAndReturnsRequestId() = runTest {
        val endpoints = StreamProcessor.gatewayEndpoints("https://gateway.test")
        var requestedUrl = ""
        var requestedMethod: HttpMethod? = null
        val processor = StreamProcessor(
            client = createGatewayTestClient { request ->
                requestedUrl = request.url.toString()
                requestedMethod = request.method
                respond(
                    content = """{"requestId":"chatreq_123","attachmentCount":1}""",
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            },
            json = createGatewayTestJson(),
            chatRequestsUrl = endpoints.chatRequestsUrl
        )

        val result = processor.createChatRequest(
            agentId = "hermes",
            sessionId = "default",
            prompt = "summarize this",
            attachments = listOf(
                GatewayAttachmentUpload(
                    id = "receipt",
                    displayName = "receipt.jpg",
                    mimeType = "image/jpeg",
                    kind = "image",
                    sizeBytes = 7,
                    dataBase64 = "cmVjZWlwdA=="
                )
            )
        )

        assertEquals("https://gateway.test/api/chat/requests", requestedUrl)
        assertEquals(HttpMethod.Post, requestedMethod)
        assertEquals("chatreq_123", result.requestId)
        assertEquals(1, result.attachmentCount)
    }

    @Test
    fun streamParametersUseRequestIdInsteadOfPromptQuery() {
        val params = gatewayStreamParameters(
            prompt = "ignored prompt",
            agentId = "hermes",
            sessionId = "default",
            requestId = "chatreq_456"
        )

        assertEquals(mapOf("requestId" to "chatreq_456"), params)
    }
}
