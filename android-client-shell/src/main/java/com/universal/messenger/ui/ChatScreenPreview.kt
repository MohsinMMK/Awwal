package com.universal.messenger.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class Agent(val name: String, val description: String, val endpoint: String = "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreenPreview(
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    val showScrollToBottom by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 1
        }
    }

    val topAppBarBgColor by animateColorAsState(
        targetValue = if (isScrolled) SoftObsidian.copy(alpha = 0.85f) else SoftObsidian,
        animationSpec = tween(durationMillis = 300, easing = EaseInOutQuad),
        label = "topBarBg"
    )

    val topAppBarBorderColor by animateColorAsState(
        targetValue = if (isScrolled) MonochromeSlateBorder.copy(alpha = 0.5f) else MonochromeSlateBorder,
        animationSpec = tween(durationMillis = 300, easing = EaseInOutQuad),
        label = "topBarBorder"
    )

    val attachedFiles = remember { mutableStateListOf<String>() }
    var attachmentCycleCount by remember { mutableStateOf(0) }

    // States for premium Agent Selector Dropdown Menu & Dialog
    val registeredAgents = remember {
        mutableStateListOf(
            Agent("Hermes", "Google Workspace & calendar coordinator. Specialty: travel, itineraries, calendar sync, receipt processing."),
            Agent("Apollo", "Code analyzer and technical debugger running local models."),
            Agent("Athena", "Strategic planner and knowledge graphs manager.")
        )
    }
    var activeAgent by remember { mutableStateOf(registeredAgents[0]) }
    var showAgentDropdown by remember { mutableStateOf(false) }
    var showRegisterModal by remember { mutableStateOf(false) }

    var registerName by remember { mutableStateOf("") }
    var registerDesc by remember { mutableStateOf("") }
    var registerUrl by remember { mutableStateOf("") }

    // High-fidelity active Thinking Pipeline mock state
    val mockThoughts = remember {
        mutableStateListOf(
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
    }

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
                        
                        // Beautiful Premium Agent Selector Dropdown Menu
                        Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clickable { showAgentDropdown = true }
                                    .border(1.dp, MonochromeSlateBorder, RoundedCornerShape(16.dp))
                                    .background(DeepCharcoalSlate, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(CoolSlateBlueAccent, RoundedCornerShape(50))
                                )
                                Text(
                                    text = activeAgent.name.uppercase(),
                                    color = WhitePrimary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            }

                            DropdownMenu(
                                expanded = showAgentDropdown,
                                onDismissRequest = { showAgentDropdown = false },
                                modifier = Modifier
                                    .width(280.dp)
                                    .background(SoftObsidian.copy(alpha = 0.95f))
                                    .border(1.dp, MonochromeSlateBorder, RoundedCornerShape(12.dp))
                            ) {
                                registeredAgents.forEach { agent ->
                                    DropdownMenuItem(
                                        text = {
                                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .background(
                                                                if (agent == activeAgent) CoolSlateBlueAccent else CoolGraySecondary,
                                                                RoundedCornerShape(50)
                                                            )
                                                    )
                                                    Text(
                                                        text = agent.name,
                                                        color = WhitePrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Text(
                                                    text = agent.description,
                                                    color = CoolGraySecondary,
                                                    fontSize = 11.sp,
                                                    lineHeight = 14.sp,
                                                    modifier = Modifier.padding(top = 2.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            activeAgent = agent
                                            showAgentDropdown = false
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Divider(color = MonochromeSlateBorder, thickness = 1.dp)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "+ REGISTER CUSTOM AGENT",
                                            color = CoolSlateBlueAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    },
                                    onClick = {
                                        showAgentDropdown = false
                                        showRegisterModal = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = topAppBarBgColor
                ),
                modifier = Modifier.border(BorderStroke(1.dp, topAppBarBorderColor))
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .border(BorderStroke(1.dp, MonochromeSlateBorder)),
                color = SoftObsidian
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 1. Horizontal Scrollable Attachment Preview Strip
                    AnimatedVisibility(
                        visible = attachedFiles.isNotEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(attachedFiles) { file ->
                                AnimatedTimelineItem {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .background(DeepCharcoalSlate, RoundedCornerShape(12.dp))
                                            .border(1.dp, CoolSlateBlueAccent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    if (file.endsWith(".jpg"))
                                                        Color(0xFF2E333D)
                                                    else if (file.endsWith(".pdf"))
                                                        Color(0xFF3B2E2E)
                                                    else
                                                        Color(0xFF2D3C34),
                                                    RoundedCornerShape(4.dp)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (file.endsWith(".jpg")) "IMG" else if (file.endsWith(".pdf")) "PDF" else "XLSX",
                                                color = WhitePrimary,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = file,
                                            color = WhitePrimary,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove attachment",
                                            tint = CoolGraySecondary,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { attachedFiles.remove(file) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Action Input Bar Row
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Sleek minimalist '+' attachment action button
                        IconButton(
                            onClick = {
                                val mockFiles = listOf("receipt_snapshot.jpg", "itinerary_lax.pdf", "expense_breakdown.xlsx")
                                if (attachedFiles.size < 5) {
                                    attachedFiles.add(mockFiles[attachmentCycleCount % mockFiles.size])
                                    attachmentCycleCount++
                                }
                            },
                            modifier = Modifier
                                .border(1.dp, MonochromeSlateBorder, RoundedCornerShape(50))
                                .background(DeepCharcoalSlate, RoundedCornerShape(50))
                                .size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add attachment",
                                tint = CoolSlateBlueAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Message text box field
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .border(BorderStroke(1.dp, MonochromeSlateBorder), RoundedCornerShape(24.dp))
                                .background(DeepCharcoalSlate, RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = if (attachedFiles.isEmpty()) "Message Agent..." else "Send with ${attachedFiles.size} attachment(s)...",
                                color = if (attachedFiles.isEmpty()) CoolGraySecondary else CoolSlateBlueAccent,
                                fontSize = 14.sp
                            )
                        }

                        // Send message button
                        IconButton(
                            onClick = {
                                if (attachedFiles.isNotEmpty()) {
                                    mockThoughts.clear()
                                    mockThoughts.add(
                                        ThoughtFramePayload(
                                            state = "SUCCESS",
                                            activity = "Multi-Modal Ingestion",
                                            thought = "Processing active attachment(s): ${attachedFiles.joinToString(", ")}. Initializing Vision parser...",
                                            connector = "gemini_vision"
                                        )
                                    )
                                    mockThoughts.add(
                                        ThoughtFramePayload(
                                            state = "SUCCESS",
                                            activity = "Document Ingestion",
                                            thought = "Extracted structural invoice tables and booking nodes. Parsing coordinates...",
                                            connector = "gateway_orchestrator"
                                        )
                                    )
                                    mockThoughts.add(
                                        ThoughtFramePayload(
                                            state = "RUNNING",
                                            activity = "Recalculating Ledger",
                                            thought = "Analyzing expense items against calendar reservations. Refreshing UI canvas stream...",
                                            connector = "analytics_engine"
                                        )
                                    )
                                    attachedFiles.clear()
                                }
                            },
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
            }
        },
        containerColor = SoftObsidian,
        modifier = modifier
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                // 1. User Chat Bubble
                item {
                    AnimatedTimelineItem {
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
                }

                // 2. Agent Chat Bubble
                item {
                    AnimatedTimelineItem {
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
                }

                // 3. Rendered Generative UI Card
                item {
                    AnimatedTimelineItem {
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
                }

                // 4. Active Cognitive Pipeline Panel
                item {
                    AnimatedTimelineItem {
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

            // Quick Scroll-to-Bottom FAB Overlay
            AnimatedVisibility(
                visible = showScrollToBottom,
                enter = scaleIn(animationSpec = spring(stiffness = Spring.StiffnessLow)) + fadeIn(),
                exit = scaleOut(animationSpec = spring(stiffness = Spring.StiffnessLow)) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(innerPadding)
                    .padding(end = 24.dp, bottom = 24.dp)
            ) {
                FloatingActionButton(
                    onClick = {
                        coroutineScope.launch {
                            // Smooth scroll down to the bottom
                            listState.animateScrollToItem(index = 3)
                        }
                    },
                    containerColor = SoftObsidian,
                    contentColor = CoolSlateBlueAccent,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.dp, MonochromeSlateBorder, RoundedCornerShape(50))
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Scroll to bottom",
                        modifier = Modifier.size(24.dp),
                        tint = CoolSlateBlueAccent
                    )
                }
            }
        }
    }

    // Modal Dialog for registering custom agent
    if (showRegisterModal) {
        AlertDialog(
            onDismissRequest = { showRegisterModal = false },
            title = {
                Text(
                    text = "REGISTER CUSTOM AGENT",
                    color = WhitePrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = registerName,
                        onValueChange = { registerName = it },
                        label = { Text("Agent Name", color = CoolGraySecondary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = WhitePrimary,
                            unfocusedTextColor = WhitePrimary,
                            focusedBorderColor = CoolSlateBlueAccent,
                            unfocusedBorderColor = MonochromeSlateBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = registerDesc,
                        onValueChange = { registerDesc = it },
                        label = { Text("Description", color = CoolGraySecondary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = WhitePrimary,
                            unfocusedTextColor = WhitePrimary,
                            focusedBorderColor = CoolSlateBlueAccent,
                            unfocusedBorderColor = MonochromeSlateBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = registerUrl,
                        onValueChange = { registerUrl = it },
                        label = { Text("Endpoint API URL", color = CoolGraySecondary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = WhitePrimary,
                            unfocusedTextColor = WhitePrimary,
                            focusedBorderColor = CoolSlateBlueAccent,
                            unfocusedBorderColor = MonochromeSlateBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (registerName.isNotEmpty() && registerDesc.isNotEmpty()) {
                            // RegisterAgent intent logic
                            registeredAgents.add(Agent(registerName, registerDesc, registerUrl))
                            showRegisterModal = false
                            registerName = ""
                            registerDesc = ""
                            registerUrl = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoolSlateBlueAccent)
                ) {
                    Text("Register", color = SoftObsidian, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRegisterModal = false }
                ) {
                    Text("Cancel", color = CoolGraySecondary)
                }
            },
            containerColor = SoftObsidian,
            tonalElevation = 6.dp,
            modifier = Modifier.border(1.dp, MonochromeSlateBorder, RoundedCornerShape(28.dp))
        )
    }
}

@Composable
fun AnimatedTimelineItem(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 600, easing = LinearOutSlowInEasing)) +
                slideInVertically(
                    initialOffsetY = { 80 },
                    animationSpec = tween(durationMillis = 600, easing = LinearOutSlowInEasing)
                ),
        modifier = modifier
    ) {
        content()
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenPreviewDefault() {
    UniversalMessengerTheme {
        ChatScreenPreview()
    }
}
