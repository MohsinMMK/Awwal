package com.universal.messenger.ui.shell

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.MockAgentCatalog
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesSurfaceCard
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

enum class HermesAppSection {
    Home,
    Agents,
    Vault,
    Chat
}

@Composable
fun HermesAppShell(
    uiState: ChatUiState,
    currentSection: HermesAppSection,
    onSectionChange: (HermesAppSection) -> Unit,
    onIntent: (ChatIntent) -> Unit,
    onUnlockVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val topLevelSection = if (currentSection == HermesAppSection.Chat) {
        HermesAppSection.Home
    } else {
        currentSection
    }

    NavigationSuiteScaffold(
        modifier = modifier
            .fillMaxSize()
            .background(HermesDarkTokens.surfaces.app),
        containerColor = HermesDarkTokens.surfaces.app,
        navigationSuiteItems = {
            item(
                selected = topLevelSection == HermesAppSection.Home,
                onClick = { onSectionChange(HermesAppSection.Home) },
                icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                label = { Text("Home") }
            )
            item(
                selected = topLevelSection == HermesAppSection.Agents,
                onClick = { onSectionChange(HermesAppSection.Agents) },
                icon = { Icon(Icons.Filled.People, contentDescription = "Agents") },
                label = { Text("Agents") }
            )
            item(
                selected = topLevelSection == HermesAppSection.Vault,
                onClick = { onSectionChange(HermesAppSection.Vault) },
                icon = { Icon(Icons.Filled.VpnKey, contentDescription = "Vault") },
                label = { Text("Vault") }
            )
        }
    ) {
        when (topLevelSection) {
            HermesAppSection.Home,
            HermesAppSection.Chat -> HomeAdaptiveScaffold(
                uiState = uiState,
                currentSection = currentSection,
                onIntent = onIntent,
                onSectionChange = onSectionChange
            )
            HermesAppSection.Agents -> SectionPane(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(HermesDarkTokens.spacing.md)
            ) {
                AgentsScreen(
                    uiState = uiState,
                    onIntent = onIntent,
                    onOpenChat = { agentId ->
                        onIntent(ChatIntent.OpenChat(agentId))
                        onSectionChange(HermesAppSection.Chat)
                    },
                    bottomPadding = HermesDarkTokens.spacing.lg,
                    includeStatusBarsPadding = true
                )
            }
            HermesAppSection.Vault -> SectionPane(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(HermesDarkTokens.spacing.md)
            ) {
                VaultScreen(
                    uiState = uiState,
                    onUnlockVault = onUnlockVault,
                    onGeneratePairingToken = { label, agentType, capabilities, expiresInHours ->
                        onIntent(
                            ChatIntent.GeneratePairingToken(
                                label = label,
                                agentType = agentType,
                                capabilities = capabilities,
                                expiresInHours = expiresInHours
                            )
                        )
                    },
                    onRevoke = { onIntent(ChatIntent.RevokePairingToken(it)) },
                    onLockVault = { onIntent(ChatIntent.LockVault) },
                    onDismissGeneratedToken = { onIntent(ChatIntent.ClearGeneratedPairingToken) },
                    bottomPadding = HermesDarkTokens.spacing.lg,
                    includeStatusBarsPadding = true
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun HomeAdaptiveScaffold(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    currentSection: HermesAppSection,
    onSectionChange: (HermesAppSection) -> Unit,
) {
    if (currentSection != HermesAppSection.Chat) {
        SectionPane(
            modifier = Modifier
                .fillMaxSize()
                .padding(HermesDarkTokens.spacing.md)
        ) {
            HomeInboxScreen(
                summaries = uiState.inboxSummaries,
                onOpenChat = { agentId, sessionId ->
                    onIntent(ChatIntent.OpenChat(agentId, sessionId))
                    onSectionChange(HermesAppSection.Chat)
                },
                bottomPadding = HermesDarkTokens.spacing.lg,
                includeStatusBarsPadding = true
            )
        }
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
        modifier = Modifier
            .fillMaxSize()
            .padding(HermesDarkTokens.spacing.md),
        listPane = {
            AnimatedPane {
                SectionPane(modifier = Modifier.fillMaxSize()) {
                    HomeInboxScreen(
                        summaries = uiState.inboxSummaries,
                        onOpenChat = { agentId, sessionId ->
                            onIntent(ChatIntent.OpenChat(agentId, sessionId))
                            onSectionChange(HermesAppSection.Chat)
                        },
                        bottomPadding = HermesDarkTokens.spacing.lg,
                        includeStatusBarsPadding = true
                    )
                }
            }
        },
        detailPane = {
            AnimatedPane {
                SectionPane(modifier = Modifier.fillMaxSize()) {
                    if (currentSection == HermesAppSection.Chat) {
                        ChatIntegrationRoute(
                            uiState = uiState,
                            onIntent = onIntent,
                            onBackClick = {
                                scope.launch { navigator.navigateBack() }
                                onSectionChange(HermesAppSection.Home)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        HomeChatPlaceholder()
                    }
                }
            }
        }
    )
}

@Composable
private fun HomeInboxScreen(
    summaries: List<AgentInboxSummary>,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean
) {
    val connectedCount = summaries.size
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (includeStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(
                start = HermesDarkTokens.spacing.md,
                end = HermesDarkTokens.spacing.md,
                top = HermesDarkTokens.spacing.sm,
                bottom = bottomPadding
            ),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
    ) {
        HermesSectionHeader(
            eyebrow = "Home",
            title = "Messages",
            subtitle = "Resume the right agent without digging through setup."
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HermesStatusPill(
                text = "$connectedCount active",
                accent = MaterialTheme.colorScheme.primary
            )
            HermesStatusPill(
                text = "Ready now",
                accent = HermesDarkTokens.borders.default
            )
        }

        if (summaries.isEmpty()) {
            HermesSurfaceCard {
                HermesSectionHeader(
                    eyebrow = "No chats yet",
                    title = "Connect an agent to begin",
                    subtitle = "Use Agents or Vault to link Hermes, OpenClaw, or another external agent."
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm),
            contentPadding = PaddingValues(bottom = HermesDarkTokens.spacing.xxl)
        ) {
            items(summaries, key = { "${it.agentId}:${it.sessionId}" }) { summary ->
                SummaryCard(summary = summary, onOpenChat = onOpenChat)
            }
        }
    }
}

@Composable
private fun SummaryCard(
    summary: AgentInboxSummary,
    onOpenChat: (agentId: String, sessionId: String) -> Unit
) {
    val accent = when (summary.agentId) {
        "openclaw" -> HermesDarkTokens.borders.focus
        "aether" -> QuietWarning
        else -> MaterialTheme.colorScheme.primary
    }
    val secondaryLabel = summary.sessionTitle
        .takeIf { it.isNotBlank() && !it.equals(summary.agentName, ignoreCase = true) }
        ?: summary.agentDescription
    val previewText = summary.previewText.ifBlank { "Ready to chat" }
    val displayPreview = when {
        previewText.equals(secondaryLabel, ignoreCase = true) ->
            "Ready to resume this conversation."
        previewText.equals(summary.agentDescription, ignoreCase = true) ->
            "Ready to resume this conversation."
        else -> previewText
    }
    Surface(
        onClick = { onOpenChat(summary.agentId, summary.sessionId) },
        color = HermesDarkTokens.surfaces.panel,
        border = BorderStroke(1.dp, HermesDarkTokens.borders.subtle),
        shape = HermesDarkTokens.radius.largeShape
    ) {
        Column(
            modifier = Modifier.padding(HermesDarkTokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = summary.agentName.take(1).uppercase(),
                        color = accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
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

                    if (!secondaryLabel.isNullOrBlank()) {
                        Text(
                            text = secondaryLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HermesStatusPill(
                        text = summary.agentStatus.replaceFirstChar { it.uppercase() },
                        accent = accent
                    )
                }
            }

            Text(
                text = displayPreview,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AgentsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String) -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean
) {
    var connectName by rememberSaveable { mutableStateOf("Hermes") }
    var connectEndpoint by rememberSaveable { mutableStateOf("http://10.0.2.2:3000/api/mock-agents/hermes") }
    var connectApiKey by rememberSaveable { mutableStateOf("dev-hermes-key") }
    var showConnectForm by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(if (includeStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(
                start = HermesDarkTokens.spacing.md,
                end = HermesDarkTokens.spacing.md,
                top = HermesDarkTokens.spacing.sm,
                bottom = bottomPadding
            ),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md),
        contentPadding = PaddingValues(bottom = HermesDarkTokens.spacing.xxl)
    ) {
        item {
            HermesSectionHeader(
                eyebrow = "Agents",
                title = "Connected agents",
                subtitle = "Switch fast, connect quietly, and keep setup out of the chat flow."
            )
        }

        item {
            AgentProfileSelector(
                agents = uiState.availableAgents.map { it.toAgentPickerModel() }.ifEmpty { MockAgentCatalog.defaultAgents },
                selectedAgentId = uiState.activeAgentId,
                onAgentSelected = onOpenChat,
                title = "Switch or open"
            )
        }

        item {
            HermesSurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)) {
                    HermesSectionHeader(
                        eyebrow = "Connect",
                        title = "Link an existing agent",
                        subtitle = "Keep setup tucked away until you need it, like a real messaging app."
                    )
                    AssistChip(
                        onClick = { showConnectForm = !showConnectForm },
                        label = { Text(if (showConnectForm) "Hide connect form" else "Connect new agent") },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = HermesDarkTokens.surfaces.panelRaised,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    if (showConnectForm) {
                        OutlinedTextField(
                            value = connectName,
                            onValueChange = { connectName = it },
                            label = { Text("Agent name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HermesDarkTokens.borders.focus,
                                unfocusedBorderColor = HermesDarkTokens.borders.subtle
                            )
                        )
                        OutlinedTextField(
                            value = connectEndpoint,
                            onValueChange = { connectEndpoint = it },
                            label = { Text("Endpoint") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HermesDarkTokens.borders.focus,
                                unfocusedBorderColor = HermesDarkTokens.borders.subtle
                            )
                        )
                        OutlinedTextField(
                            value = connectApiKey,
                            onValueChange = { connectApiKey = it },
                            label = { Text("API key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HermesDarkTokens.borders.focus,
                                unfocusedBorderColor = HermesDarkTokens.borders.subtle
                            )
                        )
                        uiState.error?.let { error ->
                            Text(
                                text = error,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        AssistChip(
                            onClick = { onIntent(ChatIntent.ConnectAgent(connectName, connectEndpoint, connectApiKey)) },
                            label = { Text("Connect agent") },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                labelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultScreen(
    uiState: ChatUiState,
    onUnlockVault: () -> Unit,
    onGeneratePairingToken: (label: String, agentType: String, capabilities: List<String>, expiresInHours: Int) -> Unit,
    onRevoke: (String) -> Unit,
    onLockVault: () -> Unit,
    onDismissGeneratedToken: () -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean
) {
    var label by rememberSaveable { mutableStateOf("Hermes Production Pairing") }
    var agentType by rememberSaveable { mutableStateOf("hermes") }
    var capabilities by rememberSaveable { mutableStateOf("chat,thoughts,genui") }
    var expiresInHours by rememberSaveable { mutableStateOf("24") }
    var showMintForm by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(if (includeStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(
                start = HermesDarkTokens.spacing.md,
                end = HermesDarkTokens.spacing.md,
                top = HermesDarkTokens.spacing.sm,
                bottom = bottomPadding
            ),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md),
        contentPadding = PaddingValues(bottom = HermesDarkTokens.spacing.xxl)
    ) {
        item {
            HermesSectionHeader(
                eyebrow = "Vault",
                title = "Pairing keys and secrets",
                subtitle = "Protected by device credential and kept separate from conversation screens."
            )
        }

        if (!uiState.vaultUnlocked) {
            item {
                HermesSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)) {
                        HermesSectionHeader(
                            eyebrow = "Locked",
                            title = "Unlock vault to mint keys",
                            subtitle = "Use biometrics or device PIN to protect provisioning."
                        )
                        AssistChip(
                            onClick = onUnlockVault,
                            label = { Text("Unlock vault") },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                labelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
        } else {
            item {
                HermesSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)) {
                        HermesSectionHeader(
                            eyebrow = "Mint",
                            title = "Generate pairing key",
                            subtitle = "Share the one-time key with the external agent to connect it."
                        )
                        AssistChip(
                            onClick = { showMintForm = !showMintForm },
                            label = { Text(if (showMintForm) "Hide key form" else "Generate pairing key") },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = HermesDarkTokens.surfaces.panelRaised,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        if (showMintForm) {
                            OutlinedTextField(
                                value = label,
                                onValueChange = { label = it },
                                label = { Text("Label") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = agentType,
                                onValueChange = { agentType = it },
                                label = { Text("Agent type") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = capabilities,
                                onValueChange = { capabilities = it },
                                label = { Text("Capabilities, comma-separated") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = expiresInHours,
                                onValueChange = { expiresInHours = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Expires in hours") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            AssistChip(
                                onClick = {
                                    onGeneratePairingToken(
                                        label,
                                        agentType,
                                        capabilities.split(',').map { it.trim() }.filter { it.isNotBlank() },
                                        expiresInHours.toIntOrNull() ?: 24
                                    )
                                },
                                label = { Text("Generate key") },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    labelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                        uiState.lastGeneratedPairingToken?.let { token ->
                            HermesSurfaceCard(
                                containerColor = HermesDarkTokens.surfaces.panelRaised,
                                borderColor = HermesDarkTokens.borders.focus
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.xs)) {
                                    Text(
                                        text = "One-time key",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Text(
                                        text = token,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    AssistChip(
                                        onClick = onDismissGeneratedToken,
                                        label = { Text("Dismiss") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                HermesSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)) {
                        HermesSectionHeader(
                            eyebrow = "Issued",
                            title = "Recent pairing tokens",
                            subtitle = "Tokens are displayed once and can be revoked from here."
                        )
                        if (uiState.vaultPairingTokens.isEmpty()) {
                            Text(
                                text = "No pairing tokens yet.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            uiState.vaultPairingTokens.forEach { token ->
                                HermesSurfaceCard(
                                    containerColor = HermesDarkTokens.surfaces.panelRaised,
                                    borderColor = HermesDarkTokens.borders.subtle
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.xs)) {
                                        Text(
                                            text = token.label,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = token.agentType.uppercase(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        AssistChip(
                                            onClick = { onRevoke(token.tokenId) },
                                            label = { Text("Revoke") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                AssistChip(
                    onClick = onLockVault,
                    label = { Text("Lock vault") }
                )
            }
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
        color = HermesDarkTokens.surfaces.panel.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, HermesDarkTokens.borders.subtle),
        shape = HermesDarkTokens.radius.largeShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HermesDarkTokens.spacing.md, vertical = HermesDarkTokens.spacing.sm),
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
                label = "Vault",
                selected = currentSection == HermesAppSection.Vault,
                icon = Icons.Filled.VpnKey,
                onClick = { onSectionChange(HermesAppSection.Vault) }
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
        color = HermesDarkTokens.surfaces.panel.copy(alpha = 0.98f),
        border = BorderStroke(1.dp, HermesDarkTokens.borders.subtle),
        shape = HermesDarkTokens.radius.largeShape
    ) {
        NavigationRail(
            modifier = Modifier.padding(vertical = HermesDarkTokens.spacing.md),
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
                label = "Vault",
                selected = currentSection == HermesAppSection.Vault,
                icon = Icons.Filled.VpnKey,
                onClick = { onSectionChange(HermesAppSection.Vault) }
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
private fun SectionPane(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        color = HermesDarkTokens.surfaces.panel,
        border = BorderStroke(1.dp, HermesDarkTokens.borders.subtle),
        shape = HermesDarkTokens.radius.largeShape
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun HomeChatPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(HermesDarkTokens.spacing.lg),
        contentAlignment = Alignment.Center
    ) {
        HermesSurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)) {
                HermesSectionHeader(
                    eyebrow = "Chat detail",
                    title = "Select a chat to open it here",
                    subtitle = "The official list-detail flow keeps your inbox visible while the conversation docks beside it on larger Android windows."
                )
            }
        }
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
            .padding(horizontal = HermesDarkTokens.spacing.sm, vertical = HermesDarkTokens.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.xxs)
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
