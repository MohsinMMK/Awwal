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
 * - **Outbound:** every buffer change is published through `snapshotFlow { state.text }` to
 *   [onTextChange] (→ `ChatIntent.UpdateComposerDraft`).
 * - **Inbound:** an external [text] change (shared text, a draft restored from DataStore, a
 *   ViewModel clear) is applied with `setTextAndPlaceCursorAtEnd`, unless it is just the echo of
 *   a value this composer published (so typing never fights a lagging ViewModel value).
 *
 * The state is saved with `TextFieldState.Saver` per [draftKey], so text and selection survive
 * configuration changes and process death; DataStore stays the source of truth after restart.
 */
@Composable
fun rememberComposerTextFieldState(
    draftKey: String,
    text: String,
    onTextChange: (String) -> Unit
): TextFieldState {
    val state = rememberSaveable(draftKey, saver = TextFieldState.Saver) {
        TextFieldState(text.take(ComposerMaxLength))
    }
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    val echoes = remember(state) { ComposerEchoTracker() }

    LaunchedEffect(state, draftKey) {
        snapshotFlow { state.text.toString() }
            .drop(1)
            .collectLatest { value ->
                echoes.recordPublished(value)
                currentOnTextChange(value)
            }
    }
    LaunchedEffect(state, text) {
        val current = state.text.toString()
        if (text == current) {
            echoes.clear()
            return@LaunchedEffect
        }
        if (echoes.consumeEcho(text)) return@LaunchedEffect
        state.setTextAndPlaceCursorAtEnd(text.take(ComposerMaxLength))
    }
    return state
}
