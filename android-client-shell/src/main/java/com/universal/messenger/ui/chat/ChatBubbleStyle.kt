package com.universal.messenger.ui.chat

import androidx.compose.ui.graphics.Color
import com.universal.messenger.ui.theme.HermesAppTokens
import com.universal.messenger.ui.theme.HermesDesignTokens
import com.universal.messenger.ui.theme.HermesInk

internal data class ChatBubbleSurfaceStyle(
    val containerColor: Color,
    val contentColor: Color,
    val borderColor: Color,
    val usesInkPrimary: Boolean,
    val showBorder: Boolean = false
)

internal fun chatBubbleSurfaceStyle(
    isUser: Boolean,
    tokens: HermesDesignTokens = HermesAppTokens
): ChatBubbleSurfaceStyle =
    if (isUser) {
        ChatBubbleSurfaceStyle(
            containerColor = HermesInk,
            contentColor = Color.White,
            borderColor = Color.Transparent,
            usesInkPrimary = true,
            showBorder = false
        )
    } else {
        ChatBubbleSurfaceStyle(
            containerColor = tokens.surfaces.panelRaised,
            contentColor = Color.Unspecified,
            borderColor = Color.Transparent,
            usesInkPrimary = false,
            showBorder = false
        )
    }