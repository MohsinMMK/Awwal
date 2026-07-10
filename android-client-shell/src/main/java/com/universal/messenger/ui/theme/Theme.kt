package com.universal.messenger.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CoolSlateBlueAccent,
    onPrimary = SoftObsidian,
    secondary = CoolGraySecondary,
    onSecondary = SoftObsidian,
    tertiary = QuietSuccess,
    onTertiary = SoftObsidian,
    background = SoftObsidian,
    onBackground = WhitePrimary,
    surface = DeepCharcoalSlate,
    onSurface = WhitePrimary,
    surfaceVariant = SlateSurfaceRaised,
    onSurfaceVariant = CoolGraySecondary,
    outline = MonochromeSlateBorder,
    outlineVariant = SlateBorderSubtle,
    error = QuietDanger,
    onError = SoftObsidian
)

private val LightColorScheme = lightColorScheme(
    primary = LightAccentHighlight,
    onPrimary = LightSurface,
    secondary = LightTextSecondary,
    onSecondary = LightSurface,
    tertiary = QuietSuccess,
    onTertiary = LightSurface,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceRaised,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = LightBorderSubtle,
    error = QuietDanger,
    onError = LightSurface
)

val HermesShapes = Shapes(
    extraSmall = HermesRadius.smallShape,
    small = HermesRadius.smallShape,
    medium = HermesRadius.mediumShape,
    large = HermesRadius.largeShape,
    extraLarge = HermesRadius.extraLargeShape,
    largeIncreased = RoundedCornerShape(24.dp),
    extraLargeIncreased = RoundedCornerShape(28.dp),
    extraExtraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun UniversalMessengerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val tokens = if (darkTheme) HermesDarkAppTokens else HermesAppTokens
    CompositionLocalProvider(LocalHermesTokens provides tokens) {
        MaterialExpressiveTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            motionScheme = MotionScheme.standard(),
            typography = Typography,
            shapes = HermesShapes,
            content = content
        )
    }
}
