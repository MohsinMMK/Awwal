package com.universal.messenger.screenshots

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import java.io.File

/**
 * Shared helpers for Robolectric screenshot smoke tests (`@GraphicsMode(NATIVE)`).
 * PNGs land in `build/outputs/renders/` so reviewers can inspect real Compose output without
 * an emulator. These tests assert that screens compose and render; they are not pixel diffs.
 */
internal object ScreenshotSupport {
    private val outputDir: File =
        File(System.getProperty("awwal.renderDir") ?: "build/outputs/renders").apply { mkdirs() }

    fun ComposeContentTestRule.saveScreenshot(name: String): File {
        mainClock.advanceTimeBy(2_000)
        waitForIdle()
        val bitmap = onRoot().captureToImage().asAndroidBitmap()
        val file = File(outputDir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    /** Captures one node (e.g. a dialog window found with `isDialog()`), best effort under Robolectric. */
    fun ComposeContentTestRule.saveNodeScreenshot(
        name: String,
        node: androidx.compose.ui.test.SemanticsNodeInteraction
    ): File {
        mainClock.advanceTimeBy(2_000)
        waitForIdle()
        val bitmap = node.captureToImage().asAndroidBitmap()
        val file = File(outputDir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    fun seededState(now: Long = 1_793_000_000_000L): ChatUiState = ChatUiState(
        initialContentLoaded = true,
        availableAgents = listOf(
            AgentEntity("gw", "hermes", "Hermes", "", "Connected self-learning agent", "https://gateway/agents/hermes"),
            AgentEntity(
                "gw", "openclaw", "OpenClaw", "", "Optional second agent",
                "https://gateway/agents/openclaw", agentType = "openclaw", status = "offline"
            )
        ),
        inboxSummaries = listOf(
            AgentInboxSummary(
                "hermes", "Hermes", "Connected self-learning agent", "connected", "s1", "Deploy plan",
                "Deployment finished. 3 services healthy.", now - 60_000, unreadCount = 2, pinned = true
            ),
            AgentInboxSummary(
                "hermes", "Hermes", "Connected self-learning agent", "connected", "s2", "Telegram",
                "Summarised today's inbox for you.", now - 3_600_000, source = "telegram"
            ),
            AgentInboxSummary(
                "openclaw", "OpenClaw", "Optional second agent", "offline", "s3", "Research",
                "I couldn't reach the browser tool.", now - 86_400_000
            )
        ),
        messages = listOf(
            ChatMessage.User("Can you check the gateway health and summarise it?", timestamp = now - 120_000),
            ChatMessage.AgentText(
                "Gateway is healthy. Hermes RPC responded in 42 ms and both bridges are registered.\n\n" +
                    "```bash\ncurl -s https://gateway/healthz\n```",
                timestamp = now - 90_000
            )
        )
    )
}
