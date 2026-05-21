package com.universal.messenger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val type = schema["type"]?.jsonPrimitive?.content ?: "empty"
    
    when (type) {
        "card" -> RenderCard(schema, onActionClick, modifier)
        "text" -> RenderText(schema, modifier)
        "row" -> RenderRow(schema, onActionClick, modifier)
        "column" -> RenderColumn(schema, onActionClick, modifier)
        "button" -> RenderButton(schema, onActionClick, modifier)
        "flight_option" -> RenderFlightOption(schema, modifier)
        "status_banner" -> RenderStatusBanner(schema, modifier)
        "integration_badge" -> RenderIntegrationBadge(schema, modifier)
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
