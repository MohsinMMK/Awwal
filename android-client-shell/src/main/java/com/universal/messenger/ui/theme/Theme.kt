package com.universal.messenger.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = CoolSlateBlueAccent,
    onPrimary = SoftObsidian,
    secondary = CoolGraySecondary,
    onSecondary = SoftObsidian,
    background = SoftObsidian,
    onBackground = WhitePrimary,
    surface = DeepCharcoalSlate,
    onSurface = WhitePrimary,
    surfaceVariant = DeepCharcoalSlate,
    onSurfaceVariant = CoolGraySecondary,
    outline = MonochromeSlateBorder
)

@Composable
fun UniversalMessengerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(), // Customizable, but enforces the premium Slate system
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
