package com.universal.messenger.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.network.SetupDiscoverHermesDto
import com.universal.messenger.network.GatewayUrlPolicy
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalIconContainer
import com.universal.messenger.ui.theme.AwwalSelectableRow
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

private const val SETUP_STEP_COUNT = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingWizardDialog(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onDismiss: () -> Unit,
    onScanSetupQr: () -> Unit = {}
) {
    if (!uiState.showOnboarding) return

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var step by rememberSaveable(uiState.setupEntryStep) {
        mutableIntStateOf(uiState.setupEntryStep.coerceIn(0, SETUP_STEP_COUNT - 1))
    }
    var selectedAgentId by rememberSaveable {
        mutableStateOf(uiState.activeAgentId.ifBlank { "hermes" })
    }
    var pasteDraft by remember(uiState.pendingConnectionLink) {
        mutableStateOf(uiState.pendingConnectionLink.orEmpty())
    }
    var showManualGateway by rememberSaveable { mutableStateOf(false) }
    var gatewayDraft by remember(uiState.gatewayBaseUrl) {
        mutableStateOf(uiState.gatewayBaseUrl)
    }
    var apiKeyDraft by remember(uiState.gatewayApiKey) {
        mutableStateOf(uiState.gatewayApiKey)
    }

    val isGatewayOnline = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Online
    val gatewayAccessVerified = isGatewayOnline && (
        uiState.gatewayApiKey.isNotBlank() ||
            uiState.gatewayUsesDeviceCredential ||
            GatewayUrlPolicy.isApprovedLocalDevelopmentBaseUrl(uiState.gatewayBaseUrl)
        )
    val selectedAgentReady = gatewayAccessVerified && (
        uiState.setupDiscover?.agents?.any { it.agentId == selectedAgentId } == true ||
            (selectedAgentId == "hermes" && uiState.setupDiscover?.hermes?.registered == true)
        )
    val selectedAgentName = uiState.availableAgents
        .firstOrNull { it.agentId == selectedAgentId }
        ?.name
        ?: selectedAgentId.replaceFirstChar { it.uppercaseChar() }
    val setupPage = "${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }.trimEnd('/')}/setup"
    val choices = remember(uiState.availableAgents) {
        setupAgentChoices(uiState.availableAgents)
    }

    LaunchedEffect(step) {
        if (step == 2) {
            onIntent(ChatIntent.RefreshGatewayConnectionStatus)
        }
    }
    LaunchedEffect(step, selectedAgentReady, uiState.isLoading) {
        if (step == 2 && selectedAgentReady && !uiState.isLoading) {
            step = 3
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SetupHeader(step = step)

            AnimatedContent(
                targetState = step,
                modifier = Modifier.weight(1f),
                label = "setupStep"
            ) { activeStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SetupStepHeading(
                        title = setupStepTitle(activeStep),
                        supporting = setupStepSupporting(activeStep, selectedAgentName)
                    )

                    when (activeStep) {
                        0 -> AgentChoiceStep(
                            choices = choices,
                            selectedAgentId = selectedAgentId,
                            onSelectedAgent = { selectedAgentId = it }
                        )

                        1 -> GatewayPairingStep(
                            setupPage = setupPage,
                            pasteDraft = pasteDraft,
                            onPasteChange = { pasteDraft = it },
                            showManualGateway = showManualGateway,
                            onToggleManualGateway = { showManualGateway = !showManualGateway },
                            gatewayDraft = gatewayDraft,
                            onGatewayDraftChange = { gatewayDraft = it },
                            apiKeyDraft = apiKeyDraft,
                            onApiKeyDraftChange = { apiKeyDraft = it },
                            defaultGatewayBaseUrl = uiState.defaultGatewayBaseUrl,
                            isLoading = uiState.isLoading,
                            onScanSetupQr = onScanSetupQr,
                            onSaveGateway = {
                                onIntent(ChatIntent.UpdateGatewayCredentials(gatewayDraft, apiKeyDraft))
                                step = 2
                            }
                        )

                        2 -> VerifyGatewayStep(
                            uiState = uiState,
                            isGatewayOnline = isGatewayOnline,
                            onRefresh = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) }
                        )

                        else -> ReadyToChatStep(agentName = selectedAgentName)
                    }

                    HermesFormError(
                        message = uiState.error,
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            SetupFooter(
                step = step,
                primaryLabel = when (step) {
                    0 -> "Continue"
                    1 -> if (pasteDraft.isNotBlank()) "Apply and check" else "Continue"
                    2 -> when {
                        selectedAgentReady -> "Continue"
                        uiState.isLoading -> "Connecting…"
                        else -> "Add $selectedAgentName"
                    }
                    else -> "Start chat"
                },
                primaryEnabled = when (step) {
                    0 -> selectedAgentId.isNotBlank()
                    1 -> (pasteDraft.isNotBlank() || isGatewayOnline) && !uiState.isLoading
                    2 -> (selectedAgentReady || gatewayAccessVerified) && !uiState.isLoading
                    else -> true
                },
                onBack = { step = (step - 1).coerceAtLeast(0) },
                onPrimary = {
                    when (step) {
                        0 -> step = if (selectedAgentReady) 3 else 1
                        1 -> {
                            if (pasteDraft.isNotBlank()) {
                                onIntent(ChatIntent.ApplyConnectionLink(pasteDraft.trim()))
                            }
                            step = 2
                        }
                        2 -> {
                            if (selectedAgentReady) {
                                step = 3
                            } else if (selectedAgentId == "hermes") {
                                onIntent(ChatIntent.ConnectHermesOneTap)
                            } else {
                                onIntent(ChatIntent.RefreshGatewayConnectionStatus)
                            }
                        }
                        else -> {
                            onIntent(ChatIntent.CompleteOnboarding)
                            onDismiss()
                            onIntent(ChatIntent.SwitchAgent(selectedAgentId))
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun SetupHeader(step: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Set up Awwal",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Step ${step + 1} of $SETUP_STEP_COUNT",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        LinearProgressIndicator(
            progress = { (step + 1) / SETUP_STEP_COUNT.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    stateDescription = "Step ${step + 1} of $SETUP_STEP_COUNT"
                }
        )
    }
}

@Composable
private fun SetupStepHeading(title: String, supporting: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = supporting,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun setupStepTitle(step: Int): String = when (step) {
    0 -> "Choose an agent"
    1 -> "Connect securely"
    2 -> "Check the connection"
    else -> "You’re ready"
}

private fun setupStepSupporting(step: Int, agentName: String): String = when (step) {
    0 -> "Awwal discovers agents through your gateway. You can add more later."
    1 -> "Scan a one-time setup QR or paste the link created by your Awwal gateway."
    2 -> "Awwal verifies the gateway and $agentName without exposing upstream keys to this phone."
    else -> "$agentName is connected. Start a conversation now or return to the app."
}

@Composable
private fun AgentChoiceStep(
    choices: List<SetupAgentChoice>,
    selectedAgentId: String,
    onSelectedAgent: (String) -> Unit
) {
    AwwalTonalGroup {
        choices.forEachIndexed { index, choice ->
            AwwalSelectableRow(
                icon = Icons.Filled.SmartToy,
                headline = choice.name,
                supporting = choice.supporting,
                selected = choice.id == selectedAgentId,
                onClick = { onSelectedAgent(choice.id) },
                trailingContent = {
                    if (choice.id == selectedAgentId) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            )
            if (index < choices.lastIndex) AwwalGroupDivider()
        }
    }
}

@Composable
private fun GatewayPairingStep(
    setupPage: String,
    pasteDraft: String,
    onPasteChange: (String) -> Unit,
    showManualGateway: Boolean,
    onToggleManualGateway: () -> Unit,
    gatewayDraft: String,
    onGatewayDraftChange: (String) -> Unit,
    apiKeyDraft: String,
    onApiKeyDraftChange: (String) -> Unit,
    defaultGatewayBaseUrl: String,
    isLoading: Boolean,
    onScanSetupQr: () -> Unit,
    onSaveGateway: () -> Unit
) {
    val uriHandler = LocalUriHandler.current

    AwwalTonalGroup(
        containerColor = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AwwalIconContainer(
                icon = Icons.Filled.QrCodeScanner,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                size = 48.dp
            )
            Text(
                text = "Use a one-time setup code",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "The QR contains only a one-time code and gateway address. Bridge and model-provider keys remain on your server.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onScanSetupQr,
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                    Text("Scan QR", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(
                    onClick = { uriHandler.openUri(setupPage) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                    Text("Setup page", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }

    OutlinedTextField(
        value = pasteDraft,
        onValueChange = onPasteChange,
        label = { Text("Setup link or code") },
        supportingText = { Text("Paste the link generated by your gateway.") },
        minLines = 2,
        maxLines = 4,
        modifier = Modifier.fillMaxWidth(),
        leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) }
    )

    TextButton(
        onClick = onToggleManualGateway
    ) {
        Text(if (showManualGateway) "Hide manual connection" else "Enter gateway details manually")
    }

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
    AwwalTonalGroup(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AwwalIconContainer(icon = Icons.Filled.Key)
                Column {
                    Text(
                        text = "Manual gateway",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Use only your Awwal gateway URL and gateway access key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedTextField(
                value = gatewayDraft,
                onValueChange = onGatewayDraftChange,
                label = { Text("Gateway URL") },
                placeholder = { Text(defaultGatewayBaseUrl) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = onApiKeyDraftChange,
                label = { Text("Gateway access key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = onSaveGateway,
                enabled = gatewayDraft.isNotBlank() && apiKeyDraft.isNotBlank() && !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isLoading) "Saving…" else "Save and check")
            }
        }
    }
}

@Composable
private fun VerifyGatewayStep(
    uiState: ChatUiState,
    isGatewayOnline: Boolean,
    onRefresh: () -> Unit
) {
    val localDevelopmentGateway = GatewayUrlPolicy.isApprovedLocalDevelopmentBaseUrl(
        uiState.gatewayBaseUrl
    )
    val gatewayAccessVerified = isGatewayOnline && (
        uiState.gatewayApiKey.isNotBlank() || localDevelopmentGateway
        )
    if (uiState.isLoading) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AwwalExpressiveLoadingIndicator(label = "Checking connection", announce = true)
            Column {
                Text(
                    text = "Checking your gateway",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "This usually takes a moment.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    AwwalTonalGroup {
        DiscoverHealthLine(
            icon = Icons.Filled.CloudDone,
            label = "Gateway",
            detail = when {
                !isGatewayOnline -> "Connection required"
                localDevelopmentGateway && uiState.gatewayApiKey.isBlank() ->
                    "Online · local development mode"
                uiState.gatewayApiKey.isNotBlank() -> "Online and authenticated"
                else -> "Access key required"
            },
            ok = gatewayAccessVerified
        )
        AwwalGroupDivider()
        DiscoverHealthLine(
            icon = Icons.Filled.Link,
            label = "Server bridge",
            detail = bridgeDetail(uiState.setupDiscover?.hermes, gatewayAccessVerified),
            ok = gatewayAccessVerified && uiState.setupDiscover?.hermes?.bridgeReady == true
        )
        AwwalGroupDivider()
        DiscoverHealthLine(
            icon = Icons.Filled.SmartToy,
            label = "Hermes",
            detail = hermesDetail(uiState.setupDiscover?.hermes, gatewayAccessVerified),
            ok = uiState.setupDiscover?.hermes?.registered == true ||
                uiState.setupDiscover?.agents?.any { it.agentId == "hermes" } == true
        )
    }

    uiState.setupDiscoverError?.let { error ->
        HermesFormError(
            message = "Gateway discovery is unavailable: $error",
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }

    OutlinedButton(
        onClick = onRefresh,
        enabled = !uiState.isLoading,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.Refresh, contentDescription = null)
        Text("Check again", modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun DiscoverHealthLine(
    icon: ImageVector,
    label: String,
    detail: String,
    ok: Boolean
) {
    val tokens = LocalHermesTokens.current
    ListItem(
        leadingContent = {
            AwwalIconContainer(
                icon = icon,
                containerColor = if (ok) {
                    tokens.semantic.successContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (ok) {
                    tokens.semantic.success
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        },
        supportingContent = {
            Text(
                text = detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Text(
                text = if (ok) "Ready" else "Check",
                style = MaterialTheme.typography.labelLarge,
                color = if (ok) tokens.semantic.success else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Text(label, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ReadyToChatStep(agentName: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            modifier = Modifier.size(104.dp),
            shape = CircleShape,
            color = LocalHermesTokens.current.semantic.successContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = LocalHermesTokens.current.semantic.success
                )
            }
        }
        Text(
            text = "$agentName is connected",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Awwal will use the gateway for messages, activity, approvals, and supported tools.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SetupFooter(
    step: Int,
    primaryLabel: String,
    primaryEnabled: Boolean,
    onBack: () -> Unit,
    onPrimary: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (step > 0) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                Text("Back", modifier = Modifier.padding(start = 6.dp))
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        Button(
            onClick = onPrimary,
            enabled = primaryEnabled,
            modifier = Modifier.weight(1.35f)
        ) {
            Text(primaryLabel)
        }
    }
}

private fun bridgeDetail(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): String = when {
    !gatewayOnline -> "Waiting for gateway"
    hermes == null -> "Checking server configuration"
    !hermes.bridgeEnabled -> "Not enabled on server"
    hermes.bridgeReady -> "Configured on server"
    else -> "Server configuration required"
}

private fun hermesDetail(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): String = when {
    !gatewayOnline -> "Waiting for gateway"
    hermes == null -> "Checking availability"
    hermes.registered -> "Connected through gateway"
    hermes.upstreamHealthy -> "Available to add"
    else -> "Unavailable"
}

private fun setupAgentChoices(agents: List<AgentEntity>): List<SetupAgentChoice> {
    val connected = agents.map {
        SetupAgentChoice(
            id = it.agentId,
            name = it.name,
            supporting = it.description.ifBlank { "Available from your gateway" }
        )
    }
    return (
        listOf(
            SetupAgentChoice(
                id = "hermes",
                name = "Hermes",
                supporting = "Primary Awwal agent with streaming, tools, and approvals"
            )
        ) + connected
        ).distinctBy { it.id }
}

private data class SetupAgentChoice(
    val id: String,
    val name: String,
    val supporting: String
)
