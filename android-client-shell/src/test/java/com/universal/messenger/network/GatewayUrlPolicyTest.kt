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
            GatewayConnectionIdentity.legacyId("https://awwal.example", "first"),
            GatewayConnectionIdentity.legacyId("https://awwal.example", "second")
        )
    }

    @Test
    @Suppress("DEPRECATION")
    fun legacyIdentityExactlyMatchesTheOnePointZeroAlgorithm() {
        assertEquals(
            GatewayConnectionIdentity.id("https://awwal.example", "master-key"),
            GatewayConnectionIdentity.legacyId("https://awwal.example", "master-key")
        )
    }

    @Test
    fun stableGatewayIdentityDoesNotContainOrDependOnDeviceCredential() {
        assertEquals(
            GatewayConnectionIdentity.id("2d97df59-2054-4bc9-9f79-d6d08a397d88"),
            GatewayConnectionIdentity.id("2D97DF59-2054-4BC9-9F79-D6D08A397D88")
        )
        assertNotEquals(
            GatewayConnectionIdentity.id("2d97df59-2054-4bc9-9f79-d6d08a397d88"),
            GatewayConnectionIdentity.id("b48471f4-572a-4dc0-b23f-35c7841be943")
        )
    }
}
