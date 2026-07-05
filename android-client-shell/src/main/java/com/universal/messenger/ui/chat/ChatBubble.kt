package com.universal.messenger.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.sp
import com.universal.messenger.ui.streaming.StreamingCursor
import com.universal.messenger.ui.streaming.StreamingProgressDots
import com.universal.messenger.ui.theme.LocalHermesTokens

internal data class ChatBubbleTextLayoutPolicy(
    val fillWeightedText: Boolean
)

internal fun chatBubbleTextLayoutPolicy(): ChatBubbleTextLayoutPolicy {
    return ChatBubbleTextLayoutPolicy(fillWeightedText = false)
}

internal fun polishedChatText(text: String): String = text
    .replace(Regex("[ \\t]+\\n"), "\n")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trimEnd()

@Composable
fun ChatBubble(
    message: ChatMessageUi,
    modifier: Modifier = Modifier,
    onRetryMessage: ((Int) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null
) {
    val tokens = LocalHermesTokens.current
    val isUser = message.author == ChatMessageAuthor.User
    val bubbleStyle = chatBubbleSurfaceStyle(isUser = isUser, tokens = tokens)
    val bubbleWidth = if (isUser) 0.78f else 0.86f
    val textLayoutPolicy = chatBubbleTextLayoutPolicy()

    MessageContextMenuHost(
        message = message,
        onRetry = onRetryMessage,
        onDelete = onDeleteMessage,
        modifier = modifier.fillMaxWidth()
    ) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
                color = bubbleStyle.containerColor,
                border = if (bubbleStyle.showBorder) {
                    BorderStroke(1.dp, bubbleStyle.borderColor)
                } else {
                    null
                },
                shape = bubbleShape(isUser, tokens),
                modifier = Modifier.animateContentSize(animationSpec = tween(tokens.motion.quick))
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
                            text = polishedChatText(message.text),
                            color = if (bubbleStyle.contentColor == Color.Unspecified) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                bubbleStyle.contentColor
                            },
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                            softWrap = true,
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
                text = deliveryFooter(message, isUser),
                color = when (message.deliveryStatus) {
                    "failed" -> MaterialTheme.colorScheme.error
                    "attachment_failed" -> MaterialTheme.colorScheme.error
                    "queued" -> MaterialTheme.colorScheme.tertiary
                    "sending" -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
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
}

private fun deliveryFooter(message: ChatMessageUi, isUser: Boolean): String {
    if (!isUser) return message.timestamp
    return when (message.deliveryStatus) {
        "sending" -> "Sending…"
        "queued" -> "Queued for retry"
        "failed" -> "Failed${if (message.retryCount > 0) " · ${message.retryCount} retries" else ""}"
        "attachment_failed" -> "Attachment failed · reattach to resend"
        else -> message.timestamp
    }
}

private fun bubbleShape(isUser: Boolean, tokens: com.universal.messenger.ui.theme.HermesDesignTokens): RoundedCornerShape {
    val radius = tokens.radius.lg
    val tail = tokens.radius.xs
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
