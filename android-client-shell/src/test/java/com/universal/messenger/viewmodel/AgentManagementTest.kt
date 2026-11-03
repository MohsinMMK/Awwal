package com.universal.messenger.viewmodel

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.createGatewayTestClient
import com.universal.messenger.network.createGatewayTestJson
import com.universal.messenger.prefs.AgentPreferencesStore
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T5-F3: agent details, aliases, default agent and removal in the ViewModel. */
class AgentManagementTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val tmpFolder = TemporaryFolder()

    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val requests = CopyOnWriteArrayList<String>()

    /**
     * DataStore writes run in viewModelScope (test Main dispatcher); let every pending continuation
     * finish before MainDispatcherRule resets Main, so nothing resumes on a missing Main later.
     */
    @After
    fun tearDown() {
        repeat(60) {
            mainDispatcherRule.dispatcher.scheduler.runCurrent()
            Thread.sleep(5)
        }
        storeScope.cancel()
        repeat(10) {
            mainDispatcherRule.dispatcher.scheduler.runCurrent()
            Thread.sleep(5)
        }
    }

    private fun newStore() = AgentPreferencesStore(
        PreferenceDataStoreFactory.create(
            scope = storeScope,
            produceFile = { tmpFolder.newFile("agents.preferences_pb") }
        )
    )

    private val agentIds = listOf("alpha", "hermes", "openclaw")

    private fun agentJson(id: String) =
        """{"agentId":"$id","name":"${id.replaceFirstChar { it.uppercase() }}","endpoint":"http://localhost/$id","status":"connected"}"""

    /** [commands] answers `GET /api/agents/<id>/commands` with (status, body). */
    private fun processor(
        commands: (agentId: String) -> Pair<HttpStatusCode, String> = { id ->
            HttpStatusCode.OK to """{"agentId":"$id","commands":[{"name":"$id-cmd","description":"Command of $id"}]}"""
        }
    ) = StreamProcessor(
        client = createGatewayTestClient { request ->
            val path = request.url.encodedPath
            requests += "${request.method.value} $path"
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            val commandMatch = Regex("^/api/agents/([^/]+)/commands$").find(path)
            when {
                commandMatch != null -> {
                    val (status, body) = commands(commandMatch.groupValues[1])
                    respond(body, status, json)
                }
                request.method == HttpMethod.Delete -> respond("""{"success":true}""", HttpStatusCode.OK, json)
                path.endsWith("/hermes/sessions") -> respond("""{"sessions":[]}""", HttpStatusCode.OK, json)
                path == "/api/agents" -> respond(
                    """{"agents":[${agentIds.joinToString(",") { agentJson(it) }}]}""",
                    HttpStatusCode.OK,
                    json
                )
                else -> respond(
                    """{"hermes":{"bridgeReady":true},"agents":[${agentIds.joinToString(",") { agentJson(it) }}]}""",
                    HttpStatusCode.OK,
                    json
                )
            }
        },
        json = createGatewayTestJson()
    )

    private fun dao() = FakeChatDao(
        initialAgents = agentIds.map {
            AgentEntity(
                gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = it,
                name = it.replaceFirstChar { c -> c.uppercase() }, avatarUrl = "", description = "Agent",
                endpoint = "http://localhost/$it"
            )
        },
        initialSessions = listOf(
            AgentSessionEntity(gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", sessionId = "default", title = "Hermes")
        )
    )

    private fun viewModel(store: AgentPreferencesStore, processor: StreamProcessor = processor()) = mainDispatcherRule.track(ChatViewModel(
        streamProcessor = processor,
        gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
        chatDao = dao(),
        agentPreferencesStore = store
    ))

    private fun TestScope.settle(millis: Long = 3_000, predicate: () -> Boolean = { false }): Boolean {
        val deadline = System.currentTimeMillis() + millis
        do {
            runCurrent()
            if (predicate()) return true
            Thread.sleep(5)
        } while (System.currentTimeMillis() < deadline)
        return predicate()
    }

    private fun TestScope.ready(vm: ChatViewModel) {
        assertTrue(settle { vm.uiState.value.availableAgents.size == agentIds.size })
        settle(millis = 300)
    }

    @Test
    fun loadAgentDetailsMaps501ToUnsupported() = runTest {
        val vm = viewModel(newStore(), processor { id ->
            if (id == "openclaw") {
                HttpStatusCode.NotImplemented to """{"success":false,"code":"COMMANDS_UNSUPPORTED"}"""
            } else {
                HttpStatusCode.OK to """{"agentId":"$id","commands":[]}"""
            }
        })
        ready(vm)
        vm.handleIntent(ChatIntent.LoadAgentDetails("openclaw"))
        assertTrue(settle { vm.uiState.value.agentDetails?.commandsState == LoadState.Unsupported })
        assertEquals("openclaw", vm.uiState.value.agentDetails?.agentId)
    }

    @Test
    fun loadAgentDetailsMaps502ToUnavailable() = runTest {
        val vm = viewModel(newStore(), processor { id ->
            if (id == "openclaw") {
                HttpStatusCode.BadGateway to """{"success":false,"code":"COMMAND_CATALOG_UNAVAILABLE"}"""
            } else {
                HttpStatusCode.OK to """{"agentId":"$id","commands":[]}"""
            }
        })
        ready(vm)
        vm.handleIntent(ChatIntent.LoadAgentDetails("openclaw"))
        assertTrue(settle { vm.uiState.value.agentDetails?.commandsState is LoadState.Unavailable })
        assertEquals(
            LoadState.Unavailable("Gateway is unavailable (HTTP 502)"),
            vm.uiState.value.agentDetails?.commandsState
        )

        vm.handleIntent(ChatIntent.DismissAgentDetails)
        runCurrent()
        assertEquals(null, vm.uiState.value.agentDetails)
    }

    @Test
    fun loadAgentDetailsMaps404ToNotFound() = runTest {
        val vm = viewModel(newStore(), processor { id ->
            if (id == "ghost") HttpStatusCode.NotFound to """{"success":false}"""
            else HttpStatusCode.OK to """{"agentId":"$id","commands":[]}"""
        })
        ready(vm)
        vm.handleIntent(ChatIntent.LoadAgentDetails("ghost"))
        assertTrue(settle { vm.uiState.value.agentDetails?.commandsState == LoadState.NotFound })
    }

    @Test
    fun loadAgentDetailsDoesNotChangeActiveCommands() = runTest {
        val vm = viewModel(newStore())
        ready(vm)
        assertTrue(settle { vm.uiState.value.activeAgentCommands.isNotEmpty() })
        val activeCommands = vm.uiState.value.activeAgentCommands
        vm.handleIntent(ChatIntent.LoadAgentDetails("openclaw"))
        assertTrue(settle { vm.uiState.value.agentDetails?.commandsState == LoadState.Loaded })
        assertEquals(listOf("openclaw-cmd"), vm.uiState.value.agentDetails?.commands?.map { it.name })
        assertEquals(activeCommands, vm.uiState.value.activeAgentCommands)
        assertEquals("hermes", vm.uiState.value.activeAgentId)
    }

    @Test
    fun aliasesFlowIntoUiState() = runTest {
        val store = newStore()
        val vm = viewModel(store)
        ready(vm)
        vm.handleIntent(ChatIntent.SetAgentAlias("hermes", "  My  Hermes "))
        assertTrue(settle { vm.uiState.value.agentAliases == mapOf("hermes" to "My Hermes") })
        // An alias equal to the gateway name is not stored.
        vm.handleIntent(ChatIntent.SetAgentAlias("hermes", "Hermes"))
        assertTrue(settle { vm.uiState.value.agentAliases.isEmpty() })
    }

    @Test
    fun defaultAgentSelectedOnFirstAgentsLoad() = runTest {
        val store = newStore()
        runBlocking { store.setDefaultAgent(TEST_GATEWAY_CONFIG_ID, "openclaw") }
        val vm = viewModel(store)
        assertTrue(
            "state=${vm.uiState.value.activeAgentId}",
            settle { vm.uiState.value.activeAgentId == "openclaw" }
        )
        assertEquals("openclaw", vm.uiState.value.defaultAgentId)
    }

    @Test
    fun defaultAgentDoesNotOverrideAnOpenedChat() = runTest {
        val store = newStore()
        runBlocking { store.setDefaultAgent(TEST_GATEWAY_CONFIG_ID, "openclaw") }
        val vm = viewModel(store)
        vm.handleIntent(ChatIntent.OpenChat("hermes"))
        settle(millis = 1_000)
        assertEquals("hermes", vm.uiState.value.activeAgentId)
    }

    @Test
    fun removeAgentFallsBackToDefaultAgent() = runTest {
        val store = newStore()
        val vm = viewModel(store)
        ready(vm)
        assertTrue(settle { vm.uiState.value.activeAgentId == "hermes" })
        vm.handleIntent(ChatIntent.SetDefaultAgent("openclaw"))
        assertTrue(settle { vm.uiState.value.defaultAgentId == "openclaw" })
        assertEquals("hermes", vm.uiState.value.activeAgentId)

        vm.handleIntent(ChatIntent.RemoveAgent("hermes"))
        assertTrue(settle { vm.uiState.value.agentRemoval?.completedSerial == 1 })
        assertEquals("openclaw", vm.uiState.value.activeAgentId)
        assertTrue(requests.contains("DELETE /api/agents/hermes"))
        assertEquals(false, vm.uiState.value.isLoading)
    }

    @Test
    fun removeAgentClearsStoredAlias() = runTest {
        val store = newStore()
        val vm = viewModel(store)
        ready(vm)
        vm.handleIntent(ChatIntent.SetAgentAlias("openclaw", "Claw"))
        vm.handleIntent(ChatIntent.SetDefaultAgent("openclaw"))
        assertTrue(settle { vm.uiState.value.agentAliases["openclaw"] == "Claw" && vm.uiState.value.defaultAgentId == "openclaw" })

        vm.handleIntent(ChatIntent.RemoveAgent("openclaw"))
        assertTrue(settle { vm.uiState.value.agentRemoval?.completedSerial == 1 })
        val stored = runBlocking { store.observe(TEST_GATEWAY_CONFIG_ID).first() }
        assertEquals(emptyMap<String, String>(), stored.aliases)
        assertEquals(null, stored.defaultAgentId)
        assertEquals("Claw", vm.uiState.value.agentRemoval?.agentName)
    }

    /** The removal serial survives a gateway re-install, so the UI never sees it go backwards. */
    @Test
    fun removalSerialKeepsGrowingAcrossGatewayReinstall() = runTest {
        val vm = viewModel(newStore())
        ready(vm)
        vm.handleIntent(ChatIntent.RemoveAgent("openclaw"))
        assertTrue(settle { vm.uiState.value.agentRemoval?.completedSerial == 1 })

        vm.handleIntent(ChatIntent.UpdateGatewayApiKey("rotated-key"))
        assertTrue(settle { vm.uiState.value.agentRemoval == null })
        assertTrue(settle { vm.uiState.value.availableAgents.any { it.agentId == "alpha" } })
        settle(millis = 300)

        vm.handleIntent(ChatIntent.RemoveAgent("alpha"))
        assertTrue(
            "removal=${vm.uiState.value.agentRemoval}",
            settle { vm.uiState.value.agentRemoval?.completedSerial == 2 }
        )
    }
}
