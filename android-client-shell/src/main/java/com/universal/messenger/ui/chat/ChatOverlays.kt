package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
        title = { Text("Approve action?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
                Text("Agent requests permission before running this action.")
                Text(
                    text = "Action: ${pending.action}",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall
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
            Button(onClick = onConfirm) {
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
    if (isEmpty()) return "No payload fields."
    return entries.sortedBy { it.key }.joinToString("\n") { (key, value) ->
        val safeValue = if (key.contains("key", ignoreCase = true) ||
            key.contains("token", ignoreCase = true) ||
            key.contains("secret", ignoreCase = true)
        ) {
            "[redacted]"
        } else {
            value.take(120)
        }
        "$key: $safeValue"
    }
}
