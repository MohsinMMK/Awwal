package com.universal.messenger.ui.input

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.HermesCommandChips
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.HermesAppTokens
import com.universal.messenger.ui.theme.HermesDesignTokens
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesStatusPill

internal data class MessageComposerChrome(
    val barColor: Color,
    val pillContainerColor: Color,
    val toolItemContainerColor: Color,
    val activeItemContainerColor: Color,
    val disabledItemContainerColor: Color,
    val iconColor: Color,
    val activeIconColor: Color,
    val disabledIconColor: Color,
    val outerContainerAlpha: Float,
    val pillContainerAlpha: Float,
    val textFieldBorderAlpha: Float,
    val addButtonContainerAlpha: Float,
    val actionButtonSizeDp: Int,
    val textFieldMinHeightDp: Int,
    val usesImePadding: Boolean,
    val usesNavigationBarPadding: Boolean
)

internal fun messageComposerChrome(tokens: HermesDesignTokens = HermesAppTokens): MessageComposerChrome {
    val composer = tokens.composer
    return MessageComposerChrome(
        barColor = composer.bar,
        pillContainerColor = composer.bar,
        toolItemContainerColor = composer.item,
        activeItemContainerColor = composer.itemActive,
        disabledItemContainerColor = composer.itemDisabled,
        iconColor = composer.icon,
        activeIconColor = composer.iconActive,
        disabledIconColor = tokens.controls.content,
        outerContainerAlpha = 0f,
        pillContainerAlpha = 1f,
        textFieldBorderAlpha = 0f,
        addButtonContainerAlpha = 1f,
        actionButtonSizeDp = 40,
        textFieldMinHeightDp = 40,
        usesImePadding = true,
        usesNavigationBarPadding = true
    )
}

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
    commands: List<InputCommandChip> = HermesCommandChips,
    statusText: String? = null,
    onVoiceMockClick: (() -> Unit)? = null,
    initialText: String = ""
) {
    val tokens = LocalHermesTokens.current
    val chrome = messageComposerChrome(tokens)
    val sendContainerColor = chrome.activeItemContainerColor
    val sendContentColor = chrome.activeIconColor
    var text by rememberSaveable { mutableStateOf(initialText) }
    LaunchedEffect(initialText) {
        if (initialText.isNotBlank()) {
            text = initialText
        }
    }
    var selectedCommandId by rememberSaveable { mutableStateOf<String?>(null) }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    val effectiveCommands = commands.ifEmpty { HermesCommandChips }
    val selectedCommand = effectiveCommands.firstOrNull { it.id == selectedCommandId }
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
    val enabled = !isStreaming
    val hapticView = LocalView.current

    fun tapHaptic() {
        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirmHaptic() {
        hapticView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    fun submit() {
        val trimmed = text.trim()
        if (!enabled || (trimmed.isEmpty() && attachments.isEmpty())) return
        val resolvedSlashCommand = resolveSlashCommand(trimmed, effectiveCommands)
        confirmHaptic()
        onSend(trimmed, attachments, selectedCommand ?: resolvedSlashCommand)
        text = ""
        selectedCommandId = null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        color = chrome.barColor.copy(alpha = chrome.outerContainerAlpha)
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
                                .background(chrome.activeItemContainerColor)
                                .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.xs)
                        ) {
                            Text(
                                text = selectedCommand.label,
                                color = chrome.activeIconColor,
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
                                    tint = chrome.activeIconColor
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

            AnimatedVisibility(
                visible = toolsOpen,
                enter = fadeIn(tween(tokens.motion.quick)) + expandVertically(tween(tokens.motion.standard)),
                exit = fadeOut(tween(tokens.motion.quick)) + shrinkVertically(tween(tokens.motion.quick))
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32),
                    color = chrome.barColor.copy(alpha = 0.98f),
                    border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle),
                    shape = tokens.radius.largeShape
                ) {
                    Column(
                        modifier = Modifier.padding(tokens.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
                    ) {
                    Text(
                        text = "Quick actions",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                    CommandChipRow(
                        commands = effectiveCommands,
                        enabled = enabled,
                        onCommandSelected = { command ->
                            tapHaptic()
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
                        OutlinedButton(
                            onClick = {
                                tapHaptic()
                                onPickPhoto()
                                toolsOpen = false
                            },
                            enabled = enabled
                        ) {
                            Text("Add photo")
                        }
                        OutlinedButton(
                            onClick = {
                                tapHaptic()
                                onPickDocument()
                                toolsOpen = false
                            },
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
            }

            AnimatedVisibility(
                visible = slashCommands.isNotEmpty() && !toolsOpen,
                enter = fadeIn(tween(tokens.motion.quick)) + expandVertically(tween(tokens.motion.standard)),
                exit = fadeOut(tween(tokens.motion.quick)) + shrinkVertically(tween(tokens.motion.quick))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = tokens.spacing.xxl * 32),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
                ) {
                    Text(
                        text = "Commands",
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
                color = chrome.pillContainerColor.copy(alpha = chrome.pillContainerAlpha),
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
                            containerColor = chrome.toolItemContainerColor.copy(alpha = chrome.addButtonContainerAlpha),
                            contentColor = chrome.iconColor,
                            disabledContainerColor = chrome.disabledItemContainerColor,
                            disabledContentColor = chrome.disabledIconColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Open tools and attachments"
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
                            Text(text = if (isStreaming) "Hermes is responding..." else placeholder)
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
                            modifier = Modifier.size(chrome.actionButtonSizeDp.dp),
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = chrome.iconColor,
                                disabledContentColor = chrome.disabledIconColor
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice input"
                            )
                        }
                    }

                    FilledIconButton(
                        onClick = { submit() },
                        enabled = enabled && (text.trim().isNotEmpty() || attachments.isNotEmpty()),
                        modifier = Modifier.size(chrome.actionButtonSizeDp.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = sendContainerColor,
                            contentColor = sendContentColor,
                            disabledContainerColor = chrome.disabledItemContainerColor,
                            disabledContentColor = chrome.disabledIconColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message"
                        )
                    }
                }
            }
        }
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
    } ?: commands.firstOrNull { command ->
        command.slashName != null && command.slashName.startsWith(token)
    }
}

@Composable
private fun SlashCommandList(
    commands: List<InputCommandChip>,
    onCommandSelected: (InputCommandChip) -> Unit,
    enabled: Boolean
) {
    val tokens = LocalHermesTokens.current
    val chrome = messageComposerChrome(tokens)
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
                color = chrome.toolItemContainerColor,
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
                        color = chrome.iconColor,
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
