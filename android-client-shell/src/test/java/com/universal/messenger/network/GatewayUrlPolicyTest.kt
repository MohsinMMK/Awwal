package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GatewayUrlPolicyTest {
    @Test
    fun acceptsHttpsAndApprovedLocalDevelopmentOrigins() {
        assertEquals("https://awwal.example", GatewayUrlPolicy.normalizeBaseUrl("https://AWWAL.example/"))
        assertEquals("http://10.0.2.2:3000", GatewayUrlPolicy.normalizeBaseUrl("http://10.0.2.2:3000"))
    }

    @Test
    fun rejectsCleartextRemoteCredentialsAndNonOriginUrls() {
        assertNull(GatewayUrlPolicy.normalizeBaseUrl("http://attacker.example"))
        assertNull(GatewayUrlPolicy.normalizeBaseUrl("https://user:secret@awwal.example"))
        assertNull(GatewayUrlPolicy.normalizeBaseUrl("https://awwal.example/other/path"))
        assertNull(GatewayUrlPolicy.normalizeBaseUrl("https://awwal.example?redirect=evil"))
    }

    @Test
    fun connectionIdentityChangesWhenCredentialChanges() {
        assertNotEquals(
            GatewayConnectionIdentity.id("https://awwal.example", "first"),
            GatewayConnectionIdentity.id("https://awwal.example", "second")
        )
    }
}
