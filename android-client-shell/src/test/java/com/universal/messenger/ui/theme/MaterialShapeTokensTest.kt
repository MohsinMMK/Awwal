package com.universal.messenger.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MaterialShapeTokensTest {
    @Test
    fun materialExtraLargeShapeUsesMaterialScaleNotPillScale() {
        assertEquals(HermesRadius.extraLargeShape, HermesShapes.extraLarge)
        assertNotEquals(HermesRadius.pillShape, HermesShapes.extraLarge)
    }

    @Test
    fun materialShapesRemainMappedToHermesRadiusDefaults() {
        assertEquals(HermesRadius.smallShape, HermesShapes.extraSmall)
        assertEquals(HermesRadius.smallShape, HermesShapes.small)
        assertEquals(HermesRadius.mediumShape, HermesShapes.medium)
        assertEquals(HermesRadius.largeShape, HermesShapes.large)
        assertEquals(HermesRadius.extraLargeShape, HermesShapes.extraLarge)
    }
}
