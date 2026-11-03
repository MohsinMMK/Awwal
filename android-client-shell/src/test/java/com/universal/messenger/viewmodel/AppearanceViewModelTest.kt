package com.universal.messenger.viewmodel

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.universal.messenger.prefs.AppearancePreferences
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T5-F4: AppearanceViewModel persists first, then applies the platform night mode. */
class AppearanceViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @get:Rule
    val tmpFolder = TemporaryFolder()

    private class RecordingDataStore(
        private val delegate: DataStore<Preferences>,
        private val events: MutableList<String>
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> get() = delegate.data
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            delegate.updateData(transform).also { events += "persisted" }
    }

    private fun waitFor(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!predicate()) {
            check(System.currentTimeMillis() < deadline) { "timed out" }
            Thread.sleep(5)
        }
    }

    @Test
    fun settingsStartNullThenLoadAndThemeChangePersistsBeforeApplying() = runBlocking {
        val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val events = CopyOnWriteArrayList<String>()
            val dataStore = RecordingDataStore(
                PreferenceDataStoreFactory.create(
                    scope = storeScope,
                    produceFile = { tmpFolder.newFile("appearance.preferences_pb") }
                ),
                events
            )
            val applied = CopyOnWriteArrayList<ThemeMode>()
            val viewModel = AppearanceViewModel(AppearancePreferences(dataStore)) { mode ->
                events += "applied:$mode"
                applied += mode
            }
            // null until the first DataStore read completes.
            val initial = viewModel.settings.value
            assertTrue(initial == null || initial == AppearanceSettings())
            waitFor { viewModel.settings.value != null }
            assertEquals(AppearanceSettings(), viewModel.settings.value)

            viewModel.setThemeMode(ThemeMode.Dark)
            waitFor { applied.isNotEmpty() && viewModel.settings.value?.themeMode == ThemeMode.Dark }
            assertEquals(listOf("persisted", "applied:Dark"), events.toList())

            viewModel.setDynamicColor(true)
            waitFor { viewModel.settings.value?.dynamicColor == true }
            // The write's continuation (on the test Main dispatcher) has finished once recorded.
            waitFor { events.count { it == "persisted" } == 2 }
            assertEquals(listOf(ThemeMode.Dark), applied.toList())
        } finally {
            storeScope.cancel()
        }
    }

    @Test
    fun settingsAreNullBeforeTheFirstRead() {
        val never = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                error("unused")
        }
        val viewModel = AppearanceViewModel(AppearancePreferences(never)) {}
        assertNull(viewModel.settings.value)
    }
}
