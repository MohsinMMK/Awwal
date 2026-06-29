package com.universal.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.streaming.StreamingCursor
import com.universal.messenger.ui.streaming.StreamingProgressDots
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.HermesInk

internal data class ChatBubbleTextLayoutPolicy(
    val fillWeightedText: Boolean
)

internal fun chatBubbleTextLayoutPolicy(): ChatBubbleTextLayoutPolicy {
    return ChatBubbleTextLayoutPolicy(fillWeightedText = true)
}

@Composable
fun ChatBubble(
    message: ChatMessageUi,
    modifier: Modifier = Modifier
) {
    val tokens = HermesDarkTokens
    val isUser = message.author == ChatMessageAuthor.User
    val bubbleWidth = if (isUser) 0.82f else 0.90f
    val textLayoutPolicy = chatBubbleTextLayoutPolicy()

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.fillMaxWidth(bubbleWidth)
        ) {
            Text(
                text = when {
                    isUser -> "You"
                    !message.authorLabel.isNullOrBlank() -> message.authorLabel
                    else -> "Assistant"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(
                    start = if (isUser) 0.dp else tokens.spacing.xs,
                    bottom = tokens.spacing.xxs
                )
            )

            Surface(
                color = if (isUser) HermesInk else tokens.surfaces.panel,
                border = BorderStroke(
                    tokens.spacing.xxs / 2,
                    if (isUser) HermesInk else tokens.borders.subtle
                ),
                shape = bubbleShape(isUser)
            ) {
                if (message.isStreaming && message.text.isBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.spacing.md)
                            .heightIn(min = 28.dp)
                    ) {
                        StreamingProgressDots()
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(tokens.spacing.md),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = message.text,
                            color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f, fill = textLayoutPolicy.fillWeightedText)
                        )
                        if (message.isStreaming) {
                            Spacer(modifier = Modifier.width(tokens.spacing.xs))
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
