package com.universal.messenger.conversations

import android.content.Context
import android.content.pm.ShortcutManager
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentInboxSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** T4-F2: conversation shortcuts through the real ShortcutManagerCompat (ShadowShortcutManager). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConversationShortcutPublisherTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_800_000_000_000L
    private val publisher = ConversationShortcutPublisher(context, clock = { now })
    private val hermes = ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s1")
    private val day = 24 * 60 * 60 * 1_000L

    private fun summary(
        sessionId: String,
        title: String,
        lastActivityAt: Long,
        agentId: String = "hermes",
        pinned: Boolean = false,
        archived: Boolean = false
    ) = AgentInboxSummary(
        agentId = agentId, agentName = if (agentId == "hermes") "Hermes" else "OpenClaw", agentDescription = "",
        agentStatus = "connected", sessionId = sessionId, sessionTitle = title, previewText = "",
        lastActivityAt = lastActivityAt, pinned = pinned, archived = archived
    )

    @Test
    fun labelsAreTruncatedToTheGuideLimits() {
        assertEquals("Deploy", ConversationShortcutPublisher.shortLabel("Deploy", "Hermes"))
        assertEquals("Hermes", ConversationShortcutPublisher.shortLabel("Deploy plan for prod", "Hermes"))
        assertEquals("Deploy pl…", ConversationShortcutPublisher.shortLabel("Deploy plan for prod", "A very long agent"))
        assertEquals(10, ConversationShortcutPublisher.shortLabel("Deploy plan for prod", "A very long agent").length)
        assertEquals("Deploy plan for prod", ConversationShortcutPublisher.longLabel("Deploy plan for prod"))
        val long = ConversationShortcutPublisher.longLabel("Deploy plan for the production cluster")
        assertEquals(25, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun conversationShortcutIsLongLivedWithPersonLocusAndExtras() {
        val shortcut = publisher.buildShortcut(hermes, "Hermes", "Deploy plan", rank = 2)
        assertEquals(hermes.shortcutId, shortcut.id)
        // isLongLived / getPersons are hidden on ShortcutInfo; read what the system receives.
        val platform = shortcut.toShortcutInfo()
        assertTrue(ReflectionHelpers.callInstanceMethod<Boolean>(platform, "isLongLived"))
        val persons = ReflectionHelpers.callInstanceMethod<Array<android.app.Person>>(platform, "getPersons")
        assertEquals("Hermes", persons.single().name)
        assertEquals(hermes.shortcutId, shortcut.locusId?.id)
        assertEquals(2, shortcut.rank)
        assertEquals(setOf(ConversationShortcutPublisher.SHARE_TARGET_CATEGORY), shortcut.categories)
        assertEquals(ConversationLaunchIntents.ACTION_OPEN_CONVERSATION, shortcut.intent.action)
        assertEquals(hermes, ConversationLaunchIntents.keyFrom(shortcut.intent))
        val extras = requireNotNull(shortcut.extras)
        assertEquals(
            hermes,
            ConversationKey.orNull(
                extras.getString(ConversationShortcutPublisher.EXTRA_GATEWAY_CONFIG_ID),
                extras.getString(ConversationShortcutPublisher.EXTRA_AGENT_ID),
                extras.getString(ConversationShortcutPublisher.EXTRA_SESSION_ID)
            )
        )
    }

    @Test
    fun onlyHermesConversationsAreShareTargets() {
        val other = publisher.buildShortcut(ConversationKey(TEST_GATEWAY_CONFIG_ID, "openclaw", "s9"), "OpenClaw", "Research")
        assertTrue(other.categories.isNullOrEmpty())
    }

    @Test
    fun recentSetIsPinnedFirstCappedAndDropsStaleAndArchived() {
        val summaries = listOf(
            summary("old", "Old", now - 31 * day),
            summary("archived", "Archived", now - 1_000, archived = true),
            summary("a", "A", now - 5_000),
            summary("b", "B", now - 1_000),
            summary("pinned", "Pinned", now - 10 * day, pinned = true),
            summary("c", "C", now - 9_000)
        )
        val ids = publisher.recentSet(TEST_GATEWAY_CONFIG_ID, summaries).map { it.id }
        val expected = listOf("pinned", "b", "a").map { ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", it).shortcutId }
        assertEquals(expected, ids)
        assertEquals(listOf(0, 1, 2), publisher.recentSet(TEST_GATEWAY_CONFIG_ID, summaries).map { it.rank })
    }

    @Test
    fun publishesOnlyWhenTheSetChanged() {
        val summaries = listOf(summary("a", "A", now - 1_000), summary("b", "B", now - 2_000))
        assertTrue(publisher.publishRecent(TEST_GATEWAY_CONFIG_ID, summaries))
        assertEquals(2, ShortcutManagerCompat.getDynamicShortcuts(context).size)
        assertFalse(publisher.publishRecent(TEST_GATEWAY_CONFIG_ID, summaries))
        assertTrue(publisher.publishRecent(TEST_GATEWAY_CONFIG_ID, summaries.map { if (it.sessionId == "a") it.copy(sessionTitle = "Renamed") else it }))
        // 1 static "New chat" + at most 3 dynamic conversations = at most 4 surfaced shortcuts.
        val many = (1..6).map { summary("s$it", "S$it", now - it) }
        assertEquals(ConversationShortcutPublisher.MAX_RECENT, publisher.recentSet(TEST_GATEWAY_CONFIG_ID, many).size)
    }

    @Test
    fun aliasedSyncMatchesTheAliasedUsagePushAndKeepsItsCapabilityBinding() {
        // A title over 10 characters falls back to the agent name in the short label.
        val title = "Deploy plan for prod"
        publisher.pushUsage(hermes, "Ops", title, outgoing = false)
        val summaries = listOf(summary("s1", title, now - 1_000))

        // The debounced sync resolves the same alias, so nothing is rewritten.
        val aliased = ConversationSurfaces.withAliases(summaries, mapOf("hermes" to "Ops"))
        assertEquals("Ops", aliased.single().agentName)
        assertFalse(publisher.publishRecent(TEST_GATEWAY_CONFIG_ID, aliased))
        val platform = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.single()
        assertEquals("Ops", platform.shortLabel.toString())
        assertTrue(ConversationShortcutPublisher.CAPABILITY_RECEIVE_MESSAGE in platform.categories.orEmpty())

        // Without the alias the labels differ (the flapping the shared resolution prevents).
        assertTrue(publisher.publishRecent(TEST_GATEWAY_CONFIG_ID, summaries))
        assertEquals(summaries, ConversationSurfaces.withAliases(summaries, mapOf("hermes" to " ")))
    }

    @Test
    fun usagePushesCarryCapabilityBindingsAndStayWithinTheCap() {
        publisher.pushUsage(hermes, "Hermes", "Deploy plan", outgoing = true)
        val platform = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.single()
        assertEquals(hermes.shortcutId, platform.id)
        assertTrue(ReflectionHelpers.callInstanceMethod<Boolean>(platform, "isLongLived"))
        // ShortcutInfoCompat merges capability bindings into the categories it hands the system.
        assertTrue(ConversationShortcutPublisher.CAPABILITY_SEND_MESSAGE in platform.categories.orEmpty())
        assertTrue(ConversationShortcutPublisher.SHARE_TARGET_CATEGORY in platform.categories.orEmpty())

        publisher.pushUsage(hermes, "Hermes", "Deploy plan", outgoing = false)
        val received = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.single()
        assertTrue(ConversationShortcutPublisher.CAPABILITY_RECEIVE_MESSAGE in received.categories.orEmpty())

        (2..6).forEach { publisher.pushUsage(ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s$it"), "Hermes", "S$it", true) }
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).size <= ConversationShortcutPublisher.MAX_RECENT)
    }

    @Test
    fun removeDeletesTheLongLivedShortcutAndResolveReadsExtras() {
        publisher.pushUsage(hermes, "Hermes", "Deploy plan", outgoing = true)
        assertEquals(hermes, publisher.resolve(hermes.shortcutId))
        assertNull(publisher.resolve("c_unknown"))

        publisher.remove(hermes)
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).none { it.id == hermes.shortcutId })
        assertNull(publisher.resolve(hermes.shortcutId))
    }

    @Test
    fun pinRequestUsesTheStableId() {
        shadowOf(context.getSystemService(ShortcutManager::class.java)).setIsRequestPinShortcutSupported(true)
        assertTrue(publisher.isPinSupported())
        assertTrue(publisher.requestPin(hermes, "Hermes", "Deploy plan"))
        val pinned = context.getSystemService(ShortcutManager::class.java).pinnedShortcuts
        assertEquals(listOf(hermes.shortcutId), pinned.map { it.id })

        shadowOf(context.getSystemService(ShortcutManager::class.java)).setIsRequestPinShortcutSupported(false)
        assertFalse(publisher.requestPin(hermes, "Hermes", "Deploy plan"))
    }
}
