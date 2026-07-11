package com.universal.messenger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.SduiWidgetType
import com.universal.messenger.BuildConfig
import com.universal.messenger.model.ExtractedOcrSummary
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesDocumentCard
import com.universal.messenger.ui.theme.HermesSurfaceCard
import com.universal.messenger.ui.files.FileOcrSummaryCard
import com.universal.messenger.ui.google.CalendarEventCard
import com.universal.messenger.ui.google.GmailListCard
import com.universal.messenger.ui.google.GoogleApprovalCard
import kotlinx.serialization.json.*

private const val MAX_SDUI_DEPTH = 4
private const val MAX_SDUI_CHILDREN = 20

val SlateBackground: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.background

val SlateBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.outlineVariant

val SlateTextPrimary: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onSurface

val SlateTextSecondary: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onSurfaceVariant

val AccentSuccess: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalHermesTokens.current.semantic.success

@Composable
fun GenerativeUiRenderer(
    schema: JsonObject,
    onActionClick: (action: String, payload: Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    RenderSduiNode(schema, onActionClick, modifier, depth = 0)
}

@Composable
private fun RenderSduiNode(
    schema: JsonObject,
    onActionClick: (action: String, payload: Map<String, String>) -> Unit,
    modifier: Modifier,
    depth: Int
) {
    if (depth > MAX_SDUI_DEPTH) {
        RenderUnknownWidget(
            type = "Nested content limit reached",
            schema = JsonObject(emptyMap()),
            modifier = modifier
        )
        return
    }
    val dispatch = schema.toSduiDispatch()

    when (dispatch.widgetType) {
        SduiWidgetType.Card -> RenderCard(dispatch.payload, onActionClick, modifier, depth)
        SduiWidgetType.Text -> RenderText(dispatch.payload, modifier)
        SduiWidgetType.Row -> RenderRow(dispatch.payload, onActionClick, modifier, depth)
        SduiWidgetType.Column -> RenderColumn(dispatch.payload, onActionClick, modifier, depth)
        SduiWidgetType.Button -> RenderButton(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.FlightOption -> RenderFlightOption(dispatch.payload, modifier)
        SduiWidgetType.StatusBanner -> RenderStatusBanner(dispatch.payload, modifier)
        SduiWidgetType.IntegrationBadge -> RenderIntegrationBadge(dispatch.payload, modifier)
        SduiWidgetType.MapItinerary -> RenderMapItinerary(dispatch.payload, modifier)
        SduiWidgetType.GmailList -> if (BuildConfig.DEBUG) {
            GmailListCard(dispatch.payload, onActionClick, modifier)
        } else {
            RenderUnknownWidget("Integration preview unavailable", schema, modifier)
        }
        SduiWidgetType.CalendarEvent -> if (BuildConfig.DEBUG) {
            CalendarEventCard(dispatch.payload, onActionClick, modifier)
        } else {
            RenderUnknownWidget("Integration preview unavailable", schema, modifier)
        }
        SduiWidgetType.GoogleActionApproval -> if (BuildConfig.DEBUG) {
            GoogleApprovalCard(dispatch.payload, onActionClick, modifier)
        } else {
            RenderUnknownWidget("Integration approval unavailable", schema, modifier)
        }
        SduiWidgetType.FileOcrCard -> if (BuildConfig.DEBUG) {
            RenderFileOcrCard(dispatch.payload, modifier)
        } else {
            RenderUnknownWidget("Attachment analysis unavailable", schema, modifier)
        }
        SduiWidgetType.ExpenseChart -> RenderExpenseChart(dispatch.payload, onActionClick, modifier)
        null -> RenderUnknownWidget(dispatch.rawType, schema, modifier)
    }
}

private data class SduiDispatch(
    val rawType: String?,
    val widgetType: SduiWidgetType?,
    val payload: JsonObject
)

private fun JsonObject.toSduiDispatch(): SduiDispatch {
    val rawType = (this["type"] as? JsonPrimitive)?.contentOrNull
    val payload = this["payload"] as? JsonObject ?: this
    return SduiDispatch(
        rawType = rawType,
        widgetType = SduiWidgetType.fromWireName(rawType),
        payload = payload
    )
}

private fun JsonObject.safeString(key: String, maxLength: Int = 500): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().take(maxLength)

private fun JsonObject.safeArray(key: String): JsonArray =
    this[key] as? JsonArray ?: JsonArray(emptyList())

@Composable
private fun RenderUnknownWidget(
    type: String?,
    schema: JsonObject,
    modifier: Modifier = Modifier
) {
    val knownKeys = schema.keys.sorted().joinToString(", ")
    HermesDocumentCard(
        modifier = modifier.padding(vertical = 8.dp),
        borderColor = LocalHermesTokens.current.borders.subtle
    ) {
        HermesSectionHeader(
            eyebrow = "Unsupported widget",
            title = type?.let { "Type: $it" } ?: "Missing widget type",
            subtitle = if (knownKeys.isNotBlank()) "Fields: $knownKeys" else "This payload is not recognized by the current client."
        )
    }
}

@Composable
private fun RenderCard(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier,
    depth: Int
) {
    val title = schema["title"]?.jsonPrimitive?.contentOrNull.orEmpty().take(160)
    val children = (schema["children"] as? JsonArray).orEmpty().take(MAX_SDUI_CHILDREN)

    HermesDocumentCard(
        modifier = modifier.padding(vertical = 8.dp),
        borderColor = LocalHermesTokens.current.borders.default
    ) {
        if (title.isNotEmpty()) {
            HermesSectionHeader(
                eyebrow = "GenUI card",
                title = title,
                subtitle = "Nested widget tree"
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(12.dp))
        }
        children.forEach { child ->
            if (child is JsonObject) {
                RenderSduiNode(
                    schema = child,
                    onActionClick = onActionClick,
                    modifier = Modifier.padding(bottom = 8.dp),
                    depth = depth + 1
                )
            }
        }
    }
}

@Composable
private fun RenderText(schema: JsonObject, modifier: Modifier = Modifier) {
    val text = schema.safeString("text", maxLength = 4_000)
    val style = schema.safeString("style", maxLength = 32).ifBlank { "body" }

    Text(
        text = text,
        color = if (style == "header") MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        style = if (style == "header") MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
        fontWeight = if (style == "header") FontWeight.SemiBold else FontWeight.Normal,
        modifier = modifier
    )
}

@Composable
private fun RenderRow(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier,
    depth: Int
) {
    val children = (schema["children"] as? JsonArray).orEmpty().take(MAX_SDUI_CHILDREN)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        children.forEach { child ->
            if (child is JsonObject) {
                RenderSduiNode(
                    schema = child,
                    onActionClick = onActionClick,
                    modifier = Modifier.weight(1f),
                    depth = depth + 1
                )
            }
        }
    }
}

@Composable
private fun RenderColumn(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier,
    depth: Int
) {
    val children = (schema["children"] as? JsonArray).orEmpty().take(MAX_SDUI_CHILDREN)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        children.forEach { child ->
            if (child is JsonObject) {
                RenderSduiNode(
                    schema = child,
                    onActionClick = onActionClick,
                    modifier = Modifier,
                    depth = depth + 1
                )
            }
        }
    }
}

