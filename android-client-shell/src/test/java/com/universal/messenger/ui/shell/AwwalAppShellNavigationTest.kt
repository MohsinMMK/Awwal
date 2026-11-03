package com.universal.messenger.ui.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AwwalAppShellNavigationTest {
    @Test
    fun topLevelSectionsShowNavigationSuite() {
        assertTrue(shouldShowNavigationSuite(AwwalAppSection.Home))
        assertTrue(shouldShowNavigationSuite(AwwalAppSection.Agents))
        assertTrue(shouldShowNavigationSuite(AwwalAppSection.Settings))
    }

    @Test
    fun vaultIsAdvancedNotTopLevelNav() {
        assertTrue(shouldShowNavigationSuite(AwwalAppSection.Vault))
    }

    @Test
    fun chatDetailHidesNavigationSuite() {
        assertFalse(shouldShowNavigationSuite(AwwalAppSection.Chat))
    }

    @Test
    fun systemStatusKeepsNavigationSuiteAndSelectsSettings() {
        assertTrue(shouldShowNavigationSuite(AwwalAppSection.SystemStatus))
        org.junit.Assert.assertEquals(AwwalAppSection.Settings, topLevelSectionFor(AwwalAppSection.SystemStatus))
    }
}
