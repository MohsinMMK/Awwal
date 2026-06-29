package com.universal.messenger.ui.shell

internal fun homeInboxActiveCountLabel(activeChatCount: Int): String =
    when (activeChatCount) {
        0 -> "No active chats"
        1 -> "1 active chat"
        else -> "$activeChatCount active chats"
    }