package com.universal.messenger.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.theme.AwwalLoadingState
import com.universal.messenger.viewmodel.AccountSetupStage
import com.universal.messenger.viewmodel.AwwalSetupIntent
import com.universal.messenger.viewmodel.AwwalSetupState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AwwalAccountSetupDialog(
    state: AwwalSetupState,
    googleSignInConfigured: Boolean,
    emailSignInConfigured: Boolean = false,
    onIntent: (AwwalSetupIntent) -> Unit,
    onGoogleSignIn: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var domain by rememberSaveable { mutableStateOf("") }
    var installMode by rememberSaveable { mutableStateOf("bundled") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = setupTitle(state.stage),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = setupSupporting(state.stage),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (state.stage) {
                AccountSetupStage.RESTORING_SESSION -> LoadingStep("Restoring your account…")

                AccountSetupStage.SIGNED_OUT,
                AccountSetupStage.EMAIL_SENT -> {
                    if (state.stage == AccountSetupStage.EMAIL_SENT) {
                        StatusMessage(
                            icon = Icons.Filled.Email,
                            title = "Check your email",
                            body = "Open the Awwal link on this phone. It expires in ten minutes and works once."
                        )
                    }
                    if (emailSignInConfigured) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email address") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onIntent(AwwalSetupIntent.StartEmail(email)) },
                            enabled = email.contains('@') && !state.busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (state.stage == AccountSetupStage.EMAIL_SENT) "Send another link" else "Email me a sign-in link")
                        }
                    }
                    OutlinedButton(
                        onClick = onGoogleSignIn,
                        enabled = googleSignInConfigured && !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (googleSignInConfigured) "Sign in with Google" else "Google sign-in is not configured")
                    }
                }

                AccountSetupStage.ACCOUNT_READY -> {
                    state.account?.let {
                        StatusMessage(
                            icon = Icons.Filled.Security,
                            title = "Signed in as ${it.email}",
                            body = "Awwal Cloud approves setup. Messages and Hermes traffic still go directly to your VPS."
                        )
                    }
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it.trim() },
                        label = { Text("Gateway domain") },
                        supportingText = { Text("Example: agent.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ModeRow(
                        selected = installMode == "bundled",
                        title = "Install Gateway + Hermes",
                        supporting = "Recommended for a new VPS.",
                        onClick = { installMode = "bundled" }
                    )
                    ModeRow(
                        selected = installMode == "existing",
                        title = "Connect an existing Hermes",
                        supporting = "Keep your current Hermes data and API service.",
                        onClick = { installMode = "existing" }
                    )
                    if (installMode == "existing") {
                        Text(
                            text = "You will enter the Hermes URL and key only in the VPS terminal. Awwal Cloud never receives them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = {
                            onIntent(
                                AwwalSetupIntent.CreateInstallation(
                                    domain = domain,
                                    mode = installMode
                                )
                            )
                        },
                        enabled = domain.contains('.') && !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Create installation command")
                    }
                }

                AccountSetupStage.INSTALLATION_CREATED,
                AccountSetupStage.INSTALLING -> {
                    state.installation?.let { installation ->
                        StatusMessage(
                            icon = Icons.Filled.CloudDone,
                            title = installation.domain,
                            body = installationStageLabel(installation.state, installation.errorCode)
                        )
                        if (installation.command.isNotBlank()) {
                            Text(
                                text = "Run this one command on the VPS",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = installation.command,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { onCopyCommand(installation.command) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                                Text("Copy command", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                        OutlinedButton(
                            onClick = { onIntent(AwwalSetupIntent.RefreshInstallation) },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Check installation")
                        }
                    }
                }

                AccountSetupStage.CONNECTING -> LoadingStep("Gateway and Hermes are ready. Approving this phone…")

                AccountSetupStage.PAIRED -> StatusMessage(
                    icon = Icons.Filled.CheckCircle,
                    title = "Connected",
                    body = "This phone now has its own revocable device credential. No master key or QR was used."
                )
            }

            state.error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (state.busy && state.stage !in setOf(
                    AccountSetupStage.RESTORING_SESSION,
                    AccountSetupStage.CONNECTING
                )
            ) {
                AwwalExpressiveLoadingIndicator(
                    label = setupTitle(state.stage),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    announce = true
                )
            }

            HorizontalDivider()
            TextButton(
                onClick = { onIntent(AwwalSetupIntent.ShowAdvancedRecovery(true)) },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Advanced / local recovery")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ModeRow(
    selected: Boolean,
    title: String,
    supporting: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LoadingStep(label: String) {
    AwwalLoadingState(
        label = label,
        supporting = stringResource(R.string.setup_secure_exchange_supporting),
        modifier = Modifier.padding(vertical = 24.dp)
    )
}

@Composable
private fun StatusMessage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun setupTitle(stage: AccountSetupStage): String = when (stage) {
    AccountSetupStage.RESTORING_SESSION -> "Welcome back"
    AccountSetupStage.SIGNED_OUT, AccountSetupStage.EMAIL_SENT -> "Sign in to Awwal"
    AccountSetupStage.ACCOUNT_READY -> "Add your VPS"
    AccountSetupStage.INSTALLATION_CREATED, AccountSetupStage.INSTALLING -> "Install Awwal"
    AccountSetupStage.CONNECTING -> "Connecting"
    AccountSetupStage.PAIRED -> "Ready to chat"
}

private fun setupSupporting(stage: AccountSetupStage): String = when (stage) {
    AccountSetupStage.RESTORING_SESSION -> "Checking your secure account session."
    AccountSetupStage.SIGNED_OUT, AccountSetupStage.EMAIL_SENT -> "Your account replaces copying Gateway keys between SSH and the phone."
    AccountSetupStage.ACCOUNT_READY -> "Choose the domain and whether this VPS needs Hermes installed."
    AccountSetupStage.INSTALLATION_CREATED, AccountSetupStage.INSTALLING -> "Run one command. Awwal will watch DNS, TLS, Gateway, and Hermes readiness."
    AccountSetupStage.CONNECTING -> "A short-lived signed approval is being exchanged directly with your Gateway."
    AccountSetupStage.PAIRED -> "Future phones only need account sign-in and Connect."
}

private fun installationStageLabel(state: String, errorCode: String): String = when (state) {
    "created" -> "Waiting for the command to start on your VPS."
    "server_seen" -> "The VPS enrolled successfully."
    "dns_waiting" -> "Waiting for the domain to point to the VPS."
    "tls_waiting" -> "DNS is visible; waiting for HTTPS."
    "gateway_ready" -> "Gateway is healthy; checking Hermes."
    "hermes_ready" -> "Hermes is ready. Connecting this phone now."
    "paired" -> "The phone is connected."
    "failed" -> "Installation paused: ${errorCode.ifBlank { "run sudo awwal doctor" }}"
    else -> "Installation status: $state"
}
