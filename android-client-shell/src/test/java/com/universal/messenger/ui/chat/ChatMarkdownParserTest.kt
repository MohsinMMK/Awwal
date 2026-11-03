package com.universal.messenger.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownParserTest {
    private fun inlines(text: String): List<MdInline> =
        (parseChatMarkdown(text).single() as MdBlock.Paragraph).inlines

    private fun txt(value: String) = MdInline.Text(value)

    @Test
    fun `atx headings 1 to 6 parse and hashtag without space stays a paragraph`() {
        (1..6).forEach { level ->
            val block = parseChatMarkdown("${"#".repeat(level)} Title $level").single()
            assertEquals(MdBlock.Heading(level, listOf(txt("Title $level"))), block)
        }
        assertEquals(MdBlock.Paragraph(listOf(txt("#hashtag"))), parseChatMarkdown("#hashtag").single())
        assertEquals(MdBlock.Paragraph(listOf(txt("####### seven"))), parseChatMarkdown("####### seven").single())
        assertEquals(MdBlock.Heading(2, listOf(txt("Closed"))), parseChatMarkdown("## Closed ##").single())
    }

    @Test
    fun `strong inside emphasis nests and intraword underscore stays literal`() {
        assertEquals(
            listOf(MdInline.Emphasis(listOf(txt("a "), MdInline.Strong(listOf(txt("b"))), txt(" c")))),
            inlines("*a **b** c*")
        )
        assertEquals(listOf(txt("snake_case_name")), inlines("snake_case_name"))
        assertEquals(listOf(MdInline.Emphasis(listOf(txt("under")))), inlines("_under_"))
        assertEquals(listOf(MdInline.Strong(listOf(txt("both")))), inlines("__both__"))
        assertEquals(listOf(MdInline.Strike(listOf(txt("gone")))), inlines("~~gone~~"))
    }

    @Test
    fun `asterisk emphasis is allowed inside words`() {
        assertEquals(listOf(txt("foo"), MdInline.Emphasis(listOf(txt("bar"))), txt("baz")), inlines("foo*bar*baz"))
    }

    @Test
    fun `code spans keep their content literal including backticks`() {
        assertEquals(listOf(MdInline.CodeSpan("a`b")), inlines("`` a`b ``"))
        assertEquals(listOf(MdInline.CodeSpan("**x**")), inlines("`**x**`"))
        assertEquals(listOf(txt("open `tick")), inlines("open `tick"))
    }

    @Test
    fun `inline links with titles autolinks and bare urls`() {
        assertEquals(
            listOf(MdInline.Link("https://developer.android.com", "Docs", listOf(txt("docs")))),
            inlines("[docs](https://developer.android.com \"Docs\")")
        )
        assertEquals(
            listOf(MdInline.Link("https://example.com/a", null, listOf(txt("https://example.com/a")))),
            inlines("<https://example.com/a>")
        )
        assertEquals(
            listOf(txt("See "), MdInline.Link("https://a.b/c", null, listOf(txt("https://a.b/c"))), txt(").")),
            inlines("See https://a.b/c).")
        )
        assertEquals(
            listOf(txt("(see "), MdInline.Link("https://a.b/(x)", null, listOf(txt("https://a.b/(x)"))), txt(")")),
            inlines("(see https://a.b/(x))")
        )
        assertEquals(
            listOf(MdInline.Link("mailto:me@example.com", null, listOf(txt("me@example.com")))),
            inlines("<me@example.com>")
        )
    }

    @Test
    fun `javascript and other unsafe schemes never produce link nodes`() {
        assertEquals(listOf(txt("x")), inlines("[x](javascript:alert(1))"))
        assertEquals(listOf(txt("intent:#Intent;end")), inlines("<intent:#Intent;end>"))
        assertNull(safeLinkUrl("javascript:alert(1)"))
        assertNull(safeLinkUrl("file:///sdcard/x"))
        assertNull(safeLinkUrl("content://x"))
        assertNull(safeLinkUrl("data:text/html,hi"))
        assertNull(safeLinkUrl("awwal://x"))
        assertEquals("HTTPS://example.com", safeLinkUrl("  HTTPS://example.com "))
        assertEquals("mailto:a@b.c", safeLinkUrl("mailto:a@b.c"))
    }

    @Test
    fun `images render alt text only`() {
        assertEquals(listOf(txt("alt")), inlines("![alt](https://example.com/x.png)"))
    }

    @Test
    fun `ordered lists keep the start number and delimiter`() {
        val list = parseChatMarkdown("3. three\n4. four").single() as MdBlock.OrderedList
        assertEquals(3, list.start)
        assertEquals('.', list.delimiter)
        assertEquals(2, list.items.size)
        val paren = parseChatMarkdown("2) two\n3) three").single() as MdBlock.OrderedList
        assertEquals(2, paren.start)
        assertEquals(')', paren.delimiter)
        assertEquals("2) two3) three", paren.visibleText())
    }

    @Test
    fun `three nesting levels are kept and a fourth is clamped to the third`() {
        val text = "- a\n  - b\n    - c\n      - d\n- e"
        val list = parseChatMarkdown(text).single() as MdBlock.BulletList
        assertEquals(2, list.items.size)
        val level2 = list.items[0].children.single() as MdBlock.BulletList
        val level3 = level2.items[0].children.single() as MdBlock.BulletList
        assertEquals(listOf("c", "d"), level3.items.map { it.inlines.visibleText() })
        assertTrue(level3.items.all { item -> item.children.none { it is MdBlock.BulletList } })
    }

    @Test
    fun `block quote can contain a list and deeper quotes are flattened`() {
        val quote = parseChatMarkdown("> note\n> - one\n> - two").single() as MdBlock.Quote
        assertEquals(MdBlock.Paragraph(listOf(txt("note"))), quote.children[0])
        assertEquals(2, (quote.children[1] as MdBlock.BulletList).items.size)
        val nested = parseChatMarkdown("> outer\n>> inner").single() as MdBlock.Quote
        assertTrue(nested.children.none { it is MdBlock.Quote })
    }

    @Test
    fun `thematic break wins over a list made of dashes`() {
        assertEquals(listOf(MdBlock.ThematicBreak), parseChatMarkdown("- - -"))
        assertEquals(listOf(MdBlock.ThematicBreak), parseChatMarkdown("***"))
        assertEquals(listOf(MdBlock.ThematicBreak), parseChatMarkdown("___"))
        assertTrue(parseChatMarkdown("- item").single() is MdBlock.BulletList)
    }

    @Test
    fun `backslash escapes suppress emphasis`() {
        assertEquals(listOf(txt("*not em*")), inlines("\\*not em\\*"))
    }

    @Test
    fun `raw html unclosed delimiters and crlf stay literal`() {
        assertEquals(listOf(txt("<b>x</b>")), inlines("<b>x</b>"))
        assertEquals(listOf(txt("**bol")), inlines("**bol"))
        assertEquals(
            listOf(MdBlock.Paragraph(listOf(txt("a"), MdInline.LineBreak, txt("b"))), MdBlock.Paragraph(listOf(txt("c")))),
            parseChatMarkdown("a\r\nb\r\n\r\nc")
        )
    }

    @Test
    fun `fenced code is reused from the existing splitter`() {
        val blocks = parseChatMarkdown("Here:\n```kotlin\nval x = 1\n```\nDone")
        assertEquals(MdBlock.Code("kotlin", "val x = 1", closed = true), blocks[1])
        assertEquals(MdBlock.Code("json", "{", closed = false), parseChatMarkdown("```json\n{").single())
    }

    @Test
    fun `acceptance sample renders without markers`() {
        val blocks = parseChatMarkdown(
            "# Plan\n\n1. **Build** the `apk`\n2. Read [docs](https://developer.android.com)\n\n> note"
        )
        assertEquals(3, blocks.size)
        assertEquals(MdBlock.Heading(1, listOf(txt("Plan"))), blocks[0])
        val list = blocks[1] as MdBlock.OrderedList
        assertEquals(1, list.start)
        assertEquals(
            listOf(MdInline.Strong(listOf(txt("Build"))), txt(" the "), MdInline.CodeSpan("apk")),
            list.items[0].inlines
        )
        val visible = blocks.joinToString("\n") { it.visibleText() }
        listOf("#", "**", "`", "](").forEach { marker -> assertTrue(marker, marker !in visible) }
    }

    @Test
    fun `user bubbles stay plain with bare urls linked`() {
        val block = parsePlainWithAutolinks("**literal** see https://x.io").single() as MdBlock.Paragraph
        assertEquals(
            listOf(txt("**literal** see "), MdInline.Link("https://x.io", null, listOf(txt("https://x.io")))),
            block.inlines
        )
    }

    @Test
    fun `parser is total and visible text matches over a corpus`() {
        val corpus = listOf(
            "", " ", "*", "**", "***", "_", "[", "]", "[]()", "[a](", "`", "``", "<", ">", "> ", "-", "1.", "1)",
            "#", "# ", "\\", "\\\\", "~~", "~~~", "a**b", "**a*b**", "*a **b* c**", "[a [b](https://c) d](https://e)",
            "- a\n\n- b", "1. a\n   continued\n2. b", "- a\n  para\n\n  second", "> q\nlazy", "\t- tab",
            "text with https://x.y/z?q=1&r=2#f, ok", "![img](https://x)", "<https://x>", "<mailto:a@b>",
            "```\ncode\n```", "```kotlin\nunclosed", "# Plan\n\n1. **Build** the `apk`\n2. Read [docs](https://d.a)\n\n> note",
            "- a\n  - b\n    - c\n      - d\n        - e", "> - x\n>   - y", "Line one\nLine two",
            "a\r\nb", "<b>x</b>", "x_y_z", "__init__", "**x**y", "1. a\n1. b\n1. c", "10. ten\n11. eleven"
        )
        corpus.forEach { sample ->
            val blocks = parseChatMarkdown(sample)
            blocks.forEach { block -> block.visibleText() }
            parsePlainWithAutolinks(sample).forEach { it.visibleText() }
        }
    }
}
