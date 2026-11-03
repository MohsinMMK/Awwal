package com.universal.messenger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.theme.AwwalFormError
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalPullToRefreshBox
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.AwwalStatusBadge
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.AwwalGroupCard
import com.universal.messenger.ui.theme.AwwalPageHeader
import com.universal.messenger.ui.theme.AwwalSectionLabel
import com.universal.messenger.ui.theme.AwwalStatusPill
import com.universal.messenger.ui.theme.AwwalTabLayout
import com.universal.messenger.ui.theme.AwwalTabListPadding
import com.universal.messenger.ui.theme.awwalTabScreen
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

@Composable
internal fun AgentsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String) -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    val refresh = uiState.agentsRefresh
    val onRefresh = { onIntent(ChatIntent.RefreshAgents) }
    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        AwwalPullToRefreshBox(
            isRefreshing = refresh.refreshing,
            onRefresh = onRefresh,
            // Status bar inset on the box so the pull indicator starts below the status bar.
            modifier = Modifier
                .fillMaxSize()
                .then(if (includeStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
                .testTag("agents-pull-refresh")
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .awwalTabScreen(includeStatusBarsPadding = false, bottomPadding = bottomPadding),
                contentPadding = AwwalTabListPadding,
                verticalArrangement = Arrangement.spacedBy(AwwalTabLayout.sectionSpacing)
            ) {
                item {
                    AwwalPageHeader(
                        title = stringResource(R.string.agents_title),
                        subtitle = stringResource(R.string.agents_subtitle),
                        actions = {
                            // T5-F2: visible single-pointer alternative to pull to refresh (WCAG 2.5.7).
                            val refreshLabel = stringResource(R.string.agents_refresh)
                            AwwalTooltip(label = refreshLabel) {
                                IconButton(onClick = onRefresh, enabled = !refresh.refreshing) {
                                    Icon(AwwalIcons.Refresh, contentDescription = refreshLabel)
                                }
                            }
                        }
                    )
                }

                refresh.error?.let { message ->
                    item(key = "agents-refresh-error") {
                        AgentsRefreshError(message = message, onRetry = onRefresh)
                    }
                }

                if (uiState.availableAgents.isEmpty()) {
                    item {
                        AgentsEmptyState(
                            gatewayStatus = uiState.gatewayConnectionStatus,
                            modifier = Modifier.heightIn(min = 360.dp)
                        )
                    }
                } else {
                    item { AwwalSectionLabel(text = "Connected agents") }
                    items(uiState.availableAgents, key = { it.agentId }) { agent ->
                        AgentHealthCard(
                            agent = agent,
                            isActive = agent.agentId == uiState.activeAgentId,
                            commandLabels = if (agent.agentId == uiState.activeAgentId) {
                                uiState.activeAgentCommands.map { it.label }
                            } else {
                                emptyList()
                            },
                            isLoading = refresh.refreshing,
                            onOpenChat = { onOpenChat(agent.agentId) },
                            onRefresh = { onIntent(ChatIntent.RefreshAgentHealth(agent.agentId)) },
                            onRemove = { onIntent(ChatIntent.RemoveAgent(agent.agentId)) }
                        )
                    }
                }
            }
        }
    }
}

