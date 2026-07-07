package com.universal.messenger.viewmodel

import com.universal.messenger.model.ActionFramePayload
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatRuntimeApprovalTest {
    @Test
    fun approvalRequestFrameCreatesNativePendingApprovalModel() {
        val pending = actionFrameToPendingApproval(
            actionPayload = ActionFramePayload(
                actionId = "approve-42",
                status = "PENDING",
                kind = "approval_request",
                runId = "run-42",
                approvalId = "approval-42",
                title = "Approve shell command",
                prompt = "Run command?",
                payload = JsonObject(mapOf("redactedCommand" to JsonPrimitive("ls -la")))
            ),
            agentId = "hermes",
            sessionId = "default",
            requestedAt = 123L
        )

        assertEquals("approval.respond", pending.action)
        assertEquals("Approve shell command", pending.title)
        assertEquals("Run command?", pending.description)
        assertEquals("run-42", pending.payload["runId"])
        assertEquals("approval-42", pending.payload["approvalId"])
        assertEquals("approve", pending.payload["decision"])
        assertEquals("ls -la", pending.payload["redactedCommand"])
        assertEquals("deny", pending.rejectPayload["decision"])
        assertEquals("hermes", pending.agentId)
        assertEquals("default", pending.sessionId)
    }
}
