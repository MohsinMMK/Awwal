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
    val prompt: String
)

val HermesCommandChips = listOf(
    InputCommandChip(
        id = "email",
        label = "Email",
        prompt = "Summarize latest email receipts and draft a reply."
    ),
    InputCommandChip(
        id = "calendar",
        label = "Calendar",
        prompt = "Check my calendar and find the best travel window."
    ),
    InputCommandChip(
        id = "ocr",
        label = "OCR",
        prompt = "Extract key details from this attachment with OCR."
    ),
    InputCommandChip(
        id = "expense_files",
        label = "Expense/Files",
        prompt = "Review attached files and categorize expenses."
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
