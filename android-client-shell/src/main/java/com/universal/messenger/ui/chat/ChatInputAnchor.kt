package com.universal.messenger.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.input.HermesInputBar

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
    onVoiceMockClick: (() -> Unit)? = null,
    commands: List<InputCommandChip> = emptyList(),
    agentName: String = "connected agent"
) {
    HermesInputBar(
        placeholder = placeholder,
        attachments = attachments,
        isStreaming = isStreaming,
        onAddAttachment = onAttachClick,
        onPickPhoto = onPickPhoto,
        onPickDocument = onPickDocument,
        canPickPhoto = canPickPhoto,
        canPickDocument = canPickDocument,
        composerEnabled = composerEnabled,
        draftKey = draftKey,
        text = text,
        onTextChange = onTextChange,
        onRemoveAttachment = onRemoveAttachment,
        onSend = onSendClick,
        onStop = onStopClick,
        commands = commands,
        onVoiceMockClick = onVoiceMockClick,
        agentName = agentName,
        modifier = modifier
    )
}
