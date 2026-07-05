package com.universal.messenger.ui.input

import com.universal.messenger.ui.theme.HermesAppTokens
import com.universal.messenger.ui.theme.HermesDarkAppTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageComposerChromeTest {
    @Test
    fun `composer chrome is floating instead of a bottom dock`() {
        val chrome = messageComposerChrome(HermesAppTokens)

        assertEquals(0f, chrome.outerContainerAlpha)
        assertEquals(1f, chrome.pillContainerAlpha)
        assertTrue(chrome.usesImePadding)
        assertTrue(chrome.usesNavigationBarPadding)
    }

    @Test
    fun `composer text field does not draw an extra outline inside the pill`() {
        val chrome = messageComposerChrome(HermesAppTokens)

        assertEquals(0f, chrome.textFieldBorderAlpha)
    }

    @Test
    fun `composer inner controls are compact with visible add surface`() {
        val chrome = messageComposerChrome(HermesAppTokens)

        assertEquals(1f, chrome.addButtonContainerAlpha)
        assertTrue(chrome.actionButtonSizeDp <= 44)
        assertTrue(chrome.textFieldMinHeightDp <= 44)
    }

    @Test
    fun `composer chrome uses light composer token colors`() {
        val chrome = messageComposerChrome(HermesAppTokens)

        assertEquals(HermesAppTokens.composer.bar, chrome.barColor)
        assertEquals(HermesAppTokens.composer.bar, chrome.pillContainerColor)
        assertEquals(HermesAppTokens.composer.item, chrome.toolItemContainerColor)
        assertEquals(HermesAppTokens.composer.itemActive, chrome.activeItemContainerColor)
        assertEquals(HermesAppTokens.composer.itemDisabled, chrome.disabledItemContainerColor)
        assertEquals(HermesAppTokens.composer.icon, chrome.iconColor)
        assertEquals(HermesAppTokens.composer.iconActive, chrome.activeIconColor)
        assertEquals(HermesAppTokens.controls.content, chrome.disabledIconColor)
    }

    @Test
    fun `composer chrome default uses light composer token colors`() {
        val chrome = messageComposerChrome()

        assertEquals(HermesAppTokens.composer.bar, chrome.barColor)
        assertEquals(HermesAppTokens.composer.bar, chrome.pillContainerColor)
        assertEquals(HermesAppTokens.composer.item, chrome.toolItemContainerColor)
        assertEquals(HermesAppTokens.composer.itemActive, chrome.activeItemContainerColor)
        assertEquals(HermesAppTokens.composer.itemDisabled, chrome.disabledItemContainerColor)
        assertEquals(HermesAppTokens.composer.icon, chrome.iconColor)
        assertEquals(HermesAppTokens.composer.iconActive, chrome.activeIconColor)
        assertEquals(HermesAppTokens.controls.content, chrome.disabledIconColor)
    }

    @Test
    fun `composer chrome changes with dark composer token colors`() {
        val lightChrome = messageComposerChrome(HermesAppTokens)
        val darkChrome = messageComposerChrome(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.composer.bar, darkChrome.barColor)
        assertEquals(HermesDarkAppTokens.composer.item, darkChrome.toolItemContainerColor)
        assertEquals(HermesDarkAppTokens.composer.itemActive, darkChrome.activeItemContainerColor)
        assertEquals(HermesDarkAppTokens.composer.itemDisabled, darkChrome.disabledItemContainerColor)
        assertEquals(HermesDarkAppTokens.composer.icon, darkChrome.iconColor)
        assertEquals(HermesDarkAppTokens.composer.iconActive, darkChrome.activeIconColor)
        assertEquals(HermesDarkAppTokens.controls.content, darkChrome.disabledIconColor)

        assertNotEquals(lightChrome.barColor, darkChrome.barColor)
        assertNotEquals(lightChrome.toolItemContainerColor, darkChrome.toolItemContainerColor)
        assertNotEquals(lightChrome.activeItemContainerColor, darkChrome.activeItemContainerColor)
        assertNotEquals(lightChrome.iconColor, darkChrome.iconColor)
    }
}
