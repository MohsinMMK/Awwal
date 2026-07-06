package com.universal.messenger.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universal.messenger.network.SetupDiscoverHermesDto
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesPrimaryAction
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.QuietSuccess
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingWizardDialog(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onDismiss: () -> Unit,
    onScanSetupQr: () -> Unit = {}
) {
    if (!uiState.showOnboarding) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by rememberSaveable { mutableIntStateOf(0) }
    var gatewayDraft by rememberSaveable(uiState.gatewayBaseUrl) { mutableStateOf(uiState.gatewayBaseUrl) }
    var apiKeyDraft by rememberSaveable(uiState.gatewayApiKey) { mutableStateOf(uiState.gatewayApiKey) }
    var pasteDraft by rememberSaveable { mutableStateOf("") }
    var linkApplied by rememberSaveable { mutableStateOf(false) }
    var showManualGateway by rememberSaveable { mutableStateOf(false) }
    var selectedAgentId by rememberSaveable { mutableStateOf("") }

    val setupPage = "${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }.trimEnd('/')}/setup"
    val selectedAgentName = if (selectedAgentId == "openclaw") "OpenClaw" else "Hermes"
    val hasSelectedAgent = uiState.availableAgents.any { it.agentId == selectedAgentId.ifBlank { "hermes" } }
    val isGatewayOnline = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Online
    val canDiscoverSelectedAgent = isGatewayOnline || uiState.setupHermesReady
    val progressStep = step.coerceIn(0, 3)

    LaunchedEffect(Unit) {
        step = 0
        pasteDraft = ""
        linkApplied = false
        showManualGateway = false
        selectedAgentId = ""
    }

    LaunchedEffect(step) {
        if (step == 2) {
            onIntent(ChatIntent.RefreshGatewayConnectionStatus)
        }
    }

    LaunchedEffect(linkApplied, uiState.isLoading, uiState.error, hasSelectedAgent, canDiscoverSelectedAgent) {
        if (linkApplied && !uiState.isLoading && uiState.error == null && (hasSelectedAgent || canDiscoverSelectedAgent)) {
            step = if (hasSelectedAgent) 3 else 2
            linkApplied = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            Surface(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 42.dp, height = 4.dp),
                shape = LocalHermesTokens.current.radius.pillShape,
                color = MaterialTheme.colorScheme.outlineVariant
            ) {}
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.68f)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WizardHeader(
                step = progressStep,
                selectedAgentName = selectedAgentName,
                gatewayOnline = isGatewayOnline,
                websiteUrl = setupPage.removeSuffix("/setup")
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (step) {
                    0 -> AgentChoiceStep(
                        selectedAgentId = selectedAgentId,
                        onSelectedAgent = { selectedAgentId = it },
                        onManual = {
                            if (selectedAgentId.isBlank()) selectedAgentId = "hermes"
                            showManualGateway = true
                            step = 1
                        }
                    )

                    1 -> GatewayPairingStep(
                        setupPage = setupPage,
                        pasteDraft = pasteDraft,
                        onPasteChange = { pasteDraft = it },
                        showManualGateway = showManualGateway,
                        gatewayDraft = gatewayDraft,
                        onGatewayDraftChange = { gatewayDraft = it },
                        apiKeyDraft = apiKeyDraft,
                        onApiKeyDraftChange = { apiKeyDraft = it },
                        defaultGatewayBaseUrl = uiState.defaultGatewayBaseUrl,
                        isLoading = uiState.isLoading,
                        onScanSetupQr = {
                            linkApplied = true
                            onScanSetupQr()
                        },

                        onSaveGateway = {
                            onIntent(ChatIntent.UpdateGatewayCredentials(gatewayDraft, apiKeyDraft))
                            onIntent(ChatIntent.RefreshGatewayConnectionStatus)
                            step = 2
                        }
                    )

                    2 -> VerifyGatewayStep(
                        uiState = uiState,
                        agentName = selectedAgentName,
                        hasAgent = hasSelectedAgent,
                        isGatewayOnline = isGatewayOnline,
                        onAddAgent = {
                            if (hasSelectedAgent) {
                                step = 3
                            } else if (selectedAgentId.ifBlank { "hermes" } == "hermes") {
                                onIntent(ChatIntent.ConnectHermesOneTap)
                            } else {
                                onIntent(ChatIntent.OpenAgents)
                                onDismiss()
                            }
                        },
                        onRefresh = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) },
                        onAdvanced = {
                            onIntent(ChatIntent.OpenAgents)
                            onDismiss()
                        }
                    )

                    else -> ReadyToChatStep(
                        agentName = selectedAgentName,
                        onSendTest = {
                            onIntent(ChatIntent.SendMessage("hi"))
                            onIntent(ChatIntent.CompleteOnboarding)
                            onDismiss()
                        },
                        onFinish = {
                            onIntent(ChatIntent.CompleteOnboarding)
                            onDismiss()
                        }
                    )
                }

                HermesFormError(message = uiState.error)
            }

            WizardFooter(
                step = step,
                canNext = when (step) {
                    0 -> selectedAgentId.isNotBlank()
                    1 -> pasteDraft.isNotBlank() && !uiState.isLoading
                    else -> true
                },
                onBack = { step = (step - 1).coerceAtLeast(0) },
                onNext = {
                    when {
                        step == 0 && selectedAgentId.isNotBlank() -> step = 1
                        step == 1 && pasteDraft.isNotBlank() -> {
                            linkApplied = true
                            onIntent(ChatIntent.ApplyConnectionLink(pasteDraft))
                        }
                    }
                },
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun WizardHeader(
    step: Int,
    selectedAgentName: String,
    gatewayOnline: Boolean,
    websiteUrl: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Connect Hermes",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

            }
            AssistChip(
                onClick = {},
                enabled = false,
                label = {
                    Text(if (gatewayOnline) "Online" else selectedAgentName)
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (gatewayOnline) Icons.Filled.Verified else Icons.Filled.Cloud,
                        contentDescription = null
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledLeadingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
        CopySetupBriefButton(agentName = selectedAgentName, websiteUrl = websiteUrl)
        LinearProgressIndicator(
            progress = { (step + 1) / 4f },
            modifier = Modifier.fillMaxWidth()
        )
        StepRail(activeStep = step)
    }
}

@Composable
private fun CopySetupBriefButton(
    agentName: String,
    websiteUrl: String
) {
    val clipboard = LocalClipboardManager.current
    val markdown = setupMarkdownBrief(agentName = agentName, websiteUrl = websiteUrl)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { clipboard.setText(AnnotatedString(markdown)) },
        shape = LocalHermesTokens.current.radius.largeShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.44f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Copy AI setup brief",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Give it to your VPS agent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "COPY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun setupMarkdownBrief(agentName: String, websiteUrl: String): String = """
# Awwal mobile setup help

I am connecting $agentName to Awwal mobile.

Please do this on my VPS:

1. SSH into the VPS.
   ```bash
   ssh root@YOUR_VPS_IP
   ```

2. Print the gateway API key.
   ```bash
   sudo awk -F= '/^GATEWAY_API_KEY=/{print ${'$'}2}' /etc/awwal/gateway.env
   ```

3. Open this website:
   $websiteUrl

4. Paste the gateway API key on the website and generate the setup QR/code.

5. Give me the setup code/link, or show me the QR so I can scan it in the Awwal app.
""".trimIndent()

@Composable
private fun StepRail(activeStep: Int) {
    val steps = listOf(
        WizardStep("Agent", Icons.Filled.SmartToy),
        WizardStep("QR", Icons.Filled.QrCodeScanner),
        WizardStep("Verify", Icons.Filled.Verified),
        WizardStep("Chat", Icons.Filled.DoneAll)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        steps.forEachIndexed { index, step ->
            val complete = index < activeStep
            val active = index == activeStep
            Surface(
                modifier = Modifier.weight(1f),
                shape = LocalHermesTokens.current.radius.largeShape,
                color = when {
                    active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    complete -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.56f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        active -> MaterialTheme.colorScheme.primary
                        complete -> QuietSuccess
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (complete) Icons.Filled.CheckCircle else step.icon,
                        contentDescription = null,
                        tint = when {
                            active -> MaterialTheme.colorScheme.primary
                            complete -> QuietSuccess
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = step.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentChoiceStep(
    selectedAgentId: String,
    onSelectedAgent: (String) -> Unit,
    onManual: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.SmartToy,
            title = "Choose agent"
        )
        AgentChoiceRow(
            label = "Hermes",
            selected = selectedAgentId == "hermes",
            onClick = { onSelectedAgent("hermes") }
        )
        AgentChoiceRow(
            label = "OpenClaw",
            selected = selectedAgentId == "openclaw",
            onClick = { onSelectedAgent("openclaw") }
        )
        TextButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
            Text("Use URL + key")
        }
    }
}

@Composable
private fun AgentChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = LocalHermesTokens.current.radius.largeShape,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun GatewayPairingStep(
    setupPage: String,
    pasteDraft: String,
    onPasteChange: (String) -> Unit,
    showManualGateway: Boolean,
    gatewayDraft: String,
    onGatewayDraftChange: (String) -> Unit,
    apiKeyDraft: String,
    onApiKeyDraftChange: (String) -> Unit,
    defaultGatewayBaseUrl: String,
    isLoading: Boolean,
    onScanSetupQr: () -> Unit,
    onSaveGateway: () -> Unit
) {
    val websiteUrl = setupPage.removeSuffix("/setup")
    val uriHandler = LocalUriHandler.current

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.OpenInBrowser,
            title = "Scan setup QR"
        )
        SetupKeyHint(websiteUrl = websiteUrl)
        OutlinedButton(
            onClick = { uriHandler.openUri(websiteUrl) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text("Website")
        }
        OutlinedButton(
            onClick = onScanSetupQr,
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Filled.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp)
            )
            Text("Scan QR")
        }
        OutlinedTextField(
            value = pasteDraft,
            onValueChange = onPasteChange,
            label = { Text("Paste code or link") },
            minLines = 3,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
            colors = hermesOutlinedFieldColors()
        )
        AnimatedVisibility(
            visible = showManualGateway,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            ManualGatewayFields(
                gatewayDraft = gatewayDraft,
                onGatewayDraftChange = onGatewayDraftChange,
                apiKeyDraft = apiKeyDraft,
                onApiKeyDraftChange = onApiKeyDraftChange,
                defaultGatewayBaseUrl = defaultGatewayBaseUrl,
                isLoading = isLoading,
                onSaveGateway = onSaveGateway
            )
        }
    }
}

@Composable
private fun SetupKeyHint(websiteUrl: String) {
    val clipboard = LocalClipboardManager.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SetupSection(
            title = "1. Get gateway key",
            body = "SSH into VPS, then run key command."
        ) {
            CopyLine(
                label = "SSH",
                value = "ssh root@YOUR_VPS_IP",
                onCopy = { clipboard.setText(AnnotatedString("ssh root@YOUR_VPS_IP")) }
            )
            CopyLine(
                label = "Command",
                value = "sudo awk -F= '/^GATEWAY_API_KEY=/{print $2}' /etc/awwal/gateway.env",
                onCopy = { clipboard.setText(AnnotatedString("sudo awk -F= '/^GATEWAY_API_KEY=/{print $2}' /etc/awwal/gateway.env")) }
            )
        }
        SetupSection(
            title = "2. Generate QR",
            body = "Open Website, paste key, generate QR, scan here."
        ) {
            CopyLine(
                label = "Website",
                value = websiteUrl,
                onCopy = { clipboard.setText(AnnotatedString(websiteUrl)) }
            )
        }
    }
}

@Composable
private fun SetupSection(
    title: String,
    body: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = LocalHermesTokens.current.radius.largeShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.56f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            content()
        }
    }
}

