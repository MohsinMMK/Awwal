package com.universal.messenger.ui.theme

import android.app.UiModeManager
import android.os.Build
import androidx.compose.material3.ColorScheme
import com.universal.messenger.prefs.ThemeMode

/** T5-F4: the in-app theme choice wins; [ThemeMode.System] follows the platform. */
fun resolveDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/** Material You dynamic color is available on Android 12 (API 31) and above. */
fun supportsDynamicColor(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.S

/**
 * Value for `UiModeManager.setApplicationNightMode` (API 31+). AOSP maps `MODE_NIGHT_AUTO` to
 * "follow the system", which is what [ThemeMode.System] means.
 */
fun applicationNightModeFor(mode: ThemeMode): Int = when (mode) {
    ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
    ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
    ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
}

/**
 * Mirrors the official Material 3 in Compose selection order exactly:
 * dynamic && dark → dynamicDark, dynamic && light → dynamicLight, dark → brand dark, else brand light.
 * The dynamic lambdas are only invoked when [sdkInt] supports dynamic color.
 */
internal fun selectColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    sdkInt: Int,
    dynamicLight: () -> ColorScheme,
    dynamicDark: () -> ColorScheme
): ColorScheme = when {
    dynamicColor && supportsDynamicColor(sdkInt) && darkTheme -> dynamicDark()
    dynamicColor && supportsDynamicColor(sdkInt) && !darkTheme -> dynamicLight()
    darkTheme -> DarkColorScheme
    else -> LightColorScheme
}
