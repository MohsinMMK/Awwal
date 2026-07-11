package com.universal.messenger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalActionRow
import com.universal.messenger.ui.theme.AwwalIconContainer
import com.universal.messenger.ui.theme.AwwalSectionTitle
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesTabListPadding
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.VaultPairingTokenUi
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
    onNavigateBack: () -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    var createSheetOpen by rememberSaveable { mutableStateOf(false) }
    var selectedTokenId by rememberSaveable { mutableStateOf<String?>(null) }
    var revealGeneratedSecret by rememberSaveable { mutableStateOf(false) }
    val selectedToken = uiState.vaultPairingTokens.firstOrNull {
        it.tokenId == selectedTokenId
    }
    val gatewayBase = effectiveGatewayBaseUrl(uiState)
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    fun copyText(label: String, text: String, sensitive: Boolean, feedback: String) {
        scope.launch {
            clipboard.setPlainText(label, text, sensitive)
            snackbarHostState.showSnackbar(feedback)
        }
    }

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Text(
                            text = "Vault",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    actions = {
                        if (uiState.vaultUnlocked) {
                            IconButton(onClick = onLockVault) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "Lock vault"
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    windowInsets = if (includeStatusBarsPadding) {
                        TopAppBarDefaults.windowInsets
                    } else {
                        WindowInsets(0, 0, 0, 0)
                    }
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = HermesTabLayout.horizontalPadding,
                            end = HermesTabLayout.horizontalPadding,
                            bottom = bottomPadding
                        ),
                    contentPadding = HermesTabListPadding,
                    verticalArrangement = Arrangement.spacedBy(HermesTabLayout.sectionSpacing)
                ) {
                    item {
                        Text(
                            text = "Pair agents without putting upstream credentials on this phone.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!uiState.vaultUnlocked) {
                        item {
                            VaultLockedState(
                                onUnlockVault = onUnlockVault,
                                modifier = Modifier.fillParentMaxHeight(0.68f)
                            )
                        }
                    } else {
                        item {
                            AwwalSectionTitle(text = "Pairing access")
                            AwwalTonalGroup {
                                AwwalActionRow(
                                    icon = Icons.Filled.Add,
                                    headline = "Create pairing key",
                                    supporting = "Generate a one-time server-side agent credential.",
                                    onClick = { createSheetOpen = true }
                                )
                            }
                        }

                        uiState.lastGeneratedPairingToken?.let { secret ->
                            item {
                                GeneratedSecretCard(
                                    secret = secret,
                                    revealed = revealGeneratedSecret,
                                    onToggleReveal = {
                                        revealGeneratedSecret = !revealGeneratedSecret
                                    },
                                    onCopy = {
                                        copyText(
                                            "Awwal pairing key",
                                            secret,
                                            sensitive = true,
                                            feedback = "Pairing key copied"
                                        )
                                    },
                                    onDismiss = {
                                        revealGeneratedSecret = false
                                        onDismissGeneratedToken()
                                    }
                                )
                            }
                        }

                        item { AwwalSectionTitle(text = "Issued keys") }
                        if (uiState.vaultPairingTokens.isEmpty()) {
                            item {
                                Text(
                                    text = "No pairing keys yet.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp)
                                )
                            }
                        } else {
                            items(
                                items = uiState.vaultPairingTokens,
                                key = { it.tokenId }
                            ) { token ->
                                AwwalTonalGroup {
                                    AwwalActionRow(
                                        icon = Icons.Filled.VpnKey,
                                        headline = token.label,
                                        supporting = tokenSummary(token),
                                        onClick = { selectedTokenId = token.tokenId },
                                        trailingContent = {
                                            HermesStatusPill(
                                                text = if (token.claimedAt == null) "Active" else "Claimed",
                                                accent = if (token.claimedAt == null) {
                                                    LocalHermesTokens.current.semantic.success
                                                } else {
                                                    LocalHermesTokens.current.semantic.warning
                                                },
                                                containerColor = if (token.claimedAt == null) {
                                                    LocalHermesTokens.current.semantic.successContainer
                                                } else {
                                                    LocalHermesTokens.current.semantic.warningContainer
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding)
            )
        }
    }

    if (createSheetOpen) {
        CreatePairingKeySheet(
            onDismiss = { createSheetOpen = false },
            onGenerate = { label, agentType ->
                createSheetOpen = false
                onGeneratePairingToken(label, agentType, emptyList())
            }
        )
    }

    selectedToken?.let { token ->
        TokenDetailSheet(
            token = token,
            onDismiss = { selectedTokenId = null },
            onCopyTokenId = {
                copyText(
                    "Awwal token id",
                    token.tokenId,
                    sensitive = false,
                    feedback = "Token ID copied"
                )
            },
            onCopyKey = {
                copyText(
                    "Awwal pairing key",
                    token.token,
                    sensitive = true,
                    feedback = "Pairing key copied"
                )
            },
            onCopyConnectionJson = {
                copyText(
                    "Awwal connection bundle",
                    buildAwwalConnectionJson(token, gatewayBase),
                    sensitive = true,
                    feedback = "Connection bundle copied"
                )
            },
            onSave = { label, agentType ->
                onUpdate(token.tokenId, label, agentType, token.capabilities)
            },
            onRegenerate = { onRegenerate(token.tokenId) },
            onRevoke = {
                selectedTokenId = null
                onRevoke(token.tokenId)
            }
        )
    }
}

@Composable
private fun VaultLockedState(
    onUnlockVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AwwalIconContainer(
            icon = Icons.Filled.Shield,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            size = 72.dp
        )
        Text(
            text = "Vault locked",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 18.dp)
        )
        Text(
            text = "Unlock with your device credential to manage pairing access.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 18.dp)
        )
        Button(
            onClick = onUnlockVault,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Unlock vault")
        }
    }
}

@Composable
private fun GeneratedSecretCard(
    secret: String,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    AwwalTonalGroup(
        containerColor = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "Pairing key created",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss")
                }
            }
            Text(
                text = if (revealed) secret else maskedSecret(secret),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = if (revealed) 4 else 1,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedButton(
                onClick = onToggleReveal,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = null
                )
                Text(
                    text = if (revealed) "Hide key" else "Reveal key",
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            Button(
                onClick = onCopy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Text("Copy key", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreatePairingKeySheet(
    onDismiss: () -> Unit,
    onGenerate: (label: String, agentType: String) -> Unit
) {
    var label by rememberSaveable { mutableStateOf("Hermes pairing") }
    var agentType by rememberSaveable { mutableStateOf("hermes") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = LocalHermesTokens.current.spacing.lg,
                    end = LocalHermesTokens.current.spacing.lg,
                    bottom = LocalHermesTokens.current.spacing.xl
                ),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
        ) {
            Text(
                text = "Create pairing key",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "The gateway decides the supported capabilities. Upstream and provider keys stay on the server.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(80) },
                label = { Text("Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = agentType,
                onValueChange = { agentType = it.take(60) },
                label = { Text("Agent type") },
                supportingText = { Text("For example, hermes.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onGenerate(label.trim(), agentType.trim()) },
                enabled = label.isNotBlank() && agentType.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Generate key")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TokenDetailSheet(
    token: VaultPairingTokenUi,
    onDismiss: () -> Unit,
    onCopyTokenId: () -> Unit,
    onCopyKey: () -> Unit,
    onCopyConnectionJson: () -> Unit,
    onSave: (String, String) -> Unit,
    onRegenerate: () -> Unit,
    onRevoke: () -> Unit
) {
    var revealSecret by rememberSaveable(token.tokenId) { mutableStateOf(false) }
    var editLabel by rememberSaveable(token.tokenId) { mutableStateOf(token.label) }
    var editAgentType by rememberSaveable(token.tokenId) { mutableStateOf(token.agentType) }
    var confirmRegenerate by rememberSaveable(token.tokenId) { mutableStateOf(false) }
    var confirmRevoke by rememberSaveable(token.tokenId) { mutableStateOf(false) }

    if (confirmRegenerate) {
        AlertDialog(
            onDismissRequest = { confirmRegenerate = false },
            title = { Text("Regenerate pairing key?") },
            text = { Text("The current key will stop working. Update the server-side agent with the new key.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRegenerate = false
                        revealSecret = false
                        onRegenerate()
                    }
                ) { Text("Regenerate") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRegenerate = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmRevoke) {
        AlertDialog(
            onDismissRequest = { confirmRevoke = false },
            title = { Text("Revoke pairing key?") },
            text = { Text("The connected agent will lose access immediately.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRevoke = false
                        onRevoke()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Revoke") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevoke = false }) { Text("Cancel") }
            }
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = LocalHermesTokens.current.spacing.lg,
                    end = LocalHermesTokens.current.spacing.lg,
                    bottom = LocalHermesTokens.current.spacing.xl
                ),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
        ) {
            Text(
                text = token.label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = tokenSummary(token),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Pairing key",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (revealSecret) token.token else maskedSecret(token.token),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (revealSecret) 5 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    OutlinedButton(
                        onClick = { revealSecret = !revealSecret },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (revealSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = null
                        )
                        Text(
                            text = if (revealSecret) "Hide key" else "Reveal key",
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                    Button(
                        onClick = onCopyKey,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Text("Copy key", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            OutlinedButton(
                onClick = onCopyConnectionJson,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Copy connection bundle")
            }
            OutlinedButton(
                onClick = onCopyTokenId,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Copy token ID")
            }

            Text(
                text = "Details",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = editLabel,
                onValueChange = { editLabel = it.take(80) },
                label = { Text("Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = editAgentType,
                onValueChange = { editAgentType = it.take(60) },
                label = { Text("Agent type") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (token.capabilities.isNotEmpty()) {
                Text(
                    text = "Gateway capabilities: ${token.capabilities.joinToString(" · ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = { onSave(editLabel.trim(), editAgentType.trim()) },
                enabled = editLabel.isNotBlank() && editAgentType.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save changes")
            }

            Text(
                text = "Access",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(
                onClick = { confirmRegenerate = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Text("Regenerate key", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(
                onClick = { confirmRevoke = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Revoke key",
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun maskedSecret(secret: String): String =
    if (secret.isBlank()) "Not available" else "•••• •••• •••• ${secret.takeLast(4)}"

private fun tokenSummary(token: VaultPairingTokenUi): String {
    val state = if (token.claimedAt == null) "Not claimed" else "Claimed"
    return "${token.agentType.replaceFirstChar { it.uppercase() }} · $state"
}
