package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionBundleParserTest {
    @Test
    fun rejectsCustomSchemeGatewayCredentials() {
        val bundle = ConnectionBundleParser.parseAwwalConnectQuery(
            code = null,
            gatewayUrl = "https://awwal.test",
            gatewayApiKey = "secret",
            agentId = "hermes"
        )
        assertNull(bundle)
    }

    @Test
    fun parseAwwalConnectStringWithSetupCode() {
        val bundle = ConnectionBundleParser.parseAwwalConnectString("awwal://connect?code=abc123")
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
    }

    @Test
    fun rejectsCustomSchemeGatewayHint() {
        val bundle = ConnectionBundleParser.parseAwwalConnectString(
            "awwal://connect?code=abc123&gw=https%3A%2F%2Fawwal.khanect.com"
        )
        assertNull(bundle)
    }

    @Test
    fun parseHttpsSetupLinkPreservesPort() {
        val bundle = ConnectionBundleParser.parsePaste("http://localhost:3000/setup?code=abc123")
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
        assertEquals("http://localhost:3000", bundle?.gatewayUrl)
    }

    @Test
    fun parseVerifiedHttpsDeepLinkStagesCodeAndOrigin() {
        val bundle = ConnectionBundleParser.parsePaste(
            "https://awwal.khanect.com/setup?code=abc123"
        )
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
        assertEquals("https://awwal.khanect.com", bundle?.gatewayUrl)
    }

    @Test
    fun externalHttpsIntentRejectsUntrustedGatewayHost() {
        assertNull(
            ConnectionBundleParser.parseExternalLink("https://evil.example/setup?code=abc123")
        )
    }

    @Test
    fun externalHttpsIntentAcceptsExactProductionSetupLink() {
        val bundle = ConnectionBundleParser.parseExternalLink(
            "https://awwal.khanect.com/setup?code=abc123"
        )
        assertEquals("https://awwal.khanect.com", bundle?.gatewayUrl)
        assertEquals("abc123", bundle?.setupCode)
    }

    @Test
    fun parseBareOneTimeCode() {
        val bundle = ConnectionBundleParser.parsePaste("abc123")
        assertNotNull(bundle)
        assertEquals("abc123", bundle?.setupCode)
        assertEquals("", bundle?.gatewayUrl)
    }

    @Test
    fun rejectsUnknownLinks() {
        assertNull(ConnectionBundleParser.parseAwwalConnectString("https://example.com/not-setup"))
    }
}
