package com.universal.messenger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universal.messenger.db.*
import com.universal.messenger.model.*
import com.universal.messenger.network.StreamProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

// MVI UI State representing the Chat timeline and active states
data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val activeThoughts: List<ThoughtFramePayload> = emptyList(),
    val activeGenerativeUi: JsonObject? = null,
    val streamingText: String = "",
    val isLoading: Boolean = false,
    val error: String? = null
)

// Represents cached chat messages in the timeline
sealed interface ChatMessage {
    data class User(val text: String) : ChatMessage
    data class AgentText(val text: String) : ChatMessage
    data class GenerativeUiCard(val cardId: String, val schema: JsonObject) : ChatMessage
}

// MVI Intents representing user actions
sealed interface ChatIntent {
    data class SendMessage(val prompt: String) : ChatIntent
    data class ExecuteUiAction(val action: String, val payload: Map<String, String>) : ChatIntent
}

class ChatViewModel(
    private val streamProcessor: StreamProcessor,
    private val chatDao: ChatDao? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        chatDao?.let { dao ->
            viewModelScope.launch {
                dao.getMessages().collect { entities ->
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

            viewModelScope.launch {
                dao.getThoughts().collect { entities ->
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
    }

    fun handleIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.SendMessage -> startAgentTask(intent.prompt)
            is ChatIntent.ExecuteUiAction -> dispatchAction(intent.action, intent.payload)
        }
    }

    private fun startAgentTask(prompt: String) {
        viewModelScope.launch {
            if (chatDao != null) {
                // Clear any thoughts before starting new agent run
                chatDao.clearThoughts()
                // Optimistically insert user message into DB
                chatDao.insertMessage(
                    ChatMessageEntity(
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
                        isLoading = true,
                        error = null
                    )
                }
            }

            try {
                streamProcessor.streamAgentEvents(prompt).collect { frame ->
                    when (frame.type) {
                        FrameType.TEXT_FRAME -> {
                            val textPayload = Json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                            _uiState.update { state ->
                                state.copy(
                                    streamingText = state.streamingText + " " + textPayload.text,
                                    isLoading = false
                                )
                            }
                        }
                        FrameType.THOUGHT_FRAME -> {
                            val thoughtPayload = Json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                            if (chatDao != null) {
                                chatDao.insertThought(
                                    ThoughtEntity(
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
            } catch (e: Exception) {
                System.err.println("Error streaming agent events: ${e.message}")
                _uiState.update { state ->
                    state.copy(
                        error = "Network stream connection failed: ${e.message}",
                        isLoading = false
                    )
                }
            }

            // Flush finished stream text to the timeline cache
            val finalStreamingText = _uiState.value.streamingText.trim()
            if (chatDao != null) {
                if (finalStreamingText.isNotEmpty()) {
                    chatDao.insertMessage(
                        ChatMessageEntity(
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
                        isLoading = false
                    )
                }
            } else {
                _uiState.update { state ->
                    val finalMessages = if (state.streamingText.isNotEmpty()) {
                        state.messages + ChatMessage.AgentText(state.streamingText)
                    } else {
                        state.messages
                    }
                    state.copy(
                        messages = finalMessages,
                        streamingText = "",
                        isLoading = false
                    )
                }
            }
        }
    }

    private fun dispatchAction(action: String, payload: Map<String, String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                // Call Ktor Client REST endpoint to process interactive widget button clicks
                val resultText = streamProcessor.sendUiAction(action, payload)
                
                // Mocks receiving booking confirmation details back and updating state
                if (chatDao != null) {
                    chatDao.insertMessage(
                        ChatMessageEntity(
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
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        error = "Failed to dispatch action: ${e.message}"
                    )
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

