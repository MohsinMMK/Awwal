package com.universal.messenger.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.graphics.vector.ImageVector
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

    val setupPage = "${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }.trimEnd('/')}/setup"
    val hasHermes = uiState.availableAgents.any { it.agentId == "hermes" }
    val isGatewayOnline = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Online
    val canDiscoverHermes = isGatewayOnline || uiState.setupHermesReady
    val progressStep = when {
        hasHermes -> 3
        canDiscoverHermes && step > 1 -> 2
        else -> step.coerceIn(0, 3)
    }

    LaunchedEffect(step) {
        if (step == 2) {
            onIntent(ChatIntent.RefreshGatewayConnectionStatus)
        }
    }

    LaunchedEffect(linkApplied, uiState.isLoading, uiState.error, hasHermes, canDiscoverHermes) {
        if (linkApplied && !uiState.isLoading && uiState.error == null && (hasHermes || canDiscoverHermes)) {
            step = if (hasHermes) 3 else 2
            linkApplied = false
        }
    }

    LaunchedEffect(hasHermes) {
        if (hasHermes && step < 3) {
            step = 3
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
                .heightIn(max = 720.dp)
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            WizardHeader(
                step = progressStep,
                hasHermes = hasHermes,
                gatewayOnline = isGatewayOnline
            )

            when (step) {
                0 -> AgentChoiceStep(
                    setupPage = setupPage,
                    onStart = { step = 1 },
                    onManual = {
                        showManualGateway = true
                        step = 1
                    }
                )

                1 -> GatewayPairingStep(
                    setupPage = setupPage,
                    pasteDraft = pasteDraft,
                    onPasteChange = { pasteDraft = it },
                    showManualGateway = showManualGateway,
                    onToggleManual = { showManualGateway = !showManualGateway },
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
                    onApplyLink = {
                        linkApplied = true
                        onIntent(ChatIntent.ApplyConnectionLink(pasteDraft))
                    },
                    onSaveGateway = {
                        onIntent(ChatIntent.UpdateGatewayCredentials(gatewayDraft, apiKeyDraft))
                        onIntent(ChatIntent.RefreshGatewayConnectionStatus)
                        step = 2
                    }
                )

                2 -> VerifyGatewayStep(
                    uiState = uiState,
                    hasHermes = hasHermes,
                    isGatewayOnline = isGatewayOnline,
                    onAddHermes = {
                        if (hasHermes) {
                            step = 3
                        } else {
                            onIntent(ChatIntent.ConnectHermesOneTap)
                        }
                    },
                    onRefresh = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) },
                    onAdvanced = {
                        onIntent(ChatIntent.OpenAgents)
                        onDismiss()
                    }
                )

                else -> ReadyToChatStep(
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

            WizardFooter(
                step = step,
                onBack = { step = (step - 1).coerceAtLeast(0) },
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun WizardHeader(
    step: Int,
    hasHermes: Boolean,
    gatewayOnline: Boolean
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
                Text(
                    text = "Awwal connects your phone to the gateway first, then gateway adds Hermes without exposing server keys.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            AssistChip(
                onClick = {},
                enabled = false,
                label = {
                    Text(if (hasHermes) "Ready" else if (gatewayOnline) "Gateway OK" else "Setup")
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (hasHermes) Icons.Filled.Verified else Icons.Filled.Cloud,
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
        LinearProgressIndicator(
            progress = { (step + 1) / 4f },
            modifier = Modifier.fillMaxWidth()
        )
        StepRail(activeStep = step)
    }
}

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
    setupPage: String,
    onStart: () -> Unit,
    onManual: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.SmartToy,
            title = "Hermes is the first agent",
            body = "Start with Hermes, then Awwal will guide you through the gateway website and the one-time setup QR."
        ) {
            HermesStatusPill(text = "Selected", accent = QuietSuccess)
        }
        PathPreview(setupPage = setupPage)
        HermesPrimaryAction(
            label = "Start secure setup",
            onClick = onStart
        )
        TextButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
            Text("I already have a gateway URL and key")
        }
    }
}

