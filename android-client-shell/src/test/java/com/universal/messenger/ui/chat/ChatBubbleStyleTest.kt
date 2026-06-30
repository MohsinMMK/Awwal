package com.universal.messenger.ui.chat

import androidx.compose.ui.graphics.Color
import com.universal.messenger.ui.theme.HermesInk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubbleStyleTest {
    @Test
    fun userBubbleUsesInkPrimarySurface() {
        val style = chatBubbleSurfaceStyle(isUser = true)

        assertTrue(style.usesInkPrimary)
        assertEquals(HermesInk, style.containerColor)
        assertEquals(Color.White, style.contentColor)
    }

    @Test
    fun assistantBubbleUsesRaisedLightSurface() {
        val style = chatBubbleSurfaceStyle(isUser = false)

        assertFalse(style.usesInkPrimary)
        assertEquals(Color.Unspecified, style.contentColor)
    }

    @Test
    fun bubblesUseFlatSurfaceWithoutBorder() {
        val userStyle = chatBubbleSurfaceStyle(isUser = true)
        val assistantStyle = chatBubbleSurfaceStyle(isUser = false)

        assertFalse(userStyle.showBorder)
        assertFalse(assistantStyle.showBorder)
        assertEquals(Color.Transparent, userStyle.borderColor)
        assertEquals(Color.Transparent, assistantStyle.borderColor)
    }
}