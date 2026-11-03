package com.universal.messenger.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
data class AttachmentRuntimeCapabilities(
    val files: Boolean = false,
    val images: Boolean = false,
    val vision: Boolean = false
)

@Serializable
data class AgentRuntimeCapabilities(
    val streaming: Boolean = false,
    val chatCompletions: Boolean = false,
    val responses: Boolean = false,
    val runs: Boolean = false,
    val runEventsSse: Boolean = false,
    val runStop: Boolean = false,
    val commands: Boolean = false,
    val actions: Boolean = false,
    val approvals: Boolean = false,
    val sessions: Boolean = false,
    val toolProgress: Boolean = false,
    val tools: Boolean = false,
    val skills: Boolean = false,
    val toolsets: Boolean = false,
    val memory: Boolean = false,
    val sdui: Boolean = false,
    val attachments: AttachmentRuntimeCapabilities = AttachmentRuntimeCapabilities(),
    val source: String = "manifest",
    /** T3-F2: the bridge supports `POST …/sessions/:id/rewind` (Hermes-native only; older gateways omit it). */
    val rewind: Boolean = false
) {
    companion object {
        fun fromCapabilities(capabilities: List<String>, source: String = "legacy"): AgentRuntimeCapabilities {
            val normalized = capabilities.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
            fun has(name: String): Boolean = normalized.contains(name)
            return AgentRuntimeCapabilities(
                streaming = has("chat"),
                chatCompletions = has("chat"),
                responses = has("responses"),
                runs = has("runs"),
                runEventsSse = has("runs"),
                runStop = has("runs"),
                commands = has("commands"),
                actions = has("actions") || has("tools") || has("genui"),
                approvals = has("approvals"),
                sessions = has("sessions"),
                toolProgress = has("thoughts") || has("tools"),
                tools = has("tools"),
                skills = has("skills"),
                toolsets = has("toolsets") || has("tools"),
                memory = has("memory"),
                sdui = has("sdui") || has("genui"),
                attachments = AttachmentRuntimeCapabilities(
                    files = has("files"),
                    images = has("images") || has("vision"),
                    vision = has("vision")
                ),
                source = source,
                rewind = false
            )
        }

        fun decodeOrLegacy(rawJson: String, capabilities: List<String>, json: Json): AgentRuntimeCapabilities =
            runCatching {
                rawJson.takeIf { it.isNotBlank() }?.let { json.decodeFromString<AgentRuntimeCapabilities>(it) }
            }.getOrNull() ?: fromCapabilities(capabilities)
    }
}
