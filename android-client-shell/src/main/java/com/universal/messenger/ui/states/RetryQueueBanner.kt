package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.QuietWarning

@Composable
fun RetryQueueBanner(
    queuedCount: Int,
    failedCount: Int,
    onRetryAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val total = queuedCount + failedCount
    if (total <= 0) return

    val tokens = LocalHermesTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.panelRaised,
        border = BorderStroke(tokens.spacing.xxs / 2, QuietWarning.copy(alpha = 0.45f)),
        shape = tokens.radius.largeShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HermesStatusPill(text = "RETRY", accent = QuietWarning)
            Text(
                text = retryQueueSummary(queuedCount, failedCount),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(onClick = onRetryAll) {
                Text("Retry all")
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
