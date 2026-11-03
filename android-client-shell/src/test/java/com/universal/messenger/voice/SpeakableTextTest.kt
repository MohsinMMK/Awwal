package com.universal.messenger.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakableTextTest {
    @Test
    fun fencedCodeIsOmitted() {
        val text = "Run this:\n\n```bash\ncurl -s https://gateway/healthz\n```\n\nThen wait."
        assertEquals("Run this: Code block omitted. Then wait.", speakableText(text))
    }

    @Test
    fun replyThatIsOnlyCodeSpeaksPlaceholder() {
        assertEquals("Code block omitted.", speakableText("```kotlin\nval x = 1\n```"))
    }

    @Test
    fun linksKeepLabelAndBareUrlsBecomeLink() {
        assertEquals("See the docs for details.", speakableText("See [the docs](https://example.com/a) for details."))
        assertEquals("Open link now", speakableText("Open https://example.com/x?y=1 now"))
        assertEquals("Mail link", speakableText("Mail <https://example.com>"))
    }

    @Test
    fun emphasisInlineCodeHeadingsQuotesAndListsAreStripped() {
        val markdown = "# Status\n\n> **Gateway** is *healthy* and `hermes` is _ready_.\n\n- one\n- two\n1. three"
        assertEquals("Status. Gateway is healthy and hermes is ready. one two three", speakableText(markdown))
    }

    @Test
    fun whitespaceIsCollapsed() {
        assertEquals("a b c", speakableText("  a \t b\n c  "))
    }

    @Test
    fun chunkPrefersSentenceBoundaries() {
        val chunks = chunkForSpeech("One two. Three four. Five six.", 20)
        assertEquals(listOf("One two. Three four.", "Five six."), chunks)
    }

    @Test
    fun chunkFallsBackToWhitespaceThenHardSplit() {
        assertEquals(listOf("alpha beta", "gamma"), chunkForSpeech("alpha beta gamma", 12))
        assertEquals(listOf("abcde", "fghij", "k"), chunkForSpeech("abcdefghijk", 5))
    }

    @Test
    fun chunksNeverExceedMaxLength() {
        val text = (1..400).joinToString(" ") { "word$it." }
        val chunks = chunkForSpeech(text, 97)
        assertTrue(chunks.all { it.length <= 97 && it.isNotBlank() })
        assertEquals(text.replace(" ", ""), chunks.joinToString("").replace(" ", ""))
        assertEquals(listOf("short"), chunkForSpeech("short", 4000))
        assertTrue(chunkForSpeech("   ", 10).isEmpty())
    }
}
