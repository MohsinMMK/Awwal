package com.universal.messenger.ui.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageComposerChromeTest {
    @Test
    fun `composer chrome is floating instead of a bottom dock`() {
        val chrome = messageComposerChrome()

        assertEquals(0f, chrome.outerContainerAlpha)
        assertEquals(1f, chrome.pillContainerAlpha)
        assertTrue(chrome.usesImePadding)
        assertTrue(chrome.usesNavigationBarPadding)
    }

    @Test
    fun `composer text field does not draw an extra outline inside the pill`() {
        val chrome = messageComposerChrome()

        assertEquals(0f, chrome.textFieldBorderAlpha)
    }

    @Test
    fun `composer inner controls are compact with visible add surface`() {
        val chrome = messageComposerChrome()

        assertEquals(1f, chrome.addButtonContainerAlpha)
        assertTrue(chrome.actionButtonSizeDp <= 44)
        assertTrue(chrome.textFieldMinHeightDp <= 44)
    }

    @Test
    fun `send action uses ink primary per light messenger spec`() {
        val chrome = messageComposerChrome()

        assertTrue(chrome.sendUsesInkPrimary)
        assertEquals(1f, chrome.pillContainerAlpha)
    }
}
