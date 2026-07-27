package com.universal.messenger.network

import com.universal.messenger.model.AgentFrame
import kotlinx.coroutines.flow.Flow

fun interface StreamSource {
    fun stream(prompt: String): Flow<AgentFrame>
}
