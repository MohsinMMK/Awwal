package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionBundleParserTest {
    @Test
    fun parseAwwalConnectQueryWithGatewayAndKey() {
        val bundle = ConnectionBundleParser.parseAwwalConnectQuery(
            code = null,
            gatewayUrl = "https://awwal.test",
            gatewayApiKey = "secret",
            agentId = "hermes"
        )
        assertNotNull(bundle)
        assertEquals("https://awwal.test", bundle?.gatewayUrl)
        assertEquals("secret", bundle?.gatewayApiKey)
        assertEquals("hermes", bundle?.agentId)
    }

    @Test
    fun parseAwwalConnectStringWithSetupCode() {
        val bundle = ConnectionBundleParser.parseAwwalConnectString("awwal://connect?code=abc123")
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
    }

    @Test
    fun parseAwwalConnectStringWithSetupCodeAndGatewayHint() {
        val bundle = ConnectionBundleParser.parseAwwalConnectString(
            "awwal://connect?code=abc123&gw=https%3A%2F%2Fawwal.khanect.com"
        )
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
        assertEquals("https://awwal.khanect.com", bundle?.gatewayUrl)
    }

    @Test
    fun parseHttpsSetupLinkPreservesPort() {
        val bundle = ConnectionBundleParser.parsePaste("http://localhost:3000/setup?code=abc123")
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
        assertEquals("http://localhost:3000", bundle?.gatewayUrl)
    }

    @Test
    fun rejectsUnknownLinks() {
        assertNull(ConnectionBundleParser.parseAwwalConnectString("https://example.com/not-setup"))
    }
}