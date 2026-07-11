package com.universal.messenger.ui.google

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.toColorInt
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.model.CalendarConflictCard
import com.universal.messenger.model.CalendarEventCard
import com.universal.messenger.model.GmailListCard
import com.universal.messenger.model.GmailMessageCard
import com.universal.messenger.model.GoogleApprovalCard
import com.universal.messenger.model.GoogleMockAction
import com.universal.messenger.ui.AccentSuccess
import com.universal.messenger.ui.SlateBackground
import com.universal.messenger.ui.SlateBorder
import com.universal.messenger.ui.SlateTextPrimary
import com.universal.messenger.ui.SlateTextSecondary
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesSurfaceCard
import kotlinx.serialization.json.JsonObject

@Composable
fun GmailListCard(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    GmailListCard(card = schema.toGmailListCard(), onActionClick = onActionClick, modifier = modifier)
}

@Composable
fun GmailListCard(
    card: GmailListCard,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmation by remember { mutableStateOf<String?>(null) }

    GoogleWorkspaceSurface(modifier = modifier) {
        SectionHeader(title = card.title.uppercase(), subtitle = card.subtitle)
        card.messages.forEachIndexed { index, message ->
            GmailMessageRow(
                message = message,
                onAction = { action ->
                    confirmation = action.confirmation
                    onActionClick(action.id, action.payload.withSimulation(message.sender, message.subject))
                }
            )
            if (index < card.messages.lastIndex) {
                HorizontalDivider(color = SlateBorder, thickness = 1.dp, modifier = Modifier.padding(vertical = 12.dp))
            }
        }
        confirmation?.let { MockConfirmation(text = it) }
        MockBoundaryLabel(text = "Gmail mock card — no OAuth scope, send, archive, or label mutation.")
    }
}

@Composable
fun CalendarEventCard(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    CalendarEventCard(card = schema.toCalendarEventCard(), onActionClick = onActionClick, modifier = modifier)
}

@Composable
fun CalendarEventCard(
    card: CalendarEventCard,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmation by remember { mutableStateOf<String?>(null) }

    GoogleWorkspaceSurface(modifier = modifier) {
        SectionHeader(title = "CALENDAR ${card.status.uppercase()}", subtitle = "Mock availability check")
        Text(
            text = card.title,
            color = SlateTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(
            text = listOfNotNull(card.timeRange, card.location).joinToString(" • "),
            color = SlateTextSecondary,
            fontSize = 12.sp,
            fontFamily = FontFamily.SansSerif,
            modifier = Modifier.padding(top = 4.dp)
        )
        card.conflicts.forEach { ConflictRow(conflict = it) }
        card.action?.let { action ->
            OutlinedButton(
                onClick = {
                    confirmation = action.confirmation
                    onActionClick(action.id, action.payload.withCalendar(card.title, card.timeRange))
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SlateTextPrimary),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                Text(text = action.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif)
            }
        }
        confirmation?.let { MockConfirmation(text = it) }
        MockBoundaryLabel(text = "Calendar mock card — no event insert, RSVP, or calendar write.")
    }
}

@Composable
fun GoogleApprovalCard(
    schema: JsonObject,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    GoogleApprovalCard(card = schema.toGoogleApprovalCard(), onActionClick = onActionClick, modifier = modifier)
}

@Composable
fun GoogleApprovalCard(
    card: GoogleApprovalCard,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmation by remember { mutableStateOf<String?>(null) }

    GoogleWorkspaceSurface(modifier = modifier) {
        SectionHeader(title = "ACTION APPROVAL", subtitle = "Simulated Workspace action")
        Text(
            text = card.title,
            color = SlateTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(
            text = card.description,
            color = SlateTextSecondary,
            fontSize = 12.sp,
            fontFamily = FontFamily.SansSerif,
            modifier = Modifier.padding(top = 6.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ApprovalButton(card.rejectAction, onActionClick, Modifier.weight(1f)) { confirmation = it }
            ApprovalButton(card.approveAction, onActionClick, Modifier.weight(1f)) { confirmation = it }
        }
        confirmation?.let { MockConfirmation(text = it) }
        MockBoundaryLabel(text = card.disclaimer)
    }
}

@Composable
private fun GmailMessageRow(
    message: GmailMessageCard,
    onAction: (GoogleMockAction) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(message.avatarColor.toColor(), shape = RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = message.avatar, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = message.sender, color = SlateTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(text = message.date, color = SlateTextSecondary, fontSize = 11.sp)
            }
            Text(text = message.subject, color = SlateTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp))
            Text(text = message.snippet, color = SlateTextSecondary, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
            if (message.labels.isNotEmpty()) {
                Text(text = message.labels.joinToString(" • "), color = AccentSuccess, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            }
            OutlinedButton(
                onClick = { onAction(message.action) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SlateTextPrimary),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(28.dp)
                    .padding(top = 4.dp)
            ) {
                Text(text = message.action.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ConflictRow(conflict: CalendarConflictCard) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(Color(0xFF151922), RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Text(text = conflict.severity.uppercase(), color = Color(0xFFF59E0B), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Text(text = conflict.title, color = SlateTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(text = conflict.timeRange, color = SlateTextSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        Text(text = conflict.detail, color = SlateTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun ApprovalButton(
    action: GoogleMockAction,
    onActionClick: (String, Map<String, String>) -> Unit,
    modifier: Modifier,
    onConfirmation: (String) -> Unit
) {
    OutlinedButton(
        onClick = {
            onConfirmation(action.confirmation)
            onActionClick(action.id, action.payload + ("simulated" to "true"))
        },
        modifier = modifier,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = SlateTextPrimary),
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(text = action.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GoogleWorkspaceSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    HermesSurfaceCard(
        modifier = modifier.padding(vertical = 8.dp),
        borderColor = LocalHermesTokens.current.borders.default
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    HermesSectionHeader(
        eyebrow = "Workspace connector",
        title = title,
        subtitle = subtitle
    )
}

@Composable
private fun MockConfirmation(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HermesStatusPill(text = "Confirmed", accent = AccentSuccess)
        Text(
            text = text,
            color = AccentSuccess,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MockBoundaryLabel(text: String) {
    Text(
        text = text,
        color = SlateTextSecondary,
        fontSize = 10.sp,
        fontFamily = FontFamily.SansSerif,
        modifier = Modifier.padding(top = 10.dp)
    )
}

private fun Map<String, String>.withSimulation(sender: String, subject: String): Map<String, String> =
    this + mapOf("sender" to sender, "subject" to subject, "simulated" to "true")

private fun Map<String, String>.withCalendar(title: String, timeRange: String): Map<String, String> =
    this + mapOf("title" to title, "timeRange" to timeRange, "simulated" to "true")

private fun String.toColor(): Color = try {
    Color(toColorInt())
} catch (_: Exception) {
    Color.Gray
}
