package com.universal.messenger.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.universal.messenger.prefs.ThemeMode

/**
 * The scrims `enableEdgeToEdge()` uses by default (activity 1.13.0 `EdgeToEdge.kt`). On API 26-28
 * the navigation bar gets one of them as its color; on API 29+ the system draws its own contrast
 * scrim and these are not used.
 */
private val DefaultLightScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DefaultDarkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * T5-F4: (re)applies edge-to-edge with system bar styles that follow the *resolved* app theme
 * rather than the platform `uiMode`. With the default `SystemBarStyle.auto` styles an in-app
 * Light/Dark override on API 26-30 (where `setApplicationNightMode` does not exist) kept the
 * system-theme scrim: white navigation buttons on a white scrim, or dark on dark. The official
 * pattern is to call `enableEdgeToEdge` again with `SystemBarStyle.auto(...) { darkTheme }`
 * whenever the app theme changes; it also sets the status/navigation bar icon appearance.
 */
fun ComponentActivity.applyAwwalSystemBars(darkTheme: Boolean) {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
        navigationBarStyle = SystemBarStyle.auto(DefaultLightScrim, DefaultDarkScrim) { darkTheme }
    )
}

/**
 * T5-F4: tells the platform which theme the app runs (API 31+) so the launch window matches next
 * time ("Change themes in-app", dark theme guide). Only the application context is used, so a
 * ViewModel can hold the caller without keeping an Activity alive. Each call causes a `uiMode`
 * configuration change and activity recreation, so call it only on a user change.
 */
fun applyApplicationNightMode(context: Context, mode: ThemeMode) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.applicationContext.getSystemService(UiModeManager::class.java)
            ?.setApplicationNightMode(applicationNightModeFor(mode))
    }
}
