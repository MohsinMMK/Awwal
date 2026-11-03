package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationSurfaceEvents
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** T4-F1: `ChatViewModel` → [ConversationSurfaceEvents] contract. */
class ChatSurfaceEventsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class RecordingSurfaceEvents : ConversationSurfaceEvents {
        val events = mutableListOf<String>()
        val replies = mutableListOf<Pair<ConversationKey, String>>()
        override fun onAgentReply(key: ConversationKey, agentName: String, conversationTitle: String, text: String, timestampMillis: Long) {
            events += "reply"
            replies += key to "$agentName|$conversationTitle|$text"
        }
        override fun onApprovalRequested(
            key: ConversationKey,
            agentName: String,
            conversationTitle: String,
            approvalTitle: String,
            timestampMillis: Long
        ) {
            events += "approval:$approvalTitle"
        }
        override fun onUserMessageSent(key: ConversationKey, agentName: String, conversationTitle: String) {
            events += "sent:${key.sessionId}"
        }
        override fun onConversationRead(key: ConversationKey) { events += "read:${key.sessionId}" }
        override fun onConversationOpened(key: ConversationKey) { events += "opened:${key.sessionId}" }
        override fun onConversationDeleted(key: ConversationKey) { events += "deleted:${key.sessionId}" }
        override fun onGatewayChanged(previousGatewayConfigId: String?) { events += "gateway" }
        override fun refreshSurfaces() { events += "refresh" }
    }

    private fun frame(type: FrameType, payload: JsonObject) =
        AgentFrame(type = type, timestamp = "2026-01-01T00:00:00.000Z", payload = payload)

    private val textFrame = frame(
        FrameType.TEXT_FRAME,
        buildJsonObject {
            put("text", "Deployment finished.")
            put("delta", false)
            put("final", true)
        }
    )

    private val approvalFrame = frame(
        FrameType.ACTION_FRAME,
        buildJsonObject {
            put("actionId", "approve-1")
            put("status", "PENDING")
            put("kind", "approval_request")
            put("title", "Approve shell command")
        }
    )

    private fun dao() = FakeChatDao(
        initialAgents = listOf(
            AgentEntity(TEST_GATEWAY_CONFIG_ID, "hermes", "Hermes", "", "Agent", "http://localhost/hermes")
        ),
        initialSessions = listOf(
            AgentSessionEntity(TEST_GATEWAY_CONFIG_ID, "hermes", "default", "Deploy plan", lastActivityAt = 1, lastReadAt = 1)
        )
    )

    private fun viewModel(dao: FakeChatDao, events: ConversationSurfaceEvents, vararg frames: AgentFrame) =
        mainDispatcherRule.track(ChatViewModel(
            streamProcessor = StreamProcessor(
                client = HttpClient(MockEngine { respond("{}", HttpStatusCode.OK) }),
                json = Json { ignoreUnknownKeys = true },
                streamSourceFactory = { _, _, _, _, _ -> StreamSource { flowOf(*frames) } }
            ),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = dao,
            surfaceEvents = events
        ))

    private suspend fun TestScope.settle(predicate: () -> Boolean = { true }) {
        advanceUntilIdle()
        repeat(200) {
            if (predicate()) return
            delay(10)
            advanceUntilIdle()
        }
        throw AssertionError("Timed out waiting for condition.")
    }

    @Test
    fun completionWhileNotVisibleNotifiesOnce() = runTest {
        val events = RecordingSurfaceEvents()
        val dao = dao()
        val vm = viewModel(dao, events, textFrame)
        settle()

        vm.handleIntent(ChatIntent.SendMessage("deploy"))
        settle { "reply" in events.events }

        assertEquals(1, events.events.count { it == "reply" })
        val (key, labels) = events.replies.single()
        assertEquals(ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "default"), key)
        assertEquals("Hermes|Deploy plan|Deployment finished.", labels)
        assertTrue("sent:default" in events.events)
        assertTrue(events.events.indexOf("sent:default") < events.events.indexOf("reply"))
        assertTrue(dao.markReadCalls.isEmpty())
    }

    @Test
    fun completionWhileVisibleMarksReadInsteadOfNotifying() = runTest {
        val events = RecordingSurfaceEvents()
        val dao = dao()
        val vm = viewModel(dao, events, textFrame)
        settle()

        vm.handleIntent(ChatIntent.ConversationVisibilityChanged("hermes", "default"))
        settle { "opened:default" in events.events }
        assertTrue("read:default" in events.events)
        val readsBeforeSend = dao.markReadCalls.size

        vm.handleIntent(ChatIntent.SendMessage("deploy"))
        settle { dao.markReadCalls.size > readsBeforeSend }

        assertTrue("reply" !in events.events)
        assertEquals("default", dao.markReadCalls.last().second)

        // Leaving the conversation marks what arrived meanwhile as read too.
        vm.handleIntent(ChatIntent.ConversationVisibilityChanged(null, null))
        settle { dao.markReadCalls.size > readsBeforeSend + 1 }
    }

    @Test
    fun approvalFrameRequestsAnApprovalNotification() = runTest {
        val events = RecordingSurfaceEvents()
        val vm = viewModel(dao(), events, approvalFrame)
        settle()

        vm.handleIntent(ChatIntent.SendMessage("run it"))
        settle { events.events.any { it.startsWith("approval:") } }

        assertEquals("approval:Approve shell command", events.events.single { it.startsWith("approval:") })
    }

    @Test
    fun deletingAConversationReportsDeletion() = runTest {
        val events = RecordingSurfaceEvents()
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(TEST_GATEWAY_CONFIG_ID, "hermes", "Hermes", "", "Agent", "http://localhost/hermes")
            ),
            initialSessions = listOf(
                AgentSessionEntity(TEST_GATEWAY_CONFIG_ID, "hermes", "default", "Main", lastActivityAt = 2),
                AgentSessionEntity(TEST_GATEWAY_CONFIG_ID, "hermes", "old", "Old", lastActivityAt = 1)
            )
        )
        val vm = viewModel(dao, events, textFrame)
        settle()

        vm.handleIntent(ChatIntent.DeleteSession("hermes", "old"))
        settle { "deleted:old" in events.events }
    }
}
