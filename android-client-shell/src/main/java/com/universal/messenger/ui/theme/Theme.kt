package com.universal.messenger.ui.theme

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val DarkColorScheme = darkColorScheme(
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

internal val LightColorScheme = lightColorScheme(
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

/** Holds the API 31+ calls so lint sees them behind an explicit SDK check (no `@SuppressLint`). */
@RequiresApi(Build.VERSION_CODES.S)
private object DynamicSchemes {
    fun light(context: Context): ColorScheme = dynamicLightColorScheme(context)
    fun dark(context: Context): ColorScheme = dynamicDarkColorScheme(context)
}

/**
 * Root theme. [dynamicColor] (T5-F4, user opt-in) uses the Material You wallpaper scheme on
 * Android 12+; otherwise, and on older releases, the branded light/dark schemes are used.
 * Success and warning tokens ([LocalAwwalTokens]) stay branded in every mode.
 */
@Composable
fun UniversalMessengerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val sdkInt = Build.VERSION.SDK_INT
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        selectColorScheme(
            darkTheme = darkTheme,
            dynamicColor = dynamicColor,
            sdkInt = sdkInt,
            dynamicLight = { DynamicSchemes.light(context) },
            dynamicDark = { DynamicSchemes.dark(context) }
        )
    } else {
        selectColorScheme(
            darkTheme = darkTheme,
            dynamicColor = dynamicColor,
            sdkInt = sdkInt,
            dynamicLight = { error("Dynamic color requires Android 12") },
            dynamicDark = { error("Dynamic color requires Android 12") }
        )
    }
    val tokens = if (darkTheme) AwwalDarkTokens else AwwalLightTokens
    CompositionLocalProvider(LocalAwwalTokens provides tokens) {
        // Typography and shapes use the Material 3 Expressive defaults: the baseline type scale
        // (with emphasized variants) and the expressive corner scale. Only color is branded.
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            content = content
        )
    }
}
