package com.universal.messenger.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeInboxPresentationTest {
    @Test
    fun activeCountLabelHandlesSingularAndPlural() {
        assertEquals("No active chats", homeInboxActiveCountLabel(0))
        assertEquals("1 active chat", homeInboxActiveCountLabel(1))
        assertEquals("3 active chats", homeInboxActiveCountLabel(3))
    }
}