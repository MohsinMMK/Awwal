package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentRunEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.ThoughtEntity
import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.prefs.InMemoryGatewayCooldownSource
import com.universal.messenger.network.StreamSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.util.Collections
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatMessageEditTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private data class Remote(val id: String, val role: String, val text: String, val at: String)

    /** Mock gateway + Hermes: stateful history so the rewind truncates it like Hermes `/undo`. */
    private inner class Harness(
        rewindCapability: Boolean = true,
        sessionIsRemote: Boolean = true,
        messages: List<ChatMessageEntity> = defaultTurns(),
        var rewindStatus: HttpStatusCode = HttpStatusCode.OK,
        var rewindCode: String? = null,
        val historyHasMoreForever: Boolean = false,
        val blockRunsAfterRewind: Boolean = false,
        omitRemote: Set<String> = emptySet()
    ) {
        @Volatile var history: List<Remote> = listOf(
            Remote("r-u1", "user", "first", "2026-01-01T00:00:00.010Z"),
            Remote("r-a1", "assistant", "reply one", "2026-01-01T00:00:00.020Z"),
            Remote("r-u2", "user", "second", "2026-01-01T00:00:00.030Z"),
            Remote("r-a2", "assistant", "reply two", "2026-01-01T00:00:00.040Z")
        ).filterNot { it.id in omitRemote }
        val rewindBodies: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val prompts: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val requests: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())
        @Volatile var commandResponse: String = """{"success":true,"type":"output","text":"ok"}"""
        @Volatile var blocked = false
        /** When set, the mock Hermes holds the rewind response until it completes. */
        @Volatile var rewindGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        private val capabilitiesJson =
            """{"streaming":true,"commands":true,"sessions":true,"rewind":$rewindCapability}"""
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Native Hermes",
                    endpoint = "http://localhost/hermes",
                    runtimeCapabilitiesJson = capabilitiesJson
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    sessionId = "s1",
                    title = "Chat",
                    source = "awwal",
                    isRemote = sessionIsRemote,
                    canDelete = false
                )
            ),
            initialMessages = messages,
            initialThoughts = listOf(
                ThoughtEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    sessionId = "s1",
                    state = "SUCCESS",
                    activity = "Thinking",
                    thought = null,
                    connector = null,
                    timestamp = 35
                ),
                ThoughtEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    sessionId = "s1",
                    state = "SUCCESS",
                    activity = "Earlier",
                    thought = null,
                    connector = null,
                    timestamp = 15
                )
            )
        )

        private val sessionJson = """{"agentId":"hermes","sessionId":"s1","title":"Chat","source":"awwal",""" +
            """"isRemote":$sessionIsRemote,"canDelete":false}"""
        private val agentsJson = """{"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes",""" +
            """"capabilities":["chat","commands","sessions"],"runtimeCapabilities":$capabilitiesJson}]}"""

        private fun historyPage(offset: Int): String {
            val items = history.toList().joinToString(",") {
                """{"id":"${it.id}","role":"${it.role}","text":"${it.text}","createdAt":"${it.at}"}"""
            }
            return if (historyHasMoreForever) {
                """{"sessionId":"s1","messages":[$items],"nextOffset":${offset + 1},"hasMore":true}"""
            } else {
                """{"sessionId":"s1","messages":[$items],"hasMore":false}"""
            }
        }

        private fun rewind(): Pair<HttpStatusCode, String> {
            if (rewindStatus != HttpStatusCode.OK) {
                return rewindStatus to """{"success":false,"error":"Safe error","code":"$rewindCode"}"""
            }
            val current = history
            val lastUser = current.indexOfLast { it.role == "user" }
            val prefill = current[lastUser].text
            history = current.subList(0, lastUser).toList()
            if (blockRunsAfterRewind) blocked = true
            return HttpStatusCode.OK to
                """{"success":true,"sessionId":"s1","rewoundTurns":1,"prefill":"$prefill","notice":"Undid 1 turn"}"""
        }

        val processor: StreamProcessor = run {
            val json = Json { ignoreUnknownKeys = true }
            val client = HttpClient(MockEngine { request ->
                requests += request
                val path = request.url.encodedPath
                val (status, body) = when {
                    path.endsWith("/rewind") -> {
                        rewindBodies += (request.body as TextContent).text
                        rewindGate?.await()
                        rewind()
                    }
                    path.endsWith("/sessions") && request.method.value == "GET" ->
                        HttpStatusCode.OK to """{"sessions":[$sessionJson]}"""
                    path.endsWith("/activate") -> HttpStatusCode.OK to """{"session":$sessionJson}"""
                    path.endsWith("/messages") ->
                        HttpStatusCode.OK to historyPage(request.url.parameters["offset"]?.toInt() ?: 0)
                    path.endsWith("/commands/execute") -> HttpStatusCode.OK to commandResponse
                    path.endsWith("/commands") -> HttpStatusCode.OK to """{"agentId":"hermes","commands":[]}"""
                    path == "/api/agents" -> HttpStatusCode.OK to agentsJson
                    else -> HttpStatusCode.OK to """{"hermes":{"bridgeReady":true},${agentsJson.removePrefix("{")}"""
                }
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            }) {
                install(ContentNegotiation) { json(json) }
            }
            StreamProcessor(
                client = client,
                json = json,
                streamSourceFactory = { _, _, _, _, _ ->
                    StreamSource { prompt ->
                        prompts += prompt
                        flowOf(
                            AgentFrame(
                                type = FrameType.TEXT_FRAME,
                                timestamp = "2026-01-01T00:00:01.000Z",
                                payload = buildJsonObject {
                                    put("text", "new reply")
                                    put("delta", false)
                                    put("final", true)
                                }
                            )
                        )
                    }
                }
            )
        }

        init {
            debugState = {
                val st = viewModel.uiState.value
                "error=${st.error} editing=${st.editingMessage} loading=${st.isLoading} stream=${st.streamingState} " +
                    "rewinds=${rewindBodies.size} prompts=$prompts msgs=${messages().map { it.id to it.textContent }} " +
                    "paths=${paths()}"
            }
        }

        val cooldowns = InMemoryGatewayCooldownSource()

        val viewModel = mainDispatcherRule.track(ChatViewModel(
            streamProcessor = processor,
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = dao,
            newRunBlockReason = { if (blocked) "Update required before starting a new run." else null },
            cooldownStore = cooldowns
        ))

        /** T6-F2: a 10-minute 429 cooldown for this gateway, as the stream path records it. */
        suspend fun startCooldown() {
            val now = System.currentTimeMillis()
            cooldowns.record(
                TEST_GATEWAY_CONFIG_ID,
                GatewayCooldown(
                    untilEpochMillis = now + 600_000L,
                    reason = GatewayCooldown.Reason.RATE_LIMITED,
                    startedAtEpochMillis = now
                )
            )
        }

        fun messages() = dao.messagesSnapshot().filter { it.sessionId == "s1" }
        fun draft() = viewModel.uiState.value.composerDrafts[conversationDraftKey("hermes", "s1")].orEmpty()
        fun paths(): List<String> = synchronized(requests) { requests.map { it.url.encodedPath } }
        fun historyGets() = paths().count { it.endsWith("/messages") }
    }

    private fun entity(
        id: Int,
        sender: String,
        text: String,
        timestamp: Long,
        remoteId: String?,
        status: String = "sent",
        clientRequestId: String = ""
    ) = ChatMessageEntity(
        id = id,
        gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
        agentId = "hermes",
        sessionId = "s1",
        senderType = sender,
        textContent = text,
        cardId = null,
        cardSchema = null,
        timestamp = timestamp,
        deliveryStatus = status,
        clientRequestId = clientRequestId,
        remoteMessageId = remoteId
    )

    private fun defaultTurns() = listOf(
        entity(1, "USER", "first", 10, "r-u1"),
        entity(2, "AGENT", "reply one", 20, "r-a1"),
        entity(3, "USER", "second", 30, "r-u2"),
        entity(4, "AGENT", "reply two", 40, "r-a2")
    )

    private suspend fun TestScope.open(harness: Harness) {
        advanceUntilIdle()
        harness.viewModel.handleIntent(ChatIntent.OpenChat("hermes", "s1"))
        advanceUntilIdle()
        // OpenChat activates and syncs, then re-enters the conversation (refreshing commands).
        waitFor {
            val paths = harness.paths()
            val activated = paths.indexOfFirst { it.endsWith("/activate") }
            activated >= 0 && paths.drop(activated).any { it.endsWith("/commands") }
        }
        advanceUntilIdle()
        try {
            waitFor { harness.viewModel.uiState.value.activeSessionId == "s1" && harness.viewModel.uiState.value.lastTurnEdit != null }
        } catch (error: AssertionError) {
            val s = harness.viewModel.uiState.value
            throw AssertionError("open failed: session=${s.activeSessionId} msgs=${s.messages} loading=${s.isLoading} stream=${s.streamingState} agents=${s.availableAgents.map { it.runtimeCapabilitiesJson }} sessions=${s.availableSessions} gw=${s.gatewayConnectionStatus}")
        }
    }

    private var debugState: (() -> String)? = null

    private suspend fun waitFor(timeoutMillis: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!predicate()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("Timed out waiting for condition. ${debugState?.invoke()}")
            }
            delay(10)
        }
    }

    @Test
    fun rewindEditPostsContractTruncatesTheTurnAndStreamsTheEditedText() = runTest {
        val h = Harness()
        h.dao.insertAgentRun(
            AgentRunEntity(
                localRunId = "run-3", clientRequestId = "c3", messageId = 3, gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                agentId = "hermes", sessionId = "s1", phase = "COMPLETED", startedAt = 30, updatedAt = 40
            )
        )
        open(h)
        assertEquals(LastTurnEditState(3, 4, MessageEditMode.Rewind), h.viewModel.uiState.value.lastTurnEdit)

        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        assertEquals("second", h.draft())
        assertEquals(MessageEditMode.Rewind, h.viewModel.uiState.value.editingMessage?.mode)

        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("second, edited"))
        advanceUntilIdle()
        waitFor { h.prompts.isNotEmpty() }
        waitFor { h.messages().any { it.senderType == "AGENT" && it.textContent == "new reply" } }

        assertEquals(1, h.rewindBodies.size)
        val body = Json.parseToJsonElement(h.rewindBodies.single()).jsonObject
        assertEquals(1, body.getValue("turns").jsonPrimitive.int)
        assertEquals("r-u2", body.getValue("expectedLastUserMessageId").jsonPrimitive.content)
        assertTrue(body.getValue("clientRequestId").jsonPrimitive.content.matches(Regex("rw_[A-Za-z0-9._:-]{8,125}")))
        assertEquals(listOf("second, edited"), h.prompts.toList())
        val texts = h.messages().map { it.textContent }
        assertFalse(texts.contains("second"))
        assertFalse(texts.contains("reply two"))
        assertTrue(texts.containsAll(listOf("first", "reply one", "second, edited", "new reply")))
        assertEquals(listOf(15L), h.dao.thoughtsSnapshot().map { it.timestamp })
        assertTrue(h.dao.runsSnapshot().none { it.localRunId == "run-3" })
        assertNull(h.viewModel.uiState.value.editingMessage)
    }

    @Test
    fun regenerateRewindsAndResendsTheSamePrompt() = runTest {
        val h = Harness()
        open(h)

        h.viewModel.handleIntent(ChatIntent.RegenerateResponse(3, 4))
        advanceUntilIdle()
        waitFor { h.prompts.isNotEmpty() }

        assertEquals(1, h.rewindBodies.size)
        assertEquals(listOf("second"), h.prompts.toList())
        assertTrue(h.messages().none { it.textContent == "reply two" })
    }

    @Test
    fun regenerateRefusesWhenTheLatestTurnIsNotTheConfirmedOne() = runTest {
        val h = Harness()
        open(h)

        // The dialog asked about reply 2, but the newest reply is 4 (a sync landed while it was open).
        h.viewModel.handleIntent(ChatIntent.RegenerateResponse(3, 2))
        advanceUntilIdle()

        assertEquals(
            "The conversation changed. Review the latest reply before regenerating.",
            h.viewModel.uiState.value.error
        )
        assertTrue(h.rewindBodies.isEmpty())
        assertEquals(4, h.messages().size)
    }

    @Test
    fun editBlockedByTheUpdateGateGivesTheTextBack() = runTest {
        val h = Harness()
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        // The composer clears itself on send before the intent arrives.
        h.viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "s1", ""))
        h.blocked = true

        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("second, edited"))
        advanceUntilIdle()

        val state = h.viewModel.uiState.value
        assertEquals("Update required before starting a new run.", state.error)
        assertNotNull(state.editingMessage)
        assertFalse(state.editingMessage!!.isSubmitting)
        assertEquals("second, edited", h.draft())
        assertTrue(h.rewindBodies.isEmpty())
    }

    @Test
    fun submitAfterTheEditEndedGivesTheTextBack() = runTest {
        val h = Harness()
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.CancelEditMessage)
        h.viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "s1", ""))

        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("kept text"))
        advanceUntilIdle()

        assertEquals("kept text", h.draft())
        assertTrue(h.rewindBodies.isEmpty())
    }

    @Test
    fun regenerateIsRefusedWhileARewindEditIsSubmitting() = runTest {
        val h = Harness()
        h.rewindGate = kotlinx.coroutines.CompletableDeferred()
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("second, edited"))
        waitFor { h.rewindBodies.isNotEmpty() }

        assertEquals(true, h.viewModel.uiState.value.editingMessage?.isSubmitting)
        // Nothing offers Regenerate while the edit submits, and a stale confirmation is refused.
        assertNull(h.viewModel.uiState.value.lastTurnEdit)
        h.viewModel.handleIntent(ChatIntent.RegenerateResponse(3, 4))
        assertEquals(1, h.rewindBodies.size)

        h.rewindGate!!.complete(Unit)
        advanceUntilIdle()
        waitFor { h.prompts.isNotEmpty() }
        assertEquals(listOf("second, edited"), h.prompts.toList())
        assertEquals(1, h.rewindBodies.size)
    }

    @Test
    fun gatewaySwitchDuringARewindEndsTheEditInsteadOfLeavingItSubmitting() = runTest {
        val h = Harness()
        h.rewindGate = kotlinx.coroutines.CompletableDeferred()
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("second, edited"))
        waitFor { h.rewindBodies.isNotEmpty() }
        assertEquals(true, h.viewModel.uiState.value.editingMessage?.isSubmitting)

        h.viewModel.handleIntent(ChatIntent.UpdateGatewayCredentials("http://127.0.0.1:3001", ""))
        waitFor { h.viewModel.uiState.value.gatewayBaseUrl.startsWith("http://127.0.0.1:3001") }
        waitFor { h.viewModel.uiState.value.editingMessage == null }
        h.rewindGate!!.complete(Unit)
        advanceUntilIdle()

        val state = h.viewModel.uiState.value
        assertNull(state.editingMessage)
        assertFalse(state.isLoading)
        assertTrue(h.prompts.isEmpty())
    }

    @Test
    fun busyKeepsEditModeAndDeletesNothing() = runTest {
        val h = Harness(rewindStatus = HttpStatusCode.Conflict, rewindCode = "SESSION_BUSY")
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        advanceUntilIdle()
        waitFor { h.viewModel.uiState.value.error != null }

        val state = h.viewModel.uiState.value
        assertEquals("Hermes is still working on a reply. Stop it or wait, then try again.", state.error)
        assertNotNull(state.editingMessage)
        assertFalse(state.editingMessage!!.isSubmitting)
        assertEquals("edited", h.draft())
        assertEquals(4, h.messages().size)
        assertTrue(h.prompts.isEmpty())
    }

    @Test
    fun divergedResyncsAndExitsEditModeKeepingTheText() = runTest {
        val h = Harness(rewindStatus = HttpStatusCode.Conflict, rewindCode = "TRANSCRIPT_DIVERGED")
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        val getsBefore = h.historyGets()
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        advanceUntilIdle()
        waitFor { h.viewModel.uiState.value.error != null }

        assertEquals("This conversation changed on another device. Review the latest messages.", h.viewModel.uiState.value.error)
        assertNull(h.viewModel.uiState.value.editingMessage)
        assertEquals("edited", h.draft())
        assertTrue(h.historyGets() > getsBefore)
    }

    @Test
    fun unavailableKeepsRowsAndEditMode() = runTest {
        val h = Harness(rewindStatus = HttpStatusCode.ServiceUnavailable, rewindCode = "HISTORY_UNAVAILABLE")
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        advanceUntilIdle()
        waitFor { h.viewModel.uiState.value.error != null }

        assertEquals("Couldn't reach Hermes. Nothing was changed.", h.viewModel.uiState.value.error)
        assertNotNull(h.viewModel.uiState.value.editingMessage)
        assertEquals(4, h.messages().size)
    }

    @Test
    fun unsupportedSwitchesToCopyMode() = runTest {
        val h = Harness(rewindStatus = HttpStatusCode.NotImplemented, rewindCode = "REWIND_UNSUPPORTED")
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        advanceUntilIdle()
        waitFor { h.viewModel.uiState.value.error != null }

        assertEquals(MessageEditMode.CopyToComposer, h.viewModel.uiState.value.editingMessage?.mode)
        assertEquals(4, h.messages().size)
    }

    @Test
    fun missingRemoteIdSyncsOnceThenExplains() = runTest {
        val turns = defaultTurns().map { if (it.id == 3) it.copy(remoteMessageId = null, textContent = "local only") else it }
        val h = Harness(messages = turns, omitRemote = setOf("r-u2"))
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        val getsBefore = h.historyGets()
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        advanceUntilIdle()
        waitFor { h.viewModel.uiState.value.error != null }

        assertEquals("This message is still syncing with Hermes. Try again in a moment.", h.viewModel.uiState.value.error)
        assertTrue(h.historyGets() > getsBefore)
        assertTrue(h.rewindBodies.isEmpty())
        assertNotNull(h.viewModel.uiState.value.editingMessage)
    }

    @Test
    fun rewindSucceedsButBlockedSendPutsTheTextInTheComposer() = runTest {
        val h = Harness(blockRunsAfterRewind = true)
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        advanceUntilIdle()
        waitFor { h.viewModel.uiState.value.error?.startsWith("Hermes removed") == true }

        assertEquals("edited", h.draft())
        assertTrue(h.prompts.isEmpty())
        assertTrue(h.messages().none { it.textContent == "second" || it.textContent == "reply two" })
        assertNull(h.viewModel.uiState.value.editingMessage)
    }

    // T6-F2 cooldown tests never call advanceUntilIdle once the cooldown runs: that would drain its 10-minute
    // ticker in virtual time. waitFor's short delays and runCurrent keep it active.

    @Test
    fun activeCooldownRefusesRegenerateAndEditBeforeAnyRewind() = runTest {
        val h = Harness()
        open(h)
        h.startCooldown()
        waitFor { h.viewModel.uiState.value.sendCooldown != null }
        // Regenerate is hidden while sends are paused; Edit stays available.
        assertEquals(LastTurnEditState(3, null, MessageEditMode.Rewind), h.viewModel.uiState.value.lastTurnEdit)

        // A regenerate confirmation that was already open is refused with the wait, not "conversation changed".
        h.viewModel.handleIntent(ChatIntent.RegenerateResponse(3, 4))
        runCurrent()
        assertTrue(h.viewModel.uiState.value.error.orEmpty().startsWith("Please wait"))
        assertTrue(h.rewindBodies.isEmpty())
        assertFalse(h.viewModel.uiState.value.isLoading)

        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        // The composer clears itself on send before the intent arrives.
        h.viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "s1", ""))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("second, edited"))
        runCurrent()

        val state = h.viewModel.uiState.value
        assertTrue(state.error.orEmpty().startsWith("Please wait"))
        assertNotNull(state.editingMessage)
        assertFalse(state.editingMessage!!.isSubmitting)
        assertEquals("second, edited", h.draft())
        assertTrue(h.rewindBodies.isEmpty())
        assertTrue(h.prompts.isEmpty())
        assertEquals(4, h.messages().size)
    }

    @Test
    fun cooldownThatStartsDuringTheRewindPutsTheTextInTheComposer() = runTest {
        val h = Harness()
        h.rewindGate = kotlinx.coroutines.CompletableDeferred()
        open(h)
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("edited"))
        waitFor { h.rewindBodies.isNotEmpty() }

        h.startCooldown()
        waitFor { h.viewModel.uiState.value.sendCooldown != null }
        h.rewindGate!!.complete(Unit)
        waitFor { h.viewModel.uiState.value.error?.startsWith("Hermes removed") == true }

        assertEquals("edited", h.draft())
        assertTrue(h.prompts.isEmpty())
        assertEquals(1, h.rewindBodies.size)
        assertTrue(h.messages().none { it.textContent == "second" || it.textContent == "reply two" })
        assertNull(h.viewModel.uiState.value.editingMessage)
    }

    @Test
    fun localUndeliveredEditRotatesTheRequestIdAndRetries() = runTest {
        val turns = defaultTurns() + entity(5, "USER", "typo", 50, null, status = "failed", clientRequestId = "hermes_s1_old")
        val h = Harness(messages = turns)
        open(h)
        assertEquals(MessageEditMode.LocalUndelivered, h.viewModel.uiState.value.lastTurnEdit?.mode)

        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(5))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("fixed"))
        advanceUntilIdle()
        waitFor { h.prompts.isNotEmpty() }

        val row = h.dao.messagesSnapshot().first { it.id == 5 }
        assertEquals("fixed", row.textContent)
        assertNotEquals("hermes_s1_old", row.clientRequestId)
        assertTrue(row.clientRequestId.startsWith("hermes_s1_"))
        assertEquals(listOf("fixed"), h.prompts.toList())
        assertTrue(h.rewindBodies.isEmpty())
    }

    @Test
    fun localUndeliveredUnchangedTextKeepsTheRequestId() = runTest {
        val turns = defaultTurns() + entity(5, "USER", "same", 50, null, status = "queued", clientRequestId = "hermes_s1_keep")
        val h = Harness(messages = turns)
        open(h)

        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(5))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("same"))
        advanceUntilIdle()
        waitFor { h.prompts.isNotEmpty() }

        assertEquals("hermes_s1_keep", h.dao.messagesSnapshot().first { it.id == 5 }.clientRequestId)
    }

    @Test
    fun copyToComposerSendsANewMessageWithoutDeleting() = runTest {
        val h = Harness(rewindCapability = false)
        open(h)
        assertEquals(MessageEditMode.CopyToComposer, h.viewModel.uiState.value.lastTurnEdit?.mode)

        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        h.viewModel.handleIntent(ChatIntent.SubmitEditedMessage("again"))
        advanceUntilIdle()
        waitFor { h.prompts.isNotEmpty() }

        assertTrue(h.rewindBodies.isEmpty())
        val texts = h.messages().map { it.textContent }
        assertTrue(texts.containsAll(listOf("first", "reply one", "second", "reply two", "again")))
    }

    @Test
    fun cancelRestoresThePreviousDraft() = runTest {
        val h = Harness()
        open(h)
        h.viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "s1", "half-typed"))
        h.viewModel.handleIntent(ChatIntent.BeginEditMessage(3))
        assertEquals("second", h.draft())

        h.viewModel.handleIntent(ChatIntent.CancelEditMessage)

        assertEquals("half-typed", h.draft())
        assertNull(h.viewModel.uiState.value.editingMessage)
        assertEquals(4, h.messages().size)
    }

    @Test
    fun prefillCommandFillsTheComposerWithoutStreaming() = runTest {
        val h = Harness()
        h.commandResponse =
            """{"success":true,"type":"prefill","prompt":"second","message":"second","text":"Undid 1 turn (2 message(s))."}"""
        open(h)

        h.history = h.history.subList(0, 2).toList()
        h.viewModel.handleIntent(
            ChatIntent.ExecuteSlashCommand(
                rawText = "/undo",
                command = InputCommandChip(id = "slash_undo", label = "/undo", prompt = "/undo", slashName = "undo")
            )
        )
        advanceUntilIdle()
        waitFor { h.draft() == "second" && h.messages().any { it.textContent?.startsWith("Undid") == true } }
        waitFor { h.messages().none { it.remoteMessageId == "r-u2" } }

        assertTrue(h.prompts.isEmpty())
        assertTrue(h.messages().none { it.remoteMessageId == "r-a2" })
        assertTrue(h.messages().any { it.senderType == "COMMAND" && it.textContent == "/undo" })
    }

    @Test
    fun typedUndoOfTheOnlyTurnRemovesItsBubbles() = runTest {
        val h = Harness(
            messages = defaultTurns().take(2) + entity(5, "AGENT", "local notice", 25, null),
            omitRemote = setOf("r-u2", "r-a2")
        )
        h.commandResponse =
            """{"success":true,"type":"prefill","prompt":"first","message":"first","text":"Undid 1 turn (2 message(s))."}"""
        open(h)

        h.history = emptyList()
        h.viewModel.handleIntent(
            ChatIntent.ExecuteSlashCommand(
                rawText = "/undo",
                command = InputCommandChip(id = "slash_undo", label = "/undo", prompt = "/undo", slashName = "undo")
            )
        )
        advanceUntilIdle()
        waitFor { h.draft() == "first" && h.messages().any { it.textContent?.startsWith("Undid") == true } }
        waitFor { h.messages().none { it.remoteMessageId != null } }

        // Unlinked rows (the local notice, the command echo and the result) stay.
        assertTrue(h.messages().any { it.id == 5 })
        assertTrue(h.messages().any { it.senderType == "COMMAND" && it.textContent == "/undo" })
    }

    @Test
    fun anEmptyHistoryOutsideUndoNeverPrunes() = runTest {
        val h = Harness(omitRemote = setOf("r-u1", "r-a1", "r-u2", "r-a2"))
        advanceUntilIdle()
        h.viewModel.handleIntent(ChatIntent.OpenChat("hermes", "s1"))
        advanceUntilIdle()
        waitFor { h.historyGets() > 0 }
        advanceUntilIdle()

        assertEquals(4, h.messages().size)
    }

    @Test
    fun historySyncPrunesOnlyLinkedRowsMissingRemotely() = runTest {
        val turns = defaultTurns() + entity(5, "AGENT", "local notice", 45, null)
        val h = Harness(messages = turns, omitRemote = setOf("r-a2"))
        advanceUntilIdle()
        h.viewModel.handleIntent(ChatIntent.OpenChat("hermes", "s1"))
        advanceUntilIdle()
        waitFor { h.messages().none { it.id == 4 } }

        assertEquals(listOf(1, 2, 3, 5), h.messages().map { it.id }.sorted())
    }

    @Test
    fun historySyncSkipsPruningWhenPaginationNeverFinished() = runTest {
        val h = Harness(historyHasMoreForever = true, omitRemote = setOf("r-a2"))
        advanceUntilIdle()
        h.viewModel.handleIntent(ChatIntent.OpenChat("hermes", "s1"))
        advanceUntilIdle()
        waitFor(timeoutMillis = 10_000) { h.historyGets() >= 100 }
        advanceUntilIdle()

        assertTrue(h.messages().any { it.id == 4 })
    }
}
