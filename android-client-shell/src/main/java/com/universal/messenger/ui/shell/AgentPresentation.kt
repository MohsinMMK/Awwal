package com.universal.messenger.ui.shell

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.universal.messenger.R
import com.universal.messenger.model.AgentRuntimeCapabilities
import com.universal.messenger.ui.theme.LocalAwwalTokens

/** T5-F3: the alias set on this phone, or the gateway's name. Room/gateway names never change. */
fun agentDisplayName(agentId: String, gatewayName: String, aliases: Map<String, String>): String =
    aliases[agentId]?.takeIf { it.isNotBlank() } ?: gatewayName

/** One informational capability chip with its one-line explanation (string resources). */
data class CapabilityChip(
    val id: String,
    @param:StringRes val label: Int,
    @param:StringRes val explanation: Int
)

/** Only true flags, in a stable order. */
fun capabilityChips(c: AgentRuntimeCapabilities): List<CapabilityChip> = buildList {
    fun add(flag: Boolean, id: String, label: Int, explanation: Int) {
        if (flag) add(CapabilityChip(id, label, explanation))
    }
    add(c.streaming, "streaming", R.string.capability_streaming_label, R.string.capability_streaming_explanation)
    add(c.runs, "runs", R.string.capability_runs_label, R.string.capability_runs_explanation)
    add(c.runStop, "runStop", R.string.capability_run_stop_label, R.string.capability_run_stop_explanation)
    add(c.commands, "commands", R.string.capability_commands_label, R.string.capability_commands_explanation)
    add(c.actions, "actions", R.string.capability_actions_label, R.string.capability_actions_explanation)
    add(c.approvals, "approvals", R.string.capability_approvals_label, R.string.capability_approvals_explanation)
    add(c.sessions, "sessions", R.string.capability_sessions_label, R.string.capability_sessions_explanation)
    add(c.toolProgress, "toolProgress", R.string.capability_tool_progress_label, R.string.capability_tool_progress_explanation)
    add(c.tools, "tools", R.string.capability_tools_label, R.string.capability_tools_explanation)
    add(c.skills, "skills", R.string.capability_skills_label, R.string.capability_skills_explanation)
    add(c.toolsets, "toolsets", R.string.capability_toolsets_label, R.string.capability_toolsets_explanation)
    add(c.memory, "memory", R.string.capability_memory_label, R.string.capability_memory_explanation)
    add(c.sdui, "sdui", R.string.capability_sdui_label, R.string.capability_sdui_explanation)
    add(c.attachments.files, "files", R.string.capability_files_label, R.string.capability_files_explanation)
    add(c.attachments.images, "images", R.string.capability_images_label, R.string.capability_images_explanation)
    add(c.attachments.vision, "vision", R.string.capability_vision_label, R.string.capability_vision_explanation)
}

/** Shared status meaning for agent rows, pills and badges (was duplicated in Home and Agents). */
enum class StatusSemantic { Positive, Negative, Pending }

fun agentStatusSemantic(status: String): StatusSemantic = when (status.trim().lowercase()) {
    "connected", "online", "ready" -> StatusSemantic.Positive
    "offline", "error", "failed" -> StatusSemantic.Negative
    else -> StatusSemantic.Pending
}

/** Capitalised status label; [unknownLabel] when blank. */
fun agentStatusLabel(status: String, unknownLabel: String): String =
    status.trim().ifBlank { unknownLabel }.replaceFirstChar { it.uppercaseChar() }

/** [agentStatusLabel] with the localised "Unknown" from `strings.xml`. */
@Composable
fun agentStatusLabel(status: String): String =
    agentStatusLabel(status, stringResource(R.string.agents_status_unknown))

@Composable
internal fun StatusSemantic.accent(): Color = when (this) {
    StatusSemantic.Positive -> LocalAwwalTokens.current.semantic.success
    StatusSemantic.Negative -> MaterialTheme.colorScheme.error
    StatusSemantic.Pending -> LocalAwwalTokens.current.semantic.warning
}

@Composable
internal fun StatusSemantic.container(): Color = when (this) {
    StatusSemantic.Positive -> LocalAwwalTokens.current.semantic.successContainer
    StatusSemantic.Negative -> MaterialTheme.colorScheme.errorContainer
    StatusSemantic.Pending -> LocalAwwalTokens.current.semantic.warningContainer
}
