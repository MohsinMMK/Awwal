package com.universal.messenger.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HermesDesignTokensTest {
    @Test
    fun expressiveTokenGroupsExposeStableLightDefaults() {
        assertEquals(LightBackground, HermesAppTokens.containers.lowest)
        assertEquals(LightSurface, HermesAppTokens.containers.low)
        assertEquals(LightSurface, HermesAppTokens.containers.standard)
        assertEquals(LightSurfaceRaised, HermesAppTokens.containers.high)
        assertEquals(LightInputSurface, HermesAppTokens.containers.highest)

        assertEquals(LightSurfaceRaised, HermesAppTokens.controls.container)
        assertEquals(LightTextPrimary, HermesAppTokens.controls.selectedContainer)
        assertEquals(LightTextPrimary, HermesAppTokens.controls.content)
        assertEquals(LightSurface, HermesAppTokens.controls.selectedContent)
        assertEquals(LightBorder, HermesAppTokens.controls.border)
        assertEquals(LightBorderSubtle, HermesAppTokens.controls.divider)

        assertEquals(LightSurface, HermesAppTokens.composer.bar)
        assertEquals(LightSurfaceRaised, HermesAppTokens.composer.item)
        assertEquals(LightTextPrimary, HermesAppTokens.composer.itemActive)
        assertEquals(LightTextTertiary, HermesAppTokens.composer.itemDisabled)
        assertEquals(LightTextSecondary, HermesAppTokens.composer.icon)
        assertEquals(LightSurface, HermesAppTokens.composer.iconActive)
    }

    @Test
    fun expressiveTokenGroupsDifferBetweenLightAndDark() {
        assertNotEquals(HermesAppTokens.containers.low, HermesDarkAppTokens.containers.low)
        assertNotEquals(HermesAppTokens.containers.standard, HermesDarkAppTokens.containers.standard)
        assertNotEquals(HermesAppTokens.containers.high, HermesDarkAppTokens.containers.high)
        assertNotEquals(HermesAppTokens.containers.highest, HermesDarkAppTokens.containers.highest)
        assertNotEquals(HermesAppTokens.controls.container, HermesDarkAppTokens.controls.container)
        assertNotEquals(HermesAppTokens.controls.selectedContainer, HermesDarkAppTokens.controls.selectedContainer)
        assertNotEquals(HermesAppTokens.controls.content, HermesDarkAppTokens.controls.content)
        assertNotEquals(HermesAppTokens.controls.selectedContent, HermesDarkAppTokens.controls.selectedContent)
        assertNotEquals(HermesAppTokens.controls.border, HermesDarkAppTokens.controls.border)
        assertNotEquals(HermesAppTokens.composer.bar, HermesDarkAppTokens.composer.bar)
        assertNotEquals(HermesAppTokens.composer.item, HermesDarkAppTokens.composer.item)
        assertNotEquals(HermesAppTokens.composer.itemActive, HermesDarkAppTokens.composer.itemActive)
        assertNotEquals(HermesAppTokens.composer.itemDisabled, HermesDarkAppTokens.composer.itemDisabled)
        assertNotEquals(HermesAppTokens.composer.icon, HermesDarkAppTokens.composer.icon)
    }

    @Test
    fun coreTokenDefaultsRemainStableForExistingUi() {
        assertEquals(HermesSpacing, HermesAppTokens.spacing)
        assertEquals(HermesRadius, HermesAppTokens.radius)
        assertEquals(HermesMotion, HermesAppTokens.motion)
        assertEquals(LightSurface, HermesAppTokens.surfaces.panel)
        assertEquals(DeepCharcoalSlate, HermesDarkAppTokens.surfaces.panel)
    }
}
