package com.universal.messenger.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun ChatHeader(
    activeAgentName: String,
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    onAgentClick: () -> Unit = {}
) {
    val tokens = HermesDarkTokens
    val surfaceColor by animateColorAsState(
        targetValue = if (isScrolled) {
            tokens.surfaces.panel.copy(alpha = 0.98f)
        } else {
            tokens.surfaces.app.copy(alpha = 0.94f)
        },
        animationSpec = tween(tokens.motion.quick),
        label = "chat-header-surface"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isScrolled) tokens.borders.default else tokens.borders.subtle,
        animationSpec = tween(tokens.motion.quick),
        label = "chat-header-border"
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = surfaceColor,
        tonalElevation = if (isScrolled) tokens.spacing.xs else tokens.spacing.xxs,
        border = BorderStroke(tokens.spacing.xxs / 2, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "UNIVERSAL MESSENGER",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = MaterialTheme.typography.labelMedium.letterSpacing
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
                modifier = Modifier
                    .clickable(onClick = onAgentClick)
                    .border(BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default), tokens.radius.pillShape)
                    .background(tokens.surfaces.panelRaised, tokens.radius.pillShape)
                    .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.sm)
            ) {
                Box(
                    modifier = Modifier
                        .size(tokens.spacing.sm)
                        .background(MaterialTheme.colorScheme.primary, tokens.radius.pillShape)
                )
                Text(
                    text = activeAgentName.uppercase(),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Open agent menu",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(tokens.spacing.lg)
                )
            }
        }
    }
}
