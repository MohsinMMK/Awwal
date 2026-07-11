package com.universal.messenger.model

/**
 * Prototype-safe streaming lifecycle. Keeps UI state compatible with future SSE
 * while allowing deterministic local mock streams.
 */
sealed interface StreamingState {
    val text: String
    val canCancel: Boolean

    data object Idle : StreamingState {
        override val text: String = ""
        override val canCancel: Boolean = false
    }

    data object Loading : StreamingState {
        override val text: String = ""
        override val canCancel: Boolean = true
    }

    data class Streaming(
        override val text: String,
        val cursorVisible: Boolean = true
    ) : StreamingState {
        override val canCancel: Boolean = true
    }

    data class Done(
        override val text: String
    ) : StreamingState {
        override val canCancel: Boolean = false
    }

    data class Stopped(
        override val text: String,
        val upstreamStopConfirmed: Boolean
    ) : StreamingState {
        override val canCancel: Boolean = false
    }

    data class Error(
        val message: String,
        override val text: String = ""
    ) : StreamingState {
        override val canCancel: Boolean = false
    }
}

fun StreamingState.visibleText(): String = when (this) {
    StreamingState.Idle -> ""
    StreamingState.Loading -> ""
    is StreamingState.Streaming -> text
    is StreamingState.Done -> text
    is StreamingState.Stopped -> text
    is StreamingState.Error -> text
}

fun StreamingState.isActive(): Boolean = this is StreamingState.Loading || this is StreamingState.Streaming
