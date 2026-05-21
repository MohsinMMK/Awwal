package com.universal.messenger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.ui.theme.CoolSlateBlueAccent
import com.universal.messenger.ui.theme.DeepCharcoalSlate
import com.universal.messenger.ui.theme.CoolGraySecondary
import com.universal.messenger.ui.theme.MonochromeSlateBorder
import com.universal.messenger.ui.theme.SoftObsidian
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.ui.theme.WhitePrimary
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreenPreview(
    modifier: Modifier = Modifier
) {
    // High-fidelity active Thinking Pipeline mock state
    val mockThoughts = listOf(
        ThoughtFramePayload(
            state = "SUCCESS",
            activity = "Searching flights",
            thought = "Checking Delta and United schedules for JFK to LAX departure on 2026-05-22.",
            connector = "sabre_api"
        ),
        ThoughtFramePayload(
            state = "SUCCESS",
            activity = "Comparing prices",
            thought = "Delta DL-1204 is the cheapest non-stop option at $380, saving 15% over next best option.",
            connector = "analytics_engine"
        ),
        ThoughtFramePayload(
            state = "RUNNING",
            activity = "Preparing recommendations",
            thought = "Formatting flight cards and rendering real-time booking options with interactive flows.",
            connector = "gateway_orchestrator"
        )
    )

    // Flight booking payload showcasing full fidelity Generative UI components
    val flightPayload = buildJsonObject {
        put("type", "card")
        put("title", "Flight Recommendation")
        putJsonArray("children") {
            add(buildJsonObject {
                put("type", "status_banner")
                put("title", "FLIGHT MATCH FOUND")
                put("subtitle", "Direct flight with highest agent match score")
            })
            add(buildJsonObject {
                put("type", "flight_option")
                put("airline", "Delta Air Lines")
                put("departure", "JFK (14:30)")
                put("arrival", "LAX (17:45)")
                put("duration", "6h 15m • Direct")
                put("price", "$380")
            })
            add(buildJsonObject {
                put("type", "row")
                putJsonArray("children") {
                    add(buildJsonObject {
                        put("type", "button")
                        put("label", "View Details")
                        put("action", "view_details")
                        putJsonObject("payload") {
                            put("flightId", "DL-1204")
                        }
                    })
                    add(buildJsonObject {
                        put("type", "button")
                        put("label", "Book Now")
                        put("action", "book_flight")
                        putJsonObject("payload") {
                            put("flightId", "DL-1204")
                            put("price", "$380")
                        }
                    })
                }
            })
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "UNIVERSAL MESSENGER",
                            color = WhitePrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 2.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(CoolSlateBlueAccent, RoundedCornerShape(50))
                            )
                            Text(
                                text = "AGENT ACTIVE",
                                color = CoolSlateBlueAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SoftObsidian
                ),
                modifier = Modifier.border(BorderStroke(1.dp, MonochromeSlateBorder))
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(BorderStroke(1.dp, MonochromeSlateBorder)),
                color = SoftObsidian
            ) {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .border(BorderStroke(1.dp, MonochromeSlateBorder), RoundedCornerShape(24.dp))
                            .background(DeepCharcoalSlate, RoundedCornerShape(24.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Message Agent...",
                            color = CoolGraySecondary,
                            fontSize = 14.sp
                        )
                    }
                    IconButton(
                        onClick = {},
                        modifier = Modifier
                            .background(CoolSlateBlueAccent, RoundedCornerShape(50))
                            .size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = "Send message",
                            tint = SoftObsidian,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        containerColor = SoftObsidian,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            // 1. User Chat Bubble
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.fillMaxWidth(0.85f)
                    ) {
                        Surface(
                            color = DeepCharcoalSlate,
                            border = BorderStroke(1.dp, MonochromeSlateBorder),
                            shape = RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                                bottomStart = 16.dp,
                                bottomEnd = 2.dp
                            )
                        ) {
                            Text(
                                text = "Can you find me a non-stop flight from JFK to LAX tomorrow afternoon?",
                                color = WhitePrimary,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Text(
                            text = "13:40",
                            color = CoolGraySecondary,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 4.dp, end = 4.dp)
                        )
                    }
                }
            }

            // 2. Agent Chat Bubble
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    Column(
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier.fillMaxWidth(0.85f)
                    ) {
                        Surface(
                            color = SoftObsidian,
                            border = BorderStroke(1.dp, MonochromeSlateBorder),
                            shape = RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                                bottomStart = 2.dp,
                                bottomEnd = 16.dp
                            )
                        ) {
                            Text(
                                text = "I've searched across sabre_api and analyzed 12 flight options. Here is the best direct flight matching your timeline and preferences:",
                                color = WhitePrimary,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Text(
                            text = "13:41",
                            color = CoolGraySecondary,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                        )
                    }
                }
            }

            // 3. Rendered Generative UI Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp)
                ) {
                    GenerativeUiRenderer(
                        schema = flightPayload,
                        onActionClick = { _, _ -> }
                    )
                }
            }

            // 4. Active Cognitive Pipeline Panel
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp)
                ) {
                    Text(
                        text = "COGNITIVE PIPELINE LOGS",
                        color = CoolGraySecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    CognitivePipeline(
                        thoughts = mockThoughts
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenPreviewDefault() {
    UniversalMessengerTheme {
        ChatScreenPreview()
    }
}
