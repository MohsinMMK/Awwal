package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.viewmodel.PendingActionApproval

@Composable
internal fun PendingActionApprovalDialog(
    pending: PendingActionApproval,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onReject,
        title = { Text(pending.title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
            ) {
                Text(pending.description)
                Text(
                    text = "Requested by ${pending.agentId}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = pending.action,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Review the target and consequence below. Approve only if this matches what you asked for.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = pending.payload.toApprovalPreview(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(onClick = onApprove) {
                Text("Approve")
            }
        },
        dismissButton = {
            TextButton(onClick = onReject) {
                Text("Reject")
            }
        }
    )
}

@Composable
internal fun DeleteSessionDialog(
    deleteSessionTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete conversation?") },
        text = {
            Text("Delete '$deleteSessionTitle' from this device. Messages and thoughts in this conversation will be removed.")
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun Map<String, String>.toApprovalPreview(): String {
    if (isEmpty()) return "No additional details were supplied."
    val sensitiveTerms = setOf(
        "key", "token", "secret", "password", "credential", "authorization", "cookie"
    )
    val safeFields = setOf(
        "target", "resource", "name", "path", "scope", "method", "url", "recipient",
        "channel", "summary", "reason", "action"
    )
    return entries.sortedBy { it.key }.take(8).joinToString("\n") { (key, value) ->
        val normalizedKey = key.lowercase()
        val safeValue = when {
            sensitiveTerms.any { normalizedKey.contains(it) } -> "[redacted]"
            normalizedKey in safeFields -> sanitizeApprovalPreviewValue(value)
            else -> "[hidden]"
        }
        "${key.replaceFirstChar { it.uppercase() }}: $safeValue"
    }
}

internal fun sanitizeApprovalPreviewValue(value: String): String {
    var sanitized = value.take(512)
    sanitized = Regex(pattern = "(?i)(https?://)[^/@\\s]+@").replace(sanitized) { match ->
        "${match.groupValues[1]}[redacted]@"
    }
    sanitized = Regex(pattern = "(?i)\\bBearer\\s+[^\\s,;]+")
        .replace(sanitized, "Bearer [redacted]")
    sanitized = Regex(
        pattern = "(?i)(\\b(?:api[_-]?key|access[_-]?token|token|secret|password|credential|authorization|cookie|key|setup[_-]?code|pairing[_-]?code|claim[_-]?code|code)\\b\\s*[:=]\\s*)([^,;\\s&}]+)"
    ).replace(sanitized) { match ->
        "${match.groupValues[1]}[redacted]"
    }
    sanitized = Regex(pattern = "(?i)\\b(sk|pk|ghp|xox[baprs])-[A-Za-z0-9_-]{8,}")
        .replace(sanitized, "[redacted]")
    sanitized = Regex(pattern = "(?i)\\bum_[A-Za-z0-9_-]{6,}")
        .replace(sanitized, "[redacted]")
    return sanitized.take(160)
}
