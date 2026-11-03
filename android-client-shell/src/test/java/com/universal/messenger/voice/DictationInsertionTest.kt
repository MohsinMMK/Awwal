package com.universal.messenger.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictationInsertionTest {
    private fun DictationInsertion.Edit.applyTo(text: String) =
        text.substring(0, start) + value + text.substring(end)

    @Test
    fun insertsIntoEmptyTextWithoutSeparator() {
        val insertion = DictationInsertion(anchor = 0)
        val edit = insertion.applyPartial("", "hello")
        assertEquals("hello", edit.applyTo(""))
        assertEquals(5, edit.caret)
    }

    @Test
    fun addsLeadingSpaceAfterNonWhitespace() {
        val text = "Schedule"
        val edit = DictationInsertion(anchor = text.length).applyPartial(text, "the deploy")
        assertEquals("Schedule the deploy", edit.applyTo(text))
    }

    @Test
    fun noLeadingSpaceAfterWhitespace() {
        val text = "Schedule "
        val edit = DictationInsertion(anchor = text.length).applyPartial(text, "it")
        assertEquals("Schedule it", edit.applyTo(text))
    }

    @Test
    fun successivePartialsReplaceThePreviousSpanAndFinalCommits() {
        val insertion = DictationInsertion(anchor = 2)
        var text = "Hi"
        text = insertion.applyPartial(text, "hel").applyTo(text)
        assertEquals("Hi hel", text)
        text = insertion.applyPartial(text, "hello wor").applyTo(text)
        assertEquals("Hi hello wor", text)
        val final = insertion.applyFinal(text, "Hello world.")
        text = final.applyTo(text)
        assertEquals("Hi Hello world.", text)
        assertEquals(text.length, final.caret)
    }

    @Test
    fun anchorInTheMiddleSeparatesBothSides() {
        val text = "abcdef"
        val insertion = DictationInsertion(anchor = 3)
        val edit = insertion.applyPartial(text, "XY")
        assertEquals("abc XY def", edit.applyTo(text))
        assertEquals(6, edit.caret)
    }

    @Test
    fun clampsToMaxLength() {
        val text = "a".repeat(8)
        val edit = DictationInsertion(anchor = 8, maxLength = 12).applyFinal(text, "hello world")
        val result = edit.applyTo(text)
        assertEquals(12, result.length)
        assertEquals("aaaaaaaa hel", result)
    }

    @Test
    fun emptyPartialRemovesPreviousSpan() {
        val insertion = DictationInsertion(anchor = 0)
        var text = insertion.applyPartial("", "hey").applyTo("")
        text = insertion.applyPartial(text, "").applyTo(text)
        assertEquals("", text)
    }

    @Test
    fun discardRemovesOnlyAnUnchangedSpan() {
        val insertion = DictationInsertion(anchor = 2)
        val text = insertion.applyPartial("Hi", "there").applyTo("Hi")
        val discard = insertion.discard(text)!!
        assertEquals("Hi", discard.applyTo(text))

        val other = DictationInsertion(anchor = 0)
        val typed = other.applyPartial("", "draft").applyTo("")
        assertNull(other.discard(""))
        assertEquals("draft", typed)
    }
}
