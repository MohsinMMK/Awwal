package com.universal.messenger.ui.input

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** Matches `ComposerDraftStore.MAX_DRAFT_LENGTH` and the ViewModel draft cap. */
internal const val ComposerMaxLength = 12_000

/** Bounded record of values this composer published that the ViewModel may still echo back. */
internal class ComposerEchoTracker(private val capacity: Int = 32) {
    private val published = ArrayDeque<String>()

    fun recordPublished(value: String) {
        published.addLast(value)
        while (published.size > capacity) published.removeFirst()
    }

    /**
     * Returns true when [value] is an echo of something we published (it and everything older is
     * then forgotten); false means an external writer (shared text, restored draft) changed it.
     */
    fun consumeEcho(value: String): Boolean {
        // Echoes arrive in publish order, so the oldest match is the one being acknowledged.
        val index = published.indexOf(value)
        if (index < 0) return false
        repeat(index + 1) { published.removeFirst() }
        return true
    }

    fun clear() = published.clear()
}

/**
 * Hoists the composer's [TextFieldState] and keeps it in sync with the ViewModel draft, following
 * the official "Conforming approach" from
 * https://developer.android.com/develop/ui/compose/text/migrate-state-based :
 *
 * - **Outbound:** every user/dictation buffer change is published through
 *   `snapshotFlow { state.text }` to [onTextChange] (→ `ChatIntent.UpdateComposerDraft`).
 * - **Inbound:** an external [text] change (shared text, a draft restored from DataStore, a
 *   ViewModel clear) is applied with `setTextAndPlaceCursorAtEnd`, unless it is just the echo of
 *   a value this composer published (so typing never fights a lagging ViewModel value). Applied
 *   inbound values are never published back: the ViewModel already holds them.
 * - **Restore:** the state is saved with `TextFieldState.Saver` per [draftKey], so text and
 *   selection survive configuration changes and process death. While [inboundReady] is false (the
 *   ViewModel has not loaded its persisted drafts yet) inbound values are ignored; once it is
 *   true, a restored non-empty buffer wins the first reconciliation and is published, instead of
 *   being overwritten by an older or empty ViewModel value.
 */
@Composable
fun rememberComposerTextFieldState(
    draftKey: String,
    text: String,
    onTextChange: (String) -> Unit,
    inboundReady: Boolean = true
): TextFieldState {
    var createdNow = false
    val state = rememberSaveable(draftKey, saver = TextFieldState.Saver) {
        createdNow = true
        TextFieldState(text.take(ComposerMaxLength))
    }
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    val sync = remember(state) {
        ComposerSyncState(restoredBufferPending = !createdNow && state.text.isNotEmpty())
    }

    LaunchedEffect(state, draftKey) {
        snapshotFlow { state.text.toString() }
            .drop(1)
            .collectLatest { value ->
                // The first emission after an inbound write is that write itself (or something
                // newer, which clears the marker): never publish the ViewModel's own value back.
                val inbound = sync.appliedInbound
                sync.appliedInbound = null
                if (value == inbound) return@collectLatest
                sync.echoes.recordPublished(value)
                currentOnTextChange(value)
            }
    }
    LaunchedEffect(state, text, inboundReady) {
        if (!inboundReady) return@LaunchedEffect
        val current = state.text.toString()
        if (text == current) {
            sync.echoes.clear()
            sync.restoredBufferPending = false
            return@LaunchedEffect
        }
        if (sync.restoredBufferPending) {
            // Process death / recreation: the saved buffer is newer than the debounced DataStore
            // copy (or the ViewModel has nothing), so publish it rather than overwrite it.
            sync.restoredBufferPending = false
            sync.echoes.recordPublished(current)
            currentOnTextChange(current)
            return@LaunchedEffect
        }
        if (sync.echoes.consumeEcho(text)) return@LaunchedEffect
        val applied = text.take(ComposerMaxLength)
        sync.appliedInbound = applied
        state.setTextAndPlaceCursorAtEnd(applied)
    }
    return state
}

/** Per-[TextFieldState] bookkeeping for [rememberComposerTextFieldState]; main-thread only. */
private class ComposerSyncState(var restoredBufferPending: Boolean) {
    val echoes = ComposerEchoTracker()
    var appliedInbound: String? = null
}
