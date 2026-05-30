package com.universal.messenger.ui.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageComposerChromeTest {
    @Test
    fun `composer chrome is floating instead of a bottom dock`() {
        val chrome = messageComposerChrome()

        assertEquals(0f, chrome.outerContainerAlpha)
        assertTrue(chrome.pillContainerAlpha > 0.9f)
        assertTrue(chrome.usesImePadding)
        assertTrue(chrome.usesNavigationBarPadding)
    }

    @Test
    fun `composer text field does not draw an extra outline inside the pill`() {
        val chrome = messageComposerChrome()

        assertEquals(0f, chrome.textFieldBorderAlpha)
    }

    @Test
    fun `composer inner controls are compact and plus button is transparent`() {
        val chrome = messageComposerChrome()

        assertEquals(0f, chrome.addButtonContainerAlpha)
        assertTrue(chrome.actionButtonSizeDp < 44)
        assertTrue(chrome.textFieldMinHeightDp < 44)
    }
}
