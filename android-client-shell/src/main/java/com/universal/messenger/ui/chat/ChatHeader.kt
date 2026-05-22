package com.universal.messenger.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun ChatHeader(
    activeAgentName: String,
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    onBackClick: () -> Unit = {},
    onAgentClick: () -> Unit = {},
    onOverflowClick: () -> Unit = {}
) {
    val tokens = HermesDarkTokens
    val surfaceColor by animateColorAsState(
        targetValue = if (isScrolled) {
            tokens.surfaces.panel.copy(alpha = 0.98f)
        } else {
            tokens.surfaces.app.copy(alpha = 0.82f)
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
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.sm),
        color = surfaceColor,
        tonalElevation = if (isScrolled) tokens.spacing.xs else tokens.spacing.xxs,
        border = BorderStroke(tokens.spacing.xxs / 2, borderColor),
        shape = tokens.radius.largeShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onBackClick,
                color = tokens.surfaces.panelRaised,
                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                shape = tokens.radius.pillShape
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(tokens.spacing.md)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onAgentClick() }
            ) {
                Text(
                    text = activeAgentName.uppercase(),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5f.sp
                )
                Text(
                    text = "Connected agent chat",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = tokens.spacing.xxs)
                )
            }

            Surface(
                onClick = onOverflowClick,
                color = tokens.surfaces.panelRaised,
                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                shape = tokens.radius.pillShape
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Open chat menu",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(tokens.spacing.md)
                )
            }
        }
    }
}