@Composable
private fun RenderButton(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val label = schema.safeString("label", maxLength = 120)
    val action = schema.safeString("action", maxLength = 120)
    val payloadObj = schema["payload"] as? JsonObject ?: JsonObject(emptyMap())
    
    val payload = payloadObj.entries.mapNotNull { (key, value) ->
        (value as? JsonPrimitive)?.contentOrNull?.take(500)?.let { key.take(120) to it }
    }.toMap()

    OutlinedButton(
        onClick = { onActionClick(action, payload) },
        enabled = label.isNotBlank() && action.isNotBlank(),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun RenderFlightOption(schema: JsonObject, modifier: Modifier = Modifier) {
    val airline = schema.safeString("airline", 120)
    val price = schema.safeString("price", 80)
    val duration = schema.safeString("duration", 80)
    val departure = schema.safeString("departure", 80)
    val arrival = schema.safeString("arrival", 80)

    HermesDocumentCard(
        modifier = modifier,
        borderColor = LocalHermesTokens.current.borders.default
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    airline,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text("$departure → $arrival", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(duration, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
            HermesStatusPill(text = price.ifBlank { "Price unavailable" }, accent = AccentSuccess)
        }
    }
}

@Composable
private fun RenderStatusBanner(schema: JsonObject, modifier: Modifier = Modifier) {
    val title = schema.safeString("title", 120)
    val subtitle = schema.safeString("subtitle", 500)

    HermesDocumentCard(
        modifier = modifier,
        borderColor = AccentSuccess
    ) {
        HermesStatusPill(text = title.ifBlank { "Status" }, accent = AccentSuccess)
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
private fun RenderIntegrationBadge(schema: JsonObject, modifier: Modifier = Modifier) {
    val integrations = schema.safeArray("integrations").take(12)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        integrations.forEach { item ->
            if (item is JsonObject) {
                val name = item.safeString("name", 80)
                val status = item.safeString("status", 80)
                HermesStatusPill(
                    text = if (status.isBlank()) name else "$name • $status",
                    accent = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RenderMapItinerary(schema: JsonObject, modifier: Modifier = Modifier) {
    val origin = schema.safeString("origin", 80).ifBlank { "Origin unavailable" }
    val destination = schema.safeString("destination", 80).ifBlank { "Destination unavailable" }
    val duration = schema.safeString("duration", 80).ifBlank { "Duration unavailable" }
    val routeColor = MaterialTheme.colorScheme.onSurfaceVariant
    val destinationColor = MaterialTheme.colorScheme.onSurface
    val successColor = MaterialTheme.colorScheme.tertiary

    HermesDocumentCard(
        modifier = modifier.padding(vertical = 8.dp),
        borderColor = LocalHermesTokens.current.borders.default
    ) {
        HermesSectionHeader(
            eyebrow = "Route map",
            title = "Flight itinerary",
            subtitle = "$origin → $destination"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                val startX = 40.dp.toPx()
                val startY = h - 40.dp.toPx()
                val endX = w - 40.dp.toPx()
                val endY = h - 40.dp.toPx()

                val controlX = w / 2
                val controlY = 20.dp.toPx()

                val path = Path().apply {
                    moveTo(startX, startY)
                    quadraticTo(controlX, controlY, endX, endY)
                }

                drawPath(
                    path = path,
                    color = routeColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(10f, 10f),
                            0f
                        )
                    )
                )

                drawCircle(
                    color = successColor.copy(alpha = 0.18f),
                    radius = 10.dp.toPx(),
                    center = Offset(startX, startY)
                )
                drawCircle(
                    color = successColor,
                    radius = 6.dp.toPx(),
                    center = Offset(startX, startY)
                )

                drawCircle(
                    color = destinationColor.copy(alpha = 0.18f),
                    radius = 10.dp.toPx(),
                    center = Offset(endX, endY)
                )
                drawCircle(
                    color = destinationColor,
                    radius = 6.dp.toPx(),
                    center = Offset(endX, endY)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = origin,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Origin",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = destination,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Destination",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
            ) {
                HermesStatusPill(text = "Direct • $duration", accent = AccentSuccess)
            }
        }
    }
}

@Composable
private fun RenderExpenseChart(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val total = schema.safeString("total", 80).ifBlank { "Total unavailable" }
    val categories = schema.safeArray("categories").take(20)
    HermesDocumentCard(
        modifier = modifier.padding(vertical = 8.dp),
        borderColor = LocalHermesTokens.current.borders.default
    ) {
        HermesSectionHeader(
            eyebrow = "Budget tracker",
            title = "Expense visualizer",
            subtitle = "Category totals and budget fit"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Total",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
            HermesStatusPill(text = total, accent = AccentSuccess)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
        ) {
            categories.forEachIndexed { index, catItem ->
                if (catItem is JsonObject) {
                    val name = catItem.safeString("name", 100)
                    val amount = catItem.safeString("amount", 80)
                    val ratio = (catItem["ratio"] as? JsonPrimitive)?.floatOrNull ?: 0f
                    val color = when (index % 3) {
                        0 -> MaterialTheme.colorScheme.primary
                        1 -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.tertiary
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = name,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = amount,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { ratio.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = color,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = {
                onActionClick(
                    "export_pdf_receipt",
                    mapOf("total" to total)
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Export PDF receipt",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun RenderFileOcrCard(schema: JsonObject, modifier: Modifier = Modifier) {
    val extractedFields = (schema["extractedFields"] as? JsonObject)
        ?.mapValues { (_, value) -> (value as? JsonPrimitive)?.contentOrNull ?: "—" }
        .orEmpty()

    FileOcrSummaryCard(
        summary = ExtractedOcrSummary(
            fileName = schema.safeString("fileName", 160).ifBlank { "attachment" },
            fileType = schema.safeString("fileType", 80).ifBlank { "file" },
            summary = schema.safeString("summary", 2_000).ifBlank { "No summary provided." },
            confidenceLabel = schema.safeString("confidenceLabel", 80).ifBlank { "Confidence not provided" },
            extractedFields = extractedFields,
            nextActionLabel = schema.safeString("nextActionLabel", 120).ifBlank { "Review extraction" }
        ),
        modifier = modifier.padding(vertical = 8.dp)
    )
}
