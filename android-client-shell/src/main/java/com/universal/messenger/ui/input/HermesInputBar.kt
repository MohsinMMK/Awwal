package com.universal.messenger.ui.input

import android.view.HapticFeedbackConstants
import android.os.Build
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesInk
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.chat.ChatTestTags

internal data class MessageComposerChrome(
    val outerContainerAlpha: Float,
    val pillContainerAlpha: Float,
    val textFieldBorderAlpha: Float,
    val addButtonContainerAlpha: Float,
    val actionButtonSizeDp: Int,
    val textFieldMinHeightDp: Int,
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
        sendUsesInkPrimary = false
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
    canPickPhoto: Boolean = false,
    canPickDocument: Boolean = false,
    composerEnabled: Boolean = true,
    draftKey: String = "default",
    text: String = "",
    onTextChange: (String) -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit,
    onSend: (text: String, attachments: List<InputAttachment>, command: InputCommandChip?) -> Unit,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    onStop: () -> Unit = {},
    commands: List<InputCommandChip> = emptyList(),
    onVoiceMockClick: (() -> Unit)? = null,
    agentName: String = "connected agent"
) {
    val tokens = LocalHermesTokens.current
    val chrome = messageComposerChrome()
    val sendContainerColor = MaterialTheme.colorScheme.primary
    val sendContentColor = MaterialTheme.colorScheme.onPrimary
    val focusManager = LocalFocusManager.current
    fun updateDraft(next: String) {
        onTextChange(next.take(12_000))
    }
    var previousDraftKey by remember { mutableStateOf(draftKey) }
    LaunchedEffect(draftKey) {
        if (draftKey != previousDraftKey) {
            focusManager.clearFocus(force = true)
        }
        previousDraftKey = draftKey
    }
    var selectedCommandId by rememberSaveable(draftKey) { mutableStateOf<String?>(null) }
    var toolsOpen by rememberSaveable(draftKey) { mutableStateOf(false) }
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
    val canEdit = composerEnabled
    val canUseTools = composerEnabled && !isStreaming
    val attachmentsSupported = canPickPhoto || canPickDocument
    val canSend = (text.trim().isNotEmpty() || attachments.isNotEmpty()) &&
        !unresolvedSlashCommand &&
        (attachments.isEmpty() || attachmentsSupported)
    val canSubmit = composerEnabled && !isStreaming && canSend
    val hapticView = LocalView.current

    fun tapHaptic() {
        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirmHaptic() {
        hapticView.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        )
    }

    fun submit() {
        val trimmed = text.trim()
        if (!canSubmit) return
        confirmHaptic()
        onSend(trimmed, attachments, selectedCommand ?: exactSlashCommand)
        updateDraft("")
        selectedCommandId = null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .testTag(ChatTestTags.Composer),
        color = tokens.surfaces.app.copy(alpha = chrome.outerContainerAlpha)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (selectedCommand != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                                    updateDraft("")
                                },
                                enabled = canUseTools
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear selected action",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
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
                        enabled = canUseTools,
                        agentLabel = agentLabel,
                        onCommandSelected = { command ->
                            tapHaptic()
                            selectedCommandId = command.id
                            updateDraft(command.prompt)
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
                        },
                        canPickPhoto = canPickPhoto,
                        canPickDocument = canPickDocument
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
                        enabled = canUseTools,
                        onCommandSelected = { command ->
                            tapHaptic()
                            selectedCommandId = command.id
                            updateDraft(command.prompt)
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
                enabled = canUseTools,
                onRemoveAttachment = { attachment ->
                    tapHaptic()
                    onRemoveAttachment(attachment)
                },
                modifier = Modifier.widthIn(max = tokens.spacing.xxl * 32)
            )

            if (attachments.isNotEmpty() && !attachmentsSupported) {
                Text(
                    text = "This agent does not advertise attachment support. Remove the selected files to send.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32)
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = tokens.spacing.xxl * 32),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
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
                            focusManager.clearFocus(force = true)
                            toolsOpen = !toolsOpen
                        },
                        enabled = canUseTools,
                        modifier = Modifier.size(chrome.actionButtonSizeDp.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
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
                            updateDraft(next)
                            selectedCommandId = effectiveCommands.firstOrNull { command ->
                                command.slashName != null && next.trim().substringBefore(" ") == "/${command.slashName}"
                            }?.id
                        },
                        enabled = canEdit,
                        placeholder = {
                            Text(text = if (isStreaming) "Draft your next message…" else placeholder)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = chrome.textFieldMinHeightDp.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                        singleLine = false,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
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
                            enabled = canUseTools,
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
                        enabled = isStreaming || canSubmit,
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
    onPickDocument: () -> Unit,
    canPickPhoto: Boolean,
    canPickDocument: Boolean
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
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            OutlinedButton(
                onClick = onPickPhoto,
                enabled = enabled && canPickPhoto,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add photo")
            }
            OutlinedButton(
                onClick = onPickDocument,
                enabled = enabled && canPickDocument,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add document")
            }
        }
        Text(
            text = if (canPickPhoto || canPickDocument) {
                "Selected files stay local until this agent accepts the upload."
            } else {
                "This agent does not currently advertise file or image support."
            },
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
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
    ) {
        items(commands, key = { it.id }) { command ->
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
