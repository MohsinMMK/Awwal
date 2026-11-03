package com.universal.messenger.ui.input

import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.foundation.shape.CircleShape
import com.universal.messenger.ui.theme.AwwalIcons
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.CommandCompletionUi
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.R
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.platform.LocalResources
import android.content.res.Resources
import com.universal.messenger.attachments.RichContentImporter
import com.universal.messenger.voice.VoiceInputUiState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import com.universal.messenger.attachments.RichContentResult

@Immutable
data class ComposerActionsUiState(
    val commands: List<InputCommandChip> = emptyList()
) {
    val visibleCommands: List<InputCommandChip>
        get() = commands.filterNot { it.surface.equals("unavailable", ignoreCase = true) }
    val hasActions: Boolean get() = visibleCommands.isNotEmpty()
}

internal data class MessageComposerChrome(
    val outerContainerAlpha: Float,
    val pillContainerAlpha: Float,
    val textFieldBorderAlpha: Float,
    val addButtonContainerAlpha: Float,
    val actionButtonSizeDp: Int,
    val textFieldMinHeightDp: Int,
    val sendUsesInkPrimary: Boolean
)

internal fun messageComposerChrome(): MessageComposerChrome = MessageComposerChrome(
    outerContainerAlpha = 0f,
    pillContainerAlpha = 1f,
    textFieldBorderAlpha = 0f,
    addButtonContainerAlpha = 1f,
    actionButtonSizeDp = 48,
    textFieldMinHeightDp = 48,
    sendUsesInkPrimary = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HermesInputBar(
    placeholder: String,
    attachments: List<InputAttachment>,
    modifier: Modifier = Modifier,
    composerEnabled: Boolean = true,
    draftKey: String = "default",
    text: String = "",
    onTextChange: (String) -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit,
    onSend: (text: String, attachments: List<InputAttachment>, command: InputCommandChip?) -> Unit,
    isStreaming: Boolean = false,
    onStop: () -> Unit = {},
    actions: ComposerActionsUiState = ComposerActionsUiState(),
    completions: List<CommandCompletionUi> = emptyList(),
    completionReplaceFrom: Int = 0,
    voiceInput: VoiceInputUiState = VoiceInputUiState(),
    onMicClick: () -> Unit = {},
    agentName: String = "connected agent",
    sendCooldown: SendCooldownUi? = null,
    textFieldState: TextFieldState = rememberComposerTextFieldState(draftKey, text, onTextChange),
    acceptsRichContent: Boolean = false,
    onRichContentAttachment: (InputAttachment) -> Unit = {},
    dragHoverPreview: Boolean = false
) {
    val tokens = LocalAwwalTokens.current
    val chrome = messageComposerChrome()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val hapticView = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var previousDraftKey by remember { mutableStateOf(draftKey) }
    var selectedCommandId by rememberSaveable(draftKey) { mutableStateOf<String?>(null) }
    var toolsOpen by rememberSaveable(draftKey) { mutableStateOf(false) }
    var composerFocused by remember { mutableStateOf(false) }
    var restoreComposerFocus by remember { mutableStateOf(false) }
    var linkSelection by remember(textFieldState) { mutableStateOf<TextRange?>(null) }
    var refocusAfterLink by remember { mutableStateOf(false) }
    val text by remember(textFieldState) { derivedStateOf { textFieldState.text.toString() } }
    val commands = actions.commands
    val currentCommands by rememberUpdatedState(commands)
    val visibleCommands = actions.visibleCommands
    val selectedCommand = commands.firstOrNull { it.id == selectedCommandId }
    val exactSlashCommand = resolveSlashCommand(text, commands)
    val agentLabel = agentName.trim().takeIf { it.isNotBlank() } ?: "connected agent"
    val canSend = text.trim().isNotEmpty() && attachments.isEmpty()
    val canSubmit = composerEnabled && !isStreaming && canSend && sendCooldown == null
    val coolingDown = sendCooldown != null && !isStreaming

    fun setDraft(next: String) = textFieldState.setTextAndPlaceCursorAtEnd(next.take(ComposerMaxLength))
    fun tapHaptic() = hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    fun confirmHaptic() = hapticView.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    )
    fun closeTools() {
        coroutineScope.launch {
            sheetState.hide()
            toolsOpen = false
            if (restoreComposerFocus) {
                restoreComposerFocus = false
                focusRequester.requestFocus()
            }
        }
    }
    fun submit() {
        if (!canSubmit) return
        confirmHaptic()
        onSend(text.trim(), attachments, selectedCommand ?: exactSlashCommand)
        textFieldState.clearText()
        selectedCommandId = null
    }

    LaunchedEffect(draftKey) {
        if (draftKey != previousDraftKey) focusManager.clearFocus(force = true)
        previousDraftKey = draftKey
    }
    LaunchedEffect(actions.hasActions) {
        if (!actions.hasActions) toolsOpen = false
    }
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { value ->
            selectedCommandId = resolveSlashCommand(value, currentCommands)?.id ?: selectedCommandId
        }
    }
    LaunchedEffect(refocusAfterLink, linkSelection) {
        // Restore composer focus once the link dialog window has gone (Cancel or Insert).
        if (refocusAfterLink && linkSelection == null) {
            refocusAfterLink = false
            focusRequester.requestFocus()
        }
    }
    val showFormattingToolbar = composerFocused && composerEnabled && !voiceInput.isActive

    // T2-F4: rich content is only receivable while the attachment gate is on and the composer is
    // enabled; otherwise no contentReceiver is attached and the IME is offered no MIME types.
    val receivesRichContent = acceptsRichContent && composerEnabled
    val appContext = LocalContext.current.applicationContext
    val richContentImporter = remember(appContext) { RichContentImporter(appContext) }
    var dragHover by remember { mutableStateOf(false) }
    var richContentReport by remember { mutableStateOf<RichContentReport?>(null) }
    val contentReceiver = rememberComposerContentReceiver(
        importer = richContentImporter,
        onAttachment = onRichContentAttachment,
        onReport = { richContentReport = it },
        onDragHover = { dragHover = it }
    )
    val showDropHover = (dragHover && receivesRichContent) || dragHoverPreview
    LaunchedEffect(receivesRichContent) { if (!receivesRichContent) dragHover = false }
    LaunchedEffect(richContentReport) {
        if (richContentReport != null) {
            delay(RichContentStatusMillis)
            richContentReport = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs)
            .testTag(ChatTestTags.Composer),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        selectedCommand?.let { command ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                horizontalArrangement = Arrangement.Start
            ) {
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                        .padding(start = tokens.spacing.md, end = tokens.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
                ) {
                    Text(command.label, style = MaterialTheme.typography.labelMedium)
                    AwwalTooltip(label = "Clear selected action") {
                        IconButton(
                            onClick = {
                                tapHaptic()
                                selectedCommandId = null
                                if (text == command.prompt) textFieldState.clearText()
                            },
                            enabled = composerEnabled,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(AwwalIcons.Close, contentDescription = "Clear selected action")
                        }
                    }
                }
            }
        }

        AttachmentPreviewStrip(
            attachments = attachments,
            enabled = composerEnabled,
            onRemoveAttachment = {
                tapHaptic()
                onRemoveAttachment(it)
            },
            modifier = Modifier.widthIn(max = 720.dp)
        )
        if (attachments.isNotEmpty()) {
            Text(
                text = "Attachments are not supported by this agent yet. Remove them to send.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
            )
        }

        AnimatedVisibility(
            visible = showFormattingToolbar,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                expandVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                ComposerFormattingToolbar(
                    state = textFieldState,
                    enabled = composerEnabled,
                    onRequestLink = {
                        tapHaptic()
                        linkSelection = textFieldState.selection
                    }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
        ) {
            TextField(
                state = textFieldState,
                enabled = composerEnabled,
                // Dictation owns the buffer while active (partials stream in at the caret).
                readOnly = voiceInput.isActive,
                inputTransformation = InputTransformation.maxLength(ComposerMaxLength),
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
                placeholder = {
                    Text(
                        when {
                            showDropHover -> stringResource(R.string.composer_drop_placeholder)
                            isStreaming -> "Draft your next message…"
                            else -> placeholder
                        }
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = chrome.textFieldMinHeightDp.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { composerFocused = it.isFocused }
                    .semantics { this[RichContentEnabledKey] = receivesRichContent }
                    .then(
                        if (receivesRichContent) {
                            Modifier.contentReceiver(contentReceiver)
                        } else {
                            Modifier
                        }
                    )
                    .testTag(ChatTestTags.ComposerField),
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default
                ),
                leadingIcon = if (actions.hasActions) {
                {
                    AwwalTooltip(label = "Open commands") {
                        IconButton(
                            onClick = {
                                tapHaptic()
                                restoreComposerFocus = composerFocused
                                focusManager.clearFocus(force = true)
                                toolsOpen = true
                            },
                            enabled = composerEnabled,
                            modifier = Modifier.size(chrome.actionButtonSizeDp.dp)
                        ) {
                            Icon(AwwalIcons.Add, contentDescription = "Open commands")
                        }
                    }
                }
                } else {
                    null
                },
                trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (voiceInput.visible) {
                        MicToggleButton(
                            voiceInput = voiceInput,
                            enabled = composerEnabled,
                            onClick = {
                                tapHaptic()
                                onMicClick()
                            },
                            modifier = Modifier.size(chrome.actionButtonSizeDp.dp)
                        )
                    }
                    val submitLabel = when {
                        isStreaming -> "Stop response"
                        coolingDown && sendCooldown?.reason == GatewayCooldown.Reason.UNAVAILABLE ->
                            stringResource(R.string.send_button_unavailable_cd)
                        coolingDown -> stringResource(R.string.send_button_rate_limited_cd)
                        else -> "Send message"
                    }
                    AwwalTooltip(label = submitLabel) {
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
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            if (coolingDown && sendCooldown != null) {
                                Box(contentAlignment = Alignment.Center) {
                                    // Determinate Expressive indicator drains over the server wait.
                                    CircularWavyProgressIndicator(
                                        progress = { sendCooldown.progress },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clearAndSetSemantics { }
                                    )
                                    Icon(
                                        imageVector = AwwalIcons.Send,
                                        contentDescription = submitLabel,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (isStreaming) AwwalIcons.Stop else AwwalIcons.Send,
                                    contentDescription = submitLabel
                                )
                            }
                        }
                    }
                }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = if (showDropHover) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    unfocusedContainerColor = if (showDropHover) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                )
            )
            DropdownMenu(
                expanded = completions.isNotEmpty() && text.trimStart().startsWith('/'),
                onDismissRequest = {},
                modifier = Modifier.widthIn(min = 280.dp, max = 520.dp)
            ) {
                completions.take(6).forEach { completion ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(completion.display, style = MaterialTheme.typography.bodyLarge)
                                if (completion.description.isNotBlank()) {
                                    Text(
                                        completion.description,
                                        maxLines = 2,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        enabled = composerEnabled,
                        onClick = {
                            val replaceAt = completionReplaceFrom.coerceIn(0, text.length)
                            val insertion = completion.text.take(ComposerMaxLength - replaceAt)
                            textFieldState.edit { replace(replaceAt, length, insertion) }
                            focusRequester.requestFocus()
                        }
                    )
                }
            }
        }
        voiceInput.statusMessage?.let { status ->
            Text(
                text = status,
                color = if (voiceInput.isActive || voiceInput.permissionDenied) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = tokens.spacing.md)
                    // Status changes only (Listening, Processing, errors); partials are not announced.
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(ChatTestTags.VoiceStatus)
            )
        }
        richContentReport?.let { report ->
            RichContentStatus(
                report = report,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = tokens.spacing.md)
            )
        }
        SendCooldownNotice(
            cooldown = sendCooldown,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .padding(horizontal = tokens.spacing.md)
        )
    }

    linkSelection?.let { selection ->
        val initialLabel = remember(selection) {
            text.substring(selection.min.coerceIn(0, text.length), selection.max.coerceIn(0, text.length))
        }
        InsertLinkDialog(
            initialLabel = initialLabel,
            onDismiss = {
                linkSelection = null
                refocusAfterLink = true
            },
            onInsert = { label, url ->
                linkSelection = null
                textFieldState.applyMarkdownEdit { current, _, _ ->
                    insertLink(current, selection.min, selection.max, label, url)
                }
                refocusAfterLink = true
            }
        )
    }

    if (toolsOpen && actions.hasActions) {
        ModalBottomSheet(
            onDismissRequest = ::closeTools,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { paneTitle = "Chat commands" }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
            ) {
                Text("$agentLabel commands", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)) {
                    visibleCommands.forEachIndexed { index, command ->
                        SegmentedListItem(
                            supportingContent = {
                                Text(
                                    listOfNotNull(
                                        command.category.takeIf { it.isNotBlank() },
                                        command.description.takeIf { it.isNotBlank() },
                                        "Requires confirmation".takeIf { command.risk.equals("dangerous", true) },
                                        "Unavailable on mobile".takeIf { command.surface.equals("unavailable", true) }
                                    ).joinToString(" · ")
                                )
                            },
                            onClick = {
                                tapHaptic()
                                selectedCommandId = command.id
                                setDraft(command.prompt)
                                closeTools()
                            },
                            enabled = composerEnabled,
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = visibleCommands.size),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(command.label)
                        }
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
        command.slashName.equals(token, ignoreCase = true) ||
            command.aliases.any { it.equals(token, ignoreCase = true) }
    }
}

