package com.universal.messenger.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T5-F3: per-gateway aliases and default agent in DataStore. */
class AgentPreferencesStoreTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    private fun TestScope.store() = AgentPreferencesStore(
        PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tmpFolder.newFile("t.preferences_pb") }
        )
    )

    @Test
    fun aliasRoundTripPerGateway() = runTest {
        val store = store()
        store.setAlias("gw1", "hermes", "My Hermes")
        assertEquals(mapOf("hermes" to "My Hermes"), store.observe("gw1").first().aliases)
        assertEquals(emptyMap<String, String>(), store.observe("gw2").first().aliases)
    }

    @Test
    fun blankAliasClears() = runTest {
        val store = store()
        store.setAlias("gw1", "hermes", "My Hermes")
        store.setAlias("gw1", "hermes", "   ")
        assertEquals(emptyMap<String, String>(), store.observe("gw1").first().aliases)
        store.setAlias("gw1", "hermes", "Again")
        store.setAlias("gw1", "hermes", null)
        assertEquals(emptyMap<String, String>(), store.observe("gw1").first().aliases)
    }

    @Test
    fun sanitizeStripsControlAndBidiAndCaps40() {
        assertEquals("My Hermes", AgentPreferencesStore.sanitizeAlias("  My   Hermes \n"))
        assertEquals("Hermes", AgentPreferencesStore.sanitizeAlias("Her‮mes\u0007"))
        assertEquals("Hermes", AgentPreferencesStore.sanitizeAlias("⁦Hermes⁩"))
        assertNull(AgentPreferencesStore.sanitizeAlias(" ‮ "))
        val long = "a".repeat(60)
        assertEquals(40, AgentPreferencesStore.sanitizeAlias(long)!!.length)
        // Counts code points, not UTF-16 units.
        val emoji = "😀".repeat(45)
        val capped = AgentPreferencesStore.sanitizeAlias(emoji)!!
        assertEquals(40, capped.codePointCount(0, capped.length))
    }

    @Test
    fun invalidAgentIdIgnored() = runTest {
        val store = store()
        store.setAlias("gw1", "bad id/../x", "Nope")
        store.setDefaultAgent("gw1", "bad id")
        val prefs = store.observe("gw1").first()
        assertEquals(emptyMap<String, String>(), prefs.aliases)
        assertNull(prefs.defaultAgentId)
    }

    @Test
    fun defaultAgentPerGateway() = runTest {
        val store = store()
        store.setDefaultAgent("gw1", "openclaw")
        assertEquals("openclaw", store.observe("gw1").first().defaultAgentId)
        assertNull(store.observe("gw2").first().defaultAgentId)
        store.setDefaultAgent("gw1", null)
        assertNull(store.observe("gw1").first().defaultAgentId)
    }

    @Test
    fun removeAgentClearsAliasAndDefault() = runTest {
        val store = store()
        store.setAlias("gw1", "openclaw", "Claw")
        store.setAlias("gw1", "hermes", "Herm")
        store.setDefaultAgent("gw1", "openclaw")
        store.removeAgent("gw1", "openclaw")
        val prefs = store.observe("gw1").first()
        assertEquals(mapOf("hermes" to "Herm"), prefs.aliases)
        assertNull(prefs.defaultAgentId)

        store.setDefaultAgent("gw1", "hermes")
        store.removeAgent("gw1", "openclaw")
        assertEquals("hermes", store.observe("gw1").first().defaultAgentId)
    }

    @Test
    fun capsEntries() = runTest {
        val store = store()
        repeat(AgentPreferencesStore.MAX_ALIASES + 5) { store.setAlias("gw", "agent$it", "Name $it") }
        val aliases = store.observe("gw").first().aliases
        assertEquals(AgentPreferencesStore.MAX_ALIASES, aliases.size)
        assertNull(aliases["agent0"]) // oldest insertion dropped
        assertEquals("Name 68", aliases["agent68"])

        repeat(AgentPreferencesStore.MAX_DEFAULTS + 3) { store.setDefaultAgent("gw$it", "hermes") }
        assertNull(store.observe("gw0").first().defaultAgentId)
        assertEquals("hermes", store.observe("gw18").first().defaultAgentId)
    }
}
