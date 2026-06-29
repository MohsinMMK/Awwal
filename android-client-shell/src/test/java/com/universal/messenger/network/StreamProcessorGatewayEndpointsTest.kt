package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamProcessorGatewayEndpointsTest {
    @Test
    fun gatewayEndpointsNormalizesBaseUrl() {
        val endpoints = StreamProcessor.gatewayEndpoints("http://10.0.2.2:3000/")

        assertEquals("http://10.0.2.2:3000/api/chat/stream", endpoints.streamUrl)
        assertEquals("http://10.0.2.2:3000/api/chat/action", endpoints.actionUrl)
        assertEquals("http://10.0.2.2:3000/api/agents", endpoints.agentsUrl)
        assertEquals("http://10.0.2.2:3000/api/vault", endpoints.vaultBaseUrl)
    }

    @Test
    fun gatewayEndpointsSupportsCustomHost() {
        val endpoints = StreamProcessor.gatewayEndpoints("https://awwal.example.com")

        assertEquals("https://awwal.example.com/api/chat/stream", endpoints.streamUrl)
        assertEquals("https://awwal.example.com/api/vault", endpoints.vaultBaseUrl)
    }
}