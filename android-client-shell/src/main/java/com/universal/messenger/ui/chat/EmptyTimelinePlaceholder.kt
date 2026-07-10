package com.universal.messenger.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.EmptyTimelineState
import com.universal.messenger.ui.states.EmptyTimelineStateCard

@Composable
fun EmptyTimelinePlaceholder(
    modifier: Modifier = Modifier,
    state: EmptyTimelineState = EmptyTimelineState(),
    onSuggestionClick: (String) -> Unit = {}
) {
    EmptyTimelineStateCard(
        state = state,
        modifier = modifier,
        onSuggestionClick = onSuggestionClick
    )
}
