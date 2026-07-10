package com.universal.messenger.ui.input

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesInk
import com.universal.messenger.ui.theme.HermesStatusPill

internal data class MessageComposerChrome(
    val outerContainerAlpha: Float,
    val pillContainerAlpha: Float,
    val textFieldBorderAlpha: Float,
    val addButtonContainerAlpha: Float,
    val actionButtonSizeDp: Int,
    val textFieldMinHeightDp: Int,
    val usesImePadding: Boolean,
    val usesNavigationBarPadding: Boolean,
    val sendUsesInkPrimary: Boolean
)

internal fun messageComposerChrome(): MessageComposerChrome {
    return MessageComposerChrome(
        outerContainerAlpha = 0f,
        pillContainerAlpha = 1f,
        textFieldBorderAlpha = 0f,
        addButtonContainerAlpha = 1f,
        actionButtonSizeDp = 48,
        textFieldMinHeightDp = 48,
        usesImePadding = true,
        usesNavigationBarPadding = true,
        sendUsesInkPrimary = true
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HermesInputBar(
    placeholder: String,
    attachments: List<InputAttachment>,
    onAddAttachment: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit,
    onSend: (text: String, attachments: List<InputAttachment>, command: InputCommandChip?) -> Unit,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    onStop: () -> Unit = {},
    commands: List<InputCommandChip> = emptyList(),
    statusText: String? = null,
    onVoiceMockClick: (() -> Unit)? = null,
    initialText: String = "",
    agentName: String = "connected agent"
) {
    val tokens = LocalHermesTokens.current
    val chrome = messageComposerChrome()
    val sendContainerColor = if (chrome.sendUsesInkPrimary) HermesInk else MaterialTheme.colorScheme.primary
    val sendContentColor = if (chrome.sendUsesInkPrimary) Color.White else MaterialTheme.colorScheme.onPrimary
    var text by rememberSaveable { mutableStateOf(initialText) }
    LaunchedEffect(initialText) {
        if (initialText.isNotBlank()) {
            text = initialText
        }
    }
    var selectedCommandId by rememberSaveable { mutableStateOf<String?>(null) }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    val effectiveCommands = commands
    val selectedCommand = effectiveCommands.firstOrNull { it.id == selectedCommandId }
    val agentLabel = agentName.trim().takeIf { it.isNotBlank() } ?: "connected agent"
    val slashQuery = text.trimStart().takeIf { it.startsWith("/") }
        ?.removePrefix("/")
        ?.substringBefore(" ")
        ?.lowercase()
    val slashCommands = if (slashQuery == null) {
        emptyList()
    } else {
        effectiveCommands.filter { command ->
            val slashName = command.slashName ?: return@filter false
            slashName.startsWith(slashQuery) || command.label.removePrefix("/").startsWith(slashQuery)
        }
    }
    val exactSlashCommand = resolveSlashCommand(text.trim(), effectiveCommands)
    val unresolvedSlashCommand = slashQuery != null && selectedCommand == null && exactSlashCommand == null
    val enabled = !isStreaming
    val canSend = (text.trim().isNotEmpty() || attachments.isNotEmpty()) && !unresolvedSlashCommand
    val hapticView = LocalView.current

    fun tapHaptic() {
        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirmHaptic() {
        hapticView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    fun submit() {
        val trimmed = text.trim()
        if (!enabled || !canSend) return
        confirmHaptic()
        onSend(trimmed, attachments, selectedCommand ?: exactSlashCommand)
        text = ""
        selectedCommandId = null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        color = tokens.surfaces.app.copy(alpha = chrome.outerContainerAlpha)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isStreaming || selectedCommand != null || !statusText.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32),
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
                            IconButton(
                                onClick = {
                                    tapHaptic()
                                    selectedCommandId = null
                                    text = ""
                                },
                                enabled = enabled
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear selected action",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    } else {
                        Text(
                            text = statusText?.takeIf { it.isNotBlank() }
                                ?: if (isStreaming) "Responding" else "Ready",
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

            if (toolsOpen) {
                ModalBottomSheet(
                    onDismissRequest = { toolsOpen = false },
                    containerColor = tokens.surfaces.panel,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { paneTitle = "Chat tools and attachments" }
                ) {
                    AttachmentTraySheetContent(
                        commands = effectiveCommands,
                        enabled = enabled,
                        agentLabel = agentLabel,
                        onCommandSelected = { command ->
                            tapHaptic()
                            selectedCommandId = command.id
                            text = command.prompt
                            toolsOpen = false
                        },
                        onPickPhoto = {
                            tapHaptic()
                            onPickPhoto()
                            toolsOpen = false
                        },
                        onPickDocument = {
                            tapHaptic()
                            onPickDocument()
                            toolsOpen = false
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = slashCommands.isNotEmpty() && !toolsOpen,
                enter = fadeIn(
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                ) + expandVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                ),
                exit = fadeOut(
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                ) + shrinkVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
                ) {
                    Text(
                        text = "$agentLabel commands",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                    SlashCommandList(
                        commands = slashCommands,
                        enabled = enabled,
                        onCommandSelected = { command ->
                            tapHaptic()
                            selectedCommandId = command.id
                            text = command.prompt
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = unresolvedSlashCommand && slashCommands.isEmpty() && !toolsOpen,
                enter = fadeIn(
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                ) + expandVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                ),
                exit = fadeOut(
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                ) + shrinkVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                )
            ) {
                Text(
                    text = "No matching command from $agentLabel.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32)
                )
            }

            AttachmentPreviewStrip(
                attachments = attachments,
                enabled = enabled,
                onRemoveAttachment = { attachment ->
                    tapHaptic()
                    onRemoveAttachment(attachment)
                },
                modifier = Modifier.widthIn(max = tokens.spacing.xxl * 32)
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = tokens.spacing.xxl * 32),
                color = tokens.surfaces.app.copy(alpha = chrome.pillContainerAlpha),
                shape = tokens.radius.pillShape,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.xs, vertical = tokens.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
                ) {
                    IconButton(
                        onClick = {
                            tapHaptic()
                            toolsOpen = !toolsOpen
                        },
                        enabled = enabled,
                        modifier = Modifier.size(chrome.actionButtonSizeDp.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = tokens.surfaces.panel.copy(alpha = chrome.addButtonContainerAlpha),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContainerColor = Color.Transparent,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Open tools and attachments",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = text,
                        onValueChange = { next ->
                            text = next
                            selectedCommandId = effectiveCommands.firstOrNull { command ->
                                command.slashName != null && next.trim().substringBefore(" ") == "/${command.slashName}"
                            }?.id
                        },
                        enabled = enabled,
                        placeholder = {
                            Text(text = if (isStreaming) "$agentLabel is responding..." else placeholder)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = chrome.textFieldMinHeightDp.dp),
                        shape = tokens.radius.pillShape,
                        singleLine = false,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent.copy(alpha = chrome.textFieldBorderAlpha),
                            unfocusedBorderColor = Color.Transparent.copy(alpha = chrome.textFieldBorderAlpha),
                            disabledBorderColor = Color.Transparent.copy(alpha = chrome.textFieldBorderAlpha),
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            cursorColor = MaterialTheme.colorScheme.primary,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )

                    onVoiceMockClick?.let { voiceClick ->
                        IconButton(
                            onClick = {
                                tapHaptic()
                                voiceClick()
                            },
                            enabled = enabled,
                            modifier = Modifier.size(chrome.actionButtonSizeDp.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice input",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FilledIconButton(
                        onClick = {
                            if (isStreaming) {
                                confirmHaptic()
                                onStop()
                            } else {
                                submit()
                            }
                        },
                        enabled = isStreaming || (enabled && canSend),
                        modifier = Modifier.size(chrome.actionButtonSizeDp.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = sendContainerColor,
                            contentColor = sendContentColor,
                            disabledContainerColor = tokens.surfaces.panelRaised,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isStreaming) "Stop response" else "Send message"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentTraySheetContent(
    commands: List<InputCommandChip>,
    enabled: Boolean,
    agentLabel: String,
    onCommandSelected: (InputCommandChip) -> Unit,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit
) {
    val tokens = LocalHermesTokens.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)
    ) {
        Text(
            text = "Chat tools",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Use commands exposed by $agentLabel or stage local files for this chat.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        if (commands.isNotEmpty()) {
            Text(
                text = "$agentLabel commands",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium
            )
            CommandChipRow(
                commands = commands,
                enabled = enabled,
                onCommandSelected = onCommandSelected
            )
        }
        Text(
            text = "Attachments",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            OutlinedButton(
                onClick = onPickPhoto,
                enabled = enabled
            ) {
                Text("Add photo")
            }
            OutlinedButton(
                onClick = onPickDocument,
                enabled = enabled
            ) {
                Text("Add document")
            }
        }
        Text(
            text = "Photo Picker and system documents stay attached only to this chat.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

internal fun resolveSlashCommand(
    text: String,
    commands: List<InputCommandChip>
): InputCommandChip? {
    val token = text.trim().takeIf { it.startsWith("/") }
        ?.removePrefix("/")
        ?.substringBefore(" ")
        ?.lowercase()
        ?: return null
    if (token.isBlank()) return null
    return commands.firstOrNull { command ->
        command.slashName != null && command.slashName == token
    }
}

@Composable
private fun SlashCommandList(
    commands: List<InputCommandChip>,
    onCommandSelected: (InputCommandChip) -> Unit,
    enabled: Boolean
) {
    val tokens = LocalHermesTokens.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
    ) {
        commands.forEach { command ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(tokens.radius.mediumShape)
                    .clickable(enabled = enabled) { onCommandSelected(command) },
                color = tokens.surfaces.panelRaised,
                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle),
                shape = tokens.radius.mediumShape
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = tokens.spacing.md,
                        vertical = tokens.spacing.sm
                    ),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
                ) {
                    Text(
                        text = command.label,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (command.description.isNotBlank()) {
                        Text(
                            text = command.description,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
