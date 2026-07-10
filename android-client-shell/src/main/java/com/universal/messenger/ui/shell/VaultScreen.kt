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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultScreen(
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

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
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
                            modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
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
                            modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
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
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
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
                                Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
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
                                modifier = Modifier.padding(LocalHermesTokens.current.spacing.md)
                            )
                        } else {
                            Column(modifier = Modifier.padding(vertical = LocalHermesTokens.current.spacing.xs)) {
                                uiState.vaultPairingTokens.forEachIndexed { index, token ->
                                    if (index > 0) {
                                        HermesInsetDivider()
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedTokenId = token.tokenId }
                                            .padding(
                                                horizontal = LocalHermesTokens.current.spacing.md,
                                                vertical = LocalHermesTokens.current.spacing.sm
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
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
                            start = LocalHermesTokens.current.spacing.md,
                            end = LocalHermesTokens.current.spacing.md,
                            bottom = LocalHermesTokens.current.spacing.md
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
}

@Composable
internal fun TokenDetailCard(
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
        verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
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

        Row(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
            OutlinedButton(onClick = onCopyKey, modifier = Modifier.weight(1f)) {
                Text("Copy key")
            }
            OutlinedButton(onClick = onCopyTokenId, modifier = Modifier.weight(1f)) {
                Text("Copy token id")
            }
        }

        HorizontalDivider(color = LocalHermesTokens.current.borders.subtle)

        Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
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

        HorizontalDivider(color = LocalHermesTokens.current.borders.subtle)

        Text(
            text = "Access",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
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
