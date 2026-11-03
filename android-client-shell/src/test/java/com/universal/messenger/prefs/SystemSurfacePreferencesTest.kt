package com.universal.messenger.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T4-F3: widget preview setting defaults to on and round-trips. */
class SystemSurfacePreferencesTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun previewsDefaultOnAndRoundTrip() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tmpFolder.newFile("awwal_system_surfaces.preferences_pb") }
        )
        val prefs = SystemSurfacePreferences(dataStore)
        assertEquals(true, prefs.showWidgetPreviews.first())
        prefs.setShowWidgetPreviews(false)
        assertEquals(false, prefs.showWidgetPreviews.first())
        prefs.setShowWidgetPreviews(true)
        assertEquals(true, prefs.showWidgetPreviews.first())
    }
}
