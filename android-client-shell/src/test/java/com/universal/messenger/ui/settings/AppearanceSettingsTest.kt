package com.universal.messenger.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T5-F4: Settings > Appearance controls. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AppearanceSettingsTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(
        appearance: AppearanceSettings = AppearanceSettings(),
        supported: Boolean = true,
        onTheme: (ThemeMode) -> Unit = {},
        onDynamic: (Boolean) -> Unit = {}
    ) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                Column {
                    AppearanceSettingsRows(appearance, supported, onTheme, onDynamic)
                }
            }
        }
    }

    @Test
    fun themeSegmentReportsMode() {
        val modes = mutableListOf<ThemeMode>()
        show(onTheme = { modes += it })
        rule.onNodeWithTag("theme-mode-System").assertIsSelected()
        rule.onNodeWithTag("theme-mode-Dark").performClick()
        assertEquals(listOf(ThemeMode.Dark), modes)
    }

    @Test
    fun dynamicToggleReportsTrue() {
        val values = mutableListOf<Boolean>()
        show(onDynamic = { values += it })
        rule.onNodeWithTag("dynamic-color-toggle").assertIsOff().performClick()
        assertEquals(listOf(true), values)
    }

    @Test
    fun dynamicToggleDisabledBeforeAndroid12() {
        show(supported = false)
        rule.onNodeWithTag("dynamic-color-toggle").assertIsNotEnabled()
        rule.onNodeWithText("Requires Android 12 or newer").assertExists()
    }
}
