package com.universal.messenger.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test

class AwwalSemanticContrastTest {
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

    private fun assertContrast(label: String, foreground: Color, background: Color) {
        val lighter = max(foreground.luminance(), background.luminance())
        val darker = min(foreground.luminance(), background.luminance())
        val ratio = (lighter + 0.05f) / (darker + 0.05f)
        assertTrue("$label contrast was $ratio", ratio >= 4.5f)
    }
}
