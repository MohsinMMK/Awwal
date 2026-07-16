package com.universal.messenger.ui.update

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.BuildConfig
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.updater.UpdateAction
import com.universal.messenger.updater.UpdatePhase
import com.universal.messenger.updater.UpdateUiState
import java.text.DecimalFormat

data class UpdateUiBindings(
    val state: UpdateUiState = UpdateUiState(),
    val onAction: (UpdateAction) -> Unit = {}
)

@Composable
fun AwwalUpdateBanner(
    bindings: UpdateUiBindings,
    modifier: Modifier = Modifier
) {
    val state = bindings.state
    if (!state.showBanner) return
    val release = state.available?.payload ?: return
    val required = state.available.required
    Surface(
        color = if (required) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (required) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .clickable { bindings.onAction(UpdateAction.ShowDetails) }
            .semantics {
                contentDescription = if (required) {
                    "Required Awwal ${release.versionName} update"
                } else {
                    "Awwal ${release.versionName} update available"
                }
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = updateIcon(state.phase),
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (required) "Update required" else "Awwal ${release.versionName} is ready",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = updateStatusText(state),
                    style = MaterialTheme.typography.bodySmall
                )
                if (state.phase == UpdatePhase.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { (state.progressPercent ?: 0) / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
            }
            Text("View", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AwwalUpdateDetailsSheet(bindings: UpdateUiBindings) {
    val state = bindings.state
    if (!state.detailsVisible) return
    val release = state.available?.payload
    val required = state.available?.required == true
    ModalBottomSheet(
        onDismissRequest = {
            if (!required) bindings.onAction(UpdateAction.HideDetails)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .padding(bottom = LocalHermesTokens.current.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                }
            ) {
                Icon(
                    imageVector = updateIcon(state.phase),
                    contentDescription = null,
                    tint = if (state.phase == UpdatePhase.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text = when {
                            release == null && state.phase == UpdatePhase.UP_TO_DATE -> "Awwal is up to date"
                            required -> "Awwal ${release?.versionName} is required"
                            release != null -> "Update to Awwal ${release.versionName}"
                            else -> "App updates"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = updateStatusText(state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (state.phase == UpdatePhase.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { (state.progressPercent ?: 0) / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            state.error?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(it, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }

            release?.let { payload ->
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("What’s new", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    payload.notes.ifEmpty { listOf("Reliability and security improvements.") }.forEach { note ->
                        Text("• $note", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(
                    text = "${formatBytes(payload.apk.size)} · Verified Awwal Production signature",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (state.phase == UpdatePhase.PERMISSION_REQUIRED) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        "Android asks once to trust Awwal as an update source. Awwal still verifies every APK before installation.",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            when (state.phase) {
                UpdatePhase.AVAILABLE,
                UpdatePhase.PERMISSION_REQUIRED -> Button(
                    onClick = { bindings.onAction(UpdateAction.StartUpdate) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(if (state.phase == UpdatePhase.PERMISSION_REQUIRED) "Allow and continue" else "Update now")
                }
                UpdatePhase.FAILED -> Button(
                    onClick = { bindings.onAction(UpdateAction.Retry) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Try again") }
                UpdatePhase.UP_TO_DATE -> Button(
                    onClick = { bindings.onAction(UpdateAction.HideDetails) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Done") }
                UpdatePhase.READY -> OutlinedButton(
                    onClick = { bindings.onAction(UpdateAction.StartUpdate) },
                    enabled = !state.installDeferred,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.installDeferred) "Finish current run to install" else "Install now") }
                else -> Unit
            }

            if (!required && state.phase !in setOf(UpdatePhase.UP_TO_DATE, UpdatePhase.INSTALLING)) {
                TextButton(
                    onClick = { bindings.onAction(UpdateAction.Later) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Later") }
            }
            Text(
                text = "Installed: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

internal fun updateStatusText(state: UpdateUiState): String = when (state.phase) {
    UpdatePhase.IDLE -> "Checks securely in the background"
    UpdatePhase.CHECKING -> "Checking for a verified release…"
    UpdatePhase.UP_TO_DATE -> "You have the latest stable version"
    UpdatePhase.AVAILABLE -> if (state.available?.required == true) "Required to continue new agent runs" else "Download when convenient"
    UpdatePhase.DOWNLOADING -> "Downloading ${state.progressPercent?.let { "$it%" } ?: "…"}"
    UpdatePhase.VERIFYING -> "Verifying package and signature…"
    UpdatePhase.PERMISSION_REQUIRED -> "One-time Android permission required"
    UpdatePhase.READY -> if (state.installDeferred) "Ready after the current Hermes run" else "Verified and ready to install"
    UpdatePhase.INSTALLING -> "Android is installing the update…"
    UpdatePhase.COMPLETED -> "Update installed"
    UpdatePhase.FAILED -> "Update paused — tap to retry"
}

private fun updateIcon(phase: UpdatePhase): ImageVector = when (phase) {
    UpdatePhase.UP_TO_DATE,
    UpdatePhase.COMPLETED -> Icons.Filled.CheckCircle
    UpdatePhase.FAILED -> Icons.Filled.ErrorOutline
    UpdatePhase.PERMISSION_REQUIRED,
    UpdatePhase.VERIFYING -> Icons.Filled.Security
    UpdatePhase.DOWNLOADING -> Icons.Filled.Download
    else -> Icons.Filled.SystemUpdateAlt
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "${DecimalFormat("0.#").format(bytes / (1024.0 * 1024.0))} MB"
    bytes >= 1024L -> "${DecimalFormat("0.#").format(bytes / 1024.0)} KB"
    else -> "$bytes B"
}
