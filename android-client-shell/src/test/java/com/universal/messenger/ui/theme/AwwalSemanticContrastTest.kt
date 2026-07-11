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
            HermesAppTokens.semantic.success,
            HermesAppTokens.semantic.successContainer
        )
        assertContrast(
            "light warning",
            HermesAppTokens.semantic.warning,
            HermesAppTokens.semantic.warningContainer
        )
        assertContrast(
            "light danger",
            HermesAppTokens.semantic.danger,
            HermesAppTokens.semantic.dangerContainer
        )
    }

    @Test
    fun darkSemanticPairsMeetNormalTextContrast() {
        assertContrast(
            "dark success",
            HermesDarkAppTokens.semantic.success,
            HermesDarkAppTokens.semantic.successContainer
        )
        assertContrast(
            "dark warning",
            HermesDarkAppTokens.semantic.warning,
            HermesDarkAppTokens.semantic.warningContainer
        )
        assertContrast(
            "dark danger",
            HermesDarkAppTokens.semantic.danger,
            HermesDarkAppTokens.semantic.dangerContainer
        )
    }

    private fun assertContrast(label: String, foreground: Color, background: Color) {
        val lighter = max(foreground.luminance(), background.luminance())
        val darker = min(foreground.luminance(), background.luminance())
        val ratio = (lighter + 0.05f) / (darker + 0.05f)
        assertTrue("$label contrast was $ratio", ratio >= 4.5f)
    }
}
