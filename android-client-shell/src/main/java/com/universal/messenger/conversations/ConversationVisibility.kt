package com.universal.messenger.conversations

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide "which conversation is on screen" (T4 0.1). `MainActivity` sets it from the main
 * thread; it is null whenever the activity is not RESUMED or the current destination is not an
 * applied Chat. Background components read it so they never notify for a visible conversation.
 */
object ConversationVisibility {
    private val state = MutableStateFlow<ConversationKey?>(null)
    val visible: StateFlow<ConversationKey?> = state.asStateFlow()

    @MainThread
    fun update(key: ConversationKey?) {
        state.value = key
    }

    fun isVisible(key: ConversationKey): Boolean = state.value == key
}

/**
 * Holds a launch request across configuration changes until `AwwalNavHost` consumes it, so a
 * rotation never re-delivers it (T4 0.2 rule 3).
 */
class ConversationLaunchState : ViewModel() {
    val pending = MutableStateFlow<ConversationLaunchRequest?>(null)

    fun offer(request: ConversationLaunchRequest?) {
        if (request != null) pending.value = request
    }

    fun consume() {
        pending.value = null
    }
}
