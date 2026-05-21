package com.universal.messenger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.model.SduiWidgetType
import com.universal.messenger.ui.google.CalendarEventCard
import com.universal.messenger.ui.google.GmailListCard
import com.universal.messenger.ui.google.GoogleApprovalCard
import kotlinx.serialization.json.*

// Styling constants for the Ultra-Minimalist Slate & Monochrome design
val SlateBackground = Color(0xFF0B0C0E)
val SlateBorder = Color(0xFF1F242C)
val SlateTextPrimary = Color(0xFFFFFFFF)
val SlateTextSecondary = Color(0xFF8E95A5)
val AccentSuccess = Color(0xFF10B981)

@Composable
fun GenerativeUiRenderer(
    schema: JsonObject,
    onActionClick: (action: String, payload: Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val dispatch = schema.toSduiDispatch()

    when (dispatch.widgetType) {
        SduiWidgetType.Card -> RenderCard(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.Text -> RenderText(dispatch.payload, modifier)
        SduiWidgetType.Row -> RenderRow(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.Column -> RenderColumn(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.Button -> RenderButton(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.FlightOption -> RenderFlightOption(dispatch.payload, modifier)
        SduiWidgetType.StatusBanner -> RenderStatusBanner(dispatch.payload, modifier)
        SduiWidgetType.IntegrationBadge -> RenderIntegrationBadge(dispatch.payload, modifier)
        SduiWidgetType.MapItinerary -> RenderMapItinerary(dispatch.payload, modifier)
        SduiWidgetType.GmailList -> GmailListCard(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.CalendarEvent -> CalendarEventCard(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.GoogleActionApproval -> GoogleApprovalCard(dispatch.payload, onActionClick, modifier)
        SduiWidgetType.FileOcrCard -> RenderFileOcrCard(dispatch.payload, modifier)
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
    val rawType = this["type"]?.jsonPrimitive?.contentOrNull
    val payload = this["payload"] as? JsonObject ?: this
    return SduiDispatch(
        rawType = rawType,
        widgetType = SduiWidgetType.fromWireName(rawType),
        payload = payload
    )
}

@Composable
private fun RenderUnknownWidget(
    type: String?,
    schema: JsonObject,
    modifier: Modifier = Modifier
) {
    val knownKeys = schema.keys.sorted().joinToString(", ")

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SlateBackground),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "UNSUPPORTED WIDGET",
                color = SlateTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = 1.5.sp
            )
            Text(
                text = type?.let { "Type: $it" } ?: "Missing widget type",
                color = SlateTextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (knownKeys.isNotBlank()) {
                Text(
                    text = "Fields: $knownKeys",
                    color = SlateTextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.SansSerif,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun RenderCard(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = schema["title"]?.jsonPrimitive?.content ?: ""
    val children = schema["children"]?.jsonArray ?: JsonArray(emptyList())

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = SlateBackground
        ),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            if (title.isNotEmpty()) {
                Text(
                    text = title.uppercase(),
                    color = SlateTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
            
            children.forEach { child ->
                if (child is JsonObject) {
                    GenerativeUiRenderer(
                        schema = child,
                        onActionClick = onActionClick,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderText(schema: JsonObject, modifier: Modifier = Modifier) {
    val text = schema["text"]?.jsonPrimitive?.content ?: ""
    val style = schema["style"]?.jsonPrimitive?.content ?: "body"

    Text(
        text = text,
        color = if (style == "header") SlateTextPrimary else SlateTextSecondary,
        fontSize = if (style == "header") 16.sp else 14.sp,
        fontWeight = if (style == "header") FontWeight.SemiBold else FontWeight.Normal,
        fontFamily = FontFamily.SansSerif,
        modifier = modifier
    )
}

@Composable
private fun RenderRow(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val children = schema["children"]?.jsonArray ?: JsonArray(emptyList())

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        children.forEach { child ->
            if (child is JsonObject) {
                GenerativeUiRenderer(
                    schema = child,
                    onActionClick = onActionClick,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun RenderColumn(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val children = schema["children"]?.jsonArray ?: JsonArray(emptyList())

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        children.forEach { child ->
            if (child is JsonObject) {
                GenerativeUiRenderer(
                    schema = child,
                    onActionClick = onActionClick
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
    val label = schema["label"]?.jsonPrimitive?.content ?: ""
    val action = schema["action"]?.jsonPrimitive?.content ?: ""
    val payloadObj = schema["payload"]?.jsonObject ?: JsonObject(emptyMap())
    
    val payload = payloadObj.entries.associate {
        it.key to it.value.jsonPrimitive.content
    }

    OutlinedButton(
        onClick = { onActionClick(action, payload) },
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = SlateTextPrimary
        ),
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.SansSerif
        )
    }
}

@Composable
private fun RenderFlightOption(schema: JsonObject, modifier: Modifier = Modifier) {
    val airline = schema["airline"]?.jsonPrimitive?.content ?: ""
    val price = schema["price"]?.jsonPrimitive?.content ?: ""
    val duration = schema["duration"]?.jsonPrimitive?.content ?: ""
    val departure = schema["departure"]?.jsonPrimitive?.content ?: ""
    val arrival = schema["arrival"]?.jsonPrimitive?.content ?: ""

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = Color.Black
        ),
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(airline, color = SlateTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("$departure → $arrival", color = SlateTextSecondary, fontSize = 12.sp)
                Text(duration, color = SlateTextSecondary, fontSize = 11.sp)
            }
            Text(price, color = SlateTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun RenderStatusBanner(schema: JsonObject, modifier: Modifier = Modifier) {
    val title = schema["title"]?.jsonPrimitive?.content ?: ""
    val subtitle = schema["subtitle"]?.jsonPrimitive?.content ?: ""

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = Color.Black
        ),
        border = BorderStroke(1.dp, AccentSuccess),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, color = AccentSuccess, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, color = SlateTextPrimary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun RenderIntegrationBadge(schema: JsonObject, modifier: Modifier = Modifier) {
    val integrations = schema["integrations"]?.jsonArray ?: JsonArray(emptyList())

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        integrations.forEach { item ->
            if (item is JsonObject) {
                val name = item["name"]?.jsonPrimitive?.content ?: ""
                val status = item["status"]?.jsonPrimitive?.content ?: ""

                AssistChip(
                    onClick = {},
                    label = { Text(name, fontSize = 10.sp, color = SlateTextPrimary) },
                    border = AssistChipDefaults.assistChipBorder(borderColor = SlateBorder, borderWidth = 1.dp),
                    colors = AssistChipDefaults.assistChipColors(containerColor = SlateBackground),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.height(28.dp)
                )
            }
        }
    }
}

@Composable
private fun RenderMapItinerary(schema: JsonObject, modifier: Modifier = Modifier) {
    val origin = schema["origin"]?.jsonPrimitive?.content ?: "JFK"
    val destination = schema["destination"]?.jsonPrimitive?.content ?: "LAX"
    val duration = schema["duration"]?.jsonPrimitive?.content ?: "6h 15m"

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = SlateBackground
        ),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "FLIGHT ROUTE MAP",
                color = SlateTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            ) {
                // Draw the path using Canvas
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

                    // Dotted curve path
                    drawPath(
                        path = path,
                        color = SlateTextSecondary,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(10f, 10f),
                                0f
                            )
                        )
                    )

                    // Draw circular nodes
                    // Glowing ring (semi-transparent)
                    drawCircle(
                        color = AccentSuccess.copy(alpha = 0.3f),
                        radius = 12.dp.toPx(),
                        center = Offset(startX, startY)
                    )
                    // Inner circle
                    drawCircle(
                        color = AccentSuccess,
                        radius = 6.dp.toPx(),
                        center = Offset(startX, startY)
                    )

                    // Destination glowing ring
                    drawCircle(
                        color = SlateTextPrimary.copy(alpha = 0.3f),
                        radius = 12.dp.toPx(),
                        center = Offset(endX, endY)
                    )
                    // Inner circle
                    drawCircle(
                        color = SlateTextPrimary,
                        radius = 6.dp.toPx(),
                        center = Offset(endX, endY)
                    )
                }

                // Overlay Labels
                // JFK Label
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = origin,
                        color = SlateTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    )
                    Text(
                        text = "ORIGIN",
                        color = SlateTextSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.SansSerif
                    )
                }

                // LAX Label
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = destination,
                        color = SlateTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    )
                    Text(
                        text = "DEST",
                        color = SlateTextSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.SansSerif
                    )
                }

                // Flight Duration Badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                ) {
                    Surface(
                        color = Color.Black,
                        border = BorderStroke(1.dp, SlateBorder),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(AccentSuccess, shape = RoundedCornerShape(3.dp))
                            )
                            Text(
                                text = "DIRECT • $duration",
                                color = SlateTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderGmailList(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val emails = schema["emails"]?.jsonArray ?: JsonArray(emptyList())

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = SlateBackground
        ),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "WORKSPACE EMAILS",
                color = SlateTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            emails.forEachIndexed { index, emailItem ->
                if (emailItem is JsonObject) {
                    val sender = emailItem["sender"]?.jsonPrimitive?.content ?: ""
                    val avatar = emailItem["avatar"]?.jsonPrimitive?.content ?: ""
                    val avatarColorHex = emailItem["avatarColor"]?.jsonPrimitive?.content ?: "#FFFFFF"
                    val subject = emailItem["subject"]?.jsonPrimitive?.content ?: ""
                    val snippet = emailItem["snippet"]?.jsonPrimitive?.content ?: ""
                    val date = emailItem["date"]?.jsonPrimitive?.content ?: ""

                    val avatarColor = try {
                        Color(android.graphics.Color.parseColor(avatarColorHex))
                    } catch (e: Exception) {
                        Color.Gray
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Avatar circle
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(avatarColor, shape = RoundedCornerShape(18.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = avatar,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.SansSerif
                                )
                            }

                            // Email Details
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sender,
                                        color = SlateTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.SansSerif
                                    )
                                    Text(
                                        text = date,
                                        color = SlateTextSecondary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.SansSerif
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = subject,
                                    color = SlateTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.SansSerif
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = snippet,
                                    color = SlateTextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 2
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                
                                // Action Button
                                OutlinedButton(
                                    onClick = {
                                        onActionClick(
                                            "summarize_email",
                                            mapOf("sender" to sender, "subject" to subject)
                                        )
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = SlateTextPrimary
                                    ),
                                    border = BorderStroke(1.dp, SlateBorder),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text(
                                        text = "Summarize Email",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.SansSerif
                                    )
                                }
                            }
                        }
                        if (index < emails.size - 1) {
                            Divider(
                                color = SlateBorder,
                                thickness = 1.dp,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                    }
                }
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
    val total = schema["total"]?.jsonPrimitive?.content ?: "$1,240"
    val categories = schema["categories"]?.jsonArray ?: JsonArray(emptyList())

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = SlateBackground
        ),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "BUDGET EXPENSE VISUALIZER",
                    color = SlateTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 1.5.sp
                )
                
                Text(
                    text = "TOTAL: $total",
                    color = AccentSuccess,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))

            // Custom Canvas to draw progress bars
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val barHeight = 8.dp.toPx()
                    val spacing = 40.dp.toPx()
                    val startY = 16.dp.toPx()

                    categories.forEachIndexed { index, catItem ->
                        if (catItem is JsonObject) {
                            val ratio = catItem["ratio"]?.jsonPrimitive?.float ?: 0f
                            val colorHex = catItem["color"]?.jsonPrimitive?.content ?: "#FFFFFF"
                            val color = try {
                                Color(android.graphics.Color.parseColor(colorHex))
                            } catch (e: Exception) {
                                Color.Gray
                            }

                            val y = startY + index * spacing

                            // Track
                            drawRoundRect(
                                color = SlateBorder,
                                topLeft = Offset(0f, y),
                                size = Size(w, barHeight),
                                cornerRadius = CornerRadius(4.dp.toPx())
                            )

                            // Progress
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(0f, y),
                                size = Size(w * ratio, barHeight),
                                cornerRadius = CornerRadius(4.dp.toPx())
                            )
                        }
                    }
                }

                // Overlay Category text labels perfectly matching the Y-offsets of the bars
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    categories.forEach { catItem ->
                        if (catItem is JsonObject) {
                            val name = catItem["name"]?.jsonPrimitive?.content ?: ""
                            val amount = catItem["amount"]?.jsonPrimitive?.content ?: ""

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = name,
                                    color = SlateTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.SansSerif
                                )
                                Text(
                                    text = amount,
                                    color = SlateTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.SansSerif
                                )
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Export PDF Receipt button
            OutlinedButton(
                onClick = {
                    onActionClick(
                        "export_pdf_receipt",
                        mapOf("total" to total)
                    )
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = SlateTextPrimary
                ),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Export PDF Receipt",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                )
            }
        }
    }
}

@Composable
private fun RenderCalendarEvent(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = schema["title"]?.jsonPrimitive?.content ?: "Calendar event"
    val timeRange = schema["timeRange"]?.jsonPrimitive?.content ?: "Time pending"
    val location = schema["location"]?.jsonPrimitive?.contentOrNull
    val action = schema["action"] as? JsonObject
    val actionId = action?.get("id")?.jsonPrimitive?.contentOrNull
    val actionLabel = action?.get("label")?.jsonPrimitive?.contentOrNull ?: "Open Calendar"

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SlateBackground),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "CALENDAR HOLD",
                color = SlateTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = 1.5.sp
            )
            Text(
                text = title,
                color = SlateTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                text = listOfNotNull(timeRange, location).joinToString(" • "),
                color = SlateTextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (actionId != null) {
                OutlinedButton(
                    onClick = { onActionClick(actionId, mapOf("title" to title, "timeRange" to timeRange)) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SlateTextPrimary),
                    border = BorderStroke(1.dp, SlateBorder),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderFileOcrCard(schema: JsonObject, modifier: Modifier = Modifier) {
    val fileName = schema["fileName"]?.jsonPrimitive?.content ?: "attachment"
    val fileType = schema["fileType"]?.jsonPrimitive?.content ?: "file"
    val summary = schema["summary"]?.jsonPrimitive?.content ?: "OCR summary pending."
    val extractedFields = schema["extractedFields"] as? JsonObject ?: JsonObject(emptyMap())

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SlateBackground),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "FILES / OCR",
                color = SlateTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = 1.5.sp
            )
            Text(
                text = fileName,
                color = SlateTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                text = fileType,
                color = SlateTextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                text = summary,
                color = SlateTextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(top = 10.dp)
            )
            extractedFields.forEach { (label, value) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label.uppercase(),
                        color = SlateTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.SansSerif
                    )
                    Text(
                        text = value.jsonPrimitive.contentOrNull ?: "—",
                        color = SlateTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    )
                }
            }
        }
    }
}
