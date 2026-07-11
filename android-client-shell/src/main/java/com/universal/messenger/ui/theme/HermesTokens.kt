package com.universal.messenger.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class HermesSurfaceTokens(
    val app: Color,
    val panel: Color,
    val panelRaised: Color,
    val input: Color,
    val overlay: Color
)

@Immutable
data class HermesBorderTokens(
    val subtle: Color,
    val default: Color,
    val focus: Color
)

@Immutable
data class HermesSpacingTokens(
    val xxs: Dp,
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val xxl: Dp
)

@Immutable
data class HermesRadiusTokens(
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val full: Dp
) {
    val smallShape: RoundedCornerShape get() = RoundedCornerShape(sm)
    val mediumShape: RoundedCornerShape get() = RoundedCornerShape(md)
    val largeShape: RoundedCornerShape get() = RoundedCornerShape(lg)
    val extraLargeShape: RoundedCornerShape get() = RoundedCornerShape(xl)
    val pillShape: RoundedCornerShape get() = RoundedCornerShape(full)
}

@Immutable
data class HermesMotionTokens(
    val quick: Int,
    val standard: Int,
    val emphasized: Int
)

@Immutable
data class HermesSemanticTokens(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color
)

@Immutable
data class HermesDesignTokens(
    val surfaces: HermesSurfaceTokens,
    val borders: HermesBorderTokens,
    val semantic: HermesSemanticTokens,
    val spacing: HermesSpacingTokens,
    val radius: HermesRadiusTokens,
    val motion: HermesMotionTokens
)

val HermesSpacing = HermesSpacingTokens(
    xxs = 2.dp,
    xs = 4.dp,
    sm = 8.dp,
    md = 12.dp,
    lg = 16.dp,
    xl = 24.dp,
    xxl = 32.dp
)

val HermesRadius = HermesRadiusTokens(
    xs = 4.dp,
    sm = 8.dp,
    md = 12.dp,
    lg = 18.dp,
    xl = 24.dp,
    full = 999.dp
)

val HermesMotion = HermesMotionTokens(
    quick = 120,
    standard = 220,
    emphasized = 320
)

val HermesAppTokens = HermesDesignTokens(
    surfaces = HermesSurfaceTokens(
        app = LightBackground,
        panel = LightSurface,
        panelRaised = LightSurfaceRaised,
        input = LightInputSurface,
        overlay = LightOverlay
    ),
    borders = HermesBorderTokens(
        subtle = LightBorderSubtle,
        default = LightBorder,
        focus = LightAccentHighlight
    ),
    semantic = HermesSemanticTokens(
        success = Color(0xFF176B4D),
        successContainer = Color(0xFFBFEEDC),
        warning = Color(0xFF785900),
        warningContainer = Color(0xFFFFE08A),
        danger = Color(0xFFB3261E),
        dangerContainer = Color(0xFFFFDAD6)
    ),
    spacing = HermesSpacing,
    radius = HermesRadius,
    motion = HermesMotion
)

val HermesDarkAppTokens = HermesDesignTokens(
    surfaces = HermesSurfaceTokens(
        app = SoftObsidian,
        panel = DeepCharcoalSlate,
        panelRaised = SlateSurfaceRaised,
        input = SlateInputSurface,
        overlay = SlateOverlay
    ),
    borders = HermesBorderTokens(
        subtle = SlateBorderSubtle,
        default = MonochromeSlateBorder,
        focus = CoolSlateBlueAccent
    ),
    semantic = HermesSemanticTokens(
        success = Color(0xFF82DBB6),
        successContainer = Color(0xFF0D513A),
        warning = Color(0xFFF2C15F),
        warningContainer = Color(0xFF4D3A00),
        danger = Color(0xFFFFB4AB),
        dangerContainer = Color(0xFF690005)
    ),
    spacing = HermesSpacing,
    radius = HermesRadius,
    motion = HermesMotion
)

/**
 * CompositionLocal holding the active [HermesDesignTokens] (light or dark).
 * Provided by [UniversalMessengerTheme]; read via [LocalHermesTokens.current].
 */
val LocalHermesTokens = compositionLocalOf<HermesDesignTokens> { HermesAppTokens }
