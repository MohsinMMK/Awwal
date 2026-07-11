package com.universal.messenger.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color

@Immutable
data class AgentVisualIdentity(
    val initials: String,
    val accentName: String,
    val accent: Color,
    val container: Color
)

@Immutable
data class AgentVisualPalette(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val primaryOnContainer: Color,
    val primaryContainer: Color,
    val tertiaryOnContainer: Color,
    val tertiaryContainer: Color
)

private val DefaultAgentVisualPalette = AgentVisualPalette(
    success = Color(0xFF176B4D),
    successContainer = Color(0xFFBFEEDC),
    warning = Color(0xFF785900),
    warningContainer = Color(0xFFFFE08A),
    primaryOnContainer = AwwalOnPrimaryContainer,
    primaryContainer = AwwalPrimaryContainer,
    tertiaryOnContainer = AwwalOnTertiaryContainer,
    tertiaryContainer = AwwalTertiaryContainer
)

fun agentVisualIdentityFor(
    agentId: String,
    displayName: String,
    palette: AgentVisualPalette = DefaultAgentVisualPalette
): AgentVisualIdentity {
    val normalized = agentId.lowercase()
    val accentName = when (normalized) {
        "hermes" -> "mint"
        "aether" -> "gold"
        "openclaw" -> "lavender"
        else -> "coral"
    }
    val accent = when (accentName) {
        "mint" -> palette.success
        "gold" -> palette.warning
        "lavender" -> palette.primaryOnContainer
        else -> palette.tertiaryOnContainer
    }
    val container = when (accentName) {
        "mint" -> palette.successContainer
        "gold" -> palette.warningContainer
        "lavender" -> palette.primaryContainer
        else -> palette.tertiaryContainer
    }
    return AgentVisualIdentity(
        initials = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
        accentName = accentName,
        accent = accent,
        container = container
    )
}

@Composable
@ReadOnlyComposable
fun themedAgentVisualIdentityFor(agentId: String, displayName: String): AgentVisualIdentity =
    agentVisualIdentityFor(
        agentId = agentId,
        displayName = displayName,
        palette = AgentVisualPalette(
            success = LocalHermesTokens.current.semantic.success,
            successContainer = LocalHermesTokens.current.semantic.successContainer,
            warning = LocalHermesTokens.current.semantic.warning,
            warningContainer = LocalHermesTokens.current.semantic.warningContainer,
            primaryOnContainer = MaterialTheme.colorScheme.onPrimaryContainer,
            primaryContainer = MaterialTheme.colorScheme.primaryContainer,
            tertiaryOnContainer = MaterialTheme.colorScheme.onTertiaryContainer,
            tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
        )
    )
