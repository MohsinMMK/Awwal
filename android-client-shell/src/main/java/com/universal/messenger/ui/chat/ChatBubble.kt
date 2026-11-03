package com.universal.messenger.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.universal.messenger.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.streaming.StreamingCursor
import com.universal.messenger.ui.theme.LocalAwwalTokens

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
    onCopied: (() -> Unit)? = null,
    onReadAloud: ((ChatMessageUi) -> Unit)? = null,
    speakingMessageId: String? = null,
    onStopReading: (() -> Unit)? = null,
    highlights: BlockHighlights? = null,
    onLinkOpenFailed: () -> Unit = {},
    onEditMessage: ((Int) -> Unit)? = null,
    onRegenerate: ((Int) -> Unit)? = null
) {
    val tokens = LocalAwwalTokens.current
    val isUser = message.author == ChatMessageAuthor.User
    val bubbleWidth = if (isUser) 0.82f else 1f
    val textLayoutPolicy = chatBubbleTextLayoutPolicy()
    val context = LocalContext.current
    val isCurrentSearchMatch = highlights?.values?.any { ranges -> ranges.any { it.isCurrent } } == true
    val baseState = if (message.isStreaming) "Streaming response" else deliveryFooter(message, isUser)
    // T3-F3: the bubble holding the current search match says so first.
    val bubbleState = if (isCurrentSearchMatch) {
        stringResource(R.string.search_current_match_state, baseState)
    } else {
        baseState
    }

    MessageContextMenuHost(
        message = message,
        onRetry = onRetryMessage,
        onDelete = onDeleteMessage,
        onCopied = onCopied,
        onReadAloud = onReadAloud,
        isSpeaking = speakingMessageId != null && speakingMessageId == message.id,
        onStopReading = onStopReading,
        onEdit = onEditMessage,
        onRegenerate = onRegenerate,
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
                shape = bubbleShape(isUser),
                modifier = Modifier
                    .semantics { stateDescription = bubbleState }
            ) {
                SelectionContainer {
                    MessageTextBody(
                        text = message.text,
                        isUser = isUser,
                        isStreaming = message.isStreaming,
                        showStreamingCursor = message.showStreamingCursor,
                        contentColor = if (isUser) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textLayoutPolicy = textLayoutPolicy,
                        highlights = highlights,
                        onLinkOpenFailed = onLinkOpenFailed,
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

/** Streaming text longer than this renders as plain `Text` until completion, to bound per-frame parsing. */
internal const val STREAMING_MARKDOWN_MAX_CHARS = 20_000

/**
 * Finished agent replies longer than this render as plain text with links: Markdown parsing is linear, but a
 * multi-hundred-KB reply would still cost a noticeable main-thread parse per composition.
 */
internal const val MARKDOWN_MAX_CHARS = 50_000

/**
 * Agent replies parse as Markdown (T3-F1); user bubbles stay plain text with bare URLs linked.
 *
 * Agent text is untrusted and this runs on the main thread (bubbles) and on `Dispatchers.Default` (search), so
 * as defence in depth any parser failure falls back to the plain-text path instead of crashing the app.
 */
internal fun parseMessageBlocks(text: String, isUser: Boolean): List<MdBlock> {
    if (isUser || text.length > MARKDOWN_MAX_CHARS) return parsePlainWithAutolinks(text)
    return try {
        parseChatMarkdown(text)
    } catch (error: StackOverflowError) {
        parsePlainWithAutolinks(text)
    } catch (error: RuntimeException) {
        parsePlainWithAutolinks(text)
    }
}

@Composable
private fun MessageTextBody(
    text: String,
    isUser: Boolean,
    isStreaming: Boolean,
    showStreamingCursor: Boolean,
    contentColor: Color,
    textLayoutPolicy: ChatBubbleTextLayoutPolicy,
    highlights: BlockHighlights?,
    onCopyCode: (String) -> Unit,
    onLinkOpenFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAwwalTokens.current
    if (isStreaming && text.length > STREAMING_MARKDOWN_MAX_CHARS) {
        Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.bodyLarge,
                softWrap = true,
                modifier = Modifier.weight(1f, fill = textLayoutPolicy.fillWeightedText)
            )
            Spacer(modifier = Modifier.width(tokens.spacing.xs))
            if (showStreamingCursor) StreamingCursor()
        }
        return
    }
    val blocks = remember(text, isUser) { parseMessageBlocks(text, isUser) }
    MarkdownMessageBody(
        blocks = blocks,
        contentColor = contentColor,
        isUser = isUser,
        highlights = highlights,
        onCopyCode = onCopyCode,
        isStreaming = isStreaming,
        showStreamingCursor = showStreamingCursor,
        onLinkOpenFailed = onLinkOpenFailed,
        modifier = modifier
    )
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

// Material 3 shape scale: large (16dp) corners with an extra-small (4dp) tail corner.
private val BubbleCornerRadius = 16.dp
private val BubbleTailRadius = 4.dp
private val UserBubbleShape = RoundedCornerShape(
    topStart = BubbleCornerRadius,
    topEnd = BubbleCornerRadius,
    bottomStart = BubbleCornerRadius,
    bottomEnd = BubbleTailRadius
)
private val AgentBubbleShape = RoundedCornerShape(
    topStart = BubbleCornerRadius,
    topEnd = BubbleCornerRadius,
    bottomStart = BubbleTailRadius,
    bottomEnd = BubbleCornerRadius
)

private fun bubbleShape(isUser: Boolean): RoundedCornerShape =
    if (isUser) UserBubbleShape else AgentBubbleShape
