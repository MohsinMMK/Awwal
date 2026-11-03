package com.universal.messenger.ui.theme

import android.content.Context
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AwwalSemanticContrastTest {
    /**
     * T5-F4: success/warning stay branded when dynamic color is on, so they are re-checked against
     * the dynamic `surfaceContainer` (Robolectric's default system palette; one palette only).
     * 3:1 is the WCAG 1.4.11 non-text / large-text threshold these accents (pill text, status dots)
     * are measured against.
     */
    @Test
    fun brandedSuccessWarningReadableOnDynamicSurfaces() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val light = dynamicLightColorScheme(context)
        val dark = dynamicDarkColorScheme(context)
        assertContrast("dynamic light success", AwwalLightTokens.semantic.success, light.surfaceContainer, 3f)
        assertContrast("dynamic light warning", AwwalLightTokens.semantic.warning, light.surfaceContainer, 3f)
        assertContrast("dynamic dark success", AwwalDarkTokens.semantic.success, dark.surfaceContainer, 3f)
        assertContrast("dynamic dark warning", AwwalDarkTokens.semantic.warning, dark.surfaceContainer, 3f)
        // Pills draw branded text on the branded container, independent of the dynamic scheme.
        assertContrast("light success pill", AwwalLightTokens.semantic.success, AwwalLightTokens.semantic.successContainer)
        assertContrast("dark warning pill", AwwalDarkTokens.semantic.warning, AwwalDarkTokens.semantic.warningContainer)
    }

    @Test
    fun lightSemanticPairsMeetNormalTextContrast() {
        assertContrast(
            "light success",
            AwwalLightTokens.semantic.success,
            AwwalLightTokens.semantic.successContainer
        )
        assertContrast(
            "light warning",
            AwwalLightTokens.semantic.warning,
            AwwalLightTokens.semantic.warningContainer
        )
        assertContrast(
            "light error",
            LightColorScheme.onErrorContainer,
            LightColorScheme.errorContainer
        )
        // T6-F3 connection banner roles.
        assertContrast(
            "light connection banner (secondary)",
            LightColorScheme.onSecondaryContainer,
            LightColorScheme.secondaryContainer
        )
    }

    @Test
    fun darkSemanticPairsMeetNormalTextContrast() {
        assertContrast(
            "dark success",
            AwwalDarkTokens.semantic.success,
            AwwalDarkTokens.semantic.successContainer
        )
        assertContrast(
            "dark warning",
            AwwalDarkTokens.semantic.warning,
            AwwalDarkTokens.semantic.warningContainer
        )
        assertContrast(
            "dark error",
            DarkColorScheme.onErrorContainer,
            DarkColorScheme.errorContainer
        )
        assertContrast(
            "dark connection banner (secondary)",
            DarkColorScheme.onSecondaryContainer,
            DarkColorScheme.secondaryContainer
        )
    }

    private fun assertContrast(label: String, foreground: Color, background: Color, minimum: Float = 4.5f) {
        val lighter = max(foreground.luminance(), background.luminance())
        val darker = min(foreground.luminance(), background.luminance())
        val ratio = (lighter + 0.05f) / (darker + 0.05f)
        assertTrue("$label contrast was $ratio", ratio >= minimum)
    }
}