/** T5-F2: inline refresh failure; cached agents stay visible below it. */
@Composable
private fun AgentsRefreshError(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { error(message) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
    ) {
        AwwalFormError(
            message = message,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
    }
}

@Composable
private fun AgentsEmptyState(
    gatewayStatus: GatewayConnectionStatus,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAwwalTokens.current
    val statusLabel = when (gatewayStatus) {
        GatewayConnectionStatus.Online -> stringResource(R.string.agents_gateway_online_empty)
        GatewayConnectionStatus.Checking -> stringResource(R.string.agents_gateway_checking)
        GatewayConnectionStatus.NeedsReconnect -> stringResource(R.string.conn_needs_reconnect_title)
        GatewayConnectionStatus.Offline -> stringResource(R.string.agents_gateway_offline)
        GatewayConnectionStatus.Unknown -> stringResource(R.string.agents_gateway_unknown)
    }
    val statusColor = when (gatewayStatus) {
        GatewayConnectionStatus.Online -> LocalAwwalTokens.current.semantic.success
        GatewayConnectionStatus.Offline,
        GatewayConnectionStatus.NeedsReconnect -> MaterialTheme.colorScheme.error
        GatewayConnectionStatus.Checking,
        GatewayConnectionStatus.Unknown -> MaterialTheme.colorScheme.outline
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = tokens.spacing.sm,
            alignment = Alignment.CenterVertically
        )
    ) {
        AwwalNetworkMotif()
        Text(
            text = stringResource(R.string.agents_empty_title),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.agents_empty_message),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth(0.82f),
            textAlign = TextAlign.Center
        )
        AwwalStatusLine(label = statusLabel, indicatorColor = statusColor)
    }
}

@Composable
internal fun AgentHealthCard(
    agent: AgentEntity,
    isActive: Boolean,
    commandLabels: List<String>,
    isLoading: Boolean,
    onOpenChat: () -> Unit,
    onRefresh: () -> Unit,
    onRemove: () -> Unit
) {
    val capabilities = agent.capabilities
        .split(',')
        .map { it.trim() }
        .filter { it.isNotBlank() }
    val normalizedStatus = agent.status.trim().lowercase()
    val statusLabel = agent.status.ifBlank { "Unknown" }.replaceFirstChar { it.uppercase() }
    val statusAccent = when (normalizedStatus) {
        "connected", "online", "ready" -> LocalAwwalTokens.current.semantic.success
        "offline", "error", "failed" -> MaterialTheme.colorScheme.error
        else -> LocalAwwalTokens.current.semantic.warning
    }
    val statusContainer = when (normalizedStatus) {
        "connected", "online", "ready" -> LocalAwwalTokens.current.semantic.successContainer
        "offline", "error", "failed" -> MaterialTheme.colorScheme.errorContainer
        else -> LocalAwwalTokens.current.semantic.warningContainer
    }
    val identity = themedAgentVisualIdentityFor(agent.agentId, agent.name)
    var confirmRemoval by rememberSaveable(agent.agentId) { mutableStateOf(false) }

    if (confirmRemoval) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text("Remove ${agent.name}?") },
            text = {
                Text("This removes the agent connection and locally stored conversations for this agent.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoval = false
                        onRemove()
                    }
                ) {
                    Text("Remove ${agent.name}", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    AwwalGroupCard {
        Column(
            modifier = Modifier.padding(LocalAwwalTokens.current.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
            ) {
                AwwalStatusBadge(
                    containerColor = statusAccent,
                    borderColor = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Surface(
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape,
                        color = identity.container
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = identity.initials,
                                color = identity.accent,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = agent.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = agent.description.ifBlank { "No description from manifest" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                AwwalStatusPill(
                    text = statusLabel,
                    accent = statusAccent,
                    containerColor = statusContainer
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xxs)) {
                Text(
                    text = "Last checked ${formatAgentCheckedAt(agent.validatedAt)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
                if (isActive) {
                    Text(
                        text = "Selected for chat",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (capabilities.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xs)) {
                    items(capabilities) { capability ->
                        AwwalStatusPill(
                            text = capability,
                            accent = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (commandLabels.isNotEmpty()) {
                Text(
                    text = "${commandLabels.size} command${if (commandLabels.size == 1) "" else "s"} available",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    text = if (isActive) "Commands unavailable from gateway." else "Open or refresh this agent to inspect commands.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = onOpenChat,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open chat") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isLoading) {
                        AwwalExpressiveLoadingIndicator(
                            label = "Checking ${agent.name}",
                            size = 22.dp,
                            announce = false
                        )
                        Spacer(modifier = Modifier.size(LocalAwwalTokens.current.spacing.xs))
                    }
                    Text(if (isLoading) "Checking…" else "Refresh")
                }
                OutlinedButton(
                    onClick = { confirmRemoval = true },
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
