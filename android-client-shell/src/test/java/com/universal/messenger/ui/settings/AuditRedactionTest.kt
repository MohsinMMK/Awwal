package com.universal.messenger.ui.settings

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class AuditRedactionTest {
    @Test
    fun sensitiveFieldNamesAreRedactedEvenWhenValueLooksOrdinary() {
        assertEquals("[redacted]", safeAuditValue("apiKey", JsonPrimitive("abc")))
        assertEquals("[redacted]", safeAuditValue("authorization", JsonPrimitive("abc")))
        assertEquals("[redacted]", safeAuditValue("password", JsonPrimitive("abc")))
    }

    @Test
    fun safeFieldsRemainVisibleAndBounded() {
        assertEquals("gateway", safeAuditValue("actor", JsonPrimitive("gateway")))
        assertEquals(96, safeAuditValue("detail", JsonPrimitive("x".repeat(200))).length)
    }

    @Test
    fun nestedSensitiveFieldsAndCredentialBearingTextAreRedacted() {
        val nested = buildJsonObject {
            put("actor", "gateway")
            put("apiKey", "sk-live-secret")
        }

        val rendered = safeAuditValue("details", nested)

        assertEquals("{actor=gateway, apiKey=[redacted]}", rendered)
        assertEquals("[redacted]", safeAuditValue("url", JsonPrimitive("https://host/path?token=abc")))
        assertEquals("[redacted]", safeAuditValue("setupCode", JsonPrimitive("um_pairing123")))
        assertEquals("[redacted]", safeAuditValue("url", JsonPrimitive("https://host/setup?code=um_pairing123")))
    }
}
