package com.universal.messenger.model

import androidx.compose.ui.graphics.Color

/** Local attachment categories staged by the mobile composer before gateway upload support. */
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
    val statusLabel: String = "Selected locally",
    val contentUri: String? = null,
    val mimeType: String? = null
)

data class InputCommandChip(
    val id: String,
    val label: String,
    val prompt: String,
    val description: String = "",
    val slashName: String? = null,
    val args: List<CommandArgSpec> = emptyList(),
    val category: String = "General",
    val aliases: List<String> = emptyList(),
    val surface: String = "execute",
    val risk: String = "normal"
)

data class CommandCompletionUi(
    val text: String,
    val display: String,
    val description: String = ""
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
