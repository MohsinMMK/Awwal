package com.universal.messenger.ui.chat

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.LightBackground
import com.universal.messenger.ui.theme.agentVisualIdentityFor

internal data class ChatHeaderSurfaceStyle(
    val background: Color,
    val bottomShadowAlpha: Float,
    val bottomBlurAlpha: Float
)

internal fun chatHeaderSurfaceStyle(
    isScrolled: Boolean,
    appSurface: Color = LightBackground
): ChatHeaderSurfaceStyle {
    return if (isScrolled) {
        ChatHeaderSurfaceStyle(
            background = appSurface.copy(alpha = 1f),
            bottomShadowAlpha = 0f,
            bottomBlurAlpha = 0f
        )
    } else {
        ChatHeaderSurfaceStyle(
            background = appSurface.copy(alpha = 0f),
            bottomShadowAlpha = 0f,
            bottomBlurAlpha = 0f
        )
    }
}

@Composable
fun ChatHeader(
    activeAgentName: String,
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    agentSubtitle: String = "Connected agent",
    activitySummary: String? = null,
    isActivityActive: Boolean = false,
    onBackClick: () -> Unit = {},
    onAgentClick: () -> Unit = {},
    onOverflowClick: () -> Unit = {},
    onCommandPaletteClick: (() -> Unit)? = null
) {
    val tokens = LocalHermesTokens.current
    val identity = agentVisualIdentityFor(activeAgentName.lowercase(), activeAgentName)
    val hapticView = LocalView.current
    fun tapHaptic() {
        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
    val style = chatHeaderSurfaceStyle(isScrolled = isScrolled, appSurface = tokens.surfaces.app)
    val surfaceColor by animateColorAsState(
        targetValue = style.background,
        animationSpec = tween(tokens.motion.quick),
        label = "chat-header-surface"
    )
    val subtitle = activitySummary
        ?.takeIf { it.isNotBlank() }
        ?.let { "Thinking • $it" }
        ?: agentSubtitle.ifBlank { "Connected agent" }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .background(surfaceColor)
            .wrapContentHeight()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = tokens.spacing.sm,
                    end = tokens.spacing.xs,
                    top = 0.dp,
                    bottom = tokens.spacing.xs
                ),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    tapHaptic()
                    onBackClick()
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(tokens.radius.pillShape)
                    .background(identity.container),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = identity.initials,
                    color = identity.accent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        tapHaptic()
                        onAgentClick()
                    }
            ) {
                Text(
                    text = activeAgentName.uppercase(),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                )
                Row(
                    modifier = Modifier.padding(top = tokens.spacing.xxs),
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activitySummary?.isNotBlank() == true) {
                        Box(
                            modifier = Modifier
                                .size(if (isActivityActive) 7.dp else 5.dp)
                                .clip(tokens.radius.pillShape)
                                .background(
                                    if (isActivityActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.58f)
                                    }
                                )
                        )
                    }
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1
                    )
                }
            }

            onCommandPaletteClick?.let { openPalette ->
                IconButton(
                    onClick = {
                        tapHaptic()
                        openPalette()
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = "Open command palette",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            IconButton(
                onClick = {
                    tapHaptic()
                    onOverflowClick()
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Open chat menu",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
