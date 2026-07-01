package com.universal.messenger.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.universal.messenger.network.SetupDiscoverHermesDto
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.QuietSuccess
import com.universal.messenger.ui.theme.HermesPrimaryAction
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

@Composable
fun OnboardingWizardDialog(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onDismiss: () -> Unit,
    onScanSetupQr: () -> Unit = {}
) {
    if (!uiState.showOnboarding) return

    var step by rememberSaveable { mutableIntStateOf(0) }
    var gatewayDraft by rememberSaveable(uiState.gatewayBaseUrl) { mutableStateOf(uiState.gatewayBaseUrl) }
    var apiKeyDraft by rememberSaveable(uiState.gatewayApiKey) { mutableStateOf(uiState.gatewayApiKey) }
    var pasteDraft by rememberSaveable { mutableStateOf("") }
    var linkApplied by rememberSaveable { mutableStateOf(false) }
    val setupPage = "${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }.trimEnd('/')}/setup"
    val hasHermes = uiState.availableAgents.any { it.agentId == "hermes" }
    val isGatewayOnline = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Online
    val canDiscoverHermes = isGatewayOnline || uiState.setupHermesReady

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .imePadding()
                .navigationBarsPadding(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Welcome to Awwal", style = MaterialTheme.typography.headlineSmall)
                LinearProgressIndicator(
                    progress = { (step + 1) / 4f },
                    modifier = Modifier.fillMaxWidth()
                )

                when (step) {
                    0 -> {
                        Text(
                            "Guided setup connects the phone to an Awwal gateway first. If all agents live behind one VPS/domain, use the setup link. If each agent has its own VPS/domain, use Advanced per-agent setup after gateway setup.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Setup page: $setupPage",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                        OutlinedTextField(
                            value = pasteDraft,
                            onValueChange = { pasteDraft = it },
                            label = { Text("Paste setup link") },
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        HermesPrimaryAction(
                            label = "Scan setup QR",
                            onClick = {
                                linkApplied = true
                                onScanSetupQr()
                            },
                            enabled = !uiState.isLoading
                        )
                        HermesPrimaryAction(
                            label = if (uiState.isLoading && linkApplied) "Applying setup link…" else "Apply setup link",
                            onClick = {
                                linkApplied = true
                                onIntent(ChatIntent.ApplyConnectionLink(pasteDraft))
                            },
                            enabled = pasteDraft.isNotBlank() && !uiState.isLoading
                        )
                        TextButton(onClick = { step = 1 }) {
                            Text("Enter gateway manually")
                        }
                        TextButton(onClick = {
                            onIntent(ChatIntent.OpenAgents)
                            onDismiss()
                        }) {
                            Text("Use per-agent endpoint instead")
                        }
                    }
                    1 -> {
                        Text(
                            "Enter the gateway URL and access key. The gateway can manage many agents and keep their upstream secrets off the phone.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            value = gatewayDraft,
                            onValueChange = { gatewayDraft = it },
                            label = { Text("Gateway URL") },
                            placeholder = { Text(uiState.defaultGatewayBaseUrl) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = { Text("Gateway access key") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        HermesPrimaryAction(
                            label = "Save gateway and discover agents",
                            onClick = {
                                onIntent(ChatIntent.UpdateGatewayCredentials(gatewayDraft, apiKeyDraft))
                                onIntent(ChatIntent.RefreshGatewayConnectionStatus)
                                step = 2
                            },
                            enabled = gatewayDraft.isNotBlank() && !uiState.isLoading
                        )
                    }
                    2 -> {
                        val status = when (uiState.gatewayConnectionStatus) {
                            GatewayConnectionStatus.Online -> "Gateway online. Ready to discover Hermes."
                            GatewayConnectionStatus.Checking -> "Checking gateway…"
                            GatewayConnectionStatus.Offline -> "Gateway offline. Go back and verify URL + access key."
                            GatewayConnectionStatus.Unknown -> "Connection not checked yet."
                        }
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        DiscoverHealthLines(
                            hermes = uiState.setupDiscover?.hermes,
                            gatewayOnline = isGatewayOnline
                        )
                        uiState.setupDiscoverError?.let { error ->
                            HermesFormError("Discover unavailable: $error")
                        }
                        Text(
                            if (hasHermes) {
                                "Hermes is connected. You can test chat now."
                            } else {
                                "Add Hermes from this gateway. If Hermes is on a separate domain/VPS, use the advanced per-agent endpoint form."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        HermesPrimaryAction(
                            label = when {
                                hasHermes -> "Continue to test chat"
                                uiState.isLoading -> "Adding Hermes…"
                                else -> "Add Hermes from gateway"
                            },
                            onClick = {
                                if (hasHermes) {
                                    step = 3
                                } else {
                                    onIntent(ChatIntent.ConnectHermesOneTap)
                                }
                            },
                            enabled = hasHermes || (isGatewayOnline && !uiState.isLoading)
                        )
                        TextButton(
                            enabled = !uiState.isLoading,
                            onClick = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) }
                        ) {
                            Text("Recheck gateway")
                        }
                        TextButton(onClick = {
                            onIntent(ChatIntent.OpenAgents)
                            onDismiss()
                        }) {
                            Text("Advanced per-agent setup")
                        }
                    }
                    else -> {
                        Text(
                            "Send one test message to verify gateway, Hermes, and streaming are working.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HermesPrimaryAction(
                            label = "Send test hello",
                            onClick = {
                                onIntent(ChatIntent.SendMessage("hi"))
                                onIntent(ChatIntent.CompleteOnboarding)
                                onDismiss()
                            }
                        )
                        TextButton(onClick = {
                            onIntent(ChatIntent.CompleteOnboarding)
                            onDismiss()
                        }) {
                            Text("Finish without test")
                        }
                    }
                }

                HermesFormError(message = uiState.error)
                if (step > 0 && step < 3) {
                    TextButton(onClick = { step -= 1 }) { Text("Back") }
                }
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
            label = "Bridge",
            detail = when {
                !gatewayOnline -> "Waiting for gateway"
                hermes == null -> "Loading discover…"
                !hermes.bridgeEnabled -> "Disabled on gateway"
                hermes.bridgeReady -> "Configured"
                else -> "Needs VPS keys"
            },
            ok = gatewayOnline && hermes?.bridgeEnabled == true && hermes.bridgeReady
        )
        DiscoverHealthLine(
            label = "Upstream",
            detail = when {
                !gatewayOnline -> "Waiting for gateway"
                hermes == null -> "Loading discover…"
                !hermes.bridgeEnabled -> "Bridge disabled"
                hermes.upstreamHealthy -> "Healthy"
                else -> "Unreachable on VPS"
            },
            ok = gatewayOnline && hermes?.upstreamHealthy == true
        )
        DiscoverHealthLine(
            label = "Registered",
            detail = when {
                !gatewayOnline -> "Waiting for gateway"
                hermes == null -> "Loading discover…"
                hermes.registered -> "Connected"
                else -> "Tap Add Hermes"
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(
                detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        HermesStatusPill(
            text = if (ok) "OK" else "Check",
            accent = if (ok) QuietSuccess else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}