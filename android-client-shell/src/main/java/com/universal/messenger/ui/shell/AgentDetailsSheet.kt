package com.universal.messenger.ui.shell

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.prefs.AgentPreferencesStore
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.theme.AwwalFormError
import com.universal.messenger.ui.theme.AwwalIconContainer
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalLoadingState
import com.universal.messenger.ui.theme.AwwalStatusPill
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor
import com.universal.messenger.viewmodel.AgentDetailsUiState
import com.universal.messenger.viewmodel.AgentRemovalUiState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.LoadState
import com.universal.messenger.viewmodel.RefreshUiState
import com.universal.messenger.viewmodel.toRuntimeCapabilities

private const val MAX_COMMAND_ROWS = 50

/**
 * T5-F3: agent details in a Material 3 [ModalBottomSheet]. The sheet's content is
 * [AgentDetailsContent] so screenshot tests can render it without the sheet window.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentDetailsSheet(
    agent: AgentEntity,
    details: AgentDetailsUiState?,
    isDefault: Boolean,
    alias: String?,
    refresh: RefreshUiState,
    canRemove: Boolean,
    removal: AgentRemovalUiState?,
    sheetState: SheetState,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AgentDetailsContent(
            agent = agent,
            details = details,
            isDefault = isDefault,
            alias = alias,
            refresh = refresh,
            canRemove = canRemove,
            removal = removal,
            onIntent = onIntent,
            onOpenChat = onOpenChat
        )
    }
}

@Composable
internal fun AgentDetailsContent(
    agent: AgentEntity,
    details: AgentDetailsUiState?,
    isDefault: Boolean,
    alias: String?,
    refresh: RefreshUiState,
    canRemove: Boolean,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
    removal: AgentRemovalUiState? = null,
    nowMillis: Long = System.currentTimeMillis()
) {
    val tokens = LocalAwwalTokens.current
    val displayName = alias?.takeIf { it.isNotBlank() } ?: agent.name
    val paneTitleText = stringResource(R.string.agents_details_title, displayName)
    var showRename by rememberSaveable(agent.agentId) { mutableStateOf(false) }
    var confirmRemoval by rememberSaveable(agent.agentId) { mutableStateOf(false) }
    var selectedChip by rememberSaveable(agent.agentId) { mutableStateOf<String?>(null) }
    val capabilities = remember(agent) { capabilityChips(agent.toRuntimeCapabilities()) }
    val capabilitySource = remember(agent) { agent.toRuntimeCapabilities().source }

    if (showRename) {
        AgentAliasDialog(
            currentAlias = alias,
            onSave = { value ->
                onIntent(ChatIntent.SetAgentAlias(agent.agentId, value))
                showRename = false
            },
            onReset = {
                onIntent(ChatIntent.SetAgentAlias(agent.agentId, null))
                showRename = false
            },
            onDismiss = { showRename = false }
        )
    }
    if (confirmRemoval) {
        RemoveAgentDialog(
            name = displayName,
            onConfirm = {
                confirmRemoval = false
                onIntent(ChatIntent.RemoveAgent(agent.agentId))
            },
            onDismiss = { confirmRemoval = false }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .semantics { paneTitle = paneTitleText }
            .testTag("agent-details"),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.md),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = tokens.spacing.xs,
            start = tokens.spacing.lg,
            end = tokens.spacing.lg,
            bottom = tokens.spacing.xl
        )
    ) {
        item(key = "header") { AgentDetailsHeader(agent, displayName, alias) }
        item(key = "open") {
            Button(onClick = onOpenChat, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.agents_open_chat))
            }
        }
        item(key = "settings") {
            AwwalTonalGroup {
                HealthRow(agent = agent, refresh = refresh, nowMillis = nowMillis, onIntent = onIntent)
                AwwalGroupDivider()
                ListItem(
                    checked = isDefault,
                    onCheckedChange = { checked ->
                        onIntent(ChatIntent.SetDefaultAgent(if (checked) agent.agentId else null))
                    },
                    modifier = Modifier.testTag("agent-default-toggle"),
                    leadingContent = {
                        AwwalIconContainer(icon = if (isDefault) AwwalIcons.StarFilled else AwwalIcons.Star)
                    },
                    // onCheckedChange = null: semantics merge into the toggleable row.
                    trailingContent = { Switch(checked = isDefault, onCheckedChange = null) },
                    supportingContent = { Text(stringResource(R.string.agents_default_supporting)) },
                    colors = transparentListColors()
                ) {
                    Text(stringResource(R.string.agents_default_title), fontWeight = FontWeight.Medium)
                }
                AwwalGroupDivider()
                ListItem(
                    onClick = { showRename = true },
                    modifier = Modifier.testTag("agent-display-name"),
                    leadingContent = { AwwalIconContainer(icon = AwwalIcons.Edit) },
                    supportingContent = {
                        Text(
                            alias?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.agents_display_name_supporting_none)
                        )
                    },
                    colors = transparentListColors()
                ) {
                    Text(stringResource(R.string.agents_display_name), fontWeight = FontWeight.Medium)
                }
            }
        }
        item(key = "capabilities") {
            CapabilitiesSection(
                chips = capabilities,
                source = capabilitySource,
                selected = selectedChip,
                onSelect = { selectedChip = it }
            )
        }
        commandsSection(details, onIntent)
        item(key = "remove") {
            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
                if (canRemove) {
                    TextButton(
                        onClick = { confirmRemoval = true },
                        enabled = removal?.inProgress != true,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(AwwalIcons.DeleteOutline, contentDescription = null)
                        Text(
                            stringResource(R.string.agents_remove),
                            modifier = Modifier.padding(start = tokens.spacing.xs)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.agents_remove_operator_only),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                removal?.takeIf { it.agentId == agent.agentId }?.error?.let { message ->
                    val text = stringResource(R.string.agents_remove_failed, message)
                    AwwalFormError(message = text, modifier = Modifier.semantics { error(text) })
                }
            }
        }
    }
}

/** Toggle rows must not recolor their text when checked; the Switch carries the state. */
@Composable
private fun transparentListColors() = ListItemDefaults.colors(
    containerColor = Color.Transparent,
    selectedContainerColor = Color.Transparent,
    selectedContentColor = MaterialTheme.colorScheme.onSurface,
    selectedLeadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun AgentDetailsHeader(agent: AgentEntity, displayName: String, alias: String?) {
    val tokens = LocalAwwalTokens.current
    val identity = themedAgentVisualIdentityFor(agent.agentId, agent.name)
    val semantic = agentStatusSemantic(agent.status)
    val statusLabel = agentStatusLabel(agent.status)
    val statusState = stringResource(R.string.agents_status_state, statusLabel)
    Row(
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(modifier = Modifier.size(64.dp), shape = CircleShape, color = identity.container) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = identity.initials,
                    color = identity.accent,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            if (!alias.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.agents_gateway_name, agent.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AwwalStatusPill(
                text = statusLabel,
                accent = semantic.accent(),
                containerColor = semantic.container(),
                modifier = Modifier.semantics { stateDescription = statusState }
            )
            Text(
                text = agent.description.ifBlank { stringResource(R.string.agents_no_description) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HealthRow(
    agent: AgentEntity,
    refresh: RefreshUiState,
    nowMillis: Long,
    onIntent: (ChatIntent) -> Unit
) {
    val refreshLabel = stringResource(R.string.agents_refresh_health)
    val checkingLabel = stringResource(R.string.agents_checking_health)
    ListItem(
        leadingContent = { AwwalIconContainer(icon = AwwalIcons.Info) },
        supportingContent = {
            Column {
                Text(
                    if (agent.validatedAt > 0L) {
                        DateUtils.getRelativeTimeSpanString(
                            agent.validatedAt,
                            nowMillis,
                            DateUtils.MINUTE_IN_MILLIS
                        ).toString()
                    } else {
                        stringResource(R.string.agents_never_checked)
                    }
                )
                refresh.error?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { error(message) }
                    )
                }
            }
        },
        trailingContent = {
            AwwalTooltip(label = refreshLabel) {
                OutlinedIconButton(
                    onClick = { onIntent(ChatIntent.RefreshAgentHealth(agent.agentId)) },
                    enabled = !refresh.refreshing
                ) {
                    if (refresh.refreshing) {
                        AwwalExpressiveLoadingIndicator(label = checkingLabel, size = 24.dp, announce = true)
                    } else {
                        Icon(AwwalIcons.Refresh, contentDescription = refreshLabel)
                    }
                }
            }
        },
        colors = transparentListColors()
    ) {
        Text(stringResource(R.string.agents_last_health_check), fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun CapabilitiesSection(
    chips: List<CapabilityChip>,
    source: String,
    selected: String?,
    onSelect: (String) -> Unit
) {
    val tokens = LocalAwwalTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
        SectionHeading(stringResource(R.string.agents_capabilities))
        if (chips.isEmpty()) {
            Text(
                text = stringResource(R.string.agents_capabilities_none),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
            ) {
                chips.forEach { chip ->
                    // Suggestion chips are informational; the click shows what the capability means.
                    SuggestionChip(
                        onClick = { onSelect(chip.id) },
                        label = { Text(stringResource(chip.label)) },
                        icon = if (selected == chip.id) {
                            { Icon(AwwalIcons.Info, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                        modifier = Modifier.testTag("capability-${chip.id}")
                    )
                }
            }
            chips.firstOrNull { it.id == selected }?.let { chip ->
                Text(
                    text = stringResource(chip.explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
        Text(
            text = stringResource(R.string.agents_capabilities_source, source),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.commandsSection(
    details: AgentDetailsUiState?,
    onIntent: (ChatIntent) -> Unit
) {
    val state = details?.commandsState ?: LoadState.Loading
    val commands = details?.commands.orEmpty()
    item(key = "commands-title") {
        SectionHeading(stringResource(R.string.agents_commands_title, commands.size))
    }
    when (state) {
        LoadState.Loading -> item(key = "commands-loading") {
            AwwalLoadingState(label = stringResource(R.string.agents_commands_loading))
        }
        LoadState.Unsupported -> item(key = "commands-unsupported") {
            CommandsMessage(stringResource(R.string.agents_commands_unsupported))
        }
        LoadState.NotFound -> item(key = "commands-not-found") {
            CommandsMessage(stringResource(R.string.agents_commands_not_found), isError = true)
        }
        is LoadState.Unavailable -> item(key = "commands-unavailable") {
            CommandsUnavailable(details?.agentId.orEmpty(), state.message, onIntent)
        }
        LoadState.Loaded -> {
            item(key = "commands-list") {
                AwwalTonalGroup {
                    commands.take(MAX_COMMAND_ROWS).forEachIndexed { index, command ->
                        if (index > 0) AwwalGroupDivider()
                        CommandRow(command)
                    }
                    if (commands.size > MAX_COMMAND_ROWS) {
                        AwwalGroupDivider()
                        ListItem(colors = transparentListColors()) {
                            val more = commands.size - MAX_COMMAND_ROWS
                            Text(pluralStringResource(R.plurals.agents_commands_more, more, more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandRow(command: com.universal.messenger.viewmodel.AgentCommandUi) {
    ListItem(
        overlineContent = { Text(command.category) },
        supportingContent = {
            Text(command.description, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = if (command.risk != "normal") {
            {
                Text(
                    text = if (command.risk == "approval" || command.risk == "dangerous") {
                        stringResource(R.string.agents_command_requires_approval)
                    } else {
                        stringResource(R.string.agents_command_risk, command.risk)
                    },
                    color = LocalAwwalTokens.current.semantic.warning,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        } else {
            null
        },
        colors = transparentListColors()
    ) {
        Text("/${command.name}", fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CommandsMessage(text: String, isError: Boolean = false) {
    Text(
        text = text,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (isError) Modifier.semantics { error(text) } else Modifier
    )
}

@Composable
private fun CommandsUnavailable(agentId: String, detail: String, onIntent: (ChatIntent) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CommandsMessage(stringResource(R.string.agents_commands_unavailable), isError = true)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { onIntent(ChatIntent.LoadAgentDetails(agentId)) }) {
            Text(stringResource(R.string.common_retry))
        }
    }
}

@Composable
internal fun AgentAliasDialog(
    currentAlias: String?,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by rememberSaveable { mutableStateOf(currentAlias.orEmpty()) }
    val length = text.codePointCount(0, text.length)
    val tooLong = length > AgentPreferencesStore.MAX_ALIAS_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AwwalIcons.Edit, contentDescription = null) },
        title = { Text(stringResource(R.string.agents_display_name)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                isError = tooLong,
                label = { Text(stringResource(R.string.agents_display_name)) },
                supportingText = {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (tooLong) {
                                pluralStringResource(
                                    R.plurals.agents_alias_too_long,
                                    AgentPreferencesStore.MAX_ALIAS_LENGTH,
                                    AgentPreferencesStore.MAX_ALIAS_LENGTH
                                )
                            } else {
                                stringResource(R.string.agents_alias_only_here)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(stringResource(R.string.agents_alias_counter, length, AgentPreferencesStore.MAX_ALIAS_LENGTH))
                    }
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (!tooLong) onSave(text) }),
                modifier = Modifier.testTag("agent-alias-field")
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = !tooLong) {
                Text(stringResource(R.string.agents_alias_save))
            }
        },
        dismissButton = {
            Row {
                if (!currentAlias.isNullOrBlank()) {
                    TextButton(onClick = onReset) { Text(stringResource(R.string.agents_alias_reset)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.agents_cancel)) }
            }
        }
    )
}

@Composable
internal fun RemoveAgentDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AwwalIcons.DeleteOutline, contentDescription = null) },
        title = { Text(stringResource(R.string.agents_remove_title, name)) },
        text = { Text(stringResource(R.string.agents_remove_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.agents_remove_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.agents_cancel)) }
        }
    )
}
