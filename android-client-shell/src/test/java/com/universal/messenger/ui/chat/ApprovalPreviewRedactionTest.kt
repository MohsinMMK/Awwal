package com.universal.messenger.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ApprovalPreviewRedactionTest {
    @Test
    fun credentialBearingUrlsRetainTheTargetButHideSecrets() {
        val rendered = sanitizeApprovalPreviewValue(
            "https://user:pass@example.com/run?token=abc123&scope=read"
        )

        assertFalse(rendered.contains("user:pass"))
        assertFalse(rendered.contains("abc123"))
        assertEquals(
            "https://[redacted]@example.com/run?token=[redacted]&scope=read",
            rendered
        )
    }

    @Test
    fun bearerAndProviderStyleKeysAreRedacted() {
        assertEquals("Bearer [redacted]", sanitizeApprovalPreviewValue("Bearer secret-value"))
        assertEquals("[redacted]", sanitizeApprovalPreviewValue("sk-secretvalue123"))
        assertEquals(
            "https://host/setup?code=[redacted]",
            sanitizeApprovalPreviewValue("https://host/setup?code=um_pairing123")
        )
        assertEquals("[redacted]", sanitizeApprovalPreviewValue("um_pairing123"))
    }
}
