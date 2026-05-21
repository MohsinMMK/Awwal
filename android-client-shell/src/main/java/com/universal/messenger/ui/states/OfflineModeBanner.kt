package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.QuietWarning

@Composable
fun OfflineModeBanner(
    state: OfflineModeState = OfflineModeState(),
    modifier: Modifier = Modifier
) {
    if (!state.enabled) return

    val tokens = HermesDarkTokens
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.panelRaised,
        border = BorderStroke(tokens.spacing.xxs / 2, QuietWarning.copy(alpha = 0.45f)),
        shape = tokens.radius.mediumShape
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = tokens.spacing.md,
                vertical = tokens.spacing.sm
            ),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = state.label.uppercase(),
                color = QuietWarning,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = state.detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}
