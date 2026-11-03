package com.universal.messenger.conversations

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.MainActivity
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T4 0.2: explicit launch intents and conversation keys. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConversationLaunchIntentsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val key = ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s1")

    @Test
    fun openConversationRoundTrips() {
        val intent = ConversationLaunchIntents.openConversation(context, key, LaunchSource.NOTIFICATION)
        assertEquals(ComponentName(context, MainActivity::class.java), intent.component)
        assertEquals(ConversationLaunchIntents.ACTION_OPEN_CONVERSATION, intent.action)
        assertEquals("awwal-internal://conversation/${key.shortcutId}", intent.dataString)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertEquals(
            ConversationLaunchRequest.OpenConversation(key, LaunchSource.NOTIFICATION),
            ConversationLaunchIntents.parse(context, intent)
        )
    }

    @Test
    fun newChatRoundTripsAndStaticShortcutDefaultsToShortcutSource() {
        val intent = ConversationLaunchIntents.newChat(context, LaunchSource.WIDGET)
        assertEquals(ConversationLaunchRequest.NewChat(LaunchSource.WIDGET), ConversationLaunchIntents.parse(context, intent))
        // shortcuts.xml sets only action + target class.
        val static = Intent(ConversationLaunchIntents.ACTION_NEW_CHAT)
            .setClassName(context.packageName, MainActivity::class.java.name)
        assertEquals(ConversationLaunchRequest.NewChat(LaunchSource.SHORTCUT), ConversationLaunchIntents.parse(context, static))
    }

    @Test
    fun rejectsInvalidIdsForeignActionsAndMissingComponent() {
        fun open(configId: String, agent: String, session: String) =
            Intent(ConversationLaunchIntents.ACTION_OPEN_CONVERSATION)
                .setClassName(context.packageName, MainActivity::class.java.name)
                .setData(ConversationLaunchIntents.conversationUri(key))
                .putExtra(ConversationLaunchIntents.EXTRA_GATEWAY_CONFIG_ID, configId)
                .putExtra(ConversationLaunchIntents.EXTRA_AGENT_ID, agent)
                .putExtra(ConversationLaunchIntents.EXTRA_SESSION_ID, session)

        assertNull(ConversationLaunchIntents.parse(context, open("XYZ", "hermes", "s1")))
        assertNull(ConversationLaunchIntents.parse(context, open(TEST_GATEWAY_CONFIG_ID.uppercase(), "hermes", "s1")))
        assertNull(ConversationLaunchIntents.parse(context, open(TEST_GATEWAY_CONFIG_ID, " ", "s1")))
        assertNull(ConversationLaunchIntents.parse(context, open(TEST_GATEWAY_CONFIG_ID, "hermes", "x".repeat(257))))
        assertNull(ConversationLaunchIntents.parse(context, open(TEST_GATEWAY_CONFIG_ID, "her\u0000mes", "s1")))
        // Data URI names another conversation than the extras.
        assertNull(ConversationLaunchIntents.parse(context, open(TEST_GATEWAY_CONFIG_ID, "hermes", "s2")))
        val valid = open(TEST_GATEWAY_CONFIG_ID, "hermes", "s1")
        assertEquals(key, (ConversationLaunchIntents.parse(context, valid) as ConversationLaunchRequest.OpenConversation).key)
        assertNull(ConversationLaunchIntents.parse(context, Intent(valid).setAction("com.example.OTHER")))
        assertNull(ConversationLaunchIntents.parse(context, Intent(valid).setComponent(null)))
        assertNull(ConversationLaunchIntents.parse(context, Intent(valid).setClassName("com.example", "com.example.Main")))
        assertNull(ConversationLaunchIntents.parse(context, Intent(valid).setData(null)))
        assertNull(ConversationLaunchIntents.parse(context, null))
    }

    @Test
    fun directShareShortcutIdResolvesToAShareTarget() {
        val share = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "hello")
            .putExtra(androidx.core.content.pm.ShortcutManagerCompat.EXTRA_SHORTCUT_ID, key.shortcutId)
        val resolved = ConversationLaunchIntents.parse(context, share) { id -> key.takeIf { id == key.shortcutId } }
        assertEquals(ConversationLaunchRequest.OpenConversation(key, LaunchSource.SHARE_TARGET), resolved)
        // Unknown ids and plain shares keep the existing share flow.
        assertNull(ConversationLaunchIntents.parse(context, share) { null })
        assertNull(ConversationLaunchIntents.parse(context, Intent(Intent.ACTION_SEND).setType("text/plain")) { key })
        // Through the real ShortcutManagerCompat lookup.
        ConversationShortcutPublisher(context).pushUsage(key, "Hermes", "Deploy", outgoing = false)
        assertEquals(resolved, ConversationLaunchIntents.parse(context, share))
    }

    @Test
    fun twoConversationsAreNotFilterEqual() {
        val first = ConversationLaunchIntents.openConversation(context, key, LaunchSource.WIDGET)
        val second = ConversationLaunchIntents.openConversation(
            context, ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s2"), LaunchSource.WIDGET
        )
        assertFalse(first.filterEquals(second))
    }

    @Test
    fun shortcutIdIsStableHexAndScopedByGateway() {
        assertEquals(42, key.shortcutId.length)
        assertTrue(key.shortcutId.matches(Regex("c_[a-f0-9]{40}")))
        assertEquals(key.shortcutId, ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s1").shortcutId)
        assertNotEquals(key.shortcutId, ConversationKey("f".repeat(64), "hermes", "s1").shortcutId)
        assertEquals(key.shortcutId, key.locusId().id)
        assertEquals(key.shortcutId, key.notificationTag)
    }
}
