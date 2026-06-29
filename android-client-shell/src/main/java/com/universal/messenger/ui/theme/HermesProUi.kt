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
    shape: Shape = HermesAppTokens.radius.largeShape,
    containerColor: Color = HermesAppTokens.surfaces.panel,
    borderColor: Color = HermesAppTokens.borders.subtle,
    borderAlpha: Float = 1f,
    contentPadding: PaddingValues = PaddingValues(HermesAppTokens.spacing.lg),
    tonalElevation: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = tonalElevation),
        border = BorderStroke(1.dp, borderColor.copy(alpha = borderAlpha))
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(contentPadding),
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
            modifier = Modifier.padding(top = if (eyebrow.isNullOrBlank()) 0.dp else HermesAppTokens.spacing.xs)
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = HermesAppTokens.spacing.xxs)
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
    Surface(
        modifier = modifier,
        shape = HermesAppTokens.radius.pillShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f))
    ) {
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(
                horizontal = HermesAppTokens.spacing.md,
                vertical = HermesAppTokens.spacing.xs
            )
        )
    }
}

@Composable
fun HermesDocumentCard(
    modifier: Modifier = Modifier,
    eyebrow: String = "AI Assistant",
    borderColor: Color = HermesAppTokens.borders.default,
    borderAlpha: Float = 1f,
    content: @Composable ColumnScope.() -> Unit
) {
    HermesSurfaceCard(
        modifier = modifier,
        containerColor = HermesAppTokens.surfaces.panel,
        borderColor = borderColor,
        borderAlpha = borderAlpha,
        tonalElevation = 1.dp,
        contentPadding = PaddingValues(HermesAppTokens.spacing.lg)
    ) {
        if (eyebrow.isNotBlank()) {
            Text(
                text = eyebrow.uppercase(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(HermesAppTokens.spacing.sm))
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
