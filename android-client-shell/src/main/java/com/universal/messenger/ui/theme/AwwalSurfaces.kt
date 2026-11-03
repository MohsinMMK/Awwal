package com.universal.messenger.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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

@Composable
fun AwwalSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = Color.Transparent,
    borderAlpha: Float = 1f,
    contentPadding: PaddingValues = PaddingValues(LocalAwwalTokens.current.spacing.lg),
    tonalElevation: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = tonalElevation),
        border = if (borderColor.alpha > 0f && borderAlpha > 0f) {
            BorderStroke(1.dp, borderColor.copy(alpha = borderAlpha))
        } else {
            null
        }
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun AwwalSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    eyebrow: String? = null
) {
    androidx.compose.foundation.layout.Column(
        modifier = modifier.fillMaxWidth()
    ) {
        if (!eyebrow.isNullOrBlank()) {
            Text(
                text = eyebrow,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing
            )
        }
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = if (eyebrow.isNullOrBlank()) 0.dp else LocalAwwalTokens.current.spacing.xs)
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = LocalAwwalTokens.current.spacing.xxs)
            )
        }
    }
}

@Composable
fun AwwalStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor
    ) {
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(
                horizontal = LocalAwwalTokens.current.spacing.md,
                vertical = LocalAwwalTokens.current.spacing.xs
            )
        )
    }
}

@Composable
fun AwwalDocumentCard(
    modifier: Modifier = Modifier,
    eyebrow: String = "AI Assistant",
    borderColor: Color = MaterialTheme.colorScheme.outline,
    borderAlpha: Float = 1f,
    content: @Composable ColumnScope.() -> Unit
) {
    AwwalSurfaceCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        borderColor = borderColor,
        borderAlpha = borderAlpha,
        tonalElevation = 1.dp,
        contentPadding = PaddingValues(LocalAwwalTokens.current.spacing.lg)
    ) {
        if (eyebrow.isNotBlank()) {
            Text(
                text = eyebrow,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(LocalAwwalTokens.current.spacing.sm))
        }
        content()
    }
}

@Composable
fun AwwalConnectorPill(
    text: String,
    modifier: Modifier = Modifier
) {
    AwwalStatusPill(
        text = text,
        accent = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}
