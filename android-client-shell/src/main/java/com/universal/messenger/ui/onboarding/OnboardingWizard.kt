package com.universal.messenger.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesPrimaryAction
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

@Composable
fun OnboardingWizardDialog(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onDismiss: () -> Unit
) {
    if (!uiState.showOnboarding) return

    var step by rememberSaveable { mutableIntStateOf(0) }
    var gatewayDraft by rememberSaveable(uiState.gatewayBaseUrl) { mutableStateOf(uiState.gatewayBaseUrl) }
    var apiKeyDraft by rememberSaveable(uiState.gatewayApiKey) { mutableStateOf(uiState.gatewayApiKey) }
    var pasteDraft by rememberSaveable { mutableStateOf("") }
    val setupPage = "${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }.trimEnd('/')}/setup"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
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
                            "Open $setupPage on another device, enter your gateway access key, then paste the generated setup link here. Manual server + key entry is available below.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            value = pasteDraft,
                            onValueChange = { pasteDraft = it },
                            label = { Text("Paste setup link") },
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        HermesPrimaryAction(
                            label = "Apply pasted link",
                            onClick = {
                                onIntent(ChatIntent.ApplyConnectionLink(pasteDraft))
                            }
                        )
                        TextButton(onClick = { step = 1 }) {
                            Text("Enter manually")
                        }
                    }
                    1 -> {
                        OutlinedTextField(
                            value = gatewayDraft,
                            onValueChange = { gatewayDraft = it },
                            label = { Text("Server address") },
                            placeholder = { Text(uiState.defaultGatewayBaseUrl) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = { Text("Access key") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            colors = hermesOutlinedFieldColors()
                        )
                        HermesPrimaryAction(
                            label = "Save and check",
                            onClick = {
                                onIntent(ChatIntent.UpdateGatewayCredentials(gatewayDraft, apiKeyDraft))
                                onIntent(ChatIntent.RefreshGatewayConnectionStatus)
                                step = 2
                            }
                        )
                    }
                    2 -> {
                        val status = when (uiState.gatewayConnectionStatus) {
                            GatewayConnectionStatus.Online -> "Gateway is online."
                            GatewayConnectionStatus.Checking -> "Checking connection…"
                            GatewayConnectionStatus.Offline -> "Gateway is offline. Go back and verify URL + access key."
                            GatewayConnectionStatus.Unknown -> "Connection not checked yet."
                        }
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        HermesPrimaryAction(
                            label = "Add Hermes",
                            onClick = { onIntent(ChatIntent.ConnectHermesOneTap) }
                        )
                        TextButton(onClick = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) }) {
                            Text("Recheck connection")
                        }
                    }
                    else -> {
                        Text(
                            "Send a quick hello to confirm everything works.",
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
                            Text("Skip test")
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