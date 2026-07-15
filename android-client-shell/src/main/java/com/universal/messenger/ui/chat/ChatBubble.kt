package com.universal.messenger.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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

internal sealed interface MessageTextSegment {
    data class Plain(val text: String) : MessageTextSegment
    data class Code(val language: String?, val code: String, val closed: Boolean) : MessageTextSegment
}

internal fun splitFencedCodeBlocks(text: String): List<MessageTextSegment> {
    val lines = polishedChatText(text).lines()
    if (lines.none { it.trimStart().startsWith("```") }) return listOf(MessageTextSegment.Plain(polishedChatText(text)))
    val segments = mutableListOf<MessageTextSegment>()
    val plain = StringBuilder()
    val code = StringBuilder()
    var inCode = false
    var language: String? = null

    fun flushPlain() {
        val value = plain.toString().trimEnd('\n')
        if (value.isNotBlank()) segments += MessageTextSegment.Plain(value)
        plain.clear()
    }

    lines.forEach { line ->
        val marker = line.trimStart()
        if (marker.startsWith("```")) {
            if (inCode) {
                segments += MessageTextSegment.Code(language, code.toString().trimEnd('\n'), closed = true)
                code.clear()
                language = null
                inCode = false
            } else {
                flushPlain()
                language = marker.removePrefix("```").trim().takeIf { it.isNotBlank() }
                inCode = true
            }
        } else if (inCode) {
            code.append(line).append('\n')
        } else {
            plain.append(line).append('\n')
        }
    }
    if (inCode) {
        segments += MessageTextSegment.Code(language, code.toString().trimEnd('\n'), closed = false)
    } else {
        flushPlain()
    }
    return segments.ifEmpty { listOf(MessageTextSegment.Plain(polishedChatText(text))) }
}

@Composable
fun ChatBubble(
    message: ChatMessageUi,
    modifier: Modifier = Modifier,
    onRetryMessage: ((Int) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    onCopied: (() -> Unit)? = null
) {
    val tokens = LocalHermesTokens.current
    val isUser = message.author == ChatMessageAuthor.User
    val bubbleWidth = if (isUser) 0.82f else 1f
    val textLayoutPolicy = chatBubbleTextLayoutPolicy()
    val context = LocalContext.current

    MessageContextMenuHost(
        message = message,
        onRetry = onRetryMessage,
        onDelete = onDeleteMessage,
        onCopied = onCopied,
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
            if (message.showAuthorLabel) {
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
            }

            Surface(
                color = if (isUser) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                shape = bubbleShape(isUser, tokens),
                modifier = Modifier
                    .animateContentSize(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                    )
                    .semantics {
                        stateDescription = if (message.isStreaming) {
                            "Streaming response"
                        } else {
                            deliveryFooter(message, isUser)
                        }
                    }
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
                    SelectionContainer {
                    MessageTextBody(
                        text = message.text,
                        isStreaming = message.isStreaming,
                        contentColor = if (isUser) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textLayoutPolicy = textLayoutPolicy,
                        onCopyCode = { code ->
                            copyText(context, "Awwal code block", code)
                            onCopied?.invoke()
                        },
                        modifier = Modifier.padding(
                            horizontal = if (isUser) tokens.spacing.md else tokens.spacing.xs,
                            vertical = tokens.spacing.sm
                        )
                    )
                    }
                }
            }

            Text(
                text = deliveryFooter(message, isUser),
                color = when (message.deliveryStatus) {
                    "failed" -> MaterialTheme.colorScheme.error
                    "gateway_changed" -> MaterialTheme.colorScheme.error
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

@Composable
private fun MessageTextBody(
    text: String,
    isStreaming: Boolean,
    contentColor: Color,
    textLayoutPolicy: ChatBubbleTextLayoutPolicy,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    if (isStreaming) {
        Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.bodyLarge,
                softWrap = true,
                modifier = Modifier.weight(1f, fill = textLayoutPolicy.fillWeightedText)
            )
            Spacer(modifier = Modifier.width(tokens.spacing.xs))
            StreamingCursor()
        }
        return
    }
    val segments = splitFencedCodeBlocks(text)
    if (segments.size == 1 && segments.first() is MessageTextSegment.Plain) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = (segments.first() as MessageTextSegment.Plain).text,
                color = contentColor,
                style = MaterialTheme.typography.bodyLarge,
                softWrap = true,
                modifier = Modifier.weight(1f, fill = textLayoutPolicy.fillWeightedText)
            )
            if (isStreaming) {
                Spacer(modifier = Modifier.width(tokens.spacing.xs))
                StreamingCursor()
            }
        }
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
    ) {
        segments.forEach { segment ->
            when (segment) {
                is MessageTextSegment.Plain -> Text(
                    text = segment.text,
                    color = contentColor,
                    style = MaterialTheme.typography.bodyLarge,
                    softWrap = true
                )
                is MessageTextSegment.Code -> CodeBlock(
                    segment = segment,
                    canCopy = segment.closed && !isStreaming,
                    onCopyCode = onCopyCode
                )
            }
        }
        if (isStreaming) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCursor()
                Text(
                    text = "Streaming…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = tokens.spacing.xs)
                )
            }
        }
    }
}

@Composable
private fun CodeBlock(
    segment: MessageTextSegment.Code,
    canCopy: Boolean,
    onCopyCode: (String) -> Unit
) {
    val tokens = LocalHermesTokens.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = tokens.radius.mediumShape,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = segment.language?.uppercase() ?: "CODE",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (canCopy) {
                    TextButton(onClick = { onCopyCode(segment.code) }) {
                        Text("Copy code")
                    }
                } else if (!segment.closed) {
                    Text(
                        text = "Streaming code",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Text(
                text = segment.code,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, lineHeight = 20.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            )
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun deliveryFooter(message: ChatMessageUi, isUser: Boolean): String {
    if (!isUser) return message.timestamp
    return when (message.deliveryStatus) {
        "sending" -> "Sending…"
        "queued" -> "Queued for retry"
        "failed" -> "Failed${if (message.retryCount > 0) " · ${message.retryCount} retries" else ""}"
        "gateway_changed" -> "Review before resending · gateway changed"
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
