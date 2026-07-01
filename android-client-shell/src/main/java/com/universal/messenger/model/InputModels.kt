package com.universal.messenger.model

import androidx.compose.ui.graphics.Color

/** Mock-only attachment categories shown by prototype input surface. */
enum class InputAttachmentType(
    val label: String,
    val badge: String,
    val accent: Color
) {
    Image("Image", "IMG", Color(0xFF38BDF8)),
    Pdf("PDF", "PDF", Color(0xFFF87171)),
    Sheet("Sheet", "XLS", Color(0xFF34D399)),
    File("File", "FILE", Color(0xFFA78BFA))
}

data class CommandArgSpec(
    val name: String,
    val description: String = "",
    val type: String = "string",
    val required: Boolean = false
)

data class InputAttachment(
    val id: String,
    val displayName: String,
    val type: InputAttachmentType,
    val sizeLabel: String,
    val statusLabel: String = "Ready",
    val contentUri: String? = null,
    val mimeType: String? = null
)

data class InputCommandChip(
    val id: String,
    val label: String,
    val prompt: String,
    val description: String = "",
    val slashName: String? = null,
    val args: List<CommandArgSpec> = emptyList()
)

val HermesCommandChips = listOf(
    InputCommandChip(
        id = "slash_help",
        label = "/help",
        prompt = "/help",
        description = "Show this agent's commands",
        slashName = "help"
    ),
    InputCommandChip(
        id = "slash_settings",
        label = "/settings",
        prompt = "/settings",
        description = "Open agent settings",
        slashName = "settings"
    ),
    InputCommandChip(
        id = "slash_summarize",
        label = "/summarize",
        prompt = "/summarize",
        description = "Summarize the current chat or file",
        slashName = "summarize"
    ),
    InputCommandChip(
        id = "slash_status",
        label = "/status",
        prompt = "/status",
        description = "Show current agent status",
        slashName = "status"
    ),
    InputCommandChip(
        id = "slash_tools",
        label = "/tools",
        prompt = "/tools",
        description = "List available agent tools",
        slashName = "tools"
    ),
    InputCommandChip(
        id = "ocr",
        label = "OCR",
        prompt = "Extract key details from this attachment with OCR.",
        description = "Extract attachment details",
        slashName = "ocr"
    ),
    InputCommandChip(
        id = "expense_files",
        label = "Expense/Files",
        prompt = "Review attached files and categorize expenses.",
        description = "Review files and expenses",
        slashName = "expense"
    )
)

val HermesMockAttachments = listOf(
    InputAttachment(
        id = "receipt_snapshot",
        displayName = "receipt_snapshot.jpg",
        type = InputAttachmentType.Image,
        sizeLabel = "2.4 MB",
        statusLabel = "OCR ready"
    ),
    InputAttachment(
        id = "briefing_pdf",
        displayName = "briefing.pdf",
        type = InputAttachmentType.Pdf,
        sizeLabel = "840 KB",
        statusLabel = "Parsed"
    ),
    InputAttachment(
        id = "expense_breakdown",
        displayName = "expense_breakdown.xlsx",
        type = InputAttachmentType.Sheet,
        sizeLabel = "128 KB",
        statusLabel = "Ready"
    )
)
