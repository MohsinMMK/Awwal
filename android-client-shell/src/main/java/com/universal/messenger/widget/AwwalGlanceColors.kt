package com.universal.messenger.widget

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.glance.GlanceTheme
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders
import com.universal.messenger.ui.theme.DarkColorScheme
import com.universal.messenger.ui.theme.LightColorScheme

/** T4-F3 brand colors for launchers without dynamic color (Android 11 and lower). */
object AwwalGlanceColorScheme {
    val colors: ColorProviders = ColorProviders(light = LightColorScheme, dark = DarkColorScheme)
}

/**
 * Wallpaper (dynamic) colors on Android 12+, Awwal brand colors below; both follow the system
 * light/dark theme. Official conditional pattern from the Glance theme guide; `GlanceTheme.colors`
 * is a composable getter, so this must be called inside `provideContent`.
 */
@Composable
fun awwalGlanceColors(): ColorProviders =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme.colors else AwwalGlanceColorScheme.colors
