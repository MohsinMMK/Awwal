package com.universal.messenger.ui.chat

import com.universal.messenger.ui.theme.LightBackground
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatHeaderStyleTest {
    @Test
    fun `header is transparent and flat before timeline scrolls`() {
        val style = chatHeaderSurfaceStyle(isScrolled = false)

        assertEquals(LightBackground.copy(alpha = 0f), style.background)
        assertEquals(0f, style.bottomShadowAlpha)
        assertEquals(0f, style.bottomBlurAlpha)
    }

    @Test
    fun `header only separates at the bottom after timeline scrolls`() {
        val style = chatHeaderSurfaceStyle(isScrolled = true)

        assertEquals(LightBackground.copy(alpha = 1f), style.background)
        assertEquals(0f, style.bottomShadowAlpha)
        assertEquals(0f, style.bottomBlurAlpha)
    }
}
