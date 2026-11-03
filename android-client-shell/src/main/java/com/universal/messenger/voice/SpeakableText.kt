package com.universal.messenger.voice

/**
 * Turns an agent reply (CommonMark-ish text) into plain text for `TextToSpeech`:
 * fenced code blocks become [codeBlockPlaceholder], inline code keeps its content, `[label](url)`
 * keeps the label, bare URLs become [linkPlaceholder], and emphasis markers, heading hashes,
 * block quotes and list markers are removed before whitespace is collapsed.
 */
fun speakableText(
    markdown: String,
    codeBlockPlaceholder: String = "Code block omitted.",
    linkPlaceholder: String = "link"
): String {
    val withoutFences = replaceFencedCode(markdown, codeBlockPlaceholder)
    val lines = withoutFences.lines().map { line ->
        line
            .replace(HeadingPrefix, "")
            .replace(QuotePrefix, "")
            .replace(ListMarker, "")
    }
    var text = lines.joinToString("\n")
    text = InlineCode.replace(text) { it.groupValues[2] }
    text = ImageOrLink.replace(text) { it.groupValues[1] }
    text = AutoLink.replace(text, linkPlaceholder)
    text = BareUrl.replace(text, linkPlaceholder)
    text = Emphasis.replace(text, "")
    text = UnderscoreEmphasis.replace(text) { it.groupValues[1] }
    // Paragraph and line breaks read as sentence pauses.
    val source = text
    text = BlankLines.replace(source) { match ->
        val before = source.getOrNull(match.range.first - 1)
        if (before == null || before in SentencePunctuation) " " else ". "
    }.replace('\n', ' ')
    text = text.replace(RepeatedStops, "$1 ")
    return text.replace(Whitespace, " ").trim().removePrefix(". ").trim()
}

/**
 * Splits [text] into pieces no longer than [maxLength] (`TextToSpeech.getMaxSpeechInputLength()`),
 * preferring sentence ends (`.`, `!`, `?` followed by whitespace), then whitespace, then a hard split.
 */
fun chunkForSpeech(text: String, maxLength: Int): List<String> {
    require(maxLength > 0) { "maxLength must be positive" }
    val chunks = mutableListOf<String>()
    var remaining = text.trim()
    while (remaining.isNotEmpty()) {
        if (remaining.length <= maxLength) {
            chunks += remaining
            break
        }
        val window = remaining.substring(0, maxLength + 1)
        val sentenceBreak = SentenceEnd.findAll(window)
            .map { it.range.first + 1 }
            .lastOrNull { it in 1..maxLength }
        val whitespaceBreak = window.lastIndexOf(' ').takeIf { it in 1..maxLength }
        val cut = sentenceBreak ?: whitespaceBreak ?: maxLength
        chunks += remaining.substring(0, cut).trim()
        remaining = remaining.substring(cut).trim()
    }
    return chunks.filter { it.isNotEmpty() }
}

private fun replaceFencedCode(markdown: String, placeholder: String): String {
    val out = StringBuilder()
    var inFence = false
    var fence = ""
    markdown.lines().forEach { line ->
        val trimmed = line.trimStart()
        if (!inFence) {
            val match = FenceOpen.find(trimmed)
            if (match != null) {
                inFence = true
                fence = match.groupValues[1]
                out.append('\n').append(placeholder).append('\n')
            } else {
                out.append(line).append('\n')
            }
        } else if (trimmed.startsWith(fence) && trimmed.trim().all { it == fence[0] }) {
            inFence = false
        }
    }
    return out.toString()
}

private val FenceOpen = Regex("^(`{3,}|~{3,})")
private val HeadingPrefix = Regex("^\\s{0,3}#{1,6}\\s+")
private val QuotePrefix = Regex("^\\s{0,3}(>\\s?)+")
private val ListMarker = Regex("^\\s*(?:[-+*]|\\d{1,9}[.)])\\s+")
private val InlineCode = Regex("(`+)(.+?)\\1")
private val ImageOrLink = Regex("!?\\[([^\\]]*)]\\((?:<[^>]*>|[^)\\s]*)(?:\\s+\"[^\"]*\")?\\)")
private val AutoLink = Regex("<(?:https?|mailto):[^>\\s]+>", RegexOption.IGNORE_CASE)
private val BareUrl = Regex("\\bhttps?://[^\\s)]+", RegexOption.IGNORE_CASE)
private val Emphasis = Regex("\\*{1,3}|~~")
private val UnderscoreEmphasis = Regex("(?<![\\w])_{1,3}([^_]+?)_{1,3}(?![\\w])")
private val BlankLines = Regex("\\n\\s*\\n+")
private val RepeatedStops = Regex("([.!?])\\s*\\.\\s+")
private val Whitespace = Regex("\\s+")
private const val SentencePunctuation = ".!?:;,"
private val SentenceEnd = Regex("[.!?](?=\\s)")
