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
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onSendClick: (String, List<InputAttachment>, InputCommandChip?) -> Unit = { _, _, _ -> },
    onVoiceMockClick: () -> Unit = {},
    commands: List<InputCommandChip> = emptyList()
) {
    HermesInputBar(
        placeholder = placeholder,
        attachments = attachments,
        isStreaming = isStreaming,
        onAddAttachment = onAttachClick,
        onRemoveAttachment = onRemoveAttachment,
        onSend = onSendClick,
        commands = commands,
        onVoiceMockClick = onVoiceMockClick,
        modifier = modifier
    )
}
