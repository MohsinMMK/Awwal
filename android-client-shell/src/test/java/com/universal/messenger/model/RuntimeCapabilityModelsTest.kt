package com.universal.messenger.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeCapabilityModelsTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun framePayloadsTolerateOptionalRuntimeFields() {
        val text = json.decodeFromString<TextFramePayload>(
            """{"text":"Hi","runId":"run-1","final":true,"ignored":"ok"}"""
        )
        val thought = json.decodeFromString<ThoughtFramePayload>(
            """{"state":"RUNNING","activity":"Tool","category":"tool","toolName":"web_search","metadata":{"safe":true}}"""
        )
        val action = json.decodeFromString<ActionFramePayload>(
            """{"actionId":"approve","status":"WAITING","kind":"approval_request","runId":"run-1","payload":{"id":"x"}}"""
        )

        assertEquals("run-1", text.runId)
        assertTrue(text.final)
        assertEquals("tool", thought.category)
        assertEquals("web_search", thought.toolName)
        assertEquals("approval_request", action.kind)
    }

    @Test
    fun runtimeCapabilitiesDecodeOrFallBackToLegacyCapabilities() {
        val decoded = AgentRuntimeCapabilities.decodeOrLegacy(
            rawJson = """{"streaming":true,"commands":true,"attachments":{"images":true},"unknown":true}""",
            capabilities = emptyList(),
            json = json
        )
        val fallback = AgentRuntimeCapabilities.decodeOrLegacy(
            rawJson = "",
            capabilities = listOf("chat", "thoughts", "tools", "vision"),
            json = json
        )

        assertTrue(decoded.streaming)
        assertTrue(decoded.commands)
        assertTrue(decoded.attachments.images)
        assertFalse(decoded.attachments.files)
        assertTrue(fallback.streaming)
        assertTrue(fallback.toolProgress)
        assertTrue(fallback.attachments.vision)
    }
}