private const val RichContentStatusMillis = 8_000L

/** Text for a [RichContentReport]: success count, partial count, or the first failure reason. */
internal fun richContentReportMessage(report: RichContentReport, resources: Resources): String = when {
    report.attached == report.total ->
        resources.getQuantityString(R.plurals.rich_content_attached, report.attached, report.attached)
    report.attached > 0 -> resources.getQuantityString(
        R.plurals.rich_content_partial,
        report.total,
        report.attached,
        report.total
    )
    else -> when (report.firstRejection) {
        RichContentResult.Reason.TooLarge -> resources.getString(R.string.rich_content_error_too_large)
        RichContentResult.Reason.NotImage -> resources.getString(R.string.rich_content_error_not_image)
        else -> resources.getString(R.string.rich_content_error_unreadable)
    }
}

/** Polite live-region line for rich-content results (not used for drag-hover changes). */
@Composable
private fun RichContentStatus(report: RichContentReport, modifier: Modifier = Modifier) {
    val failed = report.attached == 0
    Text(
        text = richContentReportMessage(report, LocalResources.current),
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(RichContentStatusTestTag)
    )
}

internal const val RichContentStatusTestTag = "composer_rich_content_status"

/**
 * Voice typing toggle: Material 3 Expressive `IconToggleButton` (toggleable shapes, vibrant toggle
 * colours). While listening it shows a determinate `LoadingIndicator` whose shape morphs with the
 * microphone level; its progress semantics are cleared so TalkBack does not read a changing
 * percentage.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MicToggleButton(
    voiceInput: VoiceInputUiState,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.voice_typing)
    val stateLabel = stringResource(
        if (voiceInput.isListening) R.string.voice_state_listening else R.string.voice_state_off
    )
    AwwalTooltip(label = label) {
        IconToggleButton(
            checked = voiceInput.isListening,
            onCheckedChange = { onClick() },
            shapes = IconButtonDefaults.toggleableShapes(),
            enabled = enabled,
            colors = IconButtonDefaults.iconToggleButtonVibrantColors(),
            modifier = modifier
                .semantics {
                    contentDescription = label
                    stateDescription = stateLabel
                }
                .testTag(ChatTestTags.MicButton)
        ) {
            when {
                voiceInput.isListening -> LoadingIndicator(
                    progress = { voiceInput.level },
                    modifier = Modifier
                        .size(32.dp)
                        .clearAndSetSemantics { }
                )
                voiceInput.permissionDenied -> Icon(AwwalIcons.MicOff, contentDescription = null)
                else -> Icon(AwwalIcons.Mic, contentDescription = null)
            }
        }
    }
}
