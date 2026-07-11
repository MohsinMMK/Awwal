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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CoolSlateBlueAccent,
    onPrimary = Color(0xFF2C176E),
    primaryContainer = Color(0xFF41308F),
    onPrimaryContainer = Color(0xFFE5DEFF),
    inversePrimary = AwwalPrimary,
    secondary = Color(0xFFB8C9E5),
    onSecondary = Color(0xFF223246),
    secondaryContainer = Color(0xFF394A5E),
    onSecondaryContainer = Color(0xFFD4E4FF),
    tertiary = Color(0xFFFFB1C8),
    onTertiary = Color(0xFF561D36),
    tertiaryContainer = Color(0xFF71334D),
    onTertiaryContainer = Color(0xFFFFD9E5),
    background = SoftObsidian,
    onBackground = WhitePrimary,
    surface = SoftObsidian,
    onSurface = WhitePrimary,
    surfaceTint = CoolSlateBlueAccent,
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = CoolGraySecondary,
    outline = MonochromeSlateBorder,
    outlineVariant = SlateBorderSubtle,
    scrim = Color.Black,
    error = QuietDanger,
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE6E1E9),
    inverseOnSurface = Color(0xFF313036),
    surfaceBright = Color(0xFF37343B),
    surfaceContainerLowest = Color(0xFF090A0E),
    surfaceContainerLow = SlateInputSurface,
    surfaceContainer = DeepCharcoalSlate,
    surfaceContainerHigh = SlateSurfaceRaised,
    surfaceContainerHighest = Color(0xFF302E35),
    surfaceDim = SoftObsidian,
    primaryFixed = AwwalPrimaryContainer,
    primaryFixedDim = CoolSlateBlueAccent,
    onPrimaryFixed = AwwalOnPrimaryContainer,
    onPrimaryFixedVariant = Color(0xFF41308F),
    secondaryFixed = AwwalSecondaryContainer,
    secondaryFixedDim = Color(0xFFB8C9E5),
    onSecondaryFixed = AwwalOnSecondaryContainer,
    onSecondaryFixedVariant = Color(0xFF394A5E),
    tertiaryFixed = AwwalTertiaryContainer,
    tertiaryFixedDim = Color(0xFFFFB1C8),
    onTertiaryFixed = AwwalOnTertiaryContainer,
    onTertiaryFixedVariant = Color(0xFF71334D)
)

private val LightColorScheme = lightColorScheme(
    primary = AwwalPrimary,
    onPrimary = Color.White,
    primaryContainer = AwwalPrimaryContainer,
    onPrimaryContainer = AwwalOnPrimaryContainer,
    inversePrimary = CoolSlateBlueAccent,
    secondary = AwwalSecondary,
    onSecondary = Color.White,
    secondaryContainer = AwwalSecondaryContainer,
    onSecondaryContainer = AwwalOnSecondaryContainer,
    tertiary = AwwalTertiary,
    onTertiary = Color.White,
    tertiaryContainer = AwwalTertiaryContainer,
    onTertiaryContainer = AwwalOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceTint = AwwalPrimary,
    surfaceVariant = LightSurfaceRaised,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = LightBorderSubtle,
    scrim = Color.Black,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF313036),
    inverseOnSurface = Color(0xFFF4EFF4),
    surfaceBright = LightSurface,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightInputSurface,
    surfaceContainer = LightSurfaceRaised,
    surfaceContainerHigh = Color(0xFFECE6EF),
    surfaceContainerHighest = Color(0xFFE6E0E9),
    surfaceDim = Color(0xFFDED8E1),
    primaryFixed = AwwalPrimaryContainer,
    primaryFixedDim = CoolSlateBlueAccent,
    onPrimaryFixed = AwwalOnPrimaryContainer,
    onPrimaryFixedVariant = Color(0xFF41308F),
    secondaryFixed = AwwalSecondaryContainer,
    secondaryFixedDim = Color(0xFFB8C9E5),
    onSecondaryFixed = AwwalOnSecondaryContainer,
    onSecondaryFixedVariant = Color(0xFF394A5E),
    tertiaryFixed = AwwalTertiaryContainer,
    tertiaryFixedDim = Color(0xFFFFB1C8),
    onTertiaryFixed = AwwalOnTertiaryContainer,
    onTertiaryFixedVariant = Color(0xFF71334D)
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
            motionScheme = MotionScheme.expressive(),
            typography = Typography,
            shapes = HermesShapes,
            content = content
        )
    }
}
