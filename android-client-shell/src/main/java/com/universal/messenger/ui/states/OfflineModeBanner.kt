package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.QuietWarning

@Composable
fun OfflineModeBanner(
    state: OfflineModeState = OfflineModeState(),
    modifier: Modifier = Modifier
) {
    if (!state.enabled) return

    val tokens = LocalHermesTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.panelRaised,
        border = BorderStroke(tokens.spacing.xxs / 2, QuietWarning.copy(alpha = 0.45f)),
        shape = tokens.radius.largeShape
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            HermesStatusPill(text = state.label.uppercase(), accent = QuietWarning)
            HermesSectionHeader(
                eyebrow = "Offline-first",
                title = "Local mock mode is active",
                subtitle = state.detail
            )
            Text(
                text = "Messages, cards, and thought surfaces still render from local state.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
