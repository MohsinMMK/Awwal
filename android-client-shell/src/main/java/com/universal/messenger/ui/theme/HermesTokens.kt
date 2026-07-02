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
data class HermesDesignTokens(
    val surfaces: HermesSurfaceTokens,
    val borders: HermesBorderTokens,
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
    spacing = HermesSpacing,
    radius = HermesRadius,
    motion = HermesMotion
)

val HermesLightTokens: HermesDesignTokens
    get() = HermesAppTokens

@Deprecated(
    message = "Use HermesAppTokens (light) or HermesDarkAppTokens via LocalHermesTokens.",
    replaceWith = ReplaceWith("HermesAppTokens")
)
val HermesDarkTokens: HermesDesignTokens
    get() = HermesAppTokens

/**
 * CompositionLocal holding the active [HermesDesignTokens] (light or dark).
 * Provided by [UniversalMessengerTheme]; read via [LocalHermesTokens.current].
 */
val LocalHermesTokens = compositionLocalOf<HermesDesignTokens> { HermesAppTokens }
