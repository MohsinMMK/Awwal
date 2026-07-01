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
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.universal.messenger.ui.theme.HermesAppTokens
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

enum class HermesAppSection {
    Home,
    Agents,
    Vault,
    Settings,
    Chat
}

internal fun isLocalGateway(gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL): Boolean {
    val normalized = gatewayUrl.trim().lowercase()
    return normalized.contains("10.0.2.2")
        || normalized.contains("localhost")
        || normalized.contains("127.0.0.1")
}

internal fun defaultAgentEndpoint(
    agentType: String,
    gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL
): String {
    val base = gatewayUrl.trim().trimEnd('/')
    return if (isLocalGateway(base)) {
        "$base/api/mock-agents/$agentType"
    } else {
        "$base/agents/$agentType"
    }
}

internal fun defaultAgentApiKey(agentType: String): String {
    return if (isLocalGateway()) "dev-$agentType-key" else ""
}

internal fun effectiveGatewayBaseUrl(uiState: ChatUiState): String =
    uiState.gatewayBaseUrl.ifBlank { BuildConfig.AWWAL_GATEWAY_URL }

internal fun buildClaimCommand(
    token: VaultPairingTokenUi,
    gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL
): String {
    val endpoint = defaultAgentEndpoint(token.agentType, gatewayUrl)
    return "node scripts/claim-agent.js connection.json # endpoint=$endpoint"
}

internal fun buildAwwalConnectionJson(
    token: VaultPairingTokenUi,
    gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL
): String {
    val normalizedGatewayUrl = gatewayUrl.trim().trimEnd('/')
    val capabilitiesJson = token.capabilities.joinToString(",") { "\"${escapeJsonValue(it)}\"" }
    return """
        {
          "tokenId": "${escapeJsonValue(token.tokenId)}",
          "secret": "${escapeJsonValue(token.token)}",
          "gatewayUrl": "${escapeJsonValue(normalizedGatewayUrl)}",
          "agentType": "${escapeJsonValue(token.agentType)}",
          "capabilities": [$capabilitiesJson]
        }
    """.trimIndent()
}

private fun escapeJsonValue(value: String): String = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

