package com.universal.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Bullet
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.universal.messenger.R
import com.universal.messenger.ui.streaming.StreamingCursor
import com.universal.messenger.ui.theme.LocalAwwalTokens

/** A highlighted range in a block's [visibleText] coordinates (end exclusive). */
data class HighlightRange(val start: Int, val end: Int, val isCurrent: Boolean = false)

/** Highlight ranges per block index of a parsed message. */
typealias BlockHighlights = Map<Int, List<HighlightRange>>

/** Material 3 role-based styles for the Markdown renderer (no colour literals). */
@Immutable
internal data class MarkdownStyles(
    val body: TextStyle,
    val heading1: TextStyle,
    val heading2: TextStyle,
    val heading3: TextStyle,
    val code: TextStyle,
    val contentColor: Color,
    val quoteColor: Color,
    val dividerColor: Color,
    val inlineCode: SpanStyle,
    val linkStyles: TextLinkStyles,
    val highlight: SpanStyle,
    val currentHighlight: SpanStyle,
    val orderedIndentPerChar: TextUnit = 0.5.em
)

@Composable
internal fun rememberMarkdownStyles(isUser: Boolean, contentColor: Color): MarkdownStyles {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    return remember(colors, typography, isUser, contentColor) {
        markdownStyles(colors, typography, isUser, contentColor)
    }
}

internal fun markdownStyles(
    colors: ColorScheme,
    typography: Typography,
    isUser: Boolean,
    contentColor: Color
): MarkdownStyles {
    val linkColor = if (isUser) colors.onPrimaryContainer else colors.primary
    return MarkdownStyles(
        body = typography.bodyLarge.copy(lineBreak = LineBreak.Paragraph),
        heading1 = typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        heading2 = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        heading3 = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        code = typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, lineHeight = 20.sp),
        contentColor = contentColor,
        quoteColor = if (isUser) colors.onPrimaryContainer else colors.onSurfaceVariant,
        dividerColor = colors.outlineVariant,
        inlineCode = SpanStyle(
            fontFamily = FontFamily.Monospace,
            background = colors.surfaceContainerHighest,
            color = colors.onSurface
        ),
        linkStyles = TextLinkStyles(
            style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
            focusedStyle = SpanStyle(background = colors.secondaryContainer),
            pressedStyle = SpanStyle(background = colors.secondaryContainer)
        ),
        highlight = SpanStyle(background = colors.tertiaryContainer, color = colors.onTertiaryContainer),
        currentHighlight = SpanStyle(
            background = colors.tertiary,
            color = colors.onTertiary,
            textDecoration = TextDecoration.Underline,
            fontWeight = FontWeight.Bold
        )
    )
}

/**
 * Renders parsed message blocks: one `Text(AnnotatedString)` per paragraph/heading/list, a divider bar for
 * quotes, `HorizontalDivider` for thematic breaks and [MarkdownCodeBlock] for fenced code.
 */
@Composable
internal fun MarkdownMessageBody(
    blocks: List<MdBlock>,
    contentColor: Color,
    isUser: Boolean,
    highlights: BlockHighlights?,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    showStreamingCursor: Boolean = false,
    onLinkOpenFailed: () -> Unit = {}
) {
    val tokens = LocalAwwalTokens.current
    val styles = rememberMarkdownStyles(isUser, contentColor)
    val uriHandler = LocalUriHandler.current
    val currentOnLinkOpenFailed by rememberUpdatedState(onLinkOpenFailed)
    val linkListener = remember(uriHandler) {
        LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            runCatching { uriHandler.openUri(url) }.onFailure { currentOnLinkOpenFailed() }
        }
    }
    val single = blocks.singleOrNull()
    if (blocks.isEmpty() || single is MdBlock.Paragraph || single is MdBlock.Heading) {
        Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
            if (single != null) {
                MarkdownBlock(
                    block = single,
                    styles = styles,
                    highlights = highlights?.get(0).orEmpty(),
                    linkListener = linkListener,
                    isStreaming = isStreaming,
                    onCopyCode = onCopyCode,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            if (showStreamingCursor) {
                Spacer(modifier = Modifier.width(tokens.spacing.xs))
                StreamingCursor()
            }
        }
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
        blocks.forEachIndexed { index, block ->
            MarkdownBlock(
                block = block,
                styles = styles,
                highlights = highlights?.get(index).orEmpty(),
                linkListener = linkListener,
                isStreaming = isStreaming,
                onCopyCode = onCopyCode
            )
        }
        if (showStreamingCursor) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCursor()
                Text(
                    text = stringResource(R.string.chat_streaming),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = tokens.spacing.xs)
                )
            }
        }
    }
}

