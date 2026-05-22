package com.universal.messenger.ui.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import com.universal.messenger.model.HermesCommandChips
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun HermesInputBar(
    placeholder: String,
    attachments: List<InputAttachment>,
    onAddAttachment: () -> Unit,
    onRemoveAttachment: (InputAttachment) -> Unit,
    onSend: (text: String, attachments: List<InputAttachment>, command: InputCommandChip?) -> Unit,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    commands: List<InputCommandChip> = HermesCommandChips,
    onVoiceMockClick: () -> Unit = {},
    initialText: String = ""
) {
    val tokens = HermesDarkTokens
    var text by rememberSaveable { mutableStateOf(initialText) }
    var selectedCommandId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCommand = commands.firstOrNull { it.id == selectedCommandId }
    val enabled = !isStreaming

    fun submit() {
        val trimmed = text.trim()
        if (!enabled || (trimmed.isEmpty() && attachments.isEmpty())) return
        onSend(trimmed, attachments, selectedCommand)
        text = ""
        selectedCommandId = null
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.app,
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            CommandChipRow(
                commands = commands,
                enabled = enabled,
                onCommandSelected = { command ->
                    selectedCommandId = command.id
                    text = command.prompt
                }
            )
            AttachmentPreviewStrip(
                attachments = attachments,
                enabled = enabled,
                onRemoveAttachment = onRemoveAttachment
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md)
            ) {
                IconButton(
                    onClick = onAddAttachment,
                    enabled = enabled,
                    modifier = Modifier
                        .size(tokens.spacing.xxl + tokens.spacing.sm)
                        .border(BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default), tokens.radius.pillShape)
                        .background(tokens.surfaces.panelRaised, tokens.radius.pillShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add mock attachment",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(tokens.spacing.xl)
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    enabled = enabled,
                    placeholder = { Text(text = if (isStreaming) "Hermes is responding..." else placeholder) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = tokens.spacing.xxl + tokens.spacing.md),
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() })
                )
                IconButton(
                    onClick = onVoiceMockClick,
                    enabled = enabled,
                    modifier = Modifier
                        .size(tokens.spacing.xxl + tokens.spacing.sm)
                        .border(BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default), tokens.radius.pillShape)
                        .background(tokens.surfaces.panelRaised, tokens.radius.pillShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice input mock only",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(tokens.spacing.xl)
                    )
                }
                IconButton(
                    onClick = { submit() },
                    enabled = enabled && (text.trim().isNotEmpty() || attachments.isNotEmpty()),
                    modifier = Modifier
                        .size(tokens.spacing.xxl + tokens.spacing.sm)
                        .background(MaterialTheme.colorScheme.primary, tokens.radius.pillShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        tint = tokens.surfaces.app,
                        modifier = Modifier.size(tokens.spacing.xl)
                    )
                }
            }
        }
    }
}
