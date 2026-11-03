package com.universal.messenger.voice

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import com.universal.messenger.ui.input.ComposerMaxLength

/**
 * Tracks the span that live dictation owns inside the composer text. Each partial result replaces
 * the previously inserted span (so the field shows the recogniser's latest hypothesis) and the
 * final result replaces it once more. A separating space is added when the character before the
 * anchor is not whitespace (and after it, when dictating into the middle of a word), and the
 * insertion is clamped so the composer never exceeds [maxLength].
 */
class DictationInsertion(anchor: Int, private val maxLength: Int = ComposerMaxLength) {
    data class Edit(val start: Int, val end: Int, val value: String, val caret: Int)

    private var start = anchor.coerceAtLeast(0)
    private var inserted = ""

    /** Text currently owned by this dictation (including separators). */
    val insertedText: String get() = inserted

    fun applyPartial(text: String, partial: String): Edit = replaceSpan(text, partial)

    fun applyFinal(text: String, final: String): Edit = replaceSpan(text, final)

    /**
     * Removes the uncommitted span (agent/session switch), or returns null when the text no
     * longer contains it exactly (for example after the user sent and cleared the message).
     */
    fun discard(text: String): Edit? {
        if (inserted.isEmpty()) return null
        val end = start + inserted.length
        if (end > text.length || text.substring(start, end) != inserted) return null
        inserted = ""
        return Edit(start, end, "", start)
    }

    private fun replaceSpan(text: String, recognized: String): Edit {
        start = start.coerceIn(0, text.length)
        val currentEnd = (start + inserted.length).coerceAtMost(text.length)
        val words = recognized.trim()
        var wordsEnd = 0
        val value = if (words.isEmpty()) {
            ""
        } else {
            val before = text.getOrNull(start - 1)
            val after = text.getOrNull(currentEnd)
            buildString {
                if (before != null && !before.isWhitespace()) append(' ')
                append(words)
                wordsEnd = length
                if (after != null && after.isLetterOrDigit()) append(' ')
            }
        }
        val room = maxLength - (text.length - (currentEnd - start))
        val clamped = value.take(room.coerceAtLeast(0))
        inserted = clamped
        // The caret lands right after the recognised words (before any trailing separator).
        return Edit(start, currentEnd, clamped, start + minOf(clamped.length, wordsEnd))
    }
}

/** Applies a dictation [edit] as one `TextFieldState.edit` transaction with the caret after it. */
fun TextFieldState.applyDictation(edit: DictationInsertion.Edit) {
    edit {
        val start = edit.start.coerceIn(0, length)
        val end = edit.end.coerceIn(start, length)
        replace(start, end, edit.value)
        selection = TextRange(edit.caret.coerceIn(0, length))
    }
}
