package com.universal.messenger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    private val streamProcessor: StreamProcessor
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    fun handleIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.SendMessage -> startAgentTask(intent.prompt)
            is ChatIntent.ExecuteUiAction -> dispatchAction(intent.action, intent.payload)
        }
    }

    private fun startAgentTask(prompt: String) {
        viewModelScope.launch {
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
                        _uiState.update { state ->
                            // Maintain list of agent activities in chronological order
                            val updatedThoughts = state.activeThoughts.filter { it.activity != thoughtPayload.activity } + thoughtPayload
                            state.copy(
                                activeThoughts = updatedThoughts,
                                isLoading = thoughtPayload.state == "RUNNING"
                            )
                        }
                    }
                    FrameType.UI_FRAME -> {
                        val uiPayload = Json.decodeFromJsonElement<UiFramePayload>(frame.payload)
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
                    FrameType.ACTION_FRAME -> {
                        // Handled dynamically if agents push direct system actions
                    }
                }
            }

            // Flush finished stream text to the timeline cache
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

    private fun dispatchAction(action: String, payload: Map<String, String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                // Call Ktor Client REST endpoint to process interactive widget button clicks
                val resultText = streamProcessor.sendUiAction(action, payload)
                
                // Mocks receiving booking confirmation details back and updating state
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        messages = state.messages + ChatMessage.AgentText(resultText)
                    )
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
