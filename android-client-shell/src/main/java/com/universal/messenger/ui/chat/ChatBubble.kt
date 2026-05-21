package com.universal.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.streaming.StreamingCursor
import com.universal.messenger.ui.streaming.StreamingProgressDots
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun ChatBubble(
    message: ChatMessageUi,
    modifier: Modifier = Modifier
) {
    val tokens = HermesDarkTokens
    val isUser = message.author == ChatMessageAuthor.User
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Surface(
                color = if (isUser) tokens.surfaces.panelRaised else tokens.surfaces.panel,
                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                shape = bubbleShape(isUser)
            ) {
                if (message.isStreaming && message.text.isBlank()) {
                    StreamingProgressDots()
                } else {
                    Row(
                        modifier = Modifier.padding(tokens.spacing.md),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = message.text,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (message.isStreaming) {
                            Spacer(modifier = Modifier.padding(start = tokens.spacing.xs))
                            StreamingCursor()
                        }
                    }
                }
            }
            Text(
                text = message.timestamp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(
                    top = tokens.spacing.xs,
                    start = if (isUser) 0.dp else tokens.spacing.xs,
                    end = if (isUser) tokens.spacing.xs else 0.dp
                )
            )
        }
    }
}

private fun bubbleShape(isUser: Boolean): RoundedCornerShape {
    val radius = HermesDarkTokens.radius.lg
    val tail = HermesDarkTokens.radius.xs
    return if (isUser) {
        RoundedCornerShape(
            topStart = radius,
            topEnd = radius,
            bottomStart = radius,
            bottomEnd = tail
        )
    } else {
        RoundedCornerShape(
            topStart = radius,
            topEnd = radius,
            bottomStart = tail,
            bottomEnd = radius
        )
    }
}
