package com.universal.messenger.ui.states

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import com.universal.messenger.model.StreamingState
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.LocalHermesTokens

internal data class ChatRecoveryUi(val headline: String, val supporting: String)

internal fun chatRecoveryUi(
    error: StreamingState.Error?,
    queuedCount: Int,
    failedCount: Int
): ChatRecoveryUi? {
    val queue = retryQueueSummary(queuedCount, failedCount)
    if (error == null && queue.isBlank()) return null
    return ChatRecoveryUi(
        headline = if (error != null) "Connection interrupted" else queue,
        supporting = listOfNotNull(
            error?.message?.takeIf { it.isNotBlank() },
            queue.takeIf { it.isNotBlank() && error != null }
        ).joinToString(" · ")
    )
}

@Composable
fun ChatRecoverySurface(
    error: StreamingState.Error?,
    queuedCount: Int,
    failedCount: Int,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val recovery = chatRecoveryUi(error, queuedCount, failedCount) ?: return

    val tokens = LocalHermesTokens.current
    Surface(
        modifier = modifier.fillMaxWidth().testTag(ChatTestTags.RecoverySurface),
        color = if (error != null) MaterialTheme.colorScheme.errorContainer else tokens.semantic.warningContainer,
        shape = tokens.radius.largeShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = recovery.headline,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                val detail = recovery.supporting
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
    }
}

internal fun retryQueueSummary(queuedCount: Int, failedCount: Int): String {
    val parts = buildList {
        if (queuedCount > 0) add("$queuedCount queued")
        if (failedCount > 0) add("$failedCount failed")
    }
    return parts.joinToString(" · ")
}
