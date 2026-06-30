package com.universal.messenger.ui.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HermesAppShellNavigationTest {
    @Test
    fun topLevelSectionsShowNavigationSuite() {
        assertTrue(shouldShowNavigationSuite(HermesAppSection.Home))
        assertTrue(shouldShowNavigationSuite(HermesAppSection.Agents))
        assertTrue(shouldShowNavigationSuite(HermesAppSection.Settings))
    }

    @Test
    fun vaultIsAdvancedNotTopLevelNav() {
        assertTrue(shouldShowNavigationSuite(HermesAppSection.Vault))
    }

    @Test
    fun chatDetailHidesNavigationSuite() {
        assertFalse(shouldShowNavigationSuite(HermesAppSection.Chat))
    }
}