@Composable
private fun GatewayPairingStep(
    setupPage: String,
    pasteDraft: String,
    onPasteChange: (String) -> Unit,
    showManualGateway: Boolean,
    onToggleManual: () -> Unit,
    gatewayDraft: String,
    onGatewayDraftChange: (String) -> Unit,
    apiKeyDraft: String,
    onApiKeyDraftChange: (String) -> Unit,
    defaultGatewayBaseUrl: String,
    isLoading: Boolean,
    onScanSetupQr: () -> Unit,
    onApplyLink: () -> Unit,
    onSaveGateway: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.OpenInBrowser,
            title = "Generate a 15-minute setup code",
            body = "Open the setup page on another device, enter the gateway API key there, then generate the QR code. The phone only scans the final setup code."
        ) {
            HermesStatusPill(text = "Gateway-first", accent = MaterialTheme.colorScheme.primary)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = LocalHermesTokens.current.radius.largeShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.56f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Setup website",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SelectionContainer {
                    Text(
                        text = setupPage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onScanSetupQr,
                enabled = !isLoading,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text("Scan QR")
            }
            OutlinedButton(
                onClick = onToggleManual,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (showManualGateway) Icons.Filled.Key else Icons.Filled.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(if (showManualGateway) "Manual" else "Paste")
            }
        }
        OutlinedTextField(
            value = pasteDraft,
            onValueChange = onPasteChange,
            label = { Text("Paste setup link or code") },
            supportingText = {
                Text("Accepts awwal://connect?... or https://<gateway>/setup?code=...")
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = hermesOutlinedFieldColors()
        )
        HermesPrimaryAction(
            label = if (isLoading) "Applying setup link..." else "Apply setup link",
            onClick = onApplyLink,
            enabled = pasteDraft.isNotBlank() && !isLoading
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
                text = "Manual gateway fallback",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Use this when you cannot scan the generated QR. The access key is the gateway key, not the Hermes bridge or upstream key.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = gatewayDraft,
                onValueChange = onGatewayDraftChange,
                label = { Text("Gateway URL") },
                placeholder = { Text(defaultGatewayBaseUrl) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = onApiKeyDraftChange,
                label = { Text("Gateway access key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = hermesOutlinedFieldColors()
            )
            HermesPrimaryAction(
                label = if (isLoading) "Saving..." else "Save and verify gateway",
                onClick = onSaveGateway,
                enabled = gatewayDraft.isNotBlank() && !isLoading
            )
        }
    }
}

@Composable
private fun VerifyGatewayStep(
    uiState: ChatUiState,
    hasHermes: Boolean,
    isGatewayOnline: Boolean,
    onAddHermes: () -> Unit,
    onRefresh: () -> Unit,
    onAdvanced: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.Verified,
            title = if (isGatewayOnline) "Gateway is reachable" else "Verify the gateway",
            body = if (isGatewayOnline) {
                "Now Awwal can ask the gateway to register Hermes. Bridge and upstream keys stay on the server."
            } else {
                "If this stays offline, check the gateway URL, access key, and that the setup QR was freshly generated."
            }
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
                hasHermes -> "Continue to test chat"
                uiState.isLoading -> "Adding Hermes..."
                else -> "Add Hermes from gateway"
            },
            onClick = onAddHermes,
            enabled = hasHermes || (isGatewayOnline && !uiState.isLoading)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onRefresh,
                enabled = !uiState.isLoading,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Recheck")
            }
            OutlinedButton(
                onClick = onAdvanced,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Advanced")
            }
        }
    }
}

@Composable
private fun ReadyToChatStep(
    onSendTest: () -> Unit,
    onFinish: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstructionCard(
            icon = Icons.Filled.DoneAll,
            title = "Hermes is connected",
            body = "Send one test message to confirm the gateway, Hermes bridge, and streaming response path are working end to end."
        ) {
            HermesStatusPill(text = "Complete", accent = QuietSuccess)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = LocalHermesTokens.current.radius.largeShape,
            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, QuietSuccess.copy(alpha = 0.64f))
        ) {
            Text(
                text = "Next: open Hermes chat and send \"hi\". If you see a streaming response, setup is done.",
                modifier = Modifier.padding(14.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        HermesPrimaryAction(
            label = "Send test hello",
            onClick = onSendTest
        )
        TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
            Text("Finish without test")
        }
    }
}

@Composable
private fun InstructionCard(
    icon: ImageVector,
    title: String,
    body: String,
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
                Text(
                    text = body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            trailing?.invoke()
        }
    }
}

@Composable
private fun PathPreview(setupPage: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRowLine(icon = Icons.Filled.SmartToy, label = "Choose Hermes")
        FlowRowLine(icon = Icons.Filled.OpenInBrowser, label = "Open $setupPage")
        FlowRowLine(icon = Icons.Filled.Key, label = "Generate a one-time QR with the gateway API key")
        FlowRowLine(icon = Icons.Filled.QrCodeScanner, label = "Scan QR and add Hermes")
    }
}

@Composable
private fun FlowRowLine(
    icon: ImageVector,
    label: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun WizardFooter(
    step: Int,
    onBack: () -> Unit,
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
            TextButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text("Back")
            }
        } else {
            Box(modifier = Modifier)
        }
        TextButton(onClick = onDismiss) {
            Text("Later")
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.padding(start = 6.dp))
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
            detail = if (gatewayOnline) "Authenticated and reachable" else "Waiting for URL + key",
            ok = gatewayOnline
        )
        DiscoverHealthLine(
            label = "Bridge",
            detail = when {
                !gatewayOnline -> "Waiting for gateway"
                hermes == null -> "Loading discover..."
                !hermes.bridgeEnabled -> "Disabled on gateway"
                hermes.bridgeReady -> "Configured"
                else -> "Needs VPS keys"
            },
            ok = gatewayOnline && hermes?.bridgeEnabled == true && hermes.bridgeReady
        )
        DiscoverHealthLine(
            label = "Hermes",
            detail = when {
                !gatewayOnline -> "Waiting for gateway"
                hermes == null -> "Loading discover..."
                hermes.registered -> "Connected"
                hermes.upstreamHealthy -> "Ready to add"
                else -> "Upstream unreachable"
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
