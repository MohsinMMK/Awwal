package com.universal.messenger.ui.input

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import com.universal.messenger.model.HermesCommandChips
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.HermesStatusPill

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
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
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
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        color = tokens.surfaces.app.copy(alpha = 0.90f),
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle),
        shape = tokens.radius.largeShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            if (isStreaming || selectedCommand != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedCommand != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
                            modifier = Modifier
                                .clip(tokens.radius.pillShape)
                                .background(tokens.surfaces.panelRaised)
                                .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.xs)
                        ) {
                            Text(
                                text = selectedCommand.label,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Surface(
                                onClick = {
                                    selectedCommandId = null
                                    text = ""
                                },
                                enabled = enabled,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                shape = tokens.radius.pillShape
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear selected action",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(tokens.spacing.xs)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Ready",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (isStreaming) {
                        HermesStatusPill(
                            text = "Streaming",
                            accent = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = toolsOpen) {
                Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
                    Text(
                        text = "Quick actions",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                    CommandChipRow(
                        commands = commands,
                        enabled = enabled,
                        onCommandSelected = { command ->
                            selectedCommandId = command.id
                            text = command.prompt
                            toolsOpen = false
                        }
                    )
                    Text(
                        text = "Attachments",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
                    ) {
                        Surface(
                            onClick = {
                                onAddAttachment()
                                toolsOpen = false
                            },
                            enabled = enabled,
                            color = tokens.surfaces.panelRaised,
                            border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                            shape = tokens.radius.pillShape
                        ) {
                            Text(
                                text = "Add document",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(
                                    horizontal = tokens.spacing.md,
                                    vertical = tokens.spacing.sm
                                )
                            )
                        }
                        Text(
                            text = "Files stay attached only to this chat.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .weight(1f, fill = false)
                        )
                    }
                }
            }

            AttachmentPreviewStrip(
                attachments = attachments,
                enabled = enabled,
                onRemoveAttachment = onRemoveAttachment
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
            ) {
                Surface(
                    onClick = { toolsOpen = !toolsOpen },
                    enabled = enabled,
                    color = if (toolsOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else tokens.surfaces.panelRaised,
                    border = BorderStroke(
                        tokens.spacing.xxs / 2,
                        if (toolsOpen) MaterialTheme.colorScheme.primary else tokens.borders.default
                    ),
                    shape = tokens.radius.pillShape
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add mock attachment",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(tokens.spacing.md)
                    )
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    enabled = enabled,
                    placeholder = {
                        Text(text = if (isStreaming) "Hermes is responding..." else placeholder)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = tokens.spacing.xxl + tokens.spacing.md),
                    shape = tokens.radius.pillShape,
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.borders.focus,
                        unfocusedBorderColor = tokens.borders.subtle,
                        disabledBorderColor = tokens.borders.subtle,
                        focusedContainerColor = tokens.surfaces.panel,
                        unfocusedContainerColor = tokens.surfaces.panel,
                        disabledContainerColor = tokens.surfaces.panel.copy(alpha = 0.72f),
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )

                Surface(
                    onClick = onVoiceMockClick,
                    enabled = enabled,
                    color = tokens.surfaces.panelRaised,
                    border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                    shape = tokens.radius.pillShape
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice input mock only",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(tokens.spacing.md)
                    )
                }

                Surface(
                    onClick = { submit() },
                    enabled = enabled && (text.trim().isNotEmpty() || attachments.isNotEmpty()),
                    color = MaterialTheme.colorScheme.primary,
                    shape = tokens.radius.pillShape
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        tint = tokens.surfaces.app,
                        modifier = Modifier.padding(tokens.spacing.md)
                    )
                }
            }
        }
    }
}
