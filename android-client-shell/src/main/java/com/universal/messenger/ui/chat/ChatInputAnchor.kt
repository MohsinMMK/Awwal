package com.universal.messenger.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.CommandCompletionUi
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.ui.input.HermesInputBar
import com.universal.messenger.voice.VoiceInputUiState
import com.universal.messenger.ui.input.ComposerActionsUiState
import com.universal.messenger.ui.input.rememberComposerTextFieldState
import androidx.compose.foundation.text.input.TextFieldState

@Composable
fun ChatInputAnchor(
    placeholder: String,
    modifier: Modifier = Modifier,
    attachments: List<InputAttachment> = emptyList(),
    isStreaming: Boolean = false,
    onAttachClick: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    canPickPhoto: Boolean = false,
    canPickDocument: Boolean = false,
    composerEnabled: Boolean = true,
    draftKey: String = "default",
    text: String = "",
    onTextChange: (String) -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onSendClick: (String, List<InputAttachment>, InputCommandChip?) -> Unit = { _, _, _ -> },
    onStopClick: () -> Unit = {},
    voiceInput: VoiceInputUiState = VoiceInputUiState(),
    onMicClick: () -> Unit = {},
    commands: List<InputCommandChip> = emptyList(),
    completions: List<CommandCompletionUi> = emptyList(),
    completionReplaceFrom: Int = 0,
    agentName: String = "connected agent",
    sendCooldown: SendCooldownUi? = null,
    textFieldState: TextFieldState? = null,
    acceptsRichContent: Boolean = false,
    onRichContentAttachment: (InputAttachment) -> Unit = {}
) {
    HermesInputBar(
        placeholder = placeholder,
        attachments = attachments,
        isStreaming = isStreaming,
        composerEnabled = composerEnabled,
        draftKey = draftKey,
        text = text,
        onTextChange = onTextChange,
        onRemoveAttachment = onRemoveAttachment,
        onSend = onSendClick,
        onStop = onStopClick,
        actions = ComposerActionsUiState(commands = commands),
        completions = completions,
        completionReplaceFrom = completionReplaceFrom,
        voiceInput = voiceInput,
        onMicClick = onMicClick,
        agentName = agentName,
        sendCooldown = sendCooldown,
        textFieldState = textFieldState ?: rememberComposerTextFieldState(draftKey, text, onTextChange),
        acceptsRichContent = acceptsRichContent,
        onRichContentAttachment = onRichContentAttachment,
        modifier = modifier
    )
}
