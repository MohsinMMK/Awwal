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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.BuildConfig
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.model.filterInboxSummaries
import com.universal.messenger.ui.theme.AdaptiveContentWidth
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
import com.universal.messenger.ui.theme.agentVisualIdentityFor
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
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
    val gatewayBase = effectiveGatewayBaseUrl(uiState)
    var connectName by rememberSaveable { mutableStateOf("Hermes") }
    var connectEndpoint by rememberSaveable(gatewayBase) { mutableStateOf(defaultAgentEndpoint("hermes", gatewayBase)) }
    var connectApiKey by rememberSaveable { mutableStateOf(defaultAgentApiKey("hermes")) }
    var showConnectForm by rememberSaveable { mutableStateOf(false) }
    val hermesConnected = uiState.availableAgents.any { it.agentId == "hermes" }
    val agentConnectPresets = listOf(
        "hermes" to "Hermes"
    )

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
                title = "Agents",
                subtitle = "Connect gateway-managed agents, or use advanced per-agent domains for separate VPS installs."
            )
        }

        item {
            HermesSectionLabel(text = "Connected agents")
            if (uiState.availableAgents.isEmpty()) {
                HermesGroupCard {
                    Column(
                        modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
                    ) {
                        Text(
                            text = "No connected agents yet",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Connect your gateway first. If each agent lives on a different VPS or domain, use the manual form below with that agent endpoint and API key.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                AgentProfileSelector(
                    agents = uiState.availableAgents.map { it.toAgentPickerModel() },
                    selectedAgentId = uiState.activeAgentId,
                    onAgentSelected = onOpenChat,
                    showHeader = false
                )
            }
        }

        if (uiState.availableAgents.isNotEmpty()) {
            item { HermesSectionLabel(text = "Agent health") }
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

        item {
            HermesSectionLabel(text = "Connect")
            HermesGroupCard {
                Column(
                    modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
                ) {
                    Text(
                        text = "Recommended: connect your Awwal gateway, then add Hermes from the gateway. Advanced: if Hermes has its own VPS/domain, paste that agent endpoint and API key below.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    HermesPrimaryAction(
                        label = "Open guided setup",
                        onClick = { onIntent(ChatIntent.ShowOnboarding) }
                    )
                    HermesPrimaryAction(
                        label = if (hermesConnected) {
                            "Open Hermes chat"
                        } else {
                            "Add Hermes from gateway"
                        },
                        onClick = {
                            if (hermesConnected) {
                                onOpenChat("hermes")
                            } else {
                                onIntent(ChatIntent.ConnectHermesOneTap)
                            }
                        },
                        enabled = hermesConnected || !uiState.isLoading
                    )
                    HermesRevealChip(
                        expanded = showConnectForm,
                        expandLabel = "Advanced per-agent endpoint",
                        collapseLabel = "Hide per-agent form",
                        onClick = { showConnectForm = !showConnectForm }
                    )
                    if (showConnectForm) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
                            items(agentConnectPresets) { (id, label) ->
                                FilterChip(
                                    selected = connectEndpoint == defaultAgentEndpoint(id, gatewayBase),
                                    onClick = {
                                        connectName = label
                                        connectEndpoint = defaultAgentEndpoint(id, gatewayBase)
                                        connectApiKey = defaultAgentApiKey(id)
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = connectName,
                            onValueChange = { connectName = it },
                            label = { Text("Agent name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        Text(
                            text = "Use this when an agent is not behind your main gateway. Example: https://agent.example.com/agents/hermes",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = connectEndpoint,
                            onValueChange = { connectEndpoint = it },
                            label = { Text("Agent endpoint URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        OutlinedTextField(
                            value = connectApiKey,
                            onValueChange = { connectApiKey = it },
                            label = { Text("Agent API key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        HermesFormError(message = uiState.error)
                        HermesPrimaryAction(
                            label = "Connect agent",
                            onClick = { onIntent(ChatIntent.ConnectAgent(connectName, connectEndpoint, connectApiKey)) }
                        )
                    }
                }
            }
        }
        }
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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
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
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HermesStatusPill(
                    text = if (isActive) "Active" else agent.status.ifBlank { "Connected" },
                    accent = if (agent.status.equals("connected", ignoreCase = true) || isActive) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        QuietWarning
                    }
                )
            }

            Text(
                text = agent.endpoint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Type ${agent.agentType.ifBlank { "agent" }} · Last checked ${formatAgentCheckedAt(agent.validatedAt)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )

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
                    text = "Commands: ${commandLabels.take(6).joinToString(" ")}${if (commandLabels.size > 6) " …" else ""}",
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onOpenChat,
                    modifier = Modifier.weight(1f)
                ) { Text("Open chat") }
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) { Text(if (isLoading) "Checking…" else "Refresh") }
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
