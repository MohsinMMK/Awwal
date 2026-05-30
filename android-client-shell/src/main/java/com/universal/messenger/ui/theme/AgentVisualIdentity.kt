package com.universal.messenger.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class AgentVisualIdentity(
    val initials: String,
    val accentName: String,
    val accent: Color,
    val container: Color
)

fun agentVisualIdentityFor(agentId: String, displayName: String): AgentVisualIdentity {
    val normalized = agentId.lowercase()
    val accentName = when (normalized) {
        "hermes" -> "mint"
        "aether" -> "gold"
        "openclaw" -> "lavender"
        else -> "coral"
    }
    val accent = when (accentName) {
        "mint" -> HermesAgentMint
        "gold" -> HermesAgentGold
        "lavender" -> HermesAgentLavender
        else -> HermesAgentCoral
    }
    val container = when (accentName) {
        "mint" -> HermesAgentMintSoft
        "gold" -> HermesAgentGoldSoft
        "lavender" -> HermesAgentLavenderSoft
        else -> HermesAgentCoralSoft
    }
    return AgentVisualIdentity(
        initials = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
        accentName = accentName,
        accent = accent,
        container = container
    )
}
