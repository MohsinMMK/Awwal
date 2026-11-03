package com.universal.messenger.ui.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownFormattingTest {
    @Test
    fun `empty selection inserts paired markers with caret between them`() {
        val edit = toggleInline("Ship ", 5, 5, InlineMarker.Bold)
        assertEquals(MarkdownEdit("Ship ****", 7, 7), edit)
        assertTrue(isInlineActive(edit.text, edit.selectionStart, edit.selectionEnd, InlineMarker.Bold))
    }

    @Test
    fun `wrap keeps the selection on the inner text`() {
        val edit = toggleInline("Ship today", 5, 10, InlineMarker.Bold)
        assertEquals(MarkdownEdit("Ship **today**", 7, 12), edit)
    }

    @Test
    fun `toggling an already wrapped selection unwraps it`() {
        assertTrue(isInlineActive("Ship **today**", 7, 12, InlineMarker.Bold))
        assertEquals(MarkdownEdit("Ship today", 5, 10), toggleInline("Ship **today**", 7, 12, InlineMarker.Bold))
        assertEquals(MarkdownEdit("a b", 2, 3), toggleInline("a *b*", 3, 4, InlineMarker.Italic))
        assertEquals(MarkdownEdit("run x", 4, 5), toggleInline("run `x`", 5, 6, InlineMarker.Code))
    }

    @Test
    fun `italic is not detected inside strong emphasis`() {
        assertFalse(isInlineActive("Ship **today**", 7, 12, InlineMarker.Italic))
        val edit = toggleInline("Ship **today**", 7, 12, InlineMarker.Italic)
        assertEquals(MarkdownEdit("Ship ***today***", 8, 13), edit)
        assertTrue(isInlineActive(edit.text, 8, 13, InlineMarker.Italic))
        assertTrue(isInlineActive(edit.text, 8, 13, InlineMarker.Bold))
        // Removing italic from ***x*** leaves the strong emphasis.
        assertEquals(MarkdownEdit("Ship **today**", 7, 12), toggleInline(edit.text, 8, 13, InlineMarker.Italic))
    }

    @Test
    fun `bold is not detected around single emphasis`() {
        assertFalse(isInlineActive("*a*", 1, 2, InlineMarker.Bold))
        assertTrue(isInlineActive("*a*", 1, 2, InlineMarker.Italic))
    }

    @Test
    fun `code with an embedded backtick uses a longer padded fence`() {
        val edit = toggleInline("use a`b now", 4, 7, InlineMarker.Code)
        assertEquals("use `` a`b `` now", edit.text)
        assertEquals("a`b", edit.text.substring(edit.selectionStart, edit.selectionEnd))
        assertTrue(isInlineActive(edit.text, edit.selectionStart, edit.selectionEnd, InlineMarker.Code))
        assertEquals(
            MarkdownEdit("use a`b now", 4, 7),
            toggleInline(edit.text, edit.selectionStart, edit.selectionEnd, InlineMarker.Code)
        )
    }

    @Test
    fun `bullet toggle prefixes every touched line and removes when all prefixed`() {
        val text = "one\ntwo\nthree"
        val on = toggleBulletList(text, 1, 6)
        assertEquals("- one\n- two\nthree", on.text)
        assertEquals(3, on.selectionStart)
        assertEquals(10, on.selectionEnd)
        assertTrue(isBulletListActive(on.text, on.selectionStart, on.selectionEnd))
        val off = toggleBulletList(on.text, on.selectionStart, on.selectionEnd)
        assertEquals(MarkdownEdit(text, 1, 6), off)
    }

    @Test
    fun `bullet toggle on caret prefixes the current line and moves caret`() {
        assertEquals(MarkdownEdit("- ", 2, 2), toggleBulletList("", 0, 0))
        assertEquals(MarkdownEdit("a\n- b", 5, 5), toggleBulletList("a\nb", 3, 3))
    }

    @Test
    fun `bullet toggle only adds markers to unprefixed lines`() {
        val edit = toggleBulletList("- one\ntwo", 0, 9)
        assertEquals("- one\n- two", edit.text)
    }

    @Test
    fun `selection ending after a newline does not touch the next line`() {
        assertEquals("- one\ntwo", toggleBulletList("one\ntwo", 0, 4).text)
    }

    @Test
    fun `link uses pointy brackets when the destination has spaces`() {
        val edit = insertLink("see docs", 4, 8, "docs", "https://example.com/my file")
        assertEquals("see [docs](<https://example.com/my file>)", edit.text)
        assertEquals(edit.text.length, edit.selectionStart)
        assertEquals(edit.selectionStart, edit.selectionEnd)
    }

    @Test
    fun `link without label uses the url and escapes brackets`() {
        assertEquals("[https://a.example](https://a.example)", markdownLink("", "https://a.example"))
        assertEquals("[a\\]b](https://a.example)", markdownLink("a]b", "https://a.example"))
    }

    @Test
    fun `link rejects non http schemes and hostless urls`() {
        listOf(
            "javascript:alert(1)",
            "content://com.example/file",
            "file:///etc/passwd",
            "intent://scan/#Intent;scheme=zxing;end",
            "ftp://x",
            "https://",
            "not a url",
            ""
        ).forEach { url ->
            assertFalse(url, isValidLinkUrl(url))
            assertEquals(MarkdownEdit("x", 0, 1), insertLink("x", 0, 1, "x", url))
        }
        assertTrue(isValidLinkUrl("HTTPS://Example.com/path?q=1"))
        assertTrue(isValidLinkUrl("http://10.0.2.2:3000"))
    }

    @Test
    fun `edits that would exceed the max length are no ops`() {
        val nearCap = "a".repeat(ComposerMaxLength - 3)
        assertEquals(
            MarkdownEdit(nearCap, 0, 1),
            toggleInline(nearCap, 0, 1, InlineMarker.Bold)
        )
        val single = toggleInline(nearCap, 0, 1, InlineMarker.Italic)
        assertEquals(ComposerMaxLength - 1, single.text.length)
        val full = "b".repeat(ComposerMaxLength)
        assertEquals(MarkdownEdit(full, 0, 0), toggleBulletList(full, 0, 0))
        assertEquals(MarkdownEdit(full, 0, 0), insertLink(full, 0, 0, "x", "https://a.example"))
    }

    @Test
    fun `reversed selections are normalised`() {
        assertEquals(MarkdownEdit("**ab**", 2, 4), toggleInline("ab", 2, 0, InlineMarker.Bold))
    }
}
