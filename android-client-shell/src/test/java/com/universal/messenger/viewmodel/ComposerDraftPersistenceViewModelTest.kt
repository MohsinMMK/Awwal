package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSource
import com.universal.messenger.prefs.ComposerDraftPersistence
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * T2-F3 review fix: a composer publish that happens before DataStore delivered the persisted
 * drafts (process-death restore) must not save a partial map, because `save` replaces every draft.
 */
class ComposerDraftPersistenceViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeDraftPersistence : ComposerDraftPersistence {
        val persisted = MutableSharedFlow<Map<String, String>>(replay = 1)
        val saves = mutableListOf<Map<String, String>>()
        override val drafts = persisted
        override suspend fun save(drafts: Map<String, String>) {
            saves += drafts
        }
    }

    private fun TestScope.pump(times: Int = 20) = repeat(times) { runCurrent() }

    private fun viewModel(store: ComposerDraftPersistence) = mainDispatcherRule.track(ChatViewModel(
        streamProcessor = StreamProcessor(
            client = HttpClient(MockEngine { respond("{}", HttpStatusCode.OK) }),
            json = Json { ignoreUnknownKeys = true },
            streamSourceFactory = { _, _, _, _, _ -> StreamSource { emptyFlow() } }
        ),
        gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
        chatDao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", name = "Hermes",
                    avatarUrl = "", description = "Agent", endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", sessionId = "default", title = "Hermes"
                )
            )
        ),
        composerDraftStore = store
    ))

    @Test
    fun earlyPublishWaitsForPersistedDraftsBeforeSaving() = runTest {
        val store = FakeDraftPersistence()
        val vm = viewModel(store)
        pump()
        assertFalse(vm.uiState.value.composerDraftsLoaded)

        // The restored composer reconciles before DataStore answered.
        vm.handleIntent(ChatIntent.UpdateComposerDraft(agentId = "hermes", sessionId = "default", text = "hello"))
        advanceTimeBy(1_000)
        pump()
        assertTrue("nothing may be saved before drafts loaded", store.saves.isEmpty())

        store.persisted.emit(mapOf("hermes:other" to "keep me"))
        pump()
        advanceTimeBy(1_000)
        pump()

        assertTrue(vm.uiState.value.composerDraftsLoaded)
        assertEquals(
            mapOf("hermes:other" to "keep me", "hermes:default" to "hello"),
            store.saves.last()
        )
    }

    @Test
    fun earlyEmptyPublishDoesNotEraseOtherDrafts() = runTest {
        val store = FakeDraftPersistence()
        val vm = viewModel(store)
        pump()
        vm.handleIntent(ChatIntent.UpdateComposerDraft(agentId = "hermes", sessionId = "default", text = ""))
        advanceTimeBy(1_000)
        pump()
        assertTrue(store.saves.isEmpty())

        store.persisted.emit(mapOf("hermes:other" to "keep me"))
        pump()
        advanceTimeBy(1_000)
        pump()
        assertEquals(mapOf("hermes:other" to "keep me"), store.saves.last())
        assertEquals("keep me", vm.uiState.value.composerDrafts["hermes:other"])
    }
}
