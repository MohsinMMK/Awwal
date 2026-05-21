package com.universal.messenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.model.ThoughtFramePayload

@Composable
fun CognitivePipeline(
    thoughts: List<ThoughtFramePayload>,
    modifier: Modifier = Modifier
) {
    if (thoughts.isEmpty()) return

    var isExpanded by remember { mutableStateOf(false) }
    val latestThought = thoughts.last()

    // Smooth hairline pulsing border for the active state
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val borderPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .drawWithContent {
                drawContent()
                if (latestThought.state == "RUNNING") {
                    // Draw an elegant, silent hairline border pulse representing active thinking
                    drawRect(
                        color = SlateTextSecondary.copy(alpha = borderPulseAlpha),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            },
        color = SlateBackground,
        shape = RoundedCornerShape(8.dp),
        border = if (latestThought.state != "RUNNING") androidx.compose.foundation.BorderStroke(1.dp, SlateBorder) else null
    ) {
        Column(
            modifier = Modifier
                .clickable { isExpanded = !isExpanded }
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Minimal indicator
                    if (latestThought.state == "RUNNING") {
                        CircularProgressIndicator(
                            color = SlateTextPrimary,
                            strokeWidth = 1.dp,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .drawWithContent {
                                    drawCircle(
                                        color = if (latestThought.state == "SUCCESS") AccentSuccess else Color.Red
                                    )
                                }
                        )
                    }

                    Text(
                        text = latestThought.activity.uppercase(),
                        color = SlateTextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = 1.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    latestThought.connector?.let { connector ->
                        AssistChip(
                            onClick = {},
                            label = { Text(connector, fontSize = 8.sp, color = SlateTextSecondary) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = Color.Black),
                            border = AssistChipDefaults.assistChipBorder(borderColor = SlateBorder),
                            modifier = Modifier.height(20.dp)
                        )
                    }

                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Toggle pipeline details",
                        tint = SlateTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .padding(top = 12.dp, start = 4.dp)
                        .fillMaxWidth()
                ) {
                    Divider(color = SlateBorder, thickness = 1.dp, modifier = Modifier.padding(bottom = 12.dp))
                    
                    thoughts.forEachIndexed { index, thought ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Timeline drawing
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .drawWithContent {
                                            drawCircle(
                                                color = if (thought.state == "SUCCESS") AccentSuccess 
                                                        else if (thought.state == "RUNNING") SlateTextPrimary 
                                                        else Color.Red
                                            )
                                        }
                                )
                                
                                if (index < thoughts.lastIndex) {
                                    Canvas(modifier = Modifier.height(32.dp)) {
                                        drawLine(
                                            color = SlateBorder,
                                            start = Offset(size.width / 2, 0f),
                                            end = Offset(size.width / 2, size.height),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                    }
                                }
                            }

                            // Stepper Text details
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = thought.activity,
                                    color = SlateTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                
                                thought.thought?.let { innerThought ->
                                    Text(
                                        text = innerThought,
                                        color = SlateTextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Normal,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
