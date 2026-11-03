package com.universal.messenger.ui.theme

import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/**
 * T5-F4: the system bars follow the resolved app theme, not the platform uiMode. The offline
 * Robolectric set only contains the API 36 android-all jar, so the API 26-28 scrim color itself
 * is verified manually (see docs/features/t5-f4-appearance-settings.md).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SystemBarsTest {
    private fun activity(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    @Test
    fun inAppDarkOnLightSystemUsesLightIcons() {
        val activity = activity() // Robolectric's default configuration is the light system theme.
        activity.applyAwwalSystemBars(darkTheme = true)
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun switchingBackToLightRestoresDarkIcons() {
        val activity = activity()
        activity.applyAwwalSystemBars(darkTheme = true)
        activity.applyAwwalSystemBars(darkTheme = false)
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun applicationNightModeUsesOnlyTheApplicationContext() {
        // Must not throw or need an Activity: the ViewModel keeps the caller across recreation.
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        applyApplicationNightMode(app, com.universal.messenger.prefs.ThemeMode.Dark)
    }
}
