package com.universal.messenger.ui.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T5-F4: UniversalMessengerTheme picks the Material You scheme only when the user enables it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class DynamicColorThemeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun dynamicColorOnUsesWallpaperScheme() {
        var captured: ColorScheme? = null
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false, dynamicColor = true) {
                captured = MaterialTheme.colorScheme
            }
        }
        rule.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expected = dynamicLightColorScheme(context)
        assertNotNull(captured)
        assertEquals(expected.primary, captured!!.primary)
        assertEquals(expected.surfaceContainer, captured!!.surfaceContainer)
        assertEquals(expected.onSurface, captured!!.onSurface)
    }

    @Test
    fun dynamicColorOffKeepsBrandPalette() {
        var captured: ColorScheme? = null
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false, dynamicColor = false) {
                captured = MaterialTheme.colorScheme
            }
        }
        rule.waitForIdle()
        assertEquals(AwwalPrimary, captured!!.primary)
    }
}
