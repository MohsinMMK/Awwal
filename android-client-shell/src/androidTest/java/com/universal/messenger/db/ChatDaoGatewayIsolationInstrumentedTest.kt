package com.universal.messenger.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatDaoGatewayIsolationInstrumentedTest {
    private lateinit var database: UniversalMessengerDatabase
    private lateinit var dao: ChatDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            UniversalMessengerDatabase::class.java
        ).build()
        dao = database.chatDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun identicalAgentAndSessionIdsRemainIsolatedAcrossGateways() = runTest {
        seedGateway(GATEWAY_A, "A response", 10L)
        seedGateway(GATEWAY_B, "B response", 20L)

        assertEquals("A response", dao.getMessages(GATEWAY_A, "hermes", "default").first().single().textContent)
        assertEquals("B response", dao.getMessages(GATEWAY_B, "hermes", "default").first().single().textContent)
        assertEquals("A response", dao.getInboxSummaries(GATEWAY_A).first().single().previewText)
        assertEquals("B response", dao.getInboxSummaries(GATEWAY_B).first().single().previewText)

        dao.renameSession(GATEWAY_A, "hermes", "default", "A renamed")
        assertEquals("A renamed", dao.getSessionsForAgent(GATEWAY_A, "hermes").first().single().title)
        assertEquals("Hermes B", dao.getSessionsForAgent(GATEWAY_B, "hermes").first().single().title)

        dao.deleteAgentData(GATEWAY_A, "hermes")
        assertTrue(dao.getAgents(GATEWAY_A).first().isEmpty())
        assertEquals("Hermes B", dao.getAgents(GATEWAY_B).first().single().name)
        assertEquals(1, dao.getThoughts(GATEWAY_B, "hermes", "default").first().size)
    }

    @Test
    fun legacyRowsAreAdoptedAtomicallyAndIdempotently() = runTest {
        dao.insertAgent(agent(LEGACY_GATEWAY_CONFIG_ID, "Legacy"))
        dao.upsertSession(session(LEGACY_GATEWAY_CONFIG_ID, "Legacy"))
        dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = LEGACY_GATEWAY_CONFIG_ID,
                agentId = "hermes",
                sessionId = "default",
                senderType = "AGENT",
                textContent = "Legacy message",
                cardId = null,
                cardSchema = null,
                timestamp = 30L
            )
        )
        dao.insertThought(
            ThoughtEntity(
                gatewayConfigId = LEGACY_GATEWAY_CONFIG_ID,
                agentId = "hermes",
                sessionId = "default",
                state = "SUCCESS",
                activity = "Legacy thought",
                thought = null,
                connector = null,
                timestamp = 31L
            )
        )

        assertTrue(dao.adoptLegacyData(GATEWAY_A))
        assertTrue(!dao.adoptLegacyData(GATEWAY_A))

        assertTrue(dao.getAgents(LEGACY_GATEWAY_CONFIG_ID).first().isEmpty())
        assertEquals("Legacy", dao.getAgents(GATEWAY_A).first().single().name)
        assertEquals("Legacy", dao.getSessionsForAgent(GATEWAY_A, "hermes").first().single().title)
        assertEquals("Legacy message", dao.getMessages(GATEWAY_A, "hermes", "default").first().single().textContent)
        assertEquals("Legacy thought", dao.getThoughts(GATEWAY_A, "hermes", "default").first().single().activity)
    }

    @Test
    fun legacyAdoptionFailsClosedWhenTheTargetAlreadyContainsData() = runTest {
        dao.insertAgent(agent(LEGACY_GATEWAY_CONFIG_ID, "Legacy"))
        dao.insertAgent(agent(GATEWAY_A, "Existing"))

        var rejected = false
        try {
            dao.adoptLegacyData(GATEWAY_A)
        } catch (_: IllegalStateException) {
            rejected = true
        }

        assertTrue(rejected)
        assertEquals("Legacy", dao.getAgents(LEGACY_GATEWAY_CONFIG_ID).first().single().name)
        assertEquals("Existing", dao.getAgents(GATEWAY_A).first().single().name)
    }

    @Test
    fun credentialMigrationRekeysAllConversationTablesWithoutDataLoss() = runTest {
        seedGateway(GATEWAY_A, "Before device token", 40L)

        assertTrue(dao.rekeyGatewayData(GATEWAY_A, GATEWAY_B))
        assertTrue(!dao.rekeyGatewayData(GATEWAY_A, GATEWAY_B))

        assertEquals(0, dao.countGatewayRows(GATEWAY_A))
        assertEquals("Hermes A", dao.getAgents(GATEWAY_B).first().single().name)
        assertEquals("Hermes A", dao.getSessionsForAgent(GATEWAY_B, "hermes").first().single().title)
        assertEquals(
            "Before device token",
            dao.getMessages(GATEWAY_B, "hermes", "default").first().single().textContent
        )
        assertEquals("Done", dao.getThoughts(GATEWAY_B, "hermes", "default").first().single().activity)
    }

    @Test
    fun retryLeaseOwnershipDoesNotRewriteConversationChronology() = runTest {
        val messageId = dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = GATEWAY_A,
                agentId = "hermes",
                sessionId = "default",
                senderType = "USER",
                textContent = "Retry me",
                cardId = null,
                cardSchema = null,
                timestamp = 10L,
                deliveryStatus = "sending",
                deliveryUpdatedAt = 100L
            )
        ).toInt()

        assertEquals(0, dao.requeueMessageAfterFailure(messageId, GATEWAY_A, 99L, 200L))
        assertEquals(1, dao.requeueMessageAfterFailure(messageId, GATEWAY_A, 100L, 200L))

        val message = dao.getMessageById(messageId, GATEWAY_A)!!
        assertEquals(10L, message.timestamp)
        assertEquals(200L, message.deliveryUpdatedAt)
        assertEquals("queued", message.deliveryStatus)
        assertEquals(1, message.retryCount)
    }

    @Test
    fun acknowledgedRunCompletionIsAtomicAndIdempotent() = runTest {
        dao.upsertSession(session(GATEWAY_A, "Hermes A"))
        val messageId = dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = GATEWAY_A,
                agentId = "hermes",
                sessionId = "default",
                senderType = "USER",
                textContent = "long answer please",
                cardId = null,
                cardSchema = null,
                timestamp = 100L,
                deliveryStatus = "sending",
                clientRequestId = "request-100",
                deliveryUpdatedAt = 100L
            )
        ).toInt()
        dao.insertAgentRun(
            AgentRunEntity(
                localRunId = "request-100",
                clientRequestId = "request-100",
                messageId = messageId,
                gatewayConfigId = GATEWAY_A,
                agentId = "hermes",
                sessionId = "default",
                runId = null,
                phase = "SUBMITTING",
                startedAt = 100L,
                updatedAt = 100L
            )
        )
        assertTrue(
            dao.acceptAgentRun(
                localRunId = "request-100",
                upstreamRunId = "run-100",
                messageId = messageId,
                gatewayConfigId = GATEWAY_A,
                deliveryClaimUpdatedAt = 100L,
                acceptedAt = 101L,
                currentActivity = "Hermes run submitted",
                activityStepsJson = "[]",
                partialResponse = ""
            )
        )
        assertEquals("accepted", dao.getMessageById(messageId, GATEWAY_A)?.deliveryStatus)
        assertEquals("run-100", dao.getAgentRunForMessage(messageId, GATEWAY_A)?.runId)
        val response = ChatMessageEntity(
            gatewayConfigId = GATEWAY_A,
            agentId = "hermes",
            sessionId = "default",
            senderType = "AGENT",
            textContent = "one final response",
            cardId = null,
            cardSchema = null,
            timestamp = 200L
        )

        assertTrue(
            dao.completeMessageWithResponse(
                GATEWAY_A,
                messageId,
                101L,
                response,
                "hermes",
                "default",
                "one final response",
                200L,
                "request-100"
            )
        )
        assertTrue(
            !dao.completeMessageWithResponse(
                GATEWAY_A,
                messageId,
                101L,
                response.copy(timestamp = 201L),
                "hermes",
                "default",
                "duplicate",
                201L,
                "request-100"
            )
        )

        val messages = dao.getMessages(GATEWAY_A, "hermes", "default").first()
        assertEquals(1, messages.count { it.senderType == "AGENT" })
        assertEquals("sent", dao.getMessageById(messageId, GATEWAY_A)?.deliveryStatus)
        assertEquals("COMPLETED", dao.getAgentRunForMessage(messageId, GATEWAY_A)?.phase)
    }

    @Test
    fun failedAcceptedRunClosesRunAndMessageAtomically() = runTest {
        dao.upsertSession(session(GATEWAY_A, "Hermes A"))
        val messageId = dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = GATEWAY_A,
                agentId = "hermes",
                sessionId = "default",
                senderType = "USER",
                textContent = "run a tool",
                cardId = null,
                cardSchema = null,
                timestamp = 300L,
                deliveryStatus = "accepted",
                clientRequestId = "request-300",
                deliveryUpdatedAt = 301L
            )
        ).toInt()
        dao.insertAgentRun(
            AgentRunEntity(
                localRunId = "request-300",
                clientRequestId = "request-300",
                messageId = messageId,
                gatewayConfigId = GATEWAY_A,
                agentId = "hermes",
                sessionId = "default",
                runId = "run-300",
                phase = "RECONNECTING",
                startedAt = 300L,
                updatedAt = 301L,
                partialResponse = "partial"
            )
        )

        assertTrue(
            dao.finishAgentRunWithoutResponse(
                localRunId = "request-300",
                gatewayConfigId = GATEWAY_A,
                messageId = messageId,
                deliveryClaimUpdatedAt = 301L,
                terminalPhase = "FAILED",
                partialResponse = "partial",
                terminalError = "tool failed",
                timestamp = 400L
            )
        )
        assertEquals("sent", dao.getMessageById(messageId, GATEWAY_A)?.deliveryStatus)
        assertEquals("FAILED", dao.getAgentRunForMessage(messageId, GATEWAY_A)?.phase)
        assertTrue(
            !dao.finishAgentRunWithoutResponse(
                localRunId = "request-300",
                gatewayConfigId = GATEWAY_A,
                messageId = messageId,
                deliveryClaimUpdatedAt = 301L,
                terminalPhase = "FAILED",
                partialResponse = "partial",
                terminalError = "duplicate",
                timestamp = 401L
            )
        )
    }

    private suspend fun seedGateway(configId: String, text: String, timestamp: Long) {
        dao.insertAgent(agent(configId, if (configId == GATEWAY_A) "Hermes A" else "Hermes B"))
        dao.upsertSession(session(configId, if (configId == GATEWAY_A) "Hermes A" else "Hermes B"))
        dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = configId,
                agentId = "hermes",
                sessionId = "default",
                senderType = "AGENT",
                textContent = text,
                cardId = null,
                cardSchema = null,
                timestamp = timestamp
            )
        )
        dao.insertThought(
            ThoughtEntity(
                gatewayConfigId = configId,
                agentId = "hermes",
                sessionId = "default",
                state = "SUCCESS",
                activity = "Done",
                thought = null,
                connector = null,
                timestamp = timestamp
            )
        )
    }

    private fun agent(configId: String, name: String) = AgentEntity(
        gatewayConfigId = configId,
        agentId = "hermes",
        name = name,
        avatarUrl = "",
        description = "Agent",
        endpoint = "https://gateway.example/agents/hermes"
    )

    private fun session(configId: String, title: String) = AgentSessionEntity(
        gatewayConfigId = configId,
        agentId = "hermes",
        sessionId = "default",
        title = title
    )

    companion object {
        private const val GATEWAY_A =
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        private const val GATEWAY_B =
            "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    }
}
