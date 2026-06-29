package com.universal.messenger.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.request.get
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
}