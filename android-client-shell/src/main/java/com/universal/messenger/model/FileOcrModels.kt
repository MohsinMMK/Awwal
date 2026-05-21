package com.universal.messenger.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** Mock-only Files/OCR data used by Compose previews and SDUI cards. No upload, storage, OCR service, or permissions. */
enum class MockOcrFileKind(val label: String) {
    ReceiptImage("Receipt image"),
    ItineraryPdf("Itinerary PDF"),
    ExpenseSheet("Expense sheet")
}

data class MockOcrFile(
    val attachment: InputAttachment,
    val kind: MockOcrFileKind,
    val detail: String
)

data class OcrActivityStep(
    val state: String,
    val activity: String,
    val thought: String,
    val connector: String = "mock_vision"
) {
    fun toThoughtFramePayload(): ThoughtFramePayload = ThoughtFramePayload(
        state = state,
        activity = activity,
        thought = thought,
        connector = connector
    )
}

data class ExtractedOcrSummary(
    val fileName: String,
    val fileType: String,
    val summary: String,
    val confidenceLabel: String,
    val extractedFields: Map<String, String>,
    val nextActionLabel: String = "Add to expense draft"
) {
    fun toSduiPayload(): JsonObject = buildJsonObject {
        put("fileName", JsonPrimitive(fileName))
        put("fileType", JsonPrimitive(fileType))
        put("summary", JsonPrimitive(summary))
        put("confidenceLabel", JsonPrimitive(confidenceLabel))
        put("nextActionLabel", JsonPrimitive(nextActionLabel))
        put("extractedFields", buildJsonObject {
            extractedFields.forEach { (key, value) -> put(key, JsonPrimitive(value)) }
        })
    }
}

val HermesMockOcrFiles = listOf(
    MockOcrFile(
        attachment = HermesMockAttachments[0],
        kind = MockOcrFileKind.ReceiptImage,
        detail = "Cafe receipt • totals and tax visible"
    ),
    MockOcrFile(
        attachment = HermesMockAttachments[1],
        kind = MockOcrFileKind.ItineraryPdf,
        detail = "LAX itinerary • dates, gates, confirmation"
    ),
    MockOcrFile(
        attachment = HermesMockAttachments[2],
        kind = MockOcrFileKind.ExpenseSheet,
        detail = "Expense sheet • category totals"
    )
)

val HermesMockOcrActivitySteps = listOf(
    OcrActivityStep(
        state = "RUNNING",
        activity = "Reading receipt_snapshot.jpg",
        thought = "Mock vision parser detects merchant block, tax line, and total amount."
    ),
    OcrActivityStep(
        state = "RUNNING",
        activity = "Cross-checking itinerary_lax.pdf",
        thought = "Mock parser links flight window to trip expense context."
    ),
    OcrActivityStep(
        state = "SUCCESS",
        activity = "Extracted expense summary",
        thought = "Mock-only OCR summary ready. No file uploaded or stored."
    )
)

val HermesMockOcrThoughts: List<ThoughtFramePayload> = HermesMockOcrActivitySteps.map { it.toThoughtFramePayload() }

val HermesReceiptOcrSummary = ExtractedOcrSummary(
    fileName = "receipt_snapshot.jpg",
    fileType = "Receipt image",
    summary = "Detected lunch receipt from Blue Bottle Coffee with travel-meal category, tax, and reimbursable total.",
    confidenceLabel = "Mock confidence 94%",
    extractedFields = mapOf(
        "Merchant" to "Blue Bottle Coffee",
        "Date" to "May 21",
        "Category" to "Travel meal",
        "Subtotal" to "\$28.40",
        "Tax" to "\$2.63",
        "Total" to "\$31.03"
    )
)

val HermesMockOcrSummaryPayload: JsonObject = buildJsonObject {
    put("type", JsonPrimitive("file_ocr_card"))
    put("id", JsonPrimitive("mock_receipt_ocr"))
    put("payload", HermesReceiptOcrSummary.toSduiPayload())
    put("metadata", buildJsonObject {
        put("boundary", JsonPrimitive("mock_only_no_upload_no_ocr_service"))
    })
}
