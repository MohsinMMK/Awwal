package com.universal.messenger.viewmodel

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.model.AgentRuntimeCapabilities
import com.universal.messenger.model.CommandArgSpec
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.network.AgentCommandDto
import com.universal.messenger.network.ConnectedAgentDto
import com.universal.messenger.network.HermesSessionMessageDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private val RuntimeCapabilityJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

internal fun HermesSessionMessageDto.toChatMessageEntity(
    gatewayConfigId: String,
    agentId: String,
    sessionId: String,
    fallbackTimestamp: Long
): ChatMessageEntity? {
    val stableId = id.trim().takeIf { it.isNotEmpty() } ?: return null
    val content = text.trim().takeIf { it.isNotEmpty() } ?: return null
    val sender = when (role.trim().lowercase()) {
        "user", "human" -> "USER"
        "command" -> "COMMAND"
        else -> "AGENT"
    }
    return ChatMessageEntity(
        gatewayConfigId = gatewayConfigId,
        agentId = agentId,
        sessionId = sessionId,
        senderType = sender,
        textContent = content,
        cardId = null,
        cardSchema = null,
        timestamp = createdAt.remoteTimestampOrNull() ?: fallbackTimestamp,
        deliveryStatus = "sent",
        remoteMessageId = stableId
    )
}

internal fun AgentEntity.isLegacyDevSeed(): Boolean =
    endpoint == "http://10.0.2.2:3000/api/mock-agents/$agentId" &&
        agentId in setOf("hermes", "openclaw", "aether")

internal fun List<AgentEntity>.runtimeCapabilitiesFor(agentId: String): AgentRuntimeCapabilities =
    firstOrNull { it.agentId == agentId }?.toRuntimeCapabilities() ?: AgentRuntimeCapabilities()

internal fun AgentEntity.toRuntimeCapabilities(): AgentRuntimeCapabilities =
    AgentRuntimeCapabilities.decodeOrLegacy(
        rawJson = runtimeCapabilitiesJson,
        capabilities = capabilities.split(',').map { it.trim() }.filter { it.isNotBlank() },
        json = RuntimeCapabilityJson
    )

internal fun ConnectedAgentDto.toAgentEntity(gatewayConfigId: String): AgentEntity = AgentEntity(
    gatewayConfigId = gatewayConfigId,
    agentId = agentId,
    name = name,
    avatarUrl = avatarUrl,
    description = description,
    endpoint = endpoint,
    agentType = type,
    status = status,
    capabilities = capabilities.joinToString(","),
    runtimeCapabilitiesJson = RuntimeCapabilityJson.encodeToString(
        runtimeCapabilities.takeIf { it != AgentRuntimeCapabilities() }
            ?: AgentRuntimeCapabilities.fromCapabilities(capabilities, source = "legacy")
    ),
    validatedAt = System.currentTimeMillis()
)

internal fun List<AgentCommandDto>.toInputCommandChips(): List<InputCommandChip> =
    map { command ->
        InputCommandChip(
            id = "slash_${command.name}",
            label = "/${command.name}",
            prompt = "/${command.name}",
            description = command.description,
            slashName = command.name,
            category = command.category,
            aliases = command.aliases,
            surface = command.surface,
            risk = command.risk,
            args = command.args.map { arg ->
                CommandArgSpec(
                    name = arg.name,
                    description = arg.description,
                    type = arg.type,
                    required = arg.required
                )
            }
        )
    }

internal fun JsonElement?.remoteTimestampOrNull(): Long? {
    val raw = this?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return raw.toLongOrNull()
        ?: runCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()
}