@Composable
fun HermesAppShell(
    uiState: ChatUiState,
    currentSection: HermesAppSection,
    onSectionChange: (HermesAppSection) -> Unit,
    onIntent: (ChatIntent) -> Unit,
    onUnlockVault: () -> Unit,
    onScanSetupQr: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onShareConversation: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val topLevelSection = when (currentSection) {
        HermesAppSection.Chat -> HermesAppSection.Home
        HermesAppSection.Vault -> HermesAppSection.Settings
        else -> currentSection
    }
    val hapticView = LocalView.current
    fun navigate(section: HermesAppSection) {
        if (section != currentSection) {
            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        onSectionChange(section)
    }

    OnboardingWizardDialog(
        uiState = uiState,
        onIntent = onIntent,
        onDismiss = { onIntent(ChatIntent.DismissOnboarding) },
        onScanSetupQr = onScanSetupQr
    )

    val content: @Composable () -> Unit = {
        when (currentSection) {
            HermesAppSection.Home,
            HermesAppSection.Chat -> HomeAdaptiveScaffold(
                uiState = uiState,
                currentSection = currentSection,
                onIntent = onIntent,
                onSectionChange = ::navigate,
                onShareConversation = onShareConversation
            )
            HermesAppSection.Agents -> AgentsScreen(
                uiState = uiState,
                onIntent = onIntent,
                onOpenChat = { agentId ->
                    onIntent(ChatIntent.OpenChat(agentId))
                    navigate(HermesAppSection.Chat)
                },
                bottomPadding = HermesAppTokens.spacing.lg,
                includeStatusBarsPadding = true,
                modifier = Modifier.fillMaxSize()
            )
            HermesAppSection.Vault -> VaultScreen(
                uiState = uiState,
                onUnlockVault = onUnlockVault,
                onGeneratePairingToken = { label, agentType, capabilities ->
                    onIntent(
                        ChatIntent.GeneratePairingToken(
                            label = label,
                            agentType = agentType,
                            capabilities = capabilities
                        )
                    )
                },
                onRevoke = { onIntent(ChatIntent.RevokePairingToken(it)) },
                onUpdate = { tokenId, label, agentType, capabilities ->
                    onIntent(ChatIntent.UpdatePairingToken(tokenId, label, agentType, capabilities))
                },
                onRegenerate = { onIntent(ChatIntent.RegeneratePairingToken(it)) },
                onLockVault = { onIntent(ChatIntent.LockVault) },
                onDismissGeneratedToken = { onIntent(ChatIntent.ClearGeneratedPairingToken) },
                bottomPadding = HermesAppTokens.spacing.lg,
                includeStatusBarsPadding = true,
                modifier = Modifier.fillMaxSize()
            )
            HermesAppSection.Settings -> SettingsScreen(
                uiState = uiState,
                onIntent = onIntent,
                onOpenVault = { navigate(HermesAppSection.Vault) },
                onOpenOnboarding = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onIntent(ChatIntent.ShowOnboarding)
                },
                onExportDiagnostics = onExportDiagnostics,
                bottomPadding = HermesAppTokens.spacing.lg,
                includeStatusBarsPadding = true,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (!shouldShowNavigationSuite(currentSection)) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(HermesAppTokens.surfaces.app)
        ) {
            content()
        }
        return
    }

    NavigationSuiteScaffold(
        modifier = modifier
            .fillMaxSize()
            .background(HermesAppTokens.surfaces.app),
        containerColor = HermesAppTokens.surfaces.app,
        navigationSuiteItems = {
            item(
                selected = topLevelSection == HermesAppSection.Home,
                onClick = { navigate(HermesAppSection.Home) },
                icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                label = { Text("Home") }
            )
            item(
                selected = topLevelSection == HermesAppSection.Agents,
                onClick = { navigate(HermesAppSection.Agents) },
                icon = { Icon(Icons.Filled.People, contentDescription = "Agents") },
                label = { Text("Agents") }
            )
            item(
                selected = topLevelSection == HermesAppSection.Settings,
                onClick = { navigate(HermesAppSection.Settings) },
                icon = { Icon(Icons.Filled.Settings, contentDescription = "Settings") },
                label = { Text("Settings") }
            )
        }
    ) {
        content()
    }
}

internal fun shouldShowNavigationSuite(section: HermesAppSection): Boolean =
    section != HermesAppSection.Chat

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun HomeAdaptiveScaffold(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    currentSection: HermesAppSection,
    onSectionChange: (HermesAppSection) -> Unit,
    onShareConversation: (String) -> Unit,
) {
    val filteredSummaries = filterInboxSummaries(
        summaries = uiState.inboxSummaries,
        filter = uiState.inboxFilter,
        query = uiState.inboxSearchQuery
    )

    if (currentSection != HermesAppSection.Chat) {
        HomeInboxScreen(
            summaries = filteredSummaries,
            inboxSearchQuery = uiState.inboxSearchQuery,
            inboxFilter = uiState.inboxFilter,
            onIntent = onIntent,
            onOpenChat = { agentId, sessionId ->
                onIntent(ChatIntent.OpenChat(agentId, sessionId))
                onSectionChange(HermesAppSection.Chat)
            },
            onConnectAgent = { onIntent(ChatIntent.ShowOnboarding) },
            onChooseAgent = { onSectionChange(HermesAppSection.Agents) },
            hasConnectedAgents = uiState.availableAgents.isNotEmpty(),
            bottomPadding = HermesAppTokens.spacing.lg,
            includeStatusBarsPadding = true,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val scope = rememberCoroutineScope()
    val navigator = rememberListDetailPaneScaffoldNavigator<Any>()
    val detailDestination: Any = "${uiState.activeAgentId}:${uiState.activeSessionId}"

    LaunchedEffect(uiState.activeAgentId, uiState.activeSessionId) {
        navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, detailDestination)
    }

    NavigableListDetailPaneScaffold(
        navigator = navigator,
        modifier = Modifier.fillMaxSize(),
        listPane = {
            AnimatedPane {
                HomeInboxScreen(
                    summaries = filteredSummaries,
                    inboxSearchQuery = uiState.inboxSearchQuery,
                    inboxFilter = uiState.inboxFilter,
                    onIntent = onIntent,
                    onOpenChat = { agentId, sessionId ->
                        onIntent(ChatIntent.OpenChat(agentId, sessionId))
                        onSectionChange(HermesAppSection.Chat)
                    },
                    onConnectAgent = { onIntent(ChatIntent.ShowOnboarding) },
                    onChooseAgent = { onSectionChange(HermesAppSection.Agents) },
                    hasConnectedAgents = uiState.availableAgents.isNotEmpty(),
                    bottomPadding = HermesAppTokens.spacing.lg,
                    includeStatusBarsPadding = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        detailPane = {
            AnimatedPane {
                if (currentSection == HermesAppSection.Chat) {
                    ChatIntegrationRoute(
                        uiState = uiState,
                        onIntent = onIntent,
                        onBackClick = {
                            scope.launch { navigator.navigateBack() }
                            onSectionChange(HermesAppSection.Home)
                        },
                        onShareConversation = onShareConversation,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    HomeChatPlaceholder()
                }
            }
        }
    )
}

@Composable
private fun HomeInboxScreen(
    summaries: List<AgentInboxSummary>,
    inboxSearchQuery: String,
    inboxFilter: InboxFilter,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onConnectAgent: () -> Unit,
    onChooseAgent: () -> Unit,
    hasConnectedAgents: Boolean,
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
                title = "Hi there",
                subtitle = homeInboxActiveCountLabel(summaries.size)
            )
        }

        item {
            OutlinedTextField(
                value = inboxSearchQuery,
                onValueChange = { onIntent(ChatIntent.SetInboxSearchQuery(it)) },
                label = { Text("Search chats") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
                items(InboxFilter.entries) { filter ->
                    FilterChip(
                        selected = inboxFilter == filter,
                        onClick = { onIntent(ChatIntent.SetInboxFilter(filter)) },
                        label = { Text(filter.name) }
                    )
                }
            }
        }

        if (summaries.isEmpty()) {
            item {
                HermesGroupCard {
                    Column(
                        modifier = Modifier.padding(HermesAppTokens.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)
                    ) {
                        Text(
                            text = if (inboxSearchQuery.isNotBlank() || inboxFilter != InboxFilter.All) {
                                "No matching chats"
                            } else {
                                "No chats yet"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (hasConnectedAgents) "Start a chat" else "Connect an agent to begin",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (hasConnectedAgents) {
                                "Choose a connected agent, then send the first message. Home only shows conversations after they have messages."
                            } else {
                                "Start with guided setup. Use one gateway for all agents, or switch to advanced per-agent endpoint/API key when each agent has its own VPS/domain."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        HermesPrimaryAction(
                            label = if (hasConnectedAgents) "Choose agent" else "Connect agent",
                            onClick = if (hasConnectedAgents) onChooseAgent else onConnectAgent
                        )
                    }
                }
            }
        } else {
            item { HermesSectionLabel(text = "Chats") }
            item {
                HermesGroupCard {
                    Column(modifier = Modifier.padding(vertical = HermesAppTokens.spacing.xs)) {
                        summaries.forEachIndexed { index, summary ->
                            SummaryRow(
                                summary = summary,
                                onOpenChat = onOpenChat,
                                onPin = { pinned ->
                                    onIntent(
                                        ChatIntent.SetSessionPinned(
                                            summary.agentId,
                                            summary.sessionId,
                                            pinned
                                        )
                                    )
                                },
                                onArchive = { archived ->
                                    onIntent(
                                        ChatIntent.SetSessionArchived(
                                            summary.agentId,
                                            summary.sessionId,
                                            archived
                                        )
                                    )
                                }
                            )
                            if (index < summaries.lastIndex) {
                                HermesInsetDivider()
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SummaryRow(
    summary: AgentInboxSummary,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onPin: (Boolean) -> Unit,
    onArchive: (Boolean) -> Unit
) {
    val identity = agentVisualIdentityFor(summary.agentId, summary.agentName)
    val statusAccent = MaterialTheme.colorScheme.tertiary
    val previewText = summary.previewText.ifBlank { "Ready to chat" }
    val displayPreview = when {
        previewText.equals(summary.agentDescription, ignoreCase = true) ->
            "Ready to resume this conversation."
        else -> previewText
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenChat(summary.agentId, summary.sessionId) }
            .padding(
                horizontal = HermesAppTokens.spacing.md,
                vertical = HermesAppTokens.spacing.sm
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)
    ) {
        Box(
            modifier = Modifier.size(HermesTabLayout.avatarSize + 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(HermesTabLayout.avatarSize)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(identity.container),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = identity.initials,
                    color = identity.accent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .align(Alignment.TopEnd)
                    .background(MaterialTheme.colorScheme.background, CircleShape)
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(statusAccent)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = summary.agentName,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatInboxTime(summary.lastActivityAt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
                if (summary.pinned) {
                    HermesStatusPill(text = "Pinned", accent = MaterialTheme.colorScheme.primary)
                }
                if (summary.archived) {
                    HermesStatusPill(text = "Archived", accent = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                text = displayPreview,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        var menuOpen by rememberSaveable(summary.agentId, summary.sessionId) { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "Conversation actions")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (summary.pinned) "Unpin" else "Pin") },
                    onClick = {
                        onPin(!summary.pinned)
                        menuOpen = false
                    },
                    leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(if (summary.archived) "Unarchive" else "Archive") },
                    onClick = {
                        onArchive(!summary.archived)
                        menuOpen = false
                    },
                    leadingIcon = { Icon(Icons.Filled.Archive, contentDescription = null) }
                )
            }
        }
    }
}

@Composable
private fun AgentsScreen(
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

    LazyColumn(
        modifier = modifier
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
                        modifier = Modifier.padding(HermesAppTokens.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)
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
                    modifier = Modifier.padding(HermesAppTokens.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.md)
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
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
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

@Composable
private fun AgentHealthCard(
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
    HermesGroupCard {
        Column(
            modifier = Modifier.padding(HermesAppTokens.spacing.md),
            verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)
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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
                    items(capabilities) { capability ->
                        AssistChip(onClick = {}, label = { Text(capability) })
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
                horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm),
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
                    onClick = onRemove,
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) { Text("Remove") }
            }
        }
    }
}

private fun formatAgentCheckedAt(value: Long): String =
    if (value <= 0L) "never" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(value))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultScreen(
    uiState: ChatUiState,
    onUnlockVault: () -> Unit,
    onGeneratePairingToken: (label: String, agentType: String, capabilities: List<String>) -> Unit,
    onRevoke: (String) -> Unit,
    onUpdate: (tokenId: String, label: String, agentType: String, capabilities: List<String>) -> Unit,
    onRegenerate: (String) -> Unit,
    onLockVault: () -> Unit,
    onDismissGeneratedToken: () -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    val gatewayBase = effectiveGatewayBaseUrl(uiState)
    var label by rememberSaveable { mutableStateOf("Hermes Production Pairing") }
    var agentType by rememberSaveable { mutableStateOf("hermes") }
    var capabilities by rememberSaveable { mutableStateOf("") }
    var showMintForm by rememberSaveable { mutableStateOf(false) }
    var selectedTokenId by rememberSaveable { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val capabilityOptions = listOf("chat", "tools", "files", "voice", "calendar", "browser")
    val selectedToken = uiState.vaultPairingTokens.firstOrNull { it.tokenId == selectedTokenId }
    val tokenSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .hermesTabScreen(includeStatusBarsPadding, bottomPadding),
            contentPadding = HermesTabListPadding,
            verticalArrangement = Arrangement.spacedBy(HermesTabLayout.sectionSpacing)
        ) {
            item {
                HermesPageHeader(
                    title = "Vault",
                    subtitle = "Pairing keys and secrets, protected by device credential."
                )
            }

            if (!uiState.vaultUnlocked) {
                item {
                    HermesSectionLabel(text = "Access")
                    HermesGroupCard {
                        Column(
                            modifier = Modifier.padding(HermesAppTokens.spacing.md),
                            verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.md)
                        ) {
                            Text(
                                text = "Unlock the vault to mint pairing keys for external agents.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                            HermesPrimaryAction(label = "Unlock vault", onClick = onUnlockVault)
                        }
                    }
                }
            } else {
                item {
                    HermesSectionLabel(text = "Mint key")
                    HermesGroupCard {
                        Column(
                            modifier = Modifier.padding(HermesAppTokens.spacing.md),
                            verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.md)
                        ) {
                            Text(
                                text = "Share the generated key with your external agent. Revoke it here to disable access.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                            HermesRevealChip(
                                expanded = showMintForm,
                                expandLabel = "Generate agent key",
                                collapseLabel = "Hide key form",
                                onClick = { showMintForm = !showMintForm }
                            )
                            if (showMintForm) {
                                OutlinedTextField(
                                    value = label,
                                    onValueChange = { label = it },
                                    label = { Text("Label") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = hermesOutlinedFieldColors()
                                )
                                OutlinedTextField(
                                    value = agentType,
                                    onValueChange = { agentType = it },
                                    label = { Text("Agent type") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = hermesOutlinedFieldColors()
                                )
                                OutlinedTextField(
                                    value = capabilities,
                                    onValueChange = { capabilities = it },
                                    label = { Text("Capabilities") },
                                    placeholder = { Text("Optional, comma-separated") },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = hermesOutlinedFieldColors()
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
                                    items(capabilityOptions) { option ->
                                        FilterChip(
                                            selected = option in parseCapabilities(capabilities),
                                            onClick = {
                                                capabilities = toggleCapability(capabilities, option)
                                            },
                                            label = { Text(option) }
                                        )
                                    }
                                }
                                HermesPrimaryAction(
                                    label = "Generate agent key",
                                    onClick = {
                                        onGeneratePairingToken(
                                            label,
                                            agentType,
                                            parseCapabilities(capabilities)
                                        )
                                    }
                                )
                            }
                            uiState.lastGeneratedPairingToken?.let { token ->
                                Column(verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
                                    Text(
                                        text = "Agent key",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Text(
                                        text = token,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    HermesTertiaryAction(
                                        label = "Dismiss",
                                        onClick = onDismissGeneratedToken
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    HermesSectionLabel(text = "Issued keys")
                    HermesGroupCard {
                        if (uiState.vaultPairingTokens.isEmpty()) {
                            Text(
                                text = "No pairing tokens yet.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(HermesAppTokens.spacing.md)
                            )
                        } else {
                            Column(modifier = Modifier.padding(vertical = HermesAppTokens.spacing.xs)) {
                                uiState.vaultPairingTokens.forEachIndexed { index, token ->
                                    if (index > 0) {
                                        HermesInsetDivider()
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedTokenId = token.tokenId }
                                            .padding(
                                                horizontal = HermesAppTokens.spacing.md,
                                                vertical = HermesAppTokens.spacing.sm
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = token.label,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = token.capabilities.ifEmpty { listOf("no capabilities set") }.joinToString(" · "),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        HermesStatusPill(
                                            text = token.agentType.uppercase(),
                                            accent = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    HermesTertiaryAction(
                        label = "Lock vault",
                        onClick = onLockVault,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        selectedToken?.let { token ->
            ModalBottomSheet(
                onDismissRequest = { selectedTokenId = null },
                sheetState = tokenSheetState
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(
                            start = HermesAppTokens.spacing.md,
                            end = HermesAppTokens.spacing.md,
                            bottom = HermesAppTokens.spacing.md
                        )
                ) {
                    TokenDetailCard(
                        token = token,
                        gatewayUrl = gatewayBase,
                        onCopyTokenId = {
                            scope.launch {
                                clipboard.setPlainText("Awwal token id", token.tokenId)
                            }
                        },
                        onCopyKey = {
                            scope.launch {
                                clipboard.setPlainText("Awwal agent key", token.token)
                            }
                        },
                        onCopyConnectionJson = {
                            scope.launch {
                                clipboard.setPlainText(
                                    "Awwal connection JSON",
                                    buildAwwalConnectionJson(token, gatewayBase)
                                )
                            }
                        },
                        onSave = { newLabel, newAgentType, newCapabilities ->
                            onUpdate(token.tokenId, newLabel, newAgentType, newCapabilities)
                        },
                        onRegenerate = { onRegenerate(token.tokenId) },
                        onRevoke = {
                            selectedTokenId = null
                            onRevoke(token.tokenId)
                        },
                        onClose = { selectedTokenId = null }
                    )
                }
            }
        }
    }
}

@Composable
private fun TokenDetailCard(
    token: VaultPairingTokenUi,
    gatewayUrl: String,
    onCopyTokenId: () -> Unit,
    onCopyKey: () -> Unit,
    onCopyConnectionJson: () -> Unit,
    onSave: (String, String, List<String>) -> Unit,
    onRegenerate: () -> Unit,
    onRevoke: () -> Unit,
    onClose: () -> Unit
) {
    var editLabel by rememberSaveable(token.tokenId) { mutableStateOf(token.label) }
    var editAgentType by rememberSaveable(token.tokenId) { mutableStateOf(token.agentType) }
    var editCapabilities by rememberSaveable(token.tokenId) { mutableStateOf(formatCapabilities(token.capabilities)) }
    val capabilityOptions = listOf("chat", "tools", "files", "voice", "calendar", "browser")

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = token.label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Created ${formatInboxTime(token.createdAt)} · ${if (token.claimedAt == null) "not claimed" else "claimed"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            HermesStatusPill(
                text = if (token.claimedAt == null) "Active" else "Claimed",
                accent = if (token.claimedAt == null) MaterialTheme.colorScheme.primary else QuietWarning
            )
        }

        Button(
            onClick = onCopyConnectionJson,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Copy connection JSON")
        }
        Text(
            text = "VPS auto-claim: save the JSON on your server, then run ${buildClaimCommand(token, gatewayUrl)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Manual connect: Agents → endpoint ${defaultAgentEndpoint(token.agentType, gatewayUrl)} + bridge API key",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )

        Row(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
            OutlinedButton(onClick = onCopyKey, modifier = Modifier.weight(1f)) {
                Text("Copy key")
            }
            OutlinedButton(onClick = onCopyTokenId, modifier = Modifier.weight(1f)) {
                Text("Copy token id")
            }
        }

        HorizontalDivider(color = HermesAppTokens.borders.subtle)

        Column(verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
            Text(
                text = "Details",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedTextField(
                value = editLabel,
                onValueChange = { editLabel = it },
                label = { Text("Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            OutlinedTextField(
                value = editAgentType,
                onValueChange = { editAgentType = it },
                label = { Text("Agent type") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            OutlinedTextField(
                value = editCapabilities,
                onValueChange = { editCapabilities = it },
                label = { Text("Capabilities") },
                placeholder = { Text("Optional custom scopes") },
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
                items(capabilityOptions) { option ->
                    FilterChip(
                        selected = option in parseCapabilities(editCapabilities),
                        onClick = {
                            editCapabilities = toggleCapability(editCapabilities, option)
                        },
                        label = { Text(option) }
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    onSave(
                        editLabel,
                        editAgentType,
                        parseCapabilities(editCapabilities)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save changes")
            }
        }

        HorizontalDivider(color = HermesAppTokens.borders.subtle)

        Text(
            text = "Access",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xs)) {
            OutlinedButton(onClick = onRegenerate, modifier = Modifier.weight(1f)) {
                Text("Regenerate")
            }
            OutlinedButton(onClick = onRevoke, modifier = Modifier.weight(1f)) {
                Text("Revoke")
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text("Close")
        }
    }
}

private fun formatInboxTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val delta = now - timestamp
    val minute = 60_000L
    val hour = 60 * minute
    return when {
        delta < minute -> "now"
        delta < hour -> "${delta / minute}m"
        delta < 24 * hour -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestamp))
        else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(timestamp))
    }
}

@Composable
private fun BottomDock(
    currentSection: HermesAppSection,
    onSectionChange: (HermesAppSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = HermesAppTokens.surfaces.panel.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, HermesAppTokens.borders.subtle),
        shape = HermesAppTokens.radius.largeShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HermesAppTokens.spacing.md, vertical = HermesAppTokens.spacing.sm),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockItem(
                label = "Home",
                selected = currentSection == HermesAppSection.Home,
                icon = Icons.Filled.Home,
                onClick = { onSectionChange(HermesAppSection.Home) }
            )
            DockItem(
                label = "Agents",
                selected = currentSection == HermesAppSection.Agents,
                icon = Icons.Filled.People,
                onClick = { onSectionChange(HermesAppSection.Agents) }
            )
            DockItem(
                label = "Settings",
                selected = currentSection == HermesAppSection.Settings,
                icon = Icons.Filled.Settings,
                onClick = { onSectionChange(HermesAppSection.Settings) }
            )
        }
    }
}

@Composable
private fun WideRail(
    currentSection: HermesAppSection,
    onSectionChange: (HermesAppSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = HermesAppTokens.surfaces.panel.copy(alpha = 0.98f),
        border = BorderStroke(1.dp, HermesAppTokens.borders.subtle),
        shape = HermesAppTokens.radius.largeShape
    ) {
        NavigationRail(
            modifier = Modifier.padding(vertical = HermesAppTokens.spacing.md),
            containerColor = Color.Transparent
        ) {
            RailItem(
                label = "Home",
                selected = currentSection == HermesAppSection.Home,
                icon = Icons.Filled.Home,
                onClick = { onSectionChange(HermesAppSection.Home) }
            )
            RailItem(
                label = "Agents",
                selected = currentSection == HermesAppSection.Agents,
                icon = Icons.Filled.People,
                onClick = { onSectionChange(HermesAppSection.Agents) }
            )
            RailItem(
                label = "Settings",
                selected = currentSection == HermesAppSection.Settings,
                icon = Icons.Filled.Settings,
                onClick = { onSectionChange(HermesAppSection.Settings) }
            )
        }
    }
}

@Composable
private fun RailItem(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = label
            )
        },
        label = { Text(text = label) }
    )
}

@Composable
private fun HomeChatPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(HermesAppTokens.spacing.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HermesPageHeader(
            title = "Select a chat",
            subtitle = "Pick a conversation from the inbox to open it here on larger screens."
        )
    }
}

@Composable
private fun DockItem(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = HermesAppTokens.spacing.sm, vertical = HermesAppTokens.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xxs)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}
