package com.universal.messenger.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Awwal-specific design tokens that Material 3 does not define.
 *
 * Colors, shapes, typography, and motion come from `MaterialTheme` (see [UniversalMessengerTheme]).
 * This file only adds:
 * - a spacing scale (Material 3 has no spacing tokens), and
 * - extended semantic colors for runtime success/warning states, following Material's
 *   "custom colors" guidance. Errors use `MaterialTheme.colorScheme.error*` roles.
 */

@Immutable
data class AwwalSpacingTokens(
    val xxs: Dp,
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val xxl: Dp
)

@Immutable
data class AwwalSemanticTokens(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color
)

@Immutable
data class AwwalDesignTokens(
    val semantic: AwwalSemanticTokens,
    val spacing: AwwalSpacingTokens
)

val AwwalSpacing = AwwalSpacingTokens(
    xxs = 2.dp,
    xs = 4.dp,
    sm = 8.dp,
    md = 12.dp,
    lg = 16.dp,
    xl = 24.dp,
    xxl = 32.dp
)

val AwwalLightTokens = AwwalDesignTokens(
    semantic = AwwalSemanticTokens(
        success = Color(0xFF176B4D),
        successContainer = Color(0xFFBFEEDC),
        warning = Color(0xFF785900),
        warningContainer = Color(0xFFFFE08A)
    ),
    spacing = AwwalSpacing
)

val AwwalDarkTokens = AwwalDesignTokens(
    semantic = AwwalSemanticTokens(
        success = Color(0xFF82DBB6),
        successContainer = Color(0xFF0D513A),
        warning = Color(0xFFF2C15F),
        warningContainer = Color(0xFF4D3A00)
    ),
    spacing = AwwalSpacing
)

/**
 * The active [AwwalDesignTokens] (light or dark), provided by [UniversalMessengerTheme].
 * Static because the value only changes with the theme, which recomposes the whole tree anyway.
 */
val LocalAwwalTokens = staticCompositionLocalOf { AwwalLightTokens }
