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
}