@Composable
private fun CopyLine(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        TextButton(onClick = onCopy) {
            Text("Copy")
        }
    }
}

@Composable
private fun ManualGatewayFields(
    gatewayDraft: String,
    onGatewayDraftChange: (String) -> Unit,
    apiKeyDraft: String,
    onApiKeyDraftChange: (String) -> Unit,
    defaultGatewayBaseUrl: String,
    isLoading: Boolean,
    onSaveGateway: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = LocalHermesTokens.current.radius.largeShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "URL + key",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = gatewayDraft,
                onValueChange = onGatewayDraftChange,
                label = { Text("URL") },
                placeholder = { Text(defaultGatewayBaseUrl) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = onApiKeyDraftChange,
                label = { Text("Access key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            HermesPrimaryAction(
                label = if (isLoading) "Saving..." else "Save",
                onClick = onSaveGateway,
                enabled = gatewayDraft.isNotBlank() && !isLoading
            )
        }
    }
}

@Composable
private fun VerifyGatewayStep(
    uiState: ChatUiState,
    agentName: String,
    hasAgent: Boolean,
    isGatewayOnline: Boolean,
    onAddAgent: () -> Unit,
    onRefresh: () -> Unit,
    onAdvanced: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.Verified,
            title = if (isGatewayOnline) "Gateway online" else "Check gateway",
            body = if (isGatewayOnline) "Ready" else "URL, key, QR"
        ) {
            HermesStatusPill(
                text = when (uiState.gatewayConnectionStatus) {
                    GatewayConnectionStatus.Online -> "Online"
                    GatewayConnectionStatus.Checking -> "Checking"
                    GatewayConnectionStatus.Offline -> "Offline"
                    GatewayConnectionStatus.Unknown -> "Not checked"
                },
                accent = if (isGatewayOnline) QuietSuccess else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DiscoverHealthLines(
            hermes = uiState.setupDiscover?.hermes,
            gatewayOnline = isGatewayOnline
        )
        uiState.setupDiscoverError?.let { error ->
            HermesFormError("Discover unavailable: $error")
        }
        HermesPrimaryAction(
            label = when {
                hasAgent -> "Test"
                uiState.isLoading -> "Adding..."
                else -> "Add $agentName"
            },
            onClick = onAddAgent,
            enabled = hasAgent || (isGatewayOnline && !uiState.isLoading)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onRefresh,
                enabled = !uiState.isLoading,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Check")
            }
            OutlinedButton(
                onClick = onAdvanced,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("More")
            }
        }
    }
}

