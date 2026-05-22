package com.universal.messenger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universal.messenger.db.*
import com.universal.messenger.model.*
import com.universal.messenger.network.StreamProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

// MVI UI State representing the Chat timeline and active states
data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val activeThoughts: List<ThoughtFramePayload> = emptyList(),
    val activeGenerativeUi: JsonObject? = null,
    val streamingText: String = "",
    val streamingState: StreamingState = StreamingState.Idle,
    val isLoading: Boolean = false,
    val error: String? = null,
    val activeAgentId: String = "hermes",
    val availableAgents: List<AgentEntity> = emptyList(),
    val thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline
)

// Represents cached chat messages in the timeline
sealed interface ChatMessage {
    data class User(val text: String) : ChatMessage
    data class AgentText(val text: String) : ChatMessage
    data class GenerativeUiCard(val cardId: String, val schema: JsonObject) : ChatMessage
}

// MVI Intents representing user actions
sealed interface ChatIntent {
    data class SendMessage(val prompt: String, val attachments: List<InputAttachment> = emptyList()) : ChatIntent
    data class ExecuteUiAction(val action: String, val payload: Map<String, String>) : ChatIntent
    data class SwitchAgent(val agentId: String) : ChatIntent
    data class RegisterAgent(val name: String, val endpoint: String, val description: String) : ChatIntent
    data object CancelStreaming : ChatIntent
    data class SetThoughtDisplayMode(val mode: ThoughtDisplayMode) : ChatIntent
}

