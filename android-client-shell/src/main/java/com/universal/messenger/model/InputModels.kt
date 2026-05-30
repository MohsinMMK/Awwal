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

data class InputAttachment(
    val id: String,
    val displayName: String,
    val type: InputAttachmentType,
    val sizeLabel: String,
    val statusLabel: String = "Ready"
)

data class InputCommandChip(
    val id: String,
    val label: String,
    val prompt: String,
    val description: String = "",
    val slashName: String? = null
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
        id = "email",
        label = "Email",
        prompt = "Summarize latest email receipts and draft a reply.",
        description = "Summarize workspace email",
        slashName = "email"
    ),
    InputCommandChip(
        id = "calendar",
        label = "Calendar",
        prompt = "Check my calendar and find the best travel window.",
        description = "Check calendar availability",
        slashName = "calendar"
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
        id = "itinerary_lax",
        displayName = "itinerary_lax.pdf",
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
