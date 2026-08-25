package com.universal.messenger.ui.shell

import android.content.ClipData
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons

import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.BuildConfig
import com.universal.messenger.R
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.model.filterInboxSummaries
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.theme.AwwalStatusBadge
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.onboarding.OnboardingWizardDialog
import com.universal.messenger.ui.settings.SettingsScreen
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesPageHeader
import com.universal.messenger.ui.theme.HermesPrimaryAction
import com.universal.messenger.ui.theme.HermesRevealChip
import com.universal.messenger.ui.theme.HermesSectionLabel
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesTabListPadding
import com.universal.messenger.ui.theme.HermesTertiaryAction
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.ui.theme.hermesTabScreen
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus
import com.universal.messenger.viewmodel.VaultPairingTokenUi
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
internal fun AgentsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String) -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .hermesTabScreen(includeStatusBarsPadding, bottomPadding),
            contentPadding = HermesTabListPadding,
            verticalArrangement = Arrangement.spacedBy(HermesTabLayout.sectionSpacing)
        ) {
            item {
                HermesPageHeader(
                    title = stringResource(R.string.agents_title),
                    subtitle = stringResource(R.string.agents_subtitle)
                )
            }

            if (uiState.availableAgents.isEmpty()) {
                item {
                    AgentsEmptyState(
                        gatewayStatus = uiState.gatewayConnectionStatus,
                        modifier = Modifier.heightIn(min = 360.dp)
                    )
                }
            } else {
                item { HermesSectionLabel(text = "Connected agents") }
                items(uiState.availableAgents, key = { it.agentId }) { agent ->
                    AgentHealthCard(
                        agent = agent,
                        isActive = agent.agentId == uiState.activeAgentId,
                        commandLabels = if (agent.agentId == uiState.activeAgentId) {
                            uiState.activeAgentCommands.map { it.label }
                        } else {
                            emptyList()
                        },
                        isLoading = uiState.isLoading,
                        onOpenChat = { onOpenChat(agent.agentId) },
                        onRefresh = { onIntent(ChatIntent.RefreshAgentHealth(agent.agentId)) },
                        onRemove = { onIntent(ChatIntent.RemoveAgent(agent.agentId)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentsEmptyState(
    gatewayStatus: GatewayConnectionStatus,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    val statusLabel = when (gatewayStatus) {
        GatewayConnectionStatus.Online -> stringResource(R.string.agents_gateway_online_empty)
        GatewayConnectionStatus.Checking -> stringResource(R.string.agents_gateway_checking)
        GatewayConnectionStatus.NeedsReconnect -> "This phone needs to reconnect"
        GatewayConnectionStatus.Offline -> stringResource(R.string.agents_gateway_offline)
        GatewayConnectionStatus.Unknown -> stringResource(R.string.agents_gateway_unknown)
    }
    val statusColor = when (gatewayStatus) {
        GatewayConnectionStatus.Online -> LocalHermesTokens.current.semantic.success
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
        "connected", "online", "ready" -> LocalHermesTokens.current.semantic.success
        "offline", "error", "failed" -> LocalHermesTokens.current.semantic.danger
        else -> LocalHermesTokens.current.semantic.warning
    }
    val statusContainer = when (normalizedStatus) {
        "connected", "online", "ready" -> LocalHermesTokens.current.semantic.successContainer
        "offline", "error", "failed" -> LocalHermesTokens.current.semantic.dangerContainer
        else -> LocalHermesTokens.current.semantic.warningContainer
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

    HermesGroupCard {
        Column(
            modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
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
                HermesStatusPill(
                    text = statusLabel,
                    accent = statusAccent,
                    containerColor = statusContainer
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xxs)) {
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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
                    items(capabilities) { capability ->
                        HermesStatusPill(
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
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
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
                        Spacer(modifier = Modifier.size(LocalHermesTokens.current.spacing.xs))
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
