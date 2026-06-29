package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSecurityPinConfigTest {
    @Test
    fun hostFromGatewayUrl_stripsSchemePathAndPort() {
        assertEquals(
            "staging.awwal.example.com",
            NetworkSecurityPinConfig.hostFromGatewayUrl("https://staging.awwal.example.com/api")
        )
    }

    @Test
    fun resolvedPins_addsLetsEncryptBackup() {
        val pins = NetworkSecurityPinConfig.resolvedPins(listOf("primaryPinExample="))

        assertEquals(2, pins.size)
        assertEquals("primaryPinExample=", pins[0])
        assertEquals(NetworkSecurityPinConfig.LETS_ENCRYPT_ISRG_ROOT_X1_PIN, pins[1])
    }

    @Test
    fun pinnedDomainXml_includesPinSetAndExpiration() {
        val xml = NetworkSecurityPinConfig.pinnedDomainXml(
            domain = "api.awwal.example.com",
            primaryPins = listOf("abc123="),
            pinExpiration = "2027-12-31"
        )

        assertTrue(xml.contains("<domain includeSubdomains=\"true\">api.awwal.example.com</domain>"))
        assertTrue(xml.contains("<pin-set expiration=\"2027-12-31\">"))
        assertTrue(xml.contains("<pin digest=\"SHA-256\">abc123=</pin>"))
        assertTrue(xml.contains(NetworkSecurityPinConfig.LETS_ENCRYPT_ISRG_ROOT_X1_PIN))
        assertTrue(xml.contains("<certificates src=\"system\" />"))
    }

    @Test
    fun pinnedDomainXml_withoutPins_fallsBackToHttpsOnly() {
        val xml = NetworkSecurityPinConfig.pinnedDomainXml(
            domain = "api.awwal.example.com",
            primaryPins = emptyList(),
            pinExpiration = "2027-12-31"
        )

        assertFalse(xml.contains("<pin-set"))
        assertTrue(xml.contains("<base-config cleartextTrafficPermitted=\"false\" />"))
    }
}