class ChatViewModel(
    private val streamProcessor: StreamProcessor,
    private val chatDao: ChatDao? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var messageCollectionJob: kotlinx.coroutines.Job? = null
    private var thoughtCollectionJob: kotlinx.coroutines.Job? = null
    private var streamingJob: kotlinx.coroutines.Job? = null
    private var streamingRunId: Long = 0L

    init {
        chatDao?.let { dao ->
            viewModelScope.launch {
                dao.getAgents().collect { agents ->
                    if (agents.isEmpty()) {
                        val defaultAgents = listOf(
                            AgentEntity(agentId = "hermes", name = "Hermes", avatarUrl = "", description = "Calendar & Travel", endpoint = ""),
                            AgentEntity(agentId = "openclaw", name = "OpenClaw", avatarUrl = "", description = "System Specialist", endpoint = ""),
                            AgentEntity(agentId = "aether", name = "Aether", avatarUrl = "", description = "Budget Analyst", endpoint = "")
                        )
                        defaultAgents.forEach { dao.insertAgent(it) }
                    }
                    _uiState.update { it.copy(availableAgents = agents) }
                }
            }
            observeMessagesAndThoughts(_uiState.value.activeAgentId)
        }
    }

    private fun observeMessagesAndThoughts(agentId: String) {
        val dao = chatDao ?: return
        
        messageCollectionJob?.cancel()
        messageCollectionJob = viewModelScope.launch {
            dao.getMessages(agentId).collect { entities ->
                val mappedMessages = entities.map { entity ->
                    when (entity.senderType) {
                        "USER" -> ChatMessage.User(entity.textContent ?: "")
                        "AGENT" -> ChatMessage.AgentText(entity.textContent ?: "")
                        "UI" -> {
                            val schemaObj = try {
                                entity.cardSchema?.let {
                                    Json.decodeFromString<JsonObject>(it)
                                } ?: JsonObject(emptyMap())
                            } catch (e: Exception) {
                                JsonObject(emptyMap())
                            }
                            ChatMessage.GenerativeUiCard(
                                cardId = entity.cardId ?: "",
                                schema = schemaObj
                            )
                        }
                        else -> ChatMessage.AgentText(entity.textContent ?: "")
                    }
                }
                _uiState.update { it.copy(messages = mappedMessages) }
            }
        }

        thoughtCollectionJob?.cancel()
        thoughtCollectionJob = viewModelScope.launch {
            dao.getThoughts(agentId).collect { entities ->
                val mappedThoughts = entities.map { entity ->
                    ThoughtFramePayload(
                        state = entity.state,
                        activity = entity.activity,
                        thought = entity.thought,
                        connector = entity.connector
                    )
                }
                _uiState.update { it.copy(activeThoughts = mappedThoughts) }
            }
        }
    }

    private fun switchAgent(agentId: String) {
        cancelStreaming()
        _uiState.update {
            it.copy(
                activeAgentId = agentId,
                messages = emptyList(),
                activeThoughts = emptyList(),
                activeGenerativeUi = null,
                streamingText = "",
                streamingState = StreamingState.Idle,
                isLoading = false,
                error = null
            )
        }
        observeMessagesAndThoughts(agentId)
    }

    private fun registerAgent(name: String, endpoint: String, description: String) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            val agentId = name.lowercase().replace(" ", "_")
            val newAgent = AgentEntity(
                agentId = agentId,
                name = name,
                avatarUrl = "",
                description = description,
                endpoint = endpoint
            )
            dao.insertAgent(newAgent)
        }
    }

    fun handleIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.SendMessage -> startAgentTask(intent.prompt, intent.attachments)
            is ChatIntent.ExecuteUiAction -> dispatchAction(intent.action, intent.payload)
            is ChatIntent.SwitchAgent -> switchAgent(intent.agentId)
            is ChatIntent.RegisterAgent -> registerAgent(intent.name, intent.endpoint, intent.description)
            ChatIntent.CancelStreaming -> cancelStreaming()
            is ChatIntent.SetThoughtDisplayMode -> _uiState.update { it.copy(thoughtDisplayMode = intent.mode) }
        }
    }

    private fun startAgentTask(prompt: String, attachments: List<InputAttachment> = emptyList()) {
        streamingJob?.cancel()
        val runId = ++streamingRunId
        streamingJob = viewModelScope.launch {
            val currentAgentId = _uiState.value.activeAgentId
            val streamBuffer = StringBuilder()
            if (chatDao != null) {
                // Clear any thoughts before starting new agent run for this agent
                chatDao.clearThoughtsForAgent(currentAgentId)
                // Optimistically insert user message into DB
                chatDao.insertMessage(
                    ChatMessageEntity(
                        agentId = currentAgentId,
                        senderType = "USER",
                        textContent = prompt,
                        cardId = null,
                        cardSchema = null,
                        timestamp = System.currentTimeMillis()
                    )
                )
                _uiState.update { state ->
                    state.copy(
                        activeThoughts = emptyList(),
                        activeGenerativeUi = null,
                        streamingText = "",
                        streamingState = StreamingState.Loading,
                        isLoading = true,
                        error = null
                    )
                }
            } else {
                // Optimistically update conversation history with user message
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages + ChatMessage.User(prompt),
                        activeThoughts = emptyList(),
                        activeGenerativeUi = null,
                        streamingText = "",
                        streamingState = StreamingState.Loading,
                        isLoading = true,
                        error = null
                    )
                }
            }

            if (attachments.isNotEmpty()) {
                val ocrThoughts = HermesMockOcrThoughts
                val ocrCard = HermesMockOcrSummaryPayload
                if (chatDao != null) {
                    ocrThoughts.forEach { thought ->
                        chatDao.insertThought(
                            ThoughtEntity(
                                agentId = currentAgentId,
                                state = thought.state,
                                activity = thought.activity,
                                thought = thought.thought,
                                connector = thought.connector,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            senderType = "UI",
                            textContent = null,
                            cardId = "mock_receipt_ocr",
                            cardSchema = ocrCard.toString(),
                            timestamp = System.currentTimeMillis()
                        )
                    )
                } else {
                    _uiState.update { state ->
                        state.copy(
                            activeThoughts = state.activeThoughts + ocrThoughts,
                            activeGenerativeUi = ocrCard,
                            messages = state.messages + ChatMessage.GenerativeUiCard(
                                cardId = "mock_receipt_ocr",
                                schema = ocrCard
                            )
                        )
                    }
                }
            }

            try {
                streamProcessor.streamAgentEvents(prompt).collect { frame ->
                    when (frame.type) {
                        FrameType.TEXT_FRAME -> {
                            val textPayload = Json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                            if (streamingRunId == runId) {
                                if (streamBuffer.isNotEmpty()) streamBuffer.append(' ')
                                streamBuffer.append(textPayload.text)
                                val nextText = streamBuffer.toString()
                                _uiState.update { state ->
                                    state.copy(
                                        streamingText = nextText,
                                        streamingState = StreamingState.Streaming(nextText),
                                        isLoading = false
                                    )
                                }
                            }
                        }
                        FrameType.THOUGHT_FRAME -> {
                            val thoughtPayload = Json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                            if (chatDao != null) {
                                chatDao.insertThought(
                                    ThoughtEntity(
                                        agentId = currentAgentId,
                                        state = thoughtPayload.state,
                                        activity = thoughtPayload.activity,
                                        thought = thoughtPayload.thought,
                                        connector = thoughtPayload.connector,
                                        timestamp = System.currentTimeMillis()
                                    )
                                )
                                _uiState.update { state ->
                                    state.copy(isLoading = thoughtPayload.state == "RUNNING")
                                }
                            } else {
                                _uiState.update { state ->
                                    // Maintain list of agent activities in chronological order
                                    val updatedThoughts = state.activeThoughts.filter { it.activity != thoughtPayload.activity } + thoughtPayload
                                    state.copy(
                                        activeThoughts = updatedThoughts,
                                        isLoading = thoughtPayload.state == "RUNNING"
                                    )
                                }
                            }
                        }
                        FrameType.UI_FRAME -> {
                            val uiPayload = Json.decodeFromJsonElement<UiFramePayload>(frame.payload)
                            if (chatDao != null) {
                                chatDao.insertMessage(
                                    ChatMessageEntity(
                                        agentId = currentAgentId,
                                        senderType = "UI",
                                        textContent = null,
                                        cardId = uiPayload.cardId,
                                        cardSchema = uiPayload.schema.toString(),
                                        timestamp = System.currentTimeMillis()
                                    )
                                )
                                _uiState.update { state ->
                                    state.copy(activeGenerativeUi = uiPayload.schema)
                                }
                            } else {
                                _uiState.update { state ->
                                    state.copy(
                                        activeGenerativeUi = uiPayload.schema,
                                        messages = state.messages + ChatMessage.GenerativeUiCard(
                                            cardId = uiPayload.cardId,
                                            schema = uiPayload.schema
                                        )
                                    )
                                }
                            }
                        }
                        FrameType.ACTION_FRAME -> {
                            // Handled dynamically if agents push direct system actions
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                System.err.println("Error streaming agent events: ${e.message}")
                if (streamingRunId == runId) {
                    val partialText = streamBuffer.toString().trim()
                    _uiState.update { state ->
                        state.copy(
                            error = "Network stream connection failed: ${e.message}",
                            streamingState = StreamingState.Error(e.message ?: "Stream failed", partialText),
                            streamingText = partialText,
                            isLoading = false
                        )
                    }
                }
                return@launch
            }

            if (streamingRunId != runId) return@launch

            // Flush finished stream text to the timeline cache
            val finalStreamingText = streamBuffer.toString().trim()
            if (chatDao != null) {
                if (finalStreamingText.isNotEmpty()) {
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            senderType = "AGENT",
                            textContent = finalStreamingText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
                _uiState.update { state ->
                    state.copy(
                        streamingText = "",
                        streamingState = StreamingState.Done(finalStreamingText),
                        isLoading = false
                    )
                }
            } else {
                _uiState.update { state ->
                    val finalMessages = if (finalStreamingText.isNotEmpty()) {
                        state.messages + ChatMessage.AgentText(finalStreamingText)
                    } else {
                        state.messages
                    }
                    state.copy(
                        messages = finalMessages,
                        streamingText = "",
                        streamingState = StreamingState.Done(finalStreamingText),
                        isLoading = false
                    )
                }
            }
        }
    }

    private fun cancelStreaming() {
        streamingJob?.cancel()
        streamingRunId++
        _uiState.update { state ->
            state.copy(
                streamingText = "",
                streamingState = StreamingState.Idle,
                isLoading = false
            )
        }
    }

    private fun dispatchAction(action: String, payload: Map<String, String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val currentAgentId = _uiState.value.activeAgentId
            try {
                // Call Ktor Client REST endpoint to process interactive widget button clicks
                val resultText = streamProcessor.sendUiAction(action, payload)
                
                // Mocks receiving booking confirmation details back and updating state
                if (chatDao != null) {
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            senderType = "AGENT",
                            textContent = resultText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    _uiState.update { it.copy(isLoading = false) }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            messages = state.messages + ChatMessage.AgentText(resultText)
                        )
                    }
                }
            } catch (e: Exception) {
                val fallbackText = "Action '$action' queued in local mock mode. Gateway unavailable: ${e.message}"
                if (chatDao != null) {
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            senderType = "AGENT",
                            textContent = fallbackText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = "Gateway action fallback used: ${e.message}"
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = "Gateway action fallback used: ${e.message}",
                            messages = state.messages + ChatMessage.AgentText(fallbackText)
                        )
                    }
                }
            }
        }
    }

    companion object {
        private val Json = kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}