@Composable
private fun MarkdownBlock(
    block: MdBlock,
    styles: MarkdownStyles,
    highlights: List<HighlightRange>,
    linkListener: LinkInteractionListener,
    isStreaming: Boolean,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = styles.contentColor
) {
    when (block) {
        is MdBlock.Code -> MarkdownCodeBlock(
            block = block,
            canCopy = block.closed && !isStreaming,
            onCopyCode = onCopyCode,
            highlight = { code -> code.highlighted(highlights, styles) },
            modifier = modifier
        )
        MdBlock.ThematicBreak -> HorizontalDivider(
            color = styles.dividerColor,
            modifier = modifier.padding(vertical = LocalAwwalTokens.current.spacing.xs)
        )
        is MdBlock.Quote -> Row(modifier = modifier.height(IntrinsicSize.Min)) {
            VerticalDivider(thickness = 4.dp, color = styles.dividerColor)
            Column(
                modifier = Modifier.padding(start = LocalAwwalTokens.current.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
            ) {
                var offset = 0
                block.children.forEach { child ->
                    val length = child.visibleText().length
                    val childStart = offset
                    MarkdownBlock(
                        block = child,
                        styles = styles,
                        highlights = highlights.shiftedInto(childStart, length),
                        linkListener = linkListener,
                        isStreaming = isStreaming,
                        onCopyCode = onCopyCode,
                        color = styles.quoteColor
                    )
                    offset += length + 1
                }
            }
        }
        is MdBlock.Heading -> Text(
            text = remember(block, styles, highlights, linkListener) {
                block.toAnnotatedString(styles, highlights, linkListener)
            },
            color = color,
            style = when (block.level) {
                1 -> styles.heading1
                2 -> styles.heading2
                else -> styles.heading3
            },
            modifier = modifier.semantics { heading() }
        )
        else -> Text(
            text = remember(block, styles, highlights, linkListener) {
                block.toAnnotatedString(styles, highlights, linkListener)
            },
            color = color,
            style = styles.body,
            softWrap = true,
            modifier = modifier
        )
    }
}

/** Fenced code: language label, "Copy code" once closed, horizontal scroll, "Streaming code" while open. */
@Composable
internal fun MarkdownCodeBlock(
    block: MdBlock.Code,
    canCopy: Boolean,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    highlight: (String) -> AnnotatedString = { AnnotatedString(it) }
) {
    val tokens = LocalAwwalTokens.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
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
                    text = block.language?.uppercase() ?: stringResource(R.string.chat_code_block_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (canCopy) {
                    TextButton(onClick = { onCopyCode(block.code) }) {
                        Text(stringResource(R.string.chat_copy_code))
                    }
                } else if (!block.closed) {
                    Text(
                        text = stringResource(R.string.chat_streaming_code),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Text(
                text = highlight(block.code),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, lineHeight = 20.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            )
        }
    }
}

private fun List<HighlightRange>.shiftedInto(start: Int, length: Int): List<HighlightRange> =
    mapNotNull { range ->
        val s = (range.start - start).coerceAtLeast(0)
        val e = (range.end - start).coerceAtMost(length)
        if (e > s) HighlightRange(s, e, range.isCurrent) else null
    }

private fun String.highlighted(highlights: List<HighlightRange>, styles: MarkdownStyles): AnnotatedString =
    if (highlights.isEmpty()) {
        AnnotatedString(this)
    } else {
        buildAnnotatedString {
            append(this@highlighted)
            applyHighlights(highlights, styles, length)
        }
    }

private fun AnnotatedString.Builder.applyHighlights(
    highlights: List<HighlightRange>,
    styles: MarkdownStyles,
    textLength: Int
) {
    highlights.forEach { range ->
        val start = range.start.coerceIn(0, textLength)
        val end = range.end.coerceIn(start, textLength)
        if (end > start) addStyle(if (range.isCurrent) styles.currentHighlight else styles.highlight, start, end)
    }
}

/**
 * Builds the `AnnotatedString` for one block. Its `text` always equals [visibleText]; [highlights] are applied
 * on top with `addStyle` (search matches, T3-F3).
 */
internal fun MdBlock.toAnnotatedString(
    styles: MarkdownStyles,
    highlights: List<HighlightRange>,
    linkListener: LinkInteractionListener?
): AnnotatedString = buildAnnotatedString {
    when (val block = this@toAnnotatedString) {
        is MdBlock.Heading -> appendInlines(block.inlines, styles, linkListener)
        is MdBlock.Paragraph -> appendInlines(block.inlines, styles, linkListener)
        is MdBlock.BulletList -> appendBulletList(block, styles, linkListener)
        is MdBlock.OrderedList -> appendOrderedList(block, styles, linkListener, depthIndent = 0.em)
        is MdBlock.Quote -> block.children.forEachIndexed { index, child ->
            if (index > 0) append('\n')
            append(child.toAnnotatedString(styles, emptyList(), linkListener))
        }
        MdBlock.ThematicBreak -> Unit
        is MdBlock.Code -> append(block.code)
    }
    applyHighlights(highlights, styles, length)
}

private fun AnnotatedString.Builder.appendBulletList(
    list: MdBlock.BulletList,
    styles: MarkdownStyles,
    linkListener: LinkInteractionListener?,
    extraIndent: TextUnit = 0.em
) {
    // Inside a numbered item the hanging indent already reserves the "n. " width: the bullet sits under the text.
    val base = Bullet.DefaultIndentation
    val indentation = if (extraIndent.value > base.value && base.isEm) extraIndent else base
    withBulletList(indentation = indentation) {
        list.items.forEach { item ->
            withBulletListItem {
                appendListItem(item, styles, linkListener)
            }
        }
    }
}

private fun AnnotatedString.Builder.appendOrderedList(
    list: MdBlock.OrderedList,
    styles: MarkdownStyles,
    linkListener: LinkInteractionListener?,
    depthIndent: TextUnit
) {
    // No official numbered-bullet API exists: a hanging indent keeps wrapped lines aligned after "n. ".
    list.items.forEachIndexed { index, item ->
        val prefix = orderedListPrefix(list.start, index, list.delimiter)
        val hanging = (styles.orderedIndentPerChar.value * prefix.length).em
        val restLine = (depthIndent.value + hanging.value).em
        withStyle(ParagraphStyle(textIndent = TextIndent(firstLine = depthIndent, restLine = restLine))) {
            append(prefix)
            // Nested lists of a numbered item align with the item's text, after the "n. " prefix.
            appendListItem(item, styles, linkListener, nestedIndent = restLine)
        }
    }
}

private fun AnnotatedString.Builder.appendListItem(
    item: MdListItem,
    styles: MarkdownStyles,
    linkListener: LinkInteractionListener?,
    nestedIndent: TextUnit = 0.em
) {
    appendInlines(item.inlines, styles, linkListener)
    item.children.forEach { child ->
        when (child) {
            is MdBlock.Paragraph -> {
                append('\n')
                appendInlines(child.inlines, styles, linkListener)
            }
            is MdBlock.BulletList -> appendBulletList(child, styles, linkListener, nestedIndent)
            is MdBlock.OrderedList -> appendOrderedList(child, styles, linkListener, depthIndent = nestedIndent)
            else -> append(child.visibleText())
        }
    }
}

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<MdInline>,
    styles: MarkdownStyles,
    linkListener: LinkInteractionListener?
) {
    inlines.forEach { inline ->
        when (inline) {
            is MdInline.Text -> append(inline.value)
            is MdInline.Strong -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInlines(inline.children, styles, linkListener)
            }
            is MdInline.Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlines(inline.children, styles, linkListener)
            }
            is MdInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(inline.children, styles, linkListener)
            }
            is MdInline.CodeSpan -> withStyle(styles.inlineCode) { append(inline.code) }
            is MdInline.Link -> withLink(LinkAnnotation.Url(inline.url, styles.linkStyles, linkListener)) {
                appendInlines(inline.children, styles, linkListener)
            }
            MdInline.LineBreak -> append('\n')
        }
    }
}