@Composable
private fun ReadyToChatStep(
    agentName: String,
    onSendTest: () -> Unit,
    onFinish: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.DoneAll,
            title = "$agentName connected",
            body = "Send “hi”."
        )
        HermesPrimaryAction(
            label = "Send hi",
            onClick = onSendTest
        )
        TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
            Text("Finish")
        }
    }
}

@Composable
private fun InstructionCard(
    icon: ImageVector,
    title: String,
    body: String = "",
    trailing: @Composable (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = LocalHermesTokens.current.radius.largeShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = LocalHermesTokens.current.radius.mediumShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp).size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (body.isNotBlank()) {
                    Text(
                        text = body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            trailing?.invoke()
        }
    }
}


@Composable
private fun WizardFooter(
    step: Int,
    canNext: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (step > 0 && step < 3) {
            OutlinedButton(onClick = onBack) {
                Text("Back")
            }
        } else {
            Box(modifier = Modifier)
        }
        when (step) {
            0 -> Button(onClick = onNext, enabled = canNext) {
                Text("Next")
            }
            1 -> Button(onClick = onNext, enabled = canNext) {
                Text("Apply")
            }
            else -> OutlinedButton(onClick = onDismiss) {
                Text("Later")
            }
        }
    }
}

@Composable
private fun DiscoverHealthLines(
    hermes: SetupDiscoverHermesDto?,
    gatewayOnline: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DiscoverHealthLine(
            label = "Gateway",
            detail = if (gatewayOnline) "Online" else "Needs URL + key",
            ok = gatewayOnline
        )
        DiscoverHealthLine(
            label = "Bridge",
            detail = when {
                !gatewayOnline -> "Waiting"
                hermes == null -> "Loading..."
                !hermes.bridgeEnabled -> "Disabled"
                hermes.bridgeReady -> "Configured"
                else -> "Needs keys"
            },
            ok = gatewayOnline && hermes?.bridgeEnabled == true && hermes.bridgeReady
        )
        DiscoverHealthLine(
            label = "Hermes",
            detail = when {
                !gatewayOnline -> "Waiting"
                hermes == null -> "Loading..."
                hermes.registered -> "Connected"
                hermes.upstreamHealthy -> "Ready"
                else -> "Offline"
            },
            ok = hermes?.registered == true
        )
    }
}

@Composable
private fun DiscoverHealthLine(
    label: String,
    detail: String,
    ok: Boolean
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = LocalHermesTokens.current.radius.largeShape,
        color = if (ok) {
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (ok) QuietSuccess.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (ok) QuietSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    Text(
                        detail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            HermesStatusPill(
                text = if (ok) "OK" else "Check",
                accent = if (ok) QuietSuccess else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class WizardStep(
    val label: String,
    val icon: ImageVector
)
