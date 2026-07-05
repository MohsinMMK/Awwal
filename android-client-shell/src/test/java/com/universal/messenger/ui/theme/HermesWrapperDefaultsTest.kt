package com.universal.messenger.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class HermesWrapperDefaultsTest {
    @Test
    fun proSurfaceDefaultsCanResolveFromDarkTokens() {
        val defaults = hermesSurfaceCardDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.radius.largeShape, defaults.shape)
        assertEquals(HermesDarkAppTokens.containers.standard, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.borderColor)
        assertEquals(HermesDarkAppTokens.spacing.lg, defaults.contentPadding)
    }

    @Test
    fun tabGroupDefaultsCanResolveFromDarkTokens() {
        val defaults = hermesGroupCardDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.radius.largeShape, defaults.shape)
        assertEquals(HermesDarkAppTokens.controls.container, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.borderColor)
    }

    @Test
    fun outlinedFieldDefaultsCanResolveFromDarkTokens() {
        val defaults = hermesOutlinedFieldBorderDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.controls.selectedContainer, defaults.focused)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.unfocused)
    }

    @Test
    fun dividerDefaultsCanResolveFromControlTokens() {
        val defaults = hermesDividerDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.controls.divider, defaults.color)
    }

    @Test
    fun revealChipDefaultsCanResolveFromControlTokens() {
        val defaults = hermesRevealChipDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.controls.container, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.content, defaults.labelColor)
    }

    @Test
    fun connectedFilterChipDefaultsResolveFromContainersAndControls() {
        val defaults = awwalConnectedFilterChipDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.controls.container, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.selectedContainer, defaults.selectedContainerColor)
        assertEquals(HermesDarkAppTokens.controls.content, defaults.labelColor)
        assertEquals(HermesDarkAppTokens.controls.selectedContent, defaults.selectedLabelColor)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.borderColor)
        assertEquals(HermesDarkAppTokens.controls.selectedContainer, defaults.selectedBorderColor)
        assertEquals(HermesDarkAppTokens.radius.pillShape, defaults.shape)
    }

    @Test
    fun actionChipDefaultsResolveFromComposerAndControlTokens() {
        val defaults = awwalActionChipDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.composer.item, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.content, defaults.labelColor)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.borderColor)
        assertEquals(HermesDarkAppTokens.controls.divider, defaults.disabledBorderColor)
        assertEquals(HermesDarkAppTokens.radius.pillShape, defaults.shape)
    }

    @Test
    fun inputChipDefaultsResolveFromComposerAndControlTokens() {
        val defaults = awwalInputChipDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.composer.item, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.content, defaults.labelColor)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.borderColor)
        assertEquals(HermesDarkAppTokens.radius.pillShape, defaults.shape)
    }

    @Test
    fun searchFieldDefaultsResolveFromContainerAndControlTokens() {
        val defaults = awwalFieldDefaults(HermesDarkAppTokens)

        assertEquals(HermesDarkAppTokens.containers.highest, defaults.containerColor)
        assertEquals(HermesDarkAppTokens.controls.selectedContainer, defaults.focusedBorderColor)
        assertEquals(HermesDarkAppTokens.controls.border, defaults.unfocusedBorderColor)
        assertEquals(HermesDarkAppTokens.controls.content, defaults.textColor)
    }
}
