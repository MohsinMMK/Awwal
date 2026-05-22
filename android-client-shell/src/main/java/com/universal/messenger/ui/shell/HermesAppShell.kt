package com.universal.messenger.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.MockAgentCatalog
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.chat.ChatTimelineItem
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.chat.ChatHeader
import com.universal.messenger.ui.chat.ChatTimeline
import com.universal.messenger.ui.chat.EmptyTimelinePlaceholder
import com.universal.messenger.ui.chat.toBubbleTimelineItems
import com.universal.messenger.ui.input.AttachmentPreviewStrip
import com.universal.messenger.ui.input.CommandChipRow
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesSurfaceCard
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import java.text.DateFormat
import java.util.Date
import kotlinx.serialization.json.JsonObject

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
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HermesDarkTokens.surfaces.app)
    ) {
        when (currentSection) {
            HermesAppSection.Home -> HomeInboxScreen(
                summaries = uiState.inboxSummaries,
                onOpenChat = { agentId, sessionId ->
                    onIntent(ChatIntent.OpenChat(agentId, sessionId))
                    onSectionChange(HermesAppSection.Chat)
                }
            )
            HermesAppSection.Agents -> AgentsScreen(
                uiState = uiState,
                onIntent = onIntent,
                onOpenChat = { agentId ->
                    onIntent(ChatIntent.OpenChat(agentId))
                    onSectionChange(HermesAppSection.Chat)
                }
            )
            HermesAppSection.Vault -> VaultScreen(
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
                onDismissGeneratedToken = { onIntent(ChatIntent.ClearGeneratedPairingToken) }
            )
            HermesAppSection.Chat -> ChatIntegrationRoute(
                uiState = uiState,
                onIntent = onIntent,
                onBackClick = { onSectionChange(HermesAppSection.Home) },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (currentSection != HermesAppSection.Chat) {
            BottomDock(
                currentSection = currentSection,
                onSectionChange = onSectionChange,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(HermesDarkTokens.spacing.md)
            )
        }
    }
}

@Composable
private fun HomeInboxScreen(
    summaries: List<AgentInboxSummary>,
    onOpenChat: (agentId: String, sessionId: String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = HermesDarkTokens.spacing.md,
                end = HermesDarkTokens.spacing.md,
                top = HermesDarkTokens.spacing.md,
                bottom = 88.dp
            ),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
    ) {
        HermesSectionHeader(
            eyebrow = "Home",
            title = "Chats and sessions",
            subtitle = "Pick up where each agent left off."
        )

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
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                Spacer(modifier = Modifier.width(HermesDarkTokens.spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.agentName,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = summary.sessionTitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                HermesStatusPill(
                    text = summary.agentStatus.uppercase(),
                    accent = accent
                )
            }

            Text(
                text = summary.previewText,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(summary.lastActivityAt)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun AgentsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String) -> Unit
) {
    var connectName by rememberSaveable { mutableStateOf("Hermes") }
    var connectEndpoint by rememberSaveable { mutableStateOf("http://10.0.2.2:3000/api/mock-agents/hermes") }
    var connectApiKey by rememberSaveable { mutableStateOf("dev-hermes-key") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = HermesDarkTokens.spacing.md,
                end = HermesDarkTokens.spacing.md,
                top = HermesDarkTokens.spacing.md,
                bottom = 88.dp
            ),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
    ) {
        HermesSectionHeader(
            eyebrow = "Agents",
            title = "Connected agents",
            subtitle = "Manage which agent is linked and open chats directly from here."
        )

        AgentProfileSelector(
            agents = uiState.availableAgents.map { it.toAgentPickerModel() }.ifEmpty { MockAgentCatalog.defaultAgents },
            selectedAgentId = uiState.activeAgentId,
            onAgentSelected = onOpenChat,
            title = "Switch or open"
        )

        HermesSurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)) {
                HermesSectionHeader(
                    eyebrow = "Connect",
                    title = "Link an existing agent",
                    subtitle = "Use endpoint + API key for an agent that already exists on your VPS."
                )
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

@Composable
private fun VaultScreen(
    uiState: ChatUiState,
    onUnlockVault: () -> Unit,
    onGeneratePairingToken: (label: String, agentType: String, capabilities: List<String>, expiresInHours: Int) -> Unit,
    onRevoke: (String) -> Unit,
    onLockVault: () -> Unit,
    onDismissGeneratedToken: () -> Unit
) {
    var label by rememberSaveable { mutableStateOf("Hermes Production Pairing") }
    var agentType by rememberSaveable { mutableStateOf("hermes") }
    var capabilities by rememberSaveable { mutableStateOf("chat,thoughts,genui") }
    var expiresInHours by rememberSaveable { mutableStateOf("24") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = HermesDarkTokens.spacing.md,
                end = HermesDarkTokens.spacing.md,
                top = HermesDarkTokens.spacing.md,
                bottom = 88.dp
            ),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
    ) {
        HermesSectionHeader(
            eyebrow = "Vault",
            title = "Pairing keys and secrets",
            subtitle = "Protected by device credential before secrets are shown."
        )

        if (!uiState.vaultUnlocked) {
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
            return
        }

        HermesSurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)) {
                HermesSectionHeader(
                    eyebrow = "Mint",
                    title = "Generate pairing key",
                    subtitle = "Share the one-time key with the external agent to connect it."
                )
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

        AssistChip(
            onClick = onLockVault,
            label = { Text("Lock vault") }
        )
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
private fun DockItem(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
