package com.universal.messenger.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class HermesSurfaceCardDefaults(
    val shape: Shape,
    val containerColor: Color,
    val borderColor: Color,
    val contentPadding: Dp
)

internal fun hermesSurfaceCardDefaults(tokens: HermesDesignTokens): HermesSurfaceCardDefaults =
    HermesSurfaceCardDefaults(
        shape = tokens.radius.largeShape,
        containerColor = tokens.containers.standard,
        borderColor = tokens.controls.border,
        contentPadding = tokens.spacing.lg
    )

@Composable
fun HermesScreenBackdrop(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    )
}

@Composable
fun HermesSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    containerColor: Color? = null,
    borderColor: Color? = null,
    borderAlpha: Float = 1f,
    contentPadding: PaddingValues? = null,
    tonalElevation: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val defaults = hermesSurfaceCardDefaults(LocalHermesTokens.current)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape ?: defaults.shape,
        colors = CardDefaults.cardColors(containerColor = containerColor ?: defaults.containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = tonalElevation),
        border = BorderStroke(1.dp, (borderColor ?: defaults.borderColor).copy(alpha = borderAlpha))
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(contentPadding ?: PaddingValues(defaults.contentPadding)),
            content = content
        )
    }
}

@Composable
fun HermesSectionHeader(
    title: String,
    subtitle: String? = null,
    eyebrow: String? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    androidx.compose.foundation.layout.Column(
        modifier = modifier.fillMaxWidth()
    ) {
        if (!eyebrow.isNullOrBlank()) {
            Text(
                text = eyebrow.uppercase(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing
            )
        }
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = if (eyebrow.isNullOrBlank()) 0.dp else tokens.spacing.xs)
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = tokens.spacing.xxs)
            )
        }
    }
}

@Composable
fun HermesStatusPill(
    text: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    Surface(
        modifier = modifier,
        shape = tokens.radius.pillShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f))
    ) {
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(
                horizontal = tokens.spacing.md,
                vertical = tokens.spacing.xs
            )
        )
    }
}

@Composable
fun HermesDocumentCard(
    modifier: Modifier = Modifier,
    eyebrow: String = "AI Assistant",
    borderColor: Color? = null,
    borderAlpha: Float = 1f,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalHermesTokens.current
    HermesSurfaceCard(
        modifier = modifier,
        containerColor = tokens.containers.standard,
        borderColor = borderColor ?: tokens.controls.border,
        borderAlpha = borderAlpha,
        tonalElevation = 1.dp,
        contentPadding = PaddingValues(tokens.spacing.lg)
    ) {
        if (eyebrow.isNotBlank()) {
            Text(
                text = eyebrow.uppercase(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(tokens.spacing.sm))
        }
        content()
    }
}

@Composable
fun HermesConnectorPill(
    text: String,
    modifier: Modifier = Modifier
) {
    HermesStatusPill(
        text = text,
        accent = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}
