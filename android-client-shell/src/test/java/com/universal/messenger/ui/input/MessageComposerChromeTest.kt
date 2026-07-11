package com.universal.messenger.ui.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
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
    fun `composer inner controls meet chat touch target minimums`() {
        val chrome = messageComposerChrome()

        assertEquals(1f, chrome.addButtonContainerAlpha)
        assertTrue(chrome.actionButtonSizeDp >= 48)
        assertTrue(chrome.textFieldMinHeightDp >= 48)
    }

    @Test
    fun `send action uses the active Material primary role`() {
        val chrome = messageComposerChrome()

        assertFalse(chrome.sendUsesInkPrimary)
        assertEquals(1f, chrome.pillContainerAlpha)
    }
}
