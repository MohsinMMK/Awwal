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
 * Combines the navigation-reported conversation (`AwwalNavHost.onVisibleConversationChanged`) with
 * the activity's ON_RESUME / ON_PAUSE (T4 0.1) outside composition. Compose pauses its frame clock
 * at ON_STOP, so a composition-only signal could leave a conversation "visible" in the background;
 * [onPause] instead reports `null` synchronously from the lifecycle callback. [sink] receives the
 * effective `agentId to sessionId` (or null) only when it changes. Main thread only.
 */
class ConversationVisibilityReporter(
    private val sink: (Pair<String, String>?) -> Unit
) {
    private var navigation: Pair<String, String>? = null
    private var resumed = false
    private var reported: Pair<String, String>? = null
    private var hasReported = false

    @MainThread
    fun onNavigation(agentId: String?, sessionId: String?) {
        navigation = if (!agentId.isNullOrBlank() && !sessionId.isNullOrBlank()) agentId to sessionId else null
        publish()
    }

    @MainThread
    fun onResume() {
        resumed = true
        publish()
    }

    @MainThread
    fun onPause() {
        resumed = false
        publish()
    }

    private fun publish() {
        val effective = navigation?.takeIf { resumed }
        if (hasReported && effective == reported) return
        hasReported = true
        reported = effective
        sink(effective)
    }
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